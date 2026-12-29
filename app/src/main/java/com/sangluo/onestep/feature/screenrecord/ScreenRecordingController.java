package com.sangluo.onestep.feature.screenrecord;

import android.content.Context;
import android.graphics.Point;
import android.hardware.display.DisplayManager;
import android.media.AudioFormat;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.util.Log;
import android.util.Range;
import android.view.Display;
import android.view.Surface;

import com.sangluo.onestep.IRootInputBridgeService;
import com.sangluo.onestep.system.display.RootVirtualDisplayBridgeClient;
import com.sangluo.onestep.system.root.PersistentRootShell;
import com.sangluo.onestep.system.root.ShellCommandResult;
import com.sangluo.onestep.utils.ShizukuServiceUtil;

import java.io.File;
import java.io.FileInputStream;
import java.nio.ByteBuffer;
import java.lang.reflect.InvocationTargetException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Records one Android display at its native resolution and refresh rate.
 *
 * <p>The frames are mirrored by WindowManager into a headless virtual display created
 * in the root bridge process; that display renders straight into the MediaCodec input
 * surface, so the video is encoded from the original display buffers without resizing
 * or frame dropping.</p>
 */
public final class ScreenRecordingController {
    private static final String TAG = "OneStepScreenRecord";
    public static final String OUTPUT_DIRECTORY = "/storage/emulated/0/Pictures/onestep";
    private static final String BRIDGE_TOKEN = "onestep-screen-record";
    private static final int MIRROR_DISPLAY_FLAGS =
            DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION
                    | DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR;
    private static final String MIME_TYPE = MediaFormat.MIMETYPE_VIDEO_AVC;
    private static final String AUDIO_MIME_TYPE = MediaFormat.MIMETYPE_AUDIO_AAC;
    private static final String AUDIO_BRIDGE_TOKEN = "onestep-screen-record-audio";
    private static final int AUDIO_SAMPLE_RATE = 48000;
    private static final int AUDIO_CHANNELS = 2;
    private static final int AUDIO_BYTES_PER_SECOND =
            AUDIO_SAMPLE_RATE * AUDIO_CHANNELS * 2;
    private static final int AUDIO_BIT_RATE = 128000;
    private static final long ENCODER_STOP_TIMEOUT_MS = 4000L;
    private static final long ENCODER_IDLE_STOP_TIMEOUT_MS = 2000L;

    public interface Listener {
        void onRecordingStateChanged(boolean recording);

        void onRecordingResult(boolean success, String message, String path);
    }

    private final Context appContext;
    private final PersistentRootShell rootShell;
    private final Listener listener;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final RootVirtualDisplayBridgeClient bridgeClient =
            new RootVirtualDisplayBridgeClient();
    private final ExecutorService worker = Executors.newSingleThreadExecutor(
            runnable -> new Thread(runnable, "OneStepScreenRecordWorker"));
    private final AtomicBoolean stopRequested = new AtomicBoolean(false);

    private volatile boolean recording;
    private volatile boolean starting;
    private volatile long startedAtElapsedMs;
    private volatile int mirrorDisplayId = -1;
    private volatile boolean muxerStarted;
    private volatile int muxerTrackIndex = -1;

    private MediaCodec encoder;
    private Surface inputSurface;
    private MediaMuxer muxer;
    private Thread encoderThread;
    private String pendingFileName = "";
    private String pendingTempPath = "";
    private String pendingAudioPcmPath = "";
    private volatile boolean audioCaptureStarted;

    public ScreenRecordingController(Context context, PersistentRootShell rootShell,
                                     Listener listener) {
        appContext = context.getApplicationContext();
        this.rootShell = rootShell;
        this.listener = listener;
    }

    public boolean isRecording() {
        return recording;
    }

    public boolean isBusy() {
        return recording || starting;
    }

