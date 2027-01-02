package com.sangluo.onestep;

import android.Manifest;
import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.net.Uri;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import android.provider.Settings;
import android.util.Log;

import com.sangluo.onestep.utils.BaiduImeSwitcher;
import com.sangluo.onestep.utils.DeviceUtil;

/**
 * Keeps the OneStep process alive while it is in the background. The host activity stays
 * stopped (not destroyed) when the user switches to another app, so embedded apps in the
 * virtual displays keep running as long as the process is not frozen or reclaimed.
 */
public final class KeepAliveService extends Service {
    private static final String TAG = "OneStepKeepAlive";
    private static final String CHANNEL_ID = "onestep_keep_alive";
    private static final int NOTIFICATION_ID = 0x0E55;
    private static final String PREFS_NAME = "onestep_keep_alive";
    private static final String KEY_NOTIFICATION_ASKED = "notification_asked";
    private static final String KEY_BATTERY_ASKED = "battery_asked";
    private static final int REQUEST_NOTIFICATIONS = 0x0E56;

    public static void start(Context context) {
        if (context == null) {
            return;
        }
        try {
            Intent intent = new Intent(context, KeepAliveService.class);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent);
            } else {
                context.startService(intent);
            }
        } catch (Throwable error) {
            Log.w(TAG, "Unable to start keep-alive service", error);
        }
    }

    /** Asks once for the two permissions needed to make background survival reliable. */
    public static void requestExemptionsOnce(Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        SharedPreferences prefs = activity.getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        if (Build.VERSION.SDK_INT >= 33
                && activity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED
                && !prefs.getBoolean(KEY_NOTIFICATION_ASKED, false)) {
            prefs.edit().putBoolean(KEY_NOTIFICATION_ASKED, true).apply();
            try {
                activity.requestPermissions(
                        new String[]{Manifest.permission.POST_NOTIFICATIONS},
                        REQUEST_NOTIFICATIONS);
            } catch (Throwable error) {
                Log.w(TAG, "Unable to request notification permission", error);
            }
            return;
        }
        if (prefs.getBoolean(KEY_BATTERY_ASKED, false)) {
            return;
        }
        PowerManager powerManager =
                (PowerManager) activity.getSystemService(Context.POWER_SERVICE);
        if (powerManager == null
                || powerManager.isIgnoringBatteryOptimizations(activity.getPackageName())) {
            return;
        }
        prefs.edit().putBoolean(KEY_BATTERY_ASKED, true).apply();
        try {
            Intent intent = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
            intent.setData(Uri.parse("package:" + activity.getPackageName()));
            activity.startActivity(intent);
        } catch (Throwable error) {
            Log.w(TAG, "Unable to request battery optimization exemption", error);
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        ensureForeground();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        // Every startForegroundService() request must be answered with a startForeground()
        // call; otherwise Android throws ForegroundServiceDidNotStartInTimeException and
        // kills the process (onResume calls start() repeatedly while the service is alive).
        ensureForeground();
        // Swiping OneStep out of recents must exit completely; never let the system
        // recreate this service (and with it the process) on its own.
        return START_NOT_STICKY;
    }

    private void ensureForeground() {
        NotificationManager manager =
                (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager != null) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID, "OneStep 后台运行", NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("保持 OneStep 及其托管的 App 在后台继续运行");
            channel.setShowBadge(false);
            channel.setSound(null, null);
            channel.enableVibration(false);
            manager.createNotificationChannel(channel);
        }
        Intent openIntent = new Intent(this, HomeRedirectActivity.class)
                .setAction(Intent.ACTION_MAIN)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent contentIntent = PendingIntent.getActivity(this, 0, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification notification = new Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle("OneStep 正在后台运行")
                .setContentText("保持托管的 App 持续运行")
                .setContentIntent(contentIntent)
                .setOngoing(true)
                .setShowWhen(false)
                .setCategory(Notification.CATEGORY_SERVICE)
                .build();
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(NOTIFICATION_ID, notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            } else {
                startForeground(NOTIFICATION_ID, notification);
            }
        } catch (Throwable error) {
            Log.w(TAG, "foreground notification unavailable", error);
            stopSelf();
        }
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        DeviceUtil.releaseDevicesToDefaultDisplay();
        BaiduImeSwitcher.restoreOnExit(this);
        MediaNotificationListenerService.disallowListenerAccessForExit(this);
        // Remove the foreground notification and stop the keep-alive service; without
        // a sticky restart the app can stay fully exited after the task is swiped away.
        try {
            stopForeground(STOP_FOREGROUND_REMOVE);
        } catch (RuntimeException ignored) {
        }
        stopSelf();
        Thread exitThread = new Thread(() -> {
            try {
                Thread.sleep(250L);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            android.os.Process.killProcess(android.os.Process.myPid());
            System.exit(0);
        }, "OneStep-task-removed-exit");
        exitThread.setDaemon(true);
        exitThread.start();
        super.onTaskRemoved(rootIntent);
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
