package com.sangluo.onestep.xiaobu;

import android.content.ComponentName;
import android.content.Context;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;

/**
 * Lets the routed 识屏 run on pages the host normally rejects (launcher/desktop/blacklist/secure).
 *
 * <p>小布识屏 17.7.8 把几个工具类的混淆名改了：
 * <ul>
 *   <li>旧 {@code common.a.a()} 的桌面判断已合并进 {@code xk0.a()}（仍是同一个入口）；</li>
 *   <li>{@code DirectEntranceHandler} → {@code entrance.c}，黑名单检查变成静态状态机
 *       {@code a(c, Context, DirectStartInfo, boolean, ContinuationImpl)}；</li>
 *   <li>{@code WindowManagerUtils} → {@code z66}，逐窗口的 {@code i(OplusWindowInfo)}
 *       安全检查改为在 {@code a(Context)} 里直接读 {@code FLAG_SECURE} 并写进 {@code y66.c}。</li>
 * </ul>
 * 每处都先尝试新版本签名，找不到再退回旧签名，兼容 17.4.x/17.7.x。
 */
final class XiaobuEntryBypass {
    private static final String TAG = "OneStepXiaobu";

    private XiaobuEntryBypass() {}

    static void install(ClassLoader loader) {
        hookLauncherTopGate(loader);
        // 17.7.8 里 CollectionActivityHelper 的桌面判断已经并到 xk0.a()，旧 common.a.a() 不存在了。
        boolean legacyLauncherGate = hookLegacyLauncherGate(loader);
        if (!legacyLauncherGate) {
            log("launcher gate: handled by launcher top gate (17.7.8 merged)");
        }
        hookAppBlacklist(loader);
        hookSecureWindow(loader);
    }

