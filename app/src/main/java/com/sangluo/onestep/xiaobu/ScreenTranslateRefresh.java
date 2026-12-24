package com.sangluo.onestep.xiaobu;

import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;

/**
 * 把 OneStep 屏幕上的触摸/滚轮事件通知给翻译页。
 *
 * <p>系统给翻译页的输入监听固定在默认屏幕，OneStep 屏幕上的滚动和触摸它收不到，
 * 所以由宿主转发「开始交互 / 交互结束」两类事件：
 * <ul>
 *   <li>开始：翻译页立即隐藏译文并中止正在进行的翻译，用户能看到实时页面；</li>
 *   <li>结束：滚轮静默一段时间(或抬起手指)后重新翻译并显示结果。</li>
 * </ul>
 * 交互过程中不再截图/翻译，滚动不会掉帧。
 */
public final class ScreenTranslateRefresh {
    public static final String ACTION =
            "com.sangluo.onestep.action.SCREEN_TRANSLATE_REFRESH";
    public static final String ACTION_CAPTURED =
            "com.sangluo.onestep.action.SCREEN_TRANSLATE_CAPTURED";
    public static final String EXTRA_KIND = "kind";
    public static final String KIND_START = "start";
    public static final String KIND_END = "end";
    public static final String TRANSLATE_PACKAGE = "com.coloros.translate";
    /** 滚轮会连续来很多事件，静默这么久才认为滚动结束。 */
    private static final long DEBOUNCE_MS = 200L;

    private static final Handler HANDLER = new Handler(Looper.getMainLooper());
    private static Runnable pendingEnd;
    private static volatile Runnable captureDoneAction;
    private static boolean interacting;

    private ScreenTranslateRefresh() {
    }

    /** 滚轮事件或手指按下：确保翻译页已经隐藏。 */
    public static void notifyInputStart(Context context) {
        final Context app = appContext(context);
        if (app == null) {
            return;
        }
        cancelPendingEnd();
        if (interacting) {
            return;
        }
        interacting = true;
        send(app, KIND_START);
    }

    /** 手指抬起或滚轮停止：稍后重新翻译。 */
    public static void notifyInputEnd(Context context) {
        final Context app = appContext(context);
        if (app == null) {
            return;
        }
        cancelPendingEnd();
        interacting = false;
        pendingEnd = () -> {
            pendingEnd = null;
            send(app, KIND_END);
        };
        HANDLER.postDelayed(pendingEnd, DEBOUNCE_MS);
    }

    /** MainActivity installs this so the ball returns as soon as the first capture finishes. */
    public static void setCaptureDoneAction(Runnable action) {
        captureDoneAction = action;
    }

    public static void clearCaptureDoneAction(Runnable action) {
        if (action == null || captureDoneAction == action) {
            captureDoneAction = null;
        }
    }

    static void notifyCaptureDone() {
        Runnable action = captureDoneAction;
        if (action == null) {
            return;
        }
        captureDoneAction = null;
        action.run();
    }

    private static void cancelPendingEnd() {
        if (pendingEnd != null) {
            HANDLER.removeCallbacks(pendingEnd);
            pendingEnd = null;
        }
    }

    private static Context appContext(Context context) {
        if (context == null) {
            return null;
        }
        Context app = context.getApplicationContext();
        return app != null ? app : context;
    }

    private static void send(Context context, String kind) {
        try {
            Intent intent = new Intent(ACTION);
            intent.setPackage(TRANSLATE_PACKAGE);
            intent.putExtra(EXTRA_KIND, kind);
            // 前台广播：不排队，正在运行的翻译进程立刻收到（否则后台广播可能延迟几百毫秒）。
            intent.addFlags(Intent.FLAG_RECEIVER_FOREGROUND);
            context.sendBroadcast(intent);
        } catch (Throwable ignored) {
        }
    }
}
