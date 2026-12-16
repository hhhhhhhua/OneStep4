package com.sangluo.onestep;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.LauncherApps;
import android.content.pm.ShortcutInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.os.Looper;
import android.os.Parcel;
import android.os.PersistableBundle;
import android.os.UserHandle;
import android.text.TextUtils;
import android.util.Log;

import java.io.BufferedReader;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Small app_process helper run under the shell UID. The shortcut service only lets the
 * default launcher (or a package holding ACCESS_SHORTCUTS, like com.android.shell)
 * query other apps' shortcuts; the app process and the root bridge's uid=0 process
 * both fail that package/UID ownership check.
 */
public final class ShortcutShellHelper {
    private static final String TAG = "OneStepShortcutHelper";
    private static final int MAGIC = 0x4F535343;
    private static final String ICON_CACHE_DIR = "/data/local/tmp/onestep_shortcut_icon_cache_v1";

    private ShortcutShellHelper() {
    }

    public static void main(String[] args) {
        try {
            if (args == null || args.length < 1) {
                System.exit(2);
                return;
            }
            disableHiddenApiChecks();
            Context context = createShellContext();
            LauncherApps launcherApps = context == null ? null
                    : context.getSystemService(LauncherApps.class);
            if (launcherApps == null) {
                Log.e(TAG, "LauncherApps unavailable");
                System.exit(3);
                return;
            }
            if ("query".equals(args[0]) && args.length >= 5) {
                queryShortcuts(context, launcherApps, Integer.parseInt(args[1]),
                        Integer.parseInt(args[2]), Integer.parseInt(args[3]), args[4]);
                System.exit(0);
                return;
            }
            System.exit(4);
        } catch (Throwable throwable) {
            throwable.printStackTrace();
            Log.e(TAG, "helper failed", throwable);
            System.exit(1);
        }
    }

    private static Context createShellContext() throws ReflectiveOperationException, android.content.pm.PackageManager.NameNotFoundException {
        if (Looper.myLooper() == null) {
            Looper.prepareMainLooper();
        }
        Class<?> activityThreadClass = Class.forName("android.app.ActivityThread");
        Method systemMain = activityThreadClass.getDeclaredMethod("systemMain");
        systemMain.setAccessible(true);
        Object activityThread = systemMain.invoke(null);
        Method getSystemContext = activityThreadClass.getDeclaredMethod("getSystemContext");
        getSystemContext.setAccessible(true);
        Context systemContext = (Context) getSystemContext.invoke(activityThread);
        try {
            return systemContext.createPackageContext("com.android.shell",
                    Context.CONTEXT_IGNORE_SECURITY);
        } catch (RuntimeException e) {
            Log.w(TAG, "shell package context unavailable; using system context", e);
            return systemContext;
        }
    }

    private static void disableHiddenApiChecks() {
        try {
            Class<?> vmRuntimeClass = Class.forName("dalvik.system.VMRuntime");
            Method getRuntime = vmRuntimeClass.getDeclaredMethod("getRuntime");
            Method setHiddenApiExemptions = vmRuntimeClass.getDeclaredMethod(
                    "setHiddenApiExemptions", String[].class);
            Object runtime = getRuntime.invoke(null);
            setHiddenApiExemptions.invoke(runtime, (Object) new String[] {"L"});
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w(TAG, "hidden API exemption unavailable", e);
        }
    }