    private static void hookLauncherTopGate(ClassLoader loader) {
        try {
            Class<?> helper = Class.forName("xk0", false, loader);
            Method launcher = null;
            for (Method method : helper.getDeclaredMethods()) {
                if (method.getName().equals("a") && method.getParameterCount() == 0
                        && method.getReturnType() == boolean.class) {
                    launcher = method;
                    break;
                }
            }
            if (launcher == null) {
                throw new NoSuchMethodException("Unknown launcher top check");
            }
            XposedBridge.hookMethod(launcher, new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam hook) {
                    if (!XiaobuDisplay.routingEnabled() || !XiaobuDisplay.isTargeted()) return;
                    hook.setResult(false);
                }
            });
            log("launcher top gate bypass installed");
        } catch (Throwable error) {
            log("launcher top gate unavailable: " + error);
        }
    }

    /** 17.4.x 的 CollectionActivityHelper桌面判断；17.7.8 已并入 xk0，找不到时忽略。 */
    private static boolean hookLegacyLauncherGate(ClassLoader loader) {
        try {
            Class<?> common = Class.forName("com.oplus.infocollection.common.a", false, loader);
            Method method = null;
            for (Method candidate : common.getDeclaredMethods()) {
                if (candidate.getName().equals("a") && candidate.getParameterCount() == 0
                        && candidate.getReturnType() == boolean.class
                        && Modifier.isStatic(candidate.getModifiers())) {
                    method = candidate;
                    break;
                }
            }
            if (method == null) {
                return false;
            }
            XposedBridge.hookMethod(method, new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam hook) {
                    if (!XiaobuDisplay.routingEnabled() || !XiaobuDisplay.isTargeted()) return;
                    hook.setResult(false);
                }
            });
            log("launcher gate bypass installed");
            return true;
        } catch (Throwable error) {
            return false;
        }
    }

    private static void hookAppBlacklist(ClassLoader loader) {
        if (hookNewAppBlacklist(loader)) {
            return;
        }
        hookLegacyAppBlacklist(loader);
    }

    /**
     * 17.7.8：entrance.c 的 checkBlack 静态状态机。args = [c, Context, DirectStartInfo, boolean, ContinuationImpl]。
     */
    private static boolean hookNewAppBlacklist(ClassLoader loader) {
        try {
            Class<?> entrance = Class.forName("com.coloros.colordirectservice.identify.entrance.c",
                    false, loader);
            Method target = null;
            for (Method method : entrance.getDeclaredMethods()) {
                if (!method.getName().equals("a") || !Modifier.isStatic(method.getModifiers())) {
                    continue;
                }
                Class<?>[] params = method.getParameterTypes();
                if (params.length == 5
                        && params[0] == entrance
                        && params[1] == Context.class
                        && params[2].getName().endsWith("DirectStartInfo")
                        && params[3] == boolean.class
                        && params[4].getName().contains("Continuation")
                        && method.getReturnType() == Object.class) {
                    target = method;
                    break;
                }
            }
            if (target == null) {
                return false;
            }
            XposedBridge.hookMethod(target, new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam hook) {
                    if (!XiaobuDisplay.routingEnabled() || !XiaobuDisplay.isTargeted()) return;
                    if (hook.args.length > 2 && hook.args[2] != null) {
                        hook.setResult(Boolean.TRUE);
                    }
                }
            });
            log("app blacklist bypass installed (entrance.c)");
            return true;
        } catch (Throwable error) {
            return false;
        }
    }

    /** 17.4.x：DirectEntranceHandler.j(Context, DirectStartInfo, boolean, Continuation)。 */
    private static void hookLegacyAppBlacklist(ClassLoader loader) {
        try {
            Class<?> handler = Class.forName(
                    "com.coloros.colordirectservice.identify.entrance.DirectEntranceHandler", false, loader);
            Class<?> info = Class.forName(
                    "com.coloros.colordirectservice.identify.beans.DirectStartInfo", false, loader);
            Class<?> continuation = Class.forName("kotlin.coroutines.Continuation", false, loader);
            Method method = handler.getDeclaredMethod(
                    "j", Context.class, info, boolean.class, continuation);
            XposedBridge.hookMethod(method, new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam hook) {
                    if (!XiaobuDisplay.routingEnabled() || !XiaobuDisplay.isTargeted()) return;
                    if (hook.args.length > 1 && hook.args[1] != null) {
                        hook.setResult(Boolean.TRUE);
                    }
                }
            });
            log("app blacklist bypass installed");
        } catch (Throwable error) {
            log("app blacklist bypass unavailable: " + error);
        }
    }

    private static void hookSecureWindow(ClassLoader loader) {
        if (hookNewSecureWindow(loader)) {
            return;
        }
        hookLegacySecureWindow(loader);
    }

    /**
     * 17.7.8：z66.a(Context) 返回的 y66 里，c 字段 = 顶层窗口带 FLAG_SECURE（旧 WindowManagerUtils.i）。
     * 这里把结果里的 c 置 false 再返回，安全窗口不再阻止识屏。
     */
    private static boolean hookNewSecureWindow(ClassLoader loader) {
        try {
            Class<?> utils = Class.forName("z66", false, loader);
            Class<?> stateClass = Class.forName("y66", false, loader);
            Method build = null;
            for (Method method : utils.getDeclaredMethods()) {
                if (method.getName().equals("a")
                        && Modifier.isStatic(method.getModifiers())
                        && method.getParameterCount() == 1
                        && method.getParameterTypes()[0] == Context.class
                        && method.getReturnType() == stateClass) {
                    build = method;
                    break;
                }
            }
            if (build == null) {
                return false;
            }
            final Constructor<?> stateCtor = stateClass.getDeclaredConstructor(
                    ComponentName.class, boolean.class, boolean.class, List.class);
            stateCtor.setAccessible(true);
            final Field compField = stateClass.getDeclaredField("a");
            final Field expandedField = stateClass.getDeclaredField("b");
            final Field secureField = stateClass.getDeclaredField("c");
            final Field listField = stateClass.getDeclaredField("d");
            for (Field field : new Field[]{compField, expandedField, secureField, listField}) {
                field.setAccessible(true);
            }
            XposedBridge.hookMethod(build, new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam hook) {
                    if (!XiaobuDisplay.routingEnabled() || !XiaobuDisplay.isTargeted()) return;
                    Object value = hook.getResult();
                    if (value == null) return;
                    try {
                        if (!secureField.getBoolean(value)) return;
                        Object patched = stateCtor.newInstance(
                                compField.get(value),
                                expandedField.getBoolean(value),
                                false,
                                listField.get(value));
                        hook.setResult(patched);
                    } catch (Throwable error) {
                        log("secure window patch failed: " + error);
                    }
                }
            });
            log("secure window precheck bypass installed (z66/y66)");
            return true;
        } catch (Throwable error) {
            return false;
        }
    }

    /** 17.4.x：WindowManagerUtils.i(OplusWindowInfo) 返回 Boolean，true 表示安全窗口。 */
    private static void hookLegacySecureWindow(ClassLoader loader) {
        try {
            Class<?> utils = Class.forName(
                    "com.oplus.infocollection.utils.WindowManagerUtils", false, loader);
            Class<?> info = Class.forName("com.oplus.app.OplusWindowInfo", false, loader);
            Method method = utils.getDeclaredMethod("i", info);
            final boolean primitive = method.getReturnType() == boolean.class;
            XposedBridge.hookMethod(method, new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam hook) {
                    if (!XiaobuDisplay.routingEnabled() || !XiaobuDisplay.isTargeted()) return;
                    hook.setResult(primitive ? Boolean.FALSE : null);
                }
            });
            log("secure window precheck bypass installed");
        } catch (Throwable error) {
            log("secure window precheck bypass unavailable: " + error);
        }
    }

    private static void log(String message) {
        XposedBridge.log(TAG + ": " + message);
    }
}
