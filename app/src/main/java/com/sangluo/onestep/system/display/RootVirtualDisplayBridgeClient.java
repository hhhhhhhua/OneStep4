package com.sangluo.onestep.system.display;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;
import android.os.ParcelFileDescriptor;
import android.os.RemoteException;
import android.util.Log;
import android.view.Surface;

import com.sangluo.onestep.RootVirtualDisplayBridge;
import com.sangluo.onestep.frida.FridaBridge;
import com.sangluo.onestep.system.root.SystemServiceFailurePolicy;
import com.sangluo.onestep.utils.ShizukuServiceUtil;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Binder client for virtual displays owned by the root bridge process. */
public final class RootVirtualDisplayBridgeClient {
    private static final String TAG = "OneStep40";

    private final IBinder ownerToken = new Binder();
    private final IBinder launchCallbackBinder = new LaunchCallbackBinder();
    private IBinder service;
    private volatile CrossAppLaunchListener crossAppLaunchListener;
    private volatile TaskEventListener taskEventListener;
    private boolean launchCallbackRegistered;

    public CreateResult create(String bridgeToken, int slot, String name,
                               int width, int height, int densityDpi,
                               Surface surface, int[] flagCandidates) {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            IBinder target = requireService();
            writeHeader(data, bridgeToken);
            data.writeInt(slot);
            data.writeString(name);
            data.writeInt(width);
            data.writeInt(height);
            data.writeInt(densityDpi);
            writeSurface(data, surface);
            data.writeIntArray(flagCandidates);
            data.writeStrongBinder(ownerToken);
            target.transact(RootVirtualDisplayBridge.TRANSACTION_CREATE, data, reply, 0);
            reply.readException();
            return new CreateResult(
                    reply.readInt(), reply.readInt(), reply.readString(),
                    reply.readInt() != 0, reply.readString(), reply.readInt() != 0);
        } catch (RemoteException | RuntimeException e) {
            service = null;
            Log.w(TAG, "Root display create failed: " + describe(e));
            return new CreateResult(-1, 0, describe(e), false, "", false);
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    public boolean resize(String bridgeToken, int slot,
                          int width, int height, int densityDpi) {
        return transactBoolean(bridgeToken, RootVirtualDisplayBridge.TRANSACTION_RESIZE,
                data -> {
                    data.writeInt(slot);
                    data.writeInt(width);
                    data.writeInt(height);
                    data.writeInt(densityDpi);
                    data.writeStrongBinder(ownerToken);
                });
    }

    public boolean setSurface(String bridgeToken, int slot, Surface surface) {
        return transactBoolean(bridgeToken, RootVirtualDisplayBridge.TRANSACTION_SET_SURFACE,
                data -> {
                    data.writeInt(slot);
                    writeSurface(data, surface);
                    data.writeStrongBinder(ownerToken);
                });
    }

    public boolean release(String bridgeToken, int slot) {
        return transactBoolean(bridgeToken, RootVirtualDisplayBridge.TRANSACTION_RELEASE,
                data -> {
                    data.writeInt(slot);
                    data.writeStrongBinder(ownerToken);
                });
    }

    /**
     * Creates a headless virtual display mirroring {@code sourceDisplayId} into
     * {@code surface}. Returns the new display id, or -1 when creation failed.
     */
    public int createMirrorDisplay(String bridgeToken, String name, int width, int height,
                                   int densityDpi, Surface surface, int sourceDisplayId,
                                   int flags) {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            IBinder target = requireService();
            writeHeader(data, bridgeToken);
            data.writeString(name);
            data.writeInt(width);
            data.writeInt(height);
            data.writeInt(densityDpi);
            writeSurface(data, surface);
            data.writeInt(sourceDisplayId);
            data.writeInt(flags);
            target.transact(RootVirtualDisplayBridge.TRANSACTION_CREATE_MIRROR_DISPLAY,
                    data, reply, 0);
            reply.readException();
            int displayId = reply.readInt();
            String failure = reply.readString();
            if (displayId <= 0) {
                Log.w(TAG, "Root mirror display create failed: " + failure);
            }
            return displayId;
        } catch (RemoteException | RuntimeException e) {
            service = null;
            Log.w(TAG, "Root mirror display create failed: " + describe(e));
            return -1;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    /** Releases the current recording mirror display, if any. */
    public boolean releaseMirrorDisplay(String bridgeToken) {
        return transactBoolean(bridgeToken,
                RootVirtualDisplayBridge.TRANSACTION_RELEASE_MIRROR_DISPLAY, data -> {
                });
    }

    /** Returns the launcher shortcuts published by apps for one Android user. */
    public List<ShortcutEntry> queryShortcuts(String bridgeToken, int userId,
                                              int iconSizePx, int densityDpi) {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            IBinder target = requireService();
            writeHeader(data, bridgeToken);
            data.writeInt(userId);
            data.writeInt(iconSizePx);
            data.writeInt(densityDpi);
            target.transact(RootVirtualDisplayBridge.TRANSACTION_QUERY_SHORTCUTS,
                    data, reply, 0);
            reply.readException();
            if (reply.readInt() == 0) {
                return Collections.emptyList();
            }
            ParcelFileDescriptor descriptor =
                    ParcelFileDescriptor.CREATOR.createFromParcel(reply);
            byte[] payload = readDescriptorBytes(descriptor);
            if (payload.length == 0) {
                return Collections.emptyList();
            }
            return parseShortcutPayload(payload);
        } catch (RemoteException | IOException | RuntimeException e) {
            service = null;
            Log.w(TAG, "Querying app shortcuts failed: " + describe(e));
            return Collections.emptyList();
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    private static List<ShortcutEntry> parseShortcutPayload(byte[] payload) {
        List<ShortcutEntry> entries = new ArrayList<>();
        try (DataInputStream input = new DataInputStream(new ByteArrayInputStream(payload))) {
            int magic = input.readInt();
            if (magic != 0x4F535343) {
                Log.w(TAG, "Unexpected shortcut payload magic: " + Integer.toHexString(magic));
                return entries;
            }
            int count = Math.max(0, input.readInt());
            for (int index = 0; index < count; index++) {
                String id = input.readUTF();
                String packageName = input.readUTF();
                String label = input.readUTF();
                int iconLength = input.readInt();
                Bitmap icon = null;
                if (iconLength > 0 && iconLength <= 2 * 1024 * 1024) {
                    byte[] iconBytes = new byte[iconLength];
                    input.readFully(iconBytes);
                    icon = BitmapFactory.decodeByteArray(iconBytes, 0, iconBytes.length);
                } else if (iconLength > 0) {
                    input.skipBytes(iconLength);
                }
                int intentLength = input.readInt();
                Intent launchIntent = null;
                if (intentLength > 0 && intentLength <= 4 * 1024 * 1024) {
                    byte[] intentBytes = new byte[intentLength];
                    input.readFully(intentBytes);
                    launchIntent = readIntentBytes(intentBytes);
                } else if (intentLength > 0) {
                    input.skipBytes(intentLength);
                }
                entries.add(new ShortcutEntry(id, packageName, label, icon, launchIntent));
            }
        } catch (IOException e) {
            Log.w(TAG, "Parsing shortcut payload failed", e);
        }
        return entries;
    }

    private static byte[] readDescriptorBytes(ParcelFileDescriptor descriptor)
            throws IOException {
        if (descriptor == null) {
            return new byte[0];
        }
        try (ParcelFileDescriptor.AutoCloseInputStream input =
                     new ParcelFileDescriptor.AutoCloseInputStream(descriptor);
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = input.read(buffer)) >= 0) {
                if (count > 0) {
                    output.write(buffer, 0, count);
                }
            }
            return output.toByteArray();
        }
    }

    private static Intent readIntentBytes(byte[] bytes) {
        Parcel parcel = Parcel.obtain();
        try {
            parcel.unmarshall(bytes, 0, bytes.length);
            parcel.setDataPosition(0);
            return Intent.CREATOR.createFromParcel(parcel);
        } catch (RuntimeException e) {
            Log.w(TAG, "Parsing shortcut intent failed", e);
            return null;
        } finally {
            parcel.recycle();
        }
    }

    public static final class ShortcutEntry {
        public final String id;
        public final String packageName;
        public final String label;
        public final Bitmap icon;
        public final Intent launchIntent;

        ShortcutEntry(String id, String packageName, String label, Bitmap icon,
                      Intent launchIntent) {
            this.id = id;
            this.packageName = packageName;
            this.label = label;
            this.icon = icon;
            this.launchIntent = launchIntent;
        }
    }

    public boolean registerCrossAppLaunchCallback(
            String bridgeToken, CrossAppLaunchListener listener,
            TaskEventListener eventListener) {
        crossAppLaunchListener = listener;
        taskEventListener = eventListener;
        if (launchCallbackRegistered && service != null && service.isBinderAlive()) {
            return true;
        }
        boolean registered = transactBoolean(
                bridgeToken, RootVirtualDisplayBridge.TRANSACTION_REGISTER_LAUNCH_CALLBACK,
                data -> data.writeStrongBinder(launchCallbackBinder));
        launchCallbackRegistered = registered;
        if (!registered) {
            Log.w(TAG, "Root cross-app launch callback registration failed");
        }
        return registered;
    }

    public boolean allowNextLaunch(String bridgeToken, String packageName) {
        if (packageName == null || packageName.isEmpty()) {
            return false;
        }
        return transactBoolean(
                bridgeToken, RootVirtualDisplayBridge.TRANSACTION_ALLOW_NEXT_LAUNCH,
                data -> data.writeString(packageName));
    }

    public boolean updateLaunchSource(String bridgeToken, int displayId,
                                      String packageName, boolean enabled) {
        return transactBoolean(
                bridgeToken, RootVirtualDisplayBridge.TRANSACTION_UPDATE_LAUNCH_SOURCE,
                data -> {
                    data.writeInt(displayId);
                    data.writeString(packageName);
                    data.writeInt(enabled ? 1 : 0);
        });
    }

    /** Starts an explicit activity on a virtual display as the requested Android user. */
    public boolean startActivityAsUser(String bridgeToken, Intent intent,
                                       int sourceUserId, int targetUserId,
                                       int displayId) {
        if (intent == null || targetUserId < 0 || displayId <= 0) {
            return false;
        }
        return transactBoolean(
                bridgeToken, RootVirtualDisplayBridge.TRANSACTION_START_ACTIVITY_AS_USER,
                data -> {
                    data.writeInt(sourceUserId);
                    data.writeInt(targetUserId);
                    data.writeInt(displayId);
                    data.writeInt(1);
                    intent.writeToParcel(data, 0);
                });
    }

    public Integer getBridgeUid(String bridgeToken) {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            IBinder target = requireService();
            writeHeader(data, bridgeToken);
            target.transact(RootVirtualDisplayBridge.TRANSACTION_PING, data, reply, 0);
            reply.readException();
            return reply.readInt();
        } catch (RemoteException | RuntimeException e) {
            service = null;
            return null;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    public void close() {
        service = null;
        launchCallbackRegistered = false;
    }

    private boolean transactBoolean(String bridgeToken, int transaction,
                                    ParcelWriter writer) {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            IBinder target = requireService();
            writeHeader(data, bridgeToken);
            writer.write(data);
            target.transact(transaction, data, reply, 0);
            reply.readException();
            return reply.readInt() != 0;
        } catch (RemoteException | RuntimeException e) {
            service = null;
            Log.e(TAG, "Root display transaction failed: ", e);
            return false;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    private IBinder requireService() {
        if (service != null && service.isBinderAlive()) {
            return service;
        }
        service = ShizukuServiceUtil.getService(RootVirtualDisplayBridge.SERVICE_NAME_PREFIX);
        return service;
    }

    private static void writeHeader(Parcel data, String bridgeToken) {
        data.writeInterfaceToken(RootVirtualDisplayBridge.DESCRIPTOR);
        data.writeString(bridgeToken);
    }

    private static void writeSurface(Parcel data, Surface surface) {
        if (surface == null) {
            data.writeInt(0);
            return;
        }
        data.writeInt(1);
        surface.writeToParcel(data, 0);
    }

    private static String describe(Throwable throwable) {
        String message = throwable.getMessage();
        return throwable.getClass().getSimpleName()
                + (message == null || message.isEmpty() ? "" : ":" + message);
    }

    private interface ParcelWriter {
        void write(Parcel data);
    }

    public interface CrossAppLaunchListener {
        boolean onCrossAppLaunch(int sourceDisplayId, String sourcePackage,
                                 Intent intent, String targetPackage,
                                 String sharedImageMimeType,
                                 ParcelFileDescriptor sharedImageDescriptor);
    }

    public interface TaskEventListener {
        void onTaskEvent(int event, int displayId, int taskId, String packageName,
                         String componentName);
    }

    private final class LaunchCallbackBinder extends Binder {
        LaunchCallbackBinder() {
            attachInterface(null, RootVirtualDisplayBridge.LAUNCH_CALLBACK_DESCRIPTOR);
        }

        @Override
        protected boolean onTransact(int code, Parcel data, Parcel reply, int flags)
                throws RemoteException {
            if (code == INTERFACE_TRANSACTION) {
                reply.writeString(RootVirtualDisplayBridge.LAUNCH_CALLBACK_DESCRIPTOR);
                return true;
            }
            data.enforceInterface(RootVirtualDisplayBridge.LAUNCH_CALLBACK_DESCRIPTOR);
            if (code == RootVirtualDisplayBridge.TASK_EVENT_CALLBACK_TRANSACTION) {
                int event = data.readInt();
                int displayId = data.readInt();
                int taskId = data.readInt();
                String packageName = data.readString();
                String componentName = data.dataAvail() > 0 ? data.readString() : "";
                TaskEventListener listener = taskEventListener;
                try {
                    if (listener != null) {
                        listener.onTaskEvent(event, displayId, taskId, packageName, componentName);
                    }
                } catch (RuntimeException e) {
                    Log.w(TAG, "Task-event callback handler failed: "
                            + e.getClass().getSimpleName());
                }
                reply.writeNoException();
                return true;
            }
            if (code != RootVirtualDisplayBridge.LAUNCH_CALLBACK_TRANSACTION) {
                return super.onTransact(code, data, reply, flags);
            }
            int sourceDisplayId = data.readInt();
            String sourcePackage = data.readString();
            Intent intent = data.readInt() == 0
                    ? null : Intent.CREATOR.createFromParcel(data);
            String targetPackage = data.readString();
            String sharedImageMimeType = data.dataAvail() > 0 ? data.readString() : "";
            ParcelFileDescriptor sharedImageDescriptor = data.dataAvail() > 0
                    && data.readInt() != 0
                    ? ParcelFileDescriptor.CREATOR.createFromParcel(data) : null;
            CrossAppLaunchListener listener = crossAppLaunchListener;
            boolean accepted = false;
            try {
                accepted = listener != null && listener.onCrossAppLaunch(
                        sourceDisplayId, sourcePackage, intent, targetPackage,
                        sharedImageMimeType, sharedImageDescriptor);
            } catch (RuntimeException e) {
                Log.w(TAG, "Cross-app launch callback handler failed: "
                        + e.getClass().getSimpleName());
            } finally {
                if (sharedImageDescriptor != null) {
                    try {
                        sharedImageDescriptor.close();
                    } catch (java.io.IOException ignored) {
                    }
                }
            }
            reply.writeNoException();
            reply.writeInt(accepted ? 1 : 0);
            return true;
        }
    }

    public static final class CreateResult {
        public final int displayId;
        public final int selectedFlags;
        public final String failure;
        public final boolean homeSupportRequested;
        public final String homeSupportFailure;
        public final boolean primaryHomeHookActive;

        CreateResult(int displayId, int selectedFlags, String failure,
                     boolean homeSupportRequested, String homeSupportFailure,
                     boolean primaryHomeHookActive) {
            this.displayId = displayId;
            this.selectedFlags = selectedFlags;
            this.failure = failure == null ? "" : failure;
            this.homeSupportRequested = homeSupportRequested;
            this.homeSupportFailure = homeSupportFailure == null ? "" : homeSupportFailure;
            this.primaryHomeHookActive = primaryHomeHookActive;
        }

        public boolean isSuccess() {
            return displayId > 0;
        }

        public boolean isStaleSystemServiceFailure() {
            return SystemServiceFailurePolicy.isStaleSystemServiceDescription(failure);
        }
    }

}
