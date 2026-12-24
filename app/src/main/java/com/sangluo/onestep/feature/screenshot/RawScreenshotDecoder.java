package com.sangluo.onestep.feature.screenshot;

import android.graphics.Bitmap;
import android.util.Log;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;

/**
 * Decodes `screencap` raw output: a little-endian width/height/format header followed by
 * RGBA_8888 pixels. Raw capture avoids the multi-second PNG compression performed by
 * `screencap -p` on large displays. Newer releases append one extra header word, so the
 * pixel data offset is derived from the total length.
 */
public final class RawScreenshotDecoder {
    private static final String TAG = "OneStepRawScreencap";

    private RawScreenshotDecoder() {
    }

    public static Bitmap decode(File file) {
        if (file == null) {
            return null;
        }
        long fileLength = file.length();
        if (fileLength < 12L) {
            return null;
        }
        try {
            byte[] header = new byte[12];
            try (FileInputStream input = new FileInputStream(file)) {
                if (!readFully(input, header, header.length)) {
                    return null;
                }
            }
            ByteBuffer headerBuffer = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN);
            int width = headerBuffer.getInt(0);
            int height = headerBuffer.getInt(4);
            int format = headerBuffer.getInt(8);
            if (width <= 0 || height <= 0) {
                return null;
            }
            int bytesPerPixel;
            if (format == 1 || format == 2) {
                // RGBA_8888 / RGBX_8888.
                bytesPerPixel = 4;
            } else {
                Log.w(TAG, "Unsupported screencap pixel format: " + format);
                return null;
            }
            long pixelBytes = (long) width * height * bytesPerPixel;
            long headerSize = fileLength - pixelBytes;
            if (headerSize != 12L && headerSize != 16L) {
                Log.w(TAG, "Unexpected raw screenshot size: format=" + format
                        + " size=" + fileLength + " expectedPixels=" + pixelBytes);
                return null;
            }
            // Heap buffer: the temporary frame is reclaimed by normal GC instead of
            // pinning a 14MB direct buffer per screenshot.
            ByteBuffer pixels = ByteBuffer.allocate((int) pixelBytes)
                    .order(ByteOrder.LITTLE_ENDIAN);
            try (FileInputStream input = new FileInputStream(file);
                 FileChannel channel = input.getChannel()) {
                channel.position(headerSize);
                while (pixels.hasRemaining()) {
                    if (channel.read(pixels) < 0) {
                        return null;
                    }
                }
            }
            pixels.flip();
            Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            bitmap.copyPixelsFromBuffer(pixels);
            return bitmap;
        } catch (IOException | RuntimeException error) {
            Log.w(TAG, "Decode raw screenshot failed: " + error.getClass().getSimpleName());
            return null;
        }
    }

    private static boolean readFully(FileInputStream input, byte[] buffer, int length)
            throws IOException {
        int offset = 0;
        while (offset < length) {
            int read = input.read(buffer, offset, length - offset);
            if (read < 0) {
                return false;
            }
            offset += read;
        }
        return true;
    }
}