    public long elapsedMs() {
        long start = startedAtElapsedMs;
        if (!recording || start <= 0L) {
            return 0L;
        }
        return Math.max(0L, SystemClock.elapsedRealtime() - start);
    }

    /** Starts recording {@code displayId} at native size/refresh rate. */
    public boolean start(int displayId) {
        if (recording || starting) {
            return false;
        }
        starting = true;
        try {
            worker.execute(() -> setupAndStart(displayId));
        } catch (RuntimeException error) {
            starting = false;
            Log.w(TAG, "Cannot queue screen recording start", error);
            return false;
        }
        return true;
    }

    /** Stops an active recording and writes the file to Pictures/onestep. */
    public void stop() {
        if (!recording) {
            return;
        }
        recording = false;
        mainHandler.post(() -> listener.onRecordingStateChanged(false));
        try {
            worker.execute(this::finishRecording);
        } catch (RuntimeException error) {
            Log.w(TAG, "Cannot queue screen recording stop", error);
        }
    }

    public void shutdown() {
        if (recording) {
            stop();
        }
        worker.shutdown();
        bridgeClient.close();
    }

    private void setupAndStart(int displayId) {
        MediaCodec codec = null;
        Surface surface = null;
        MediaMuxer createdMuxer = null;
        File tempFile = null;
        int createdMirrorDisplayId = -1;
        String fileName = "";
        String audioPcmPath = "";
        boolean audioStarted = false;
        try {
            DisplayManager displayManager = (DisplayManager) appContext.getSystemService(
                    Context.DISPLAY_SERVICE);
            Display display = displayManager == null ? null
                    : displayManager.getDisplay(displayId);
            if (display == null) {
                throw new IllegalStateException("target display unavailable: " + displayId);
            }
            Point size = new Point();
            display.getRealSize(size);
            int width = size.x;
            int height = size.y;
            if (width <= 0 || height <= 0) {
                Display.Mode mode = display.getMode();
                if (mode != null) {
                    width = mode.getPhysicalWidth();
                    height = mode.getPhysicalHeight();
                }
            }
            if (width <= 0 || height <= 0) {
                throw new IllegalStateException("invalid display size " + width + "x" + height);
            }
            DisplayMetrics metrics = new DisplayMetrics();
            display.getRealMetrics(metrics);
            int densityDpi = metrics.densityDpi > 0 ? metrics.densityDpi : 320;
            Display.Mode mode = display.getMode();
            float refreshRate = mode == null ? 60f : mode.getRefreshRate();
            int frameRate = refreshRate > 0f ? Math.max(30, Math.round(refreshRate)) : 60;

            codec = MediaCodec.createEncoderByType(MIME_TYPE);
            MediaCodecInfo.CodecCapabilities capabilities =
                    codec.getCodecInfo().getCapabilitiesForType(MIME_TYPE);
            MediaCodecInfo.VideoCapabilities videoCapabilities =
                    capabilities.getVideoCapabilities();
            try {
                Range<Double> supportedFrameRates =
                        videoCapabilities.getSupportedFrameRatesFor(width, height);
                if (supportedFrameRates != null
                        && frameRate > supportedFrameRates.getUpper()) {
                    frameRate = (int) Math.floor(supportedFrameRates.getUpper());
                }
            } catch (RuntimeException ignored) {
            }
            frameRate = Math.max(1, frameRate);
            Range<Integer> bitrateRange = videoCapabilities.getBitrateRange();
            long desiredBitrate = Math.max(60_000_000L,
                    (long) width * height * frameRate / 3L);
            int bitrate = (int) Math.max(bitrateRange.getLower(),
                    Math.min((long) bitrateRange.getUpper(), desiredBitrate));

            MediaFormat format = MediaFormat.createVideoFormat(MIME_TYPE, width, height);
            format.setInteger(MediaFormat.KEY_COLOR_FORMAT,
                    MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
            format.setInteger(MediaFormat.KEY_BIT_RATE, bitrate);
            format.setInteger(MediaFormat.KEY_FRAME_RATE, frameRate);
            format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);
            // Repeat the previous frame when the display is idle so the output keeps the
            // native frame rate and real duration even for a still screen.
            format.setLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER,
                    Math.max(1L, 1_000_000L / frameRate));
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            surface = codec.createInputSurface();
            codec.start();

            File directory = appContext.getExternalFilesDir("screenrecordings");
            if (directory == null) {
                throw new IllegalStateException("external recording directory unavailable");
            }
            //noinspection ResultOfMethodCallIgnored
            directory.mkdirs();
            fileName = "onestep-" + new SimpleDateFormat("yyyyMMdd-HHmmss",
                    Locale.US).format(new Date()) + ".mp4";
            tempFile = new File(directory, fileName);
            createdMuxer = new MediaMuxer(tempFile.getAbsolutePath(),
                    MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);

            File audioPcmFile = new File(appContext.getCacheDir(),
                    "screenrecord-audio-" + SystemClock.elapsedRealtime() + ".pcm");
            audioPcmPath = audioPcmFile.getAbsolutePath();
            audioStarted = startRootAudioCapture(audioPcmPath);
            if (!audioStarted) {
                Log.w(TAG, "Screen recording audio capture unavailable; recording video only");
                audioPcmPath = "";
            }

            createdMirrorDisplayId = bridgeClient.createMirrorDisplay(
                    BRIDGE_TOKEN, "OneStepRecord/" + fileName,
                    width, height, densityDpi, surface, displayId, MIRROR_DISPLAY_FLAGS);
            if (createdMirrorDisplayId <= 0) {
                throw new IllegalStateException("cannot create recording mirror display");
            }

            this.encoder = codec;
            this.inputSurface = surface;
            this.muxer = createdMuxer;
            this.pendingFileName = fileName;
            this.pendingTempPath = tempFile.getAbsolutePath();
            this.pendingAudioPcmPath = audioPcmPath;
            this.audioCaptureStarted = audioStarted;
            this.mirrorDisplayId = createdMirrorDisplayId;
            this.muxerStarted = false;
            this.muxerTrackIndex = -1;
            this.stopRequested.set(false);
            encoderThread = new Thread(this::drainEncoderLoop, "OneStepScreenRecordEncoder");
            encoderThread.start();
            this.startedAtElapsedMs = SystemClock.elapsedRealtime();
            this.recording = true;
            this.starting = false;
            codec = null;
            surface = null;
            createdMuxer = null;
            tempFile = null;
            createdMirrorDisplayId = -1;
            audioStarted = false;
            audioPcmPath = "";
            Log.i(TAG, "Screen recording started display=" + displayId
                    + " size=" + width + "x" + height + " fps=" + frameRate
                    + " bitrate=" + bitrate + " file=" + fileName
                    + " audio=" + audioCaptureStarted);
            mainHandler.post(() -> {
                if (recording) {
                    listener.onRecordingStateChanged(true);
                }
            });
        } catch (Throwable error) {
            Throwable cause = unwrap(error);
            Log.e(TAG, "Screen recording start failed for display " + displayId, cause);
            starting = false;
            if (audioStarted) {
                stopRootAudioCapture();
            }
            if (audioPcmPath != null && !audioPcmPath.isEmpty()) {
                //noinspection ResultOfMethodCallIgnored
                new File(audioPcmPath).delete();
            }
            audioCaptureStarted = false;
            pendingAudioPcmPath = "";
            int failedMirrorId = createdMirrorDisplayId > 0
                    ? createdMirrorDisplayId : mirrorDisplayId;
            mirrorDisplayId = -1;
            if (failedMirrorId > 0) {
                try {
                    bridgeClient.releaseMirrorDisplay(BRIDGE_TOKEN);
                } catch (RuntimeException ignored) {
                }
            }
            MediaMuxer failedMuxer = createdMuxer != null ? createdMuxer : this.muxer;
            this.muxer = null;
            if (failedMuxer != null) {
                try {
                    failedMuxer.release();
                } catch (RuntimeException ignored) {
                }
            }
            MediaCodec failedCodec = codec != null ? codec : this.encoder;
            this.encoder = null;
            if (failedCodec != null) {
                try {
                    failedCodec.release();
                } catch (RuntimeException ignored) {
                }
            }
            Surface failedSurface = surface != null ? surface : this.inputSurface;
            this.inputSurface = null;
            if (failedSurface != null) {
                try {
                    failedSurface.release();
                } catch (RuntimeException ignored) {
                }
            }
            if (tempFile != null) {
                //noinspection ResultOfMethodCallIgnored
                tempFile.delete();
            } else if (!pendingTempPath.isEmpty()) {
                //noinspection ResultOfMethodCallIgnored
                new File(pendingTempPath).delete();
            }
            encoderThread = null;
            mainHandler.post(() -> listener.onRecordingResult(false,
                    "录屏启动失败", null));
        }
    }

    private void drainEncoderLoop() {
        MediaCodec codec = this.encoder;
        MediaMuxer muxer = this.muxer;
        if (codec == null || muxer == null) {
            return;
        }
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        long stopDeadlineMs = 0L;
        try {
            while (true) {
                int outputIndex;
                try {
                    outputIndex = codec.dequeueOutputBuffer(info, 20_000L);
                } catch (IllegalStateException error) {
                    Log.w(TAG, "Encoder stopped while draining", error);
                    break;
                }
                if (outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    if (!muxerStarted) {
                        try {
                            muxerTrackIndex = muxer.addTrack(codec.getOutputFormat());
                            muxer.start();
                            muxerStarted = true;
                        } catch (RuntimeException error) {
                            Log.e(TAG, "Cannot start muxer", error);
                            break;
                        }
                    }
                } else if (outputIndex == MediaCodec.INFO_TRY_AGAIN_LATER) {
                    if (stopRequested.get()) {
                        long now = SystemClock.elapsedRealtime();
                        if (stopDeadlineMs == 0L) {
                            stopDeadlineMs = now + ENCODER_IDLE_STOP_TIMEOUT_MS;
                        } else if (now >= stopDeadlineMs) {
                            break;
                        }
                    }
                } else if (outputIndex >= 0) {
                    ByteBuffer output = codec.getOutputBuffer(outputIndex);
                    boolean codecConfig =
                            (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0;
                    if (output != null && info.size > 0 && !codecConfig && muxerStarted) {
                        try {
                            output.position(info.offset);
                            output.limit(info.offset + info.size);
                            muxer.writeSampleData(muxerTrackIndex, output, info);
                        } catch (RuntimeException error) {
                            Log.e(TAG, "Cannot write encoded sample", error);
                            codec.releaseOutputBuffer(outputIndex, false);
                            break;
                        }
                    }
                    boolean endOfStream =
                            (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                    codec.releaseOutputBuffer(outputIndex, false);
                    if (endOfStream) {
                        break;
                    }
                }
            }
        } catch (RuntimeException error) {
            Log.e(TAG, "Encoder drain failed", error);
        }
    }

    private void finishRecording() {
        stopRequested.set(true);
        String audioPcmPath = pendingAudioPcmPath;
        pendingAudioPcmPath = "";
        if (audioCaptureStarted) {
            stopRootAudioCapture();
            audioCaptureStarted = false;
        }
        int mirrorId = mirrorDisplayId;
        mirrorDisplayId = -1;
        if (mirrorId > 0) {
            try {
                bridgeClient.releaseMirrorDisplay(BRIDGE_TOKEN);
            } catch (RuntimeException error) {
                Log.w(TAG, "Cannot release mirror display", error);
            }
        }
        MediaCodec codec = this.encoder;
        Thread thread = this.encoderThread;
        if (codec != null) {
            try {
                codec.signalEndOfInputStream();
            } catch (RuntimeException error) {
                Log.w(TAG, "Cannot signal encoder end of input", error);
            }
        }
        if (thread != null) {
            try {
                thread.join(ENCODER_STOP_TIMEOUT_MS);
            } catch (InterruptedException error) {
                Thread.currentThread().interrupt();
            }
        }
        if (thread != null && thread.isAlive() && codec != null) {
            try {
                codec.stop();
            } catch (RuntimeException ignored) {
            }
            try {
                thread.join(1000L);
            } catch (InterruptedException error) {
                Thread.currentThread().interrupt();
            }
        }
        boolean startedMuxer = muxerStarted;
        MediaMuxer currentMuxer = this.muxer;
        if (currentMuxer != null) {
            if (startedMuxer) {
                try {
                    currentMuxer.stop();
                } catch (RuntimeException error) {
                    Log.w(TAG, "Cannot finalize muxer", error);
                }
            }
            try {
                currentMuxer.release();
            } catch (RuntimeException ignored) {
            }
            this.muxer = null;
        }
        if (codec != null) {
            try {
                codec.stop();
            } catch (RuntimeException ignored) {
            }
            try {
                codec.release();
            } catch (RuntimeException ignored) {
            }
        }
        this.encoder = null;
        Surface surface = this.inputSurface;
        this.inputSurface = null;
        if (surface != null) {
            try {
                surface.release();
            } catch (RuntimeException ignored) {
            }
        }
        this.encoderThread = null;

        String fileName = pendingFileName;
        File tempFile = new File(pendingTempPath);
        File finalTemp = tempFile;
        File pcmFile = audioPcmPath == null || audioPcmPath.isEmpty()
                ? null : new File(audioPcmPath);
        if (startedMuxer && tempFile.isFile() && tempFile.length() > 0L
                && pcmFile != null && pcmFile.isFile() && pcmFile.length() > 0L) {
            File combinedFile = new File(tempFile.getParentFile(),
                    tempFile.getName() + ".mux.mp4");
            boolean muxed = muxAudioIntoVideo(tempFile, pcmFile, combinedFile);
            if (muxed && combinedFile.isFile() && combinedFile.length() > 0L) {
                finalTemp = combinedFile;
                //noinspection ResultOfMethodCallIgnored
                tempFile.delete();
            } else {
                //noinspection ResultOfMethodCallIgnored
                combinedFile.delete();
                Log.w(TAG, "Screen recording audio mux failed; keeping video only");
            }
        }
        if (pcmFile != null) {
            //noinspection ResultOfMethodCallIgnored
            pcmFile.delete();
        }
        String savedPath = null;
        if (startedMuxer && finalTemp.isFile() && finalTemp.length() > 0L) {
            savedPath = moveToPictures(finalTemp, fileName);
        }
        if (savedPath == null) {
            //noinspection ResultOfMethodCallIgnored
            finalTemp.delete();
            if (finalTemp != tempFile) {
                //noinspection ResultOfMethodCallIgnored
                tempFile.delete();
            }
        }
        boolean success = savedPath != null;
        String message = success
                ? "录屏已保存到 Pictures/onestep/" + fileName
                : "录屏失败";
        Log.i(TAG, "Screen recording finished success=" + success + " path=" + savedPath);
        final String resultPath = savedPath;
        mainHandler.post(() -> listener.onRecordingResult(success, message, resultPath));
    }

    private boolean startRootAudioCapture(String pcmPath) {
        try {
            IRootInputBridgeService service =
                    ShizukuServiceUtil.getRootInputBridgeService();
            if (service == null) {
                Log.w(TAG, "Root input bridge unavailable for audio capture");
                return false;
            }
            String response = service.handleCommand(AUDIO_BRIDGE_TOKEN,
                    "startAudioCapture " + pcmPath + " "
                            + AUDIO_SAMPLE_RATE + " " + AUDIO_CHANNELS);
            Log.i(TAG, "Start root audio capture response=" + response);
            return response != null && response.startsWith("audioCapture started");
        } catch (Throwable error) {
            Log.w(TAG, "Start root audio capture failed: "
                    + error.getClass().getSimpleName() + " " + error.getMessage());
            return false;
        }
    }

    private void stopRootAudioCapture() {
        try {
            IRootInputBridgeService service =
                    ShizukuServiceUtil.getRootInputBridgeService();
            if (service == null) {
                return;
            }
            String response = service.handleCommand(AUDIO_BRIDGE_TOKEN, "stopAudioCapture");
            Log.i(TAG, "Stop root audio capture response=" + response);
        } catch (Throwable error) {
            Log.w(TAG, "Stop root audio capture failed: "
                    + error.getClass().getSimpleName());
        }
    }

    private boolean muxAudioIntoVideo(File videoFile, File pcmFile, File combinedFile) {
        File aacTemp = new File(pcmFile.getParentFile(),
                pcmFile.getName() + ".aac.mp4");
        try {
            if (!encodePcmToAac(pcmFile, aacTemp)) {
                return false;
            }
            return remuxVideoAndAudio(videoFile, aacTemp, combinedFile);
        } catch (Throwable error) {
            Log.w(TAG, "Audio mux failed: " + error.getClass().getSimpleName());
            return false;
        } finally {
            //noinspection ResultOfMethodCallIgnored
            aacTemp.delete();
        }
    }

    private boolean encodePcmToAac(File pcmFile, File aacFile) {
        long totalAudioBytes = pcmFile.length();
        int frameBytes = AUDIO_CHANNELS * 2;
        totalAudioBytes -= totalAudioBytes % frameBytes;
        if (totalAudioBytes <= 0L) {
            return false;
        }
        MediaCodec codec = null;
        MediaMuxer audioMuxer = null;
        FileInputStream input = null;
        try {
            codec = MediaCodec.createEncoderByType(AUDIO_MIME_TYPE);
            MediaFormat format = MediaFormat.createAudioFormat(AUDIO_MIME_TYPE,
                    AUDIO_SAMPLE_RATE, AUDIO_CHANNELS);
            format.setInteger(MediaFormat.KEY_AAC_PROFILE,
                    MediaCodecInfo.CodecProfileLevel.AACObjectLC);
            format.setInteger(MediaFormat.KEY_BIT_RATE, AUDIO_BIT_RATE);
            format.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 32768);
            format.setInteger(MediaFormat.KEY_CHANNEL_MASK, AudioFormat.CHANNEL_IN_STEREO);
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            codec.start();
            audioMuxer = new MediaMuxer(aacFile.getAbsolutePath(),
                    MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            input = new FileInputStream(pcmFile);
            byte[] pcm = new byte[8192];
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            long bytesRead = 0L;
            boolean inputDone = false;
            boolean outputDone = false;
            boolean muxerStarted = false;
            int audioTrack = -1;
            long deadlineMs = SystemClock.elapsedRealtime()
                    + Math.max(30_000L, totalAudioBytes * 1000L / AUDIO_BYTES_PER_SECOND);
            while (!outputDone && SystemClock.elapsedRealtime() < deadlineMs) {
                if (!inputDone) {
                    int inIndex = codec.dequeueInputBuffer(10_000L);
                    if (inIndex >= 0) {
                        ByteBuffer inBuf = codec.getInputBuffer(inIndex);
                        if (inBuf != null) {
                            inBuf.clear();
                            long remaining = totalAudioBytes - bytesRead;
                            int want = (int) Math.min(Math.min(pcm.length, remaining),
                                    inBuf.capacity());
                            want -= want % frameBytes;
                            if (want > 0) {
                                int read = input.read(pcm, 0, want);
                                if (read > 0) {
                                    inBuf.put(pcm, 0, read);
                                    long ptsUs = bytesRead * 1_000_000L
                                            / AUDIO_BYTES_PER_SECOND;
                                    codec.queueInputBuffer(inIndex, 0, read, ptsUs, 0);
                                    bytesRead += read;
                                } else {
                                    codec.queueInputBuffer(inIndex, 0, 0,
                                            bytesRead * 1_000_000L
                                                    / AUDIO_BYTES_PER_SECOND,
                                            MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                                    inputDone = true;
                                }
                            } else {
                                codec.queueInputBuffer(inIndex, 0, 0,
                                        bytesRead * 1_000_000L
                                                / AUDIO_BYTES_PER_SECOND,
                                        MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                                inputDone = true;
                            }
                        }
                    }
                }
                int outIndex = codec.dequeueOutputBuffer(info, 10_000L);
                if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    if (!muxerStarted) {
                        audioTrack = audioMuxer.addTrack(codec.getOutputFormat());
                        audioMuxer.start();
                        muxerStarted = true;
                    }
                } else if (outIndex >= 0) {
                    ByteBuffer outBuf = codec.getOutputBuffer(outIndex);
                    boolean config =
                            (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0;
                    if (outBuf != null && info.size > 0 && !config && muxerStarted) {
                        outBuf.position(info.offset);
                        outBuf.limit(info.offset + info.size);
                        audioMuxer.writeSampleData(audioTrack, outBuf, info);
                    }
                    codec.releaseOutputBuffer(outIndex, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        outputDone = true;
                    }
                }
            }
            if (!muxerStarted) {
                return false;
            }
            audioMuxer.stop();
            return aacFile.isFile() && aacFile.length() > 0L;
        } catch (Throwable error) {
            Log.w(TAG, "Encode PCM to AAC failed: " + error.getClass().getSimpleName());
            return false;
        } finally {
            if (input != null) {
                try {
                    input.close();
                } catch (Throwable ignored) {
                }
            }
            if (audioMuxer != null) {
                try {
                    audioMuxer.release();
                } catch (Throwable ignored) {
                }
            }
            if (codec != null) {
                try {
                    codec.stop();
                } catch (Throwable ignored) {
                }
                try {
                    codec.release();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private boolean remuxVideoAndAudio(File videoFile, File audioFile, File outFile) {
        MediaExtractor videoExtractor = null;
        MediaExtractor audioExtractor = null;
        MediaMuxer muxer = null;
        try {
            videoExtractor = new MediaExtractor();
            videoExtractor.setDataSource(videoFile.getAbsolutePath());
            int videoTrack = findTrack(videoExtractor, "video/");
            if (videoTrack < 0) {
                return false;
            }
            videoExtractor.selectTrack(videoTrack);
            MediaFormat videoFormat = videoExtractor.getTrackFormat(videoTrack);

            audioExtractor = new MediaExtractor();
            audioExtractor.setDataSource(audioFile.getAbsolutePath());
            int audioTrack = findTrack(audioExtractor, "audio/");
            if (audioTrack < 0) {
                return false;
            }
            audioExtractor.selectTrack(audioTrack);
            MediaFormat audioFormat = audioExtractor.getTrackFormat(audioTrack);

            muxer = new MediaMuxer(outFile.getAbsolutePath(),
                    MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            int outVideoTrack = muxer.addTrack(videoFormat);
            int outAudioTrack = muxer.addTrack(audioFormat);
            muxer.start();

            ByteBuffer videoBuffer = ByteBuffer.allocateDirect(16 * 1024 * 1024);
            ByteBuffer audioBuffer = ByteBuffer.allocateDirect(1024 * 1024);
            MediaCodec.BufferInfo videoInfo = new MediaCodec.BufferInfo();
            MediaCodec.BufferInfo audioInfo = new MediaCodec.BufferInfo();
            boolean videoReady = readExtractorSample(videoExtractor, videoTrack,
                    videoBuffer, videoInfo);
            boolean audioReady = readExtractorSample(audioExtractor, audioTrack,
                    audioBuffer, audioInfo);
            while (videoReady || audioReady) {
                boolean takeVideo = videoReady
                        && (!audioReady
                        || videoInfo.presentationTimeUs <= audioInfo.presentationTimeUs);
                if (takeVideo) {
                    videoBuffer.position(videoInfo.offset);
                    videoBuffer.limit(videoInfo.offset + videoInfo.size);
                    muxer.writeSampleData(outVideoTrack, videoBuffer, videoInfo);
                    videoExtractor.advance();
                    videoReady = readExtractorSample(videoExtractor, videoTrack,
                            videoBuffer, videoInfo);
                } else {
                    audioBuffer.position(audioInfo.offset);
                    audioBuffer.limit(audioInfo.offset + audioInfo.size);
                    muxer.writeSampleData(outAudioTrack, audioBuffer, audioInfo);
                    audioExtractor.advance();
                    audioReady = readExtractorSample(audioExtractor, audioTrack,
                            audioBuffer, audioInfo);
                }
            }
            muxer.stop();
            return outFile.isFile() && outFile.length() > 0L;
        } catch (Throwable error) {
            Log.w(TAG, "Remux video and audio failed: "
                    + error.getClass().getSimpleName() + " " + error.getMessage());
            return false;
        } finally {
            if (muxer != null) {
                try {
                    muxer.release();
                } catch (Throwable ignored) {
                }
            }
            if (videoExtractor != null) {
                videoExtractor.release();
            }
            if (audioExtractor != null) {
                audioExtractor.release();
            }
        }
    }

    private static int findTrack(MediaExtractor extractor, String mimePrefix) {
        for (int i = 0; i < extractor.getTrackCount(); i++) {
            String mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
            if (mime != null && mime.startsWith(mimePrefix)) {
                return i;
            }
        }
        return -1;
    }

    private static boolean readExtractorSample(MediaExtractor extractor, int track,
                                               ByteBuffer buffer,
                                               MediaCodec.BufferInfo info) {
        int size = extractor.readSampleData(buffer, 0);
        if (size < 0 || extractor.getSampleTime() < 0L) {
            return false;
        }
        info.offset = 0;
        info.size = size;
        info.presentationTimeUs = extractor.getSampleTime();
        int flags = extractor.getSampleFlags();
        info.flags = (flags & MediaExtractor.SAMPLE_FLAG_SYNC) != 0
                ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0;
        return true;
    }

    private String moveToPictures(File tempFile, String fileName) {
        String destination = OUTPUT_DIRECTORY + "/" + fileName;
        String command = "mkdir -p " + quote(OUTPUT_DIRECTORY)
                + " && mv -f " + quote(tempFile.getAbsolutePath())
                + " " + quote(destination)
                + " && chmod 0664 " + quote(destination)
                + " && test -s " + quote(destination);
        ShellCommandResult result = rootShell.run(command, 15);
        if (result == null || !result.isSuccess()) {
            Log.e(TAG, "Moving recording to Pictures failed: " + (result == null
                    ? "null" : "exit=" + result.exitCode + " output=" + result.output));
            return null;
        }
        try {
            rootShell.run("chown media_rw:media_rw " + quote(destination)
                    + " 2>/dev/null; am broadcast -a " +
                    "android.intent.action.MEDIA_SCANNER_SCAN_FILE -d " +
                    quote("file://" + destination) + " >/dev/null 2>&1", 10);
        } catch (RuntimeException error) {
            Log.w(TAG, "Media scan broadcast failed", error);
        }
        return destination;
    }

    private static Throwable unwrap(Throwable error) {
        Throwable current = error;
        while (current instanceof InvocationTargetException
                && ((InvocationTargetException) current).getCause() != null) {
            current = ((InvocationTargetException) current).getCause();
        }
        return current;
    }

    private static String quote(String value) {
        return "'" + value.replace("'", "'\"'\"'") + "'";
    }
}