    private static void queryShortcuts(Context context, LauncherApps launcherApps, int userId,
                                       int iconSizePx, int densityDpi, String outPath)
            throws Exception {
        List<ShortcutInfo> shortcuts;
        LauncherApps.ShortcutQuery query = new LauncherApps.ShortcutQuery();
        query.setQueryFlags(
                LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC
                | LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED
                | LauncherApps.ShortcutQuery.FLAG_MATCH_CACHED
                | LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST
                | LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED_BY_ANY_LAUNCHER);
        shortcuts = launcherApps.getShortcuts(query, userHandleFor(userId));
        Map<String, ShortcutInfo> unique = new LinkedHashMap<>();
        if (shortcuts != null) {
            for (ShortcutInfo shortcut : shortcuts) {
                if (shortcut == null || !shortcut.isEnabled()) {
                    continue;
                }
                String id = shortcut.getId();
                String packageName = shortcut.getPackage();
                if (TextUtils.isEmpty(id) || TextUtils.isEmpty(packageName)) {
                    continue;
                }
                unique.put(packageName + "|" + id, shortcut);
            }
        }
        int size = Math.max(16, Math.min(iconSizePx <= 0 ? 96 : iconSizePx, 256));
        int density = densityDpi <= 0 ? 160 : densityDpi;
        File iconCacheDir = new File(ICON_CACHE_DIR);
        if (!iconCacheDir.isDirectory()) {
            iconCacheDir.mkdirs();
        }
        Map<String, Long> packageUpdateTimes = new HashMap<>();
        List<Record> records = new ArrayList<>();
        for (ShortcutInfo shortcut : unique.values()) {
            String label = shortcutLabel(shortcut);
            if (TextUtils.isEmpty(label)) {
                continue;
            }
            byte[] iconPng = loadShortcutIconPng(context, launcherApps, shortcut, userId,
                    size, density, packageUpdateTimes, iconCacheDir);
            records.add(new Record(shortcut.getId(), shortcut.getPackage(), label,
                    iconPng,
                    serializeIntent(shortcutLaunchIntent(launcherApps, shortcut, userId))));
        }
        File parent = new File(outPath).getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
            throw new IllegalStateException("cannot create shortcut output dir");
        }
        try (DataOutputStream output = new DataOutputStream(
                new FileOutputStream(outPath))) {
            output.writeInt(MAGIC);
            output.writeInt(records.size());
            for (Record record : records) {
                output.writeUTF(record.id);
                output.writeUTF(record.packageName);
                output.writeUTF(record.label);
                if (record.iconPng == null) {
                    output.writeInt(-1);
                } else {
                    output.writeInt(record.iconPng.length);
                    output.write(record.iconPng);
                }
                if (record.launchIntentBytes == null) {
                    output.writeInt(-1);
                } else {
                    output.writeInt(record.launchIntentBytes.length);
                    output.write(record.launchIntentBytes);
                }
            }
        }
        Log.i(TAG, "queried shortcuts user=" + userId + " count=" + records.size());
    }

    private static byte[] loadShortcutIconPng(Context context, LauncherApps launcherApps,
                                               ShortcutInfo shortcut, int userId,
                                               int size, int density,
                                               Map<String, Long> packageUpdateTimes,
                                               File cacheDir) {
        long packageUpdateTime = packageUpdateTime(context, shortcut.getPackage(),
                packageUpdateTimes);
        String cacheName = iconCacheName(shortcut.getPackage(), shortcut.getId(), userId,
                shortcut.getLastChangedTimestamp(), packageUpdateTime, size, density);
        File cacheFile = cacheDir.isDirectory() ? new File(cacheDir, cacheName) : null;
        if (cacheFile != null && cacheFile.isFile()
                && cacheFile.length() > 0 && cacheFile.length() <= 2 * 1024 * 1024) {
            try {
                byte[] cached = readFileBytes(cacheFile);
                if (cached != null) {
                    return cached;
                }
            } catch (java.io.IOException | RuntimeException ignored) {
                // Fall through and rebuild the cached icon.
            }
        }
        Drawable iconDrawable = null;
        try {
            iconDrawable = launcherApps.getShortcutIconDrawable(shortcut, density);
        } catch (RuntimeException | LinkageError e) {
            Log.w(TAG, "shortcut icon unavailable id=" + shortcut.getId(), e);
        }
        byte[] iconPng = drawableToPng(iconDrawable, size);
        if (cacheFile != null && iconPng != null) {
            try {
                if (!cacheDir.isDirectory() && !cacheDir.mkdirs()) {
                    return iconPng;
                }
                File temp = new File(cacheDir,
                        cacheName + ".tmp-" + android.os.Process.myPid());
                try (FileOutputStream output = new FileOutputStream(temp)) {
                    output.write(iconPng);
                }
                if (!temp.renameTo(cacheFile)) {
                    //noinspection ResultOfMethodCallIgnored
                    temp.delete();
                }
            } catch (java.io.IOException | RuntimeException ignored) {
                // Caching is best effort; the caller still receives the rendered icon.
            }
        }
        return iconPng;
    }

    private static long packageUpdateTime(Context context, String packageName,
                                          Map<String, Long> cache) {
        Long cached = cache.get(packageName);
        if (cached != null) {
            return cached;
        }
        long updateTime = 0L;
        try {
            updateTime = context.getPackageManager()
                    .getPackageInfo(packageName, 0).lastUpdateTime;
        } catch (android.content.pm.PackageManager.NameNotFoundException
                | RuntimeException ignored) {
        }
        cache.put(packageName, updateTime);
        return updateTime;
    }

    private static String iconCacheName(String packageName, String shortcutId, int userId,
                                        long lastChangedTimestamp, long packageUpdateTime,
                                        int size, int density) {
        String key = packageName + "|" + shortcutId + "|" + userId + "|"
                + lastChangedTimestamp + "|" + packageUpdateTime + "|" + size + "|" + density;
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-1");
            byte[] hash = digest.digest(key.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder builder = new StringBuilder(hash.length * 2 + 4);
            for (byte value : hash) {
                builder.append(Character.forDigit((value >>> 4) & 0xf, 16));
                builder.append(Character.forDigit(value & 0xf, 16));
            }
            builder.append(".png");
            return builder.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            return Integer.toHexString(key.hashCode()) + ".png";
        }
    }

    private static byte[] readFileBytes(File file) throws java.io.IOException {
        long length = file.length();
        if (length <= 0 || length > 2 * 1024 * 1024) {
            return null;
        }
        byte[] bytes = new byte[(int) length];
        try (FileInputStream input = new FileInputStream(file)) {
            int offset = 0;
            while (offset < bytes.length) {
                int read = input.read(bytes, offset, bytes.length - offset);
                if (read < 0) {
                    break;
                }
                offset += read;
            }
            if (offset != bytes.length) {
                return null;
            }
        }
        return bytes;
    }

    private static Intent shortcutLaunchIntent(LauncherApps launcherApps,
                                               ShortcutInfo shortcut, int userId) {
        if (shortcut == null) {
            return null;
        }
        Intent intent = null;
        try {
            PendingIntent pendingIntent = launcherApps.getShortcutIntent(
                    shortcut.getPackage(), shortcut.getId(), null, userHandleFor(userId));
            if (pendingIntent != null) {
                Method getIntent = PendingIntent.class.getDeclaredMethod("getIntent");
                getIntent.setAccessible(true);
                Object value = getIntent.invoke(pendingIntent);
                if (value instanceof Intent) {
                    intent = (Intent) value;
                }
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w(TAG, "shortcut pending intent unavailable id=" + shortcut.getId(), e);
        }
        if (intent == null) {
            intent = shortcut.getIntent();
        }
        if (intent == null) {
            return null;
        }
        intent = new Intent(intent);
        try {
            Method getExtras = ShortcutInfo.class.getDeclaredMethod(
                    "getIntentPersistableExtrases");
            getExtras.setAccessible(true);
            PersistableBundle[] bundles = (PersistableBundle[]) getExtras.invoke(shortcut);
            PersistableBundle extra = bundles != null && bundles.length > 0
                    ? bundles[0] : null;
            if (extra != null) {
                Method setIntentExtras = ShortcutInfo.class.getDeclaredMethod(
                        "setIntentExtras", Intent.class, PersistableBundle.class);
                setIntentExtras.setAccessible(true);
                Object merged = setIntentExtras.invoke(null, intent, extra);
                if (merged instanceof Intent) {
                    intent = (Intent) merged;
                }
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w(TAG, "shortcut intent extras unavailable id=" + shortcut.getId(), e);
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        return intent;
    }

    private static byte[] serializeIntent(Intent intent) {
        if (intent == null) {
            return null;
        }
        Parcel parcel = Parcel.obtain();
        try {
            intent.writeToParcel(parcel, 0);
            return parcel.marshall();
        } catch (RuntimeException e) {
            Log.w(TAG, "shortcut intent serialize failed", e);
            return null;
        } finally {
            parcel.recycle();
        }
    }

    private static String shortcutLabel(ShortcutInfo shortcut) {
        CharSequence label = shortcut.getShortLabel();
        if (TextUtils.isEmpty(label)) {
            label = shortcut.getLongLabel();
        }
        return label == null ? "" : label.toString().trim();
    }

    private static byte[] drawableToPng(Drawable drawable, int size) {
        if (drawable == null) {
            return null;
        }
        try {
            Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            drawable.setBounds(0, 0, size, size);
            drawable.draw(canvas);
            java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, bytes);
            bitmap.recycle();
            return bytes.toByteArray();
        } catch (RuntimeException e) {
            Log.w(TAG, "shortcut icon render failed", e);
            return null;
        }
    }

    private static UserHandle userHandleFor(int userId) throws ReflectiveOperationException {
        Constructor<UserHandle> constructor =
                UserHandle.class.getDeclaredConstructor(int.class);
        constructor.setAccessible(true);
        return constructor.newInstance(userId);
    }

    private static final class Record {
        final String id;
        final String packageName;
        final String label;
        final byte[] iconPng;
        final byte[] launchIntentBytes;

        Record(String id, String packageName, String label, byte[] iconPng,
               byte[] launchIntentBytes) {
            this.id = id;
            this.packageName = packageName;
            this.label = label;
            this.iconPng = iconPng;
            this.launchIntentBytes = launchIntentBytes;
        }
    }
}
