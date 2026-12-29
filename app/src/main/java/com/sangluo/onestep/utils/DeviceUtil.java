package com.sangluo.onestep.utils;

import static android.view.InputDevice.KEYBOARD_TYPE_ALPHABETIC;
import static android.view.InputDevice.KEYBOARD_TYPE_NON_ALPHABETIC;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.hardware.input.IInputManager;
import android.hardware.input.InputManager;
import android.os.Binder;
import android.os.IBinder;
import android.os.RemoteException;
import android.text.TextUtils;
import android.util.Log;
import android.view.Display;
import android.view.InputDevice;
import android.view.KeyEvent;

import com.sangluo.onestep.IRootInputBridgeService;

import java.io.BufferedReader;
import java.io.FileReader;
import java.io.InputStreamReader;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import rikka.shizuku.ShizukuBinderWrapper;
import rikka.shizuku.SystemServiceHelper;

public class DeviceUtil {

    private static final String TAG = "OneStep40";
    /** WindowManager display IME policy that hosts the IME on this display. */
    private static final int DISPLAY_IME_POLICY_LOCAL = 0;

    private static Method associatedDisplayIdMethod;
    private static boolean associatedDisplayIdResolved;

    public static void bindDeviceToVirtualDisplay(IInputManager inputManager, int type, int displayId) {
        if (inputManager == null) {
            return;
        }
        final boolean bindKeyboards = type == 0 || type == 1;
        final boolean bindMice = type == 0 || type == 2;
        if (!bindKeyboards && !bindMice) {
            return;
        }
        String targetUniqueId = resolveDisplayUniqueId(displayId);
        if (TextUtils.isEmpty(targetUniqueId)) {
            Log.w(TAG, "无法解析显示器 " + displayId + " 的 uniqueId，跳过外设绑定");
            return;
        }
        int[] deviceIds;
        try {
            deviceIds = inputManager.getInputDeviceIds();
        } catch (RemoteException | RuntimeException error) {
            Log.w(TAG, "获取输入设备列表失败: " + error.getMessage());
            return;
        }
        if (deviceIds == null) {
            return;
        }
        for (int deviceId : deviceIds) {
            InputDevice inputDevice;
            try {
                inputDevice = inputManager.getInputDevice(deviceId);
            } catch (RemoteException | RuntimeException error) {
                continue;
            }
            if (inputDevice == null || !inputDevice.isExternal()) {
                continue;
            }
            boolean keyboard = bindKeyboards && isKeyboardDevice(inputDevice);
            boolean mouse = !keyboard && bindMice && isMouseDevice(inputDevice);
            if (!keyboard && !mouse) {
                continue;
            }
            String descriptor = inputDevice.getDescriptor();
            if (TextUtils.isEmpty(descriptor)) {
                continue;
            }
            try {
                if (getAssociatedDisplayId(inputDevice) == displayId) {
                    continue;
                }
                // Assigning a new unique id replaces the old mapping. Do not remove the
                // association first: the transient "keyboard unplugged/plugged" config
                // change can cancel an IME show request pending on the target display.
                inputManager.addUniqueIdAssociationByDescriptor(descriptor, targetUniqueId);
                boolean rebound = false;
                try {
                    InputDevice updated = inputManager.getInputDevice(deviceId);
                    if (updated != null && getAssociatedDisplayId(updated) == displayId) {
                        rebound = true;
                    }
                } catch (RemoteException | RuntimeException ignored) {
                }
                if (!rebound) {
                    inputManager.removeUniqueIdAssociationByDescriptor(descriptor);
                    inputManager.addUniqueIdAssociationByDescriptor(descriptor, targetUniqueId);
                }
                Log.d(TAG, "绑定设备：" + inputDevice.getName() + "到displayid: "
                        + displayId + "成功");
            } catch (RemoteException | RuntimeException error) {
                Log.d(TAG, "绑定设备：" + inputDevice.getName() + "到displayid: "
                        + displayId + "失败: " + error.getMessage());
            }
        }
    }

    private static String resolveDisplayUniqueId(int displayId) {
        Context context = SysServiceObjUtil.getCurrentContext();
        if (context == null) {
            context = AweSomeUtil.getAnyContext();
        }
        if (context == null) {
            return null;
        }
        Display display = ExtDisplayUtil.getDisplayObj(context, displayId);
        return display == null ? null : ExtDisplayUtil.getDisplayUniqueId(display);
    }

    /**
     * Re-applies the binding when an external device fell back to the default display
     * (for example after reconnecting/sleeping). Devices already associated with another
     * display are left alone so explicit settings/toggle bindings are preserved.
     */
    private static volatile int expectedKeyboardDisplayId = -1;
    private static volatile int expectedMouseDisplayId = -1;

    public static void noteExpectedKeyboardDisplay(int displayId) {
        expectedKeyboardDisplayId = displayId;
    }

    public static int getExpectedKeyboardDisplayId() {
        return expectedKeyboardDisplayId;
    }

    /**
     * Focus moved to a text field rendered by OneStep's own UI (activity, dialog or
     * overlay). The external keyboard may still be associated with the virtual display
     * of a hosted app that was touched last, so point it back at the display this field
     * lives on. Works for display 0 (phone screen) as well as external displays.
     */
    public static void bindKeyboardToHostDisplay(android.view.View view) {
        int displayId = resolveHostDisplayId(view);
        noteExpectedKeyboardDisplay(displayId);
        try {
            bindDeviceToVirtualDisplay(SysServiceObjUtil.getInputManager(), 1, displayId);
        } catch (Throwable error) {
            Log.w(TAG, "绑定键盘到宿主屏幕失败 display=" + displayId + ": "
                    + error.getMessage());
        }
    }

    private static int resolveHostDisplayId(android.view.View view) {
        if (view != null) {
            try {
                Display display = view.getDisplay();
                if (display != null) {
                    return display.getDisplayId();
                }
            } catch (RuntimeException ignored) {
            }
            try {
                Context context = view.getContext();
                while (context instanceof android.content.ContextWrapper
                        && !(context instanceof android.app.Activity)) {
                    Context base = ((android.content.ContextWrapper) context).getBaseContext();
                    if (base == null || base == context) {
                        break;
                    }
                    context = base;
                }
                if (context instanceof android.app.Activity) {
                    Display display = ((android.app.Activity) context)
                            .getWindowManager().getDefaultDisplay();
                    if (display != null) {
                        return display.getDisplayId();
                    }
                }
                if (context != null && android.os.Build.VERSION.SDK_INT
                        >= android.os.Build.VERSION_CODES.R) {
                    Display display = context.getDisplay();
                    if (display != null) {
                        return display.getDisplayId();
                    }
                }
            } catch (RuntimeException ignored) {
            }
        }
        return Display.DEFAULT_DISPLAY;
    }

    public static void noteExpectedMouseDisplay(int displayId) {
        expectedMouseDisplayId = displayId;
    }

    public static int getExpectedMouseDisplayId() {
        return expectedMouseDisplayId;
    }

    public static void repairDevicesIfOnDefaultDisplay(int keyboardDisplayId,
                                                       int mouseDisplayId) {
        repairDevicesIfOnDefaultDisplay(keyboardDisplayId, mouseDisplayId, false);
    }

    /**
     * @param forceMouseBinding when true (an explicit toggle binding target is recorded),
     *                          re-apply the mouse target even if the mouse woke up with a
     *                          stale association to another non-default display.
     */
    public static void repairDevicesIfOnDefaultDisplay(int keyboardDisplayId,
                                                       int mouseDisplayId,
                                                       boolean forceMouseBinding) {
        if (keyboardDisplayId <= Display.DEFAULT_DISPLAY
                && mouseDisplayId <= Display.DEFAULT_DISPLAY) {
            return;
        }
        String keyboardUniqueId = keyboardDisplayId > Display.DEFAULT_DISPLAY
                ? resolveDisplayUniqueId(keyboardDisplayId) : null;
        String mouseUniqueId = mouseDisplayId > Display.DEFAULT_DISPLAY
                ? resolveDisplayUniqueId(mouseDisplayId) : null;
        if (TextUtils.isEmpty(keyboardUniqueId) && TextUtils.isEmpty(mouseUniqueId)) {
            return;
        }
        IInputManager inputManager;
        try {
            inputManager = SysServiceObjUtil.getInputManager();
        } catch (Throwable error) {
            return;
        }
        if (inputManager == null) {
            return;
        }
        int[] deviceIds;
        try {
            deviceIds = inputManager.getInputDeviceIds();
        } catch (RemoteException | RuntimeException error) {
            return;
        }
        if (deviceIds == null) {
            return;
        }
        for (int deviceId : deviceIds) {
            InputDevice inputDevice;
            try {
                inputDevice = inputManager.getInputDevice(deviceId);
            } catch (RemoteException | RuntimeException error) {
                continue;
            }
            if (inputDevice == null || !inputDevice.isExternal()) {
                continue;
            }
            boolean keyboard = isKeyboardDevice(inputDevice);
            boolean mouse = !keyboard && isMouseDevice(inputDevice);
            if (!keyboard && !mouse) {
                continue;
            }
            int targetDisplayId = keyboard ? keyboardDisplayId : mouseDisplayId;
            String targetUniqueId = keyboard ? keyboardUniqueId : mouseUniqueId;
            if (targetDisplayId <= Display.DEFAULT_DISPLAY
                    || TextUtils.isEmpty(targetUniqueId)) {
                continue;
            }
            int associatedDisplayId = getAssociatedDisplayId(inputDevice);
            if (associatedDisplayId == targetDisplayId) {
                continue;
            }
            if (associatedDisplayId > Display.DEFAULT_DISPLAY
                    && (keyboard || !forceMouseBinding)) {
                continue;
            }
            String descriptor = inputDevice.getDescriptor();
            if (TextUtils.isEmpty(descriptor)) {
                continue;
            }
            try {
                inputManager.addUniqueIdAssociationByDescriptor(descriptor, targetUniqueId);
                boolean rebound = false;
                try {
                    InputDevice updated = inputManager.getInputDevice(deviceId);
                    if (updated != null && getAssociatedDisplayId(updated) == targetDisplayId) {
                        rebound = true;
                    }
                } catch (RemoteException | RuntimeException ignored) {
                }
                if (!rebound) {
                    inputManager.removeUniqueIdAssociationByDescriptor(descriptor);
                    inputManager.addUniqueIdAssociationByDescriptor(descriptor, targetUniqueId);
                }
                Log.d(TAG, "恢复设备：" + inputDevice.getName() + "到displayid: "
                        + targetDisplayId + "成功");
            } catch (RemoteException | RuntimeException error) {
                Log.d(TAG, "恢复设备：" + inputDevice.getName() + "到displayid: "
                        + targetDisplayId + "失败: " + error.getMessage());
            }
        }
    }

    /**
     * Moves external keyboards/mice back to the default display. Called when OneStep is
     * swiped away, crashes, or its activity is destroyed so the phone's own screen keeps
     * working after the hosted display disappears.
     */
    public static void releaseDevicesToDefaultDisplay() {
        expectedKeyboardDisplayId = Display.DEFAULT_DISPLAY;
        expectedMouseDisplayId = -1;
        try {
            IInputManager inputManager = SysServiceObjUtil.getInputManager();
            bindDeviceToVirtualDisplay(inputManager, 0, Display.DEFAULT_DISPLAY);
        } catch (Throwable error) {
            Log.w(TAG, "恢复外设到默认屏幕失败: " + error.getMessage());
        }
    }

    /** True when {@code displayId} is a physical external (HDMI/DP) display. */
    public static boolean isPhysicalExternalDisplayId(int displayId) {
        if (displayId <= Display.DEFAULT_DISPLAY) {
            return false;
        }
        try {
            Context context = AweSomeUtil.getAnyContext();
            if (context == null) {
                return false;
            }
            Display display = ExtDisplayUtil.getDisplayObj(context, displayId);
            return display != null && isPhysicalExternalDisplay(display);
        } catch (RuntimeException error) {
            Log.w(TAG, "无法解析显示器类型 " + displayId + ": " + error.getMessage());
            return false;
        }
    }

    /**
     * True when an external (USB/Bluetooth) touchscreen is currently enumerated. A
     * USB-C one-cable monitor exposes its touch digitizer as an external TOUCHSCREEN
     * input device; when it is missing while the external display is connected, the
     * USB data role stayed on host without actually enumerating the dock.
     */
    public static boolean hasExternalTouchscreenDevice() {
        try {
            Context context = AweSomeUtil.getAnyContext();
            InputManager inputManager = context == null ? null
                    : (InputManager) context.getSystemService(Context.INPUT_SERVICE);
            if (inputManager != null) {
                int[] deviceIds = inputManager.getInputDeviceIds();
                if (deviceIds != null) {
                    for (int deviceId : deviceIds) {
                        if (isExternalTouchscreenDevice(inputManager.getInputDevice(deviceId))) {
                            return true;
                        }
                    }
                    return false;
                }
            }
            IInputManager shizukuInputManager = SysServiceObjUtil.getInputManager();
            if (shizukuInputManager != null) {
                int[] deviceIds = shizukuInputManager.getInputDeviceIds();
                if (deviceIds != null) {
                    for (int deviceId : deviceIds) {
                        if (isExternalTouchscreenDevice(
                                shizukuInputManager.getInputDevice(deviceId))) {
                            return true;
                        }
                    }
                    return false;
                }
            }
        } catch (Throwable error) {
            // Do not trigger USB role resets on a failed query.
            Log.d(TAG, "查询外接触摸设备失败: " + error.getMessage());
            return true;
        }
        return true;
    }

    private static boolean isExternalTouchscreenDevice(InputDevice device) {
        if (device == null || !device.isExternal()) {
            return false;
        }
        return (device.getSources() & InputDevice.SOURCE_TOUCHSCREEN)
                == InputDevice.SOURCE_TOUCHSCREEN;
    }

    /**
     * Forces the USB-C data role to re-negotiate (device -> host), the same effect as
     * replugging the cable. Needed on Android 16/17 where a one-cable monitor can leave
     * the port reporting data_role=host while the host controller never enumerated the
     * dock, so the touch device never appears. Runs through the root shell.
     */
    public static final String USB_ROLE_RESET_SKIPPED = "usb_role skip";

    public static String buildUsbHostRoleResetCommand() {
        return "present=0; "
                + "for d in /sys/bus/usb/devices/*-*; do "
                + "[ -f \"$d/idVendor\" ] && present=1 && break; "
                + "done; "
                + "if [ \"$present\" = \"1\" ]; then "
                + "echo \"" + USB_ROLE_RESET_SKIPPED + ": usb devices present\"; "
                + "else "
                + "for r in /sys/class/usb_role/*/role; do "
                + "[ -f \"$r\" ] && [ -w \"$r\" ] || continue; "
                + "cur=$(cat \"$r\" 2>/dev/null); "
                + "if [ \"$cur\" = \"host\" ]; then "
                + "echo device > \"$r\" 2>/dev/null; sleep 0.5; "
                + "echo host > \"$r\" 2>/dev/null; "
                + "elif [ \"$cur\" = \"device\" ]; then "
                + "echo host > \"$r\" 2>/dev/null; "
                + "fi; "
                + "echo \"usb_role $r $cur -> $(cat \"$r\" 2>/dev/null)\"; "
                + "done; "
                + "fi";
    }

    /**
     * The extended display defaults to the fallback IME policy, which draws the keyboard on
     * the phone (display 0). Switch it to local so text input appears on this display.
     *
     * <p>The root input bridge treats {@code 0} as "the default/virtual display". Only a
     * physical external (HDMI) display needs its own id; virtual displays such as the
     * OneStep slot must keep using {@code 0}.</p>
     */
    public static void ensureLocalImePolicy(int displayId) {
        int targetDisplayId = displayId;
        new Thread(() -> {
            try {
                IRootInputBridgeService service =
                        ShizukuServiceUtil.getRootInputBridgeService();
                if (service == null) {
                    ShizukuServiceUtil.waitServiceInitOver();
                    service = ShizukuServiceUtil.getRootInputBridgeService();
                }
                if (service == null) {
                    Log.w(TAG, "IME policy bridge unavailable for display " + targetDisplayId);
                    return;
                }
                String response = service.handleCommand(bridgeToken(),
                        "imePolicy " + targetDisplayId + " " + DISPLAY_IME_POLICY_LOCAL);
                Log.i(TAG, "Display IME policy requested=" + displayId
                        + " applied display=" + targetDisplayId + " response=" + response);
            } catch (RemoteException | RuntimeException error) {
                Log.w(TAG, "Cannot apply local IME policy for display " + targetDisplayId,
                        error);
            }
        }, "onestep-screenshot-ime-policy").start();
    }

    /**
     * Display id the IME policy command should target: the phone/default ({@code 0}) for
     * the built-in and virtual displays, the real id only for a physical HDMI display.
     */
    static int imePolicyDisplayId(int displayId) {
        if (displayId <= Display.DEFAULT_DISPLAY) {
            return Display.DEFAULT_DISPLAY;
        }
        try {
            Context context = AweSomeUtil.getAnyContext();
            Display display = context == null
                    ? null : ExtDisplayUtil.getDisplayObj(context, displayId);
            if (display == null || !isPhysicalExternalDisplay(display)) {
                return Display.DEFAULT_DISPLAY;
            }
            return displayId;
        } catch (RuntimeException error) {
            Log.w(TAG, "Cannot resolve display type for " + displayId, error);
            return Display.DEFAULT_DISPLAY;
        }
    }

    private static boolean isPhysicalExternalDisplay(Display display) {
        String uniqueId = ExtDisplayUtil.getDisplayUniqueId(display);
        if (uniqueId != null && uniqueId.startsWith("virtual:")) {
            return false;
        }
        String name = display.getName();
        if (name != null && name.contains("OneStepSlot")) {
            return false;
        }
        try {
            Object type = ReflectUtil.invokeMethodVal(Display.class, "getType", display);
            if (type instanceof Integer) {
                return (Integer) type == ExtDisplayUtil.TYPE_EXTERNAL;
            }
        } catch (RuntimeException error) {
            Log.w(TAG, "Cannot read display type for " + display.getDisplayId(), error);
        }
        // "local:" is the unique-id prefix of physical displays; internal display 0 was
        // already filtered out above.
        return uniqueId != null && uniqueId.startsWith("local:");
    }


    private static String bridgeToken() {
        try {
            Context anyContext = AweSomeUtil.getAnyContext();
            PackageInfo info = anyContext.getPackageManager().getPackageInfo(anyContext.getPackageName(), 0);
            return info.getLongVersionCode() + ":" + info.lastUpdateTime + ":"
                    + anyContext.getApplicationInfo().sourceDir;
        } catch (PackageManager.NameNotFoundException | RuntimeException error) {
            return "unknown";
        }
    }

    /**
     * 获取当前设备绑定的displayid
     * @param inputDevice
     * @return
     */
    private static synchronized Method getAssociatedDisplayIdMethod() {
        if (!associatedDisplayIdResolved) {
            associatedDisplayIdResolved = true;
            try {
                Method method = InputDevice.class.getDeclaredMethod(
                        "getAssociatedDisplayId");
                method.setAccessible(true);
                associatedDisplayIdMethod = method;
            } catch (ReflectiveOperationException | RuntimeException error) {
                Log.w(TAG, "getAssociatedDisplayId unavailable: " + error.getMessage());
            }
        }
        return associatedDisplayIdMethod;
    }

    private static int getAssociatedDisplayId(InputDevice inputDevice) {
        try {
            Method method = getAssociatedDisplayIdMethod();
            if (method == null) {
                return -1;
            }
            return (int) method.invoke(inputDevice);
        } catch (Exception e) {
            return -1;
        }
    }

    public static List<InputDevice> getKeyboradDevices(IInputManager inputManager){
        List<InputDevice> list = new ArrayList<>();
        try{
            int[] inputDeviceIds = inputManager.getInputDeviceIds();
//                Log.d(TAG, "----------设备总数：" + inputDeviceIds.length);
            for (int inputDeviceId : inputDeviceIds) {
                InputDevice inputDevice = inputManager.getInputDevice(inputDeviceId);
//                    Log.d(TAG, "----------设备：" + inputDevice.toString());
                if (inputDevice.isExternal() && isKeyboardDevice(inputDevice)){
//                        Log.d(TAG, "找到键盘：" + inputDevice.toString());
                    list.add(inputDevice);
                }
            }
        }catch (Exception e){
            Log.e(TAG, "getKeyboradDevices失败：", e);
//            throw new RuntimeException(e);
        }
        return list;
    }

    public static List<InputDevice> getMouseDevices(IInputManager inputManager){
        List<InputDevice> list = new ArrayList<>();
        try {
            int[] inputDeviceIds = inputManager.getInputDeviceIds();
            for (int inputDeviceId : inputDeviceIds) {
                InputDevice inputDevice = inputManager.getInputDevice(inputDeviceId);
                if (inputDevice.isExternal() && isMouseDevice(inputDevice)){
//                    Log.d(TAG, "找到鼠标：" + inputDevice.toString());
                    list.add(inputDevice);
                }
            }
        } catch (RemoteException e) {
            Log.e(TAG, "getMouseDevices失败：", e);
//            throw new RuntimeException(e);
        }
        return list;
    }

    private static boolean isKeyboardDevice(InputDevice device) {
        if (device == null) {
            return false;
        }
        int sources = device.getSources();
        boolean hasKeyboard = (sources & InputDevice.SOURCE_KEYBOARD) != 0;
        if (!hasKeyboard) {
            return false;
        }
        String name = device.getName();
        String lowerName = name == null ? "" : name.toLowerCase(Locale.ROOT);
        // Gaming mice also expose KEYBOARD source and sometimes an alphabetic
        // KeyboardType; their device name identifies them as a mouse.
        if (lowerName.contains("mouse")) {
            return false;
        }
        if (device.getKeyboardType() == KEYBOARD_TYPE_ALPHABETIC) {
            return true;
        }
        return lowerName.contains("keyboard");
    }

    private static boolean isMouseDevice(InputDevice device) {
        if (device == null) {
            return false;
        }
        int sources = device.getSources();
        boolean hasMouse = (sources & InputDevice.SOURCE_MOUSE) != 0;
        if (!hasMouse) {
            return false;
        }
        String name = device.getName();
        return name != null
                && name.toLowerCase(Locale.ROOT).contains("mouse");
    }

    public static void wakePointerHardware() {
        long token = Binder.clearCallingIdentity();
        try {
            // 遍历所有 event 节点，发送 1 像素微移脉冲 (EV_REL REL_X 1 + EV_SYN 0 0)
            String cmd = "for dev in /dev/input/event*; do sendevent $dev 2 0 1 2>/dev/null && sendevent $dev 0 0 0 2>/dev/null; done";
            String cmd2 = "for dev in /dev/input/event*; do sendevent $dev 2 0 -1 2>/dev/null && sendevent $dev 0 0 0 2>/dev/null; done";
            Process process = Runtime.getRuntime().exec(new String[]{"sh", "-c", cmd});
            process.waitFor();
            Runtime.getRuntime().exec(new String[]{"sh", "-c", cmd2});
            process.waitFor();
            Log.d(TAG, "已完成所有输入节点的广播唤醒");
        } catch (Exception e) {
            Log.e(TAG, "盲发唤醒失败: ", e);
        } finally {
            Binder.restoreCallingIdentity(token);
        }
    }

    /**
     * 通过 Shizuku 向 Linux 硬件节点直接注入相对位移
     * @param dx X轴相对位移 (正数向右，负数向左)
     * @param dy Y轴相对位移 (正数向下，负数向上)
     */
    public static void injectRealHardwareMove(int dx, int dy) {

        long token = Binder.clearCallingIdentity();
        try {
            // 拼接 sendevent 指令：遍历所有 event 节点，写入 EV_REL (X/Y) 和 EV_SYN
            // 这样无需精准匹配哪一个是鼠标，全部节点广播注入，只有鼠标节点会响应位移
            String cmd = String.format(
                    "for dev in /dev/input/event*; do " +
                            "sendevent $dev 2 0 %d 2>/dev/null; " +
                            "sendevent $dev 2 1 %d 2>/dev/null; " +
                            "sendevent $dev 0 0 0 2>/dev/null; " +
                            "done",
                    dx, dy
            );

            Process process = Runtime.getRuntime().exec(new String[]{"sh", "-c", cmd});
            process.waitFor();
            Log.d(TAG, "成功注入硬件位移: dx=" + dx + ", dy=" + dy);
        } catch (Exception e) {
            Log.e(TAG, "硬件位移注入失败", e);
        } finally {
            Binder.restoreCallingIdentity(token);
        }
    }

    public static void setInputDeviceEnabled(int deviceId, boolean disabled) {
        long token = Binder.clearCallingIdentity();
        try {
            Object inputManager = SysServiceObjUtil.getInputManager2();
            if (inputManager == null) return;

            // 调用 InputManagerService.disableInputDevice(deviceId) 或 enableInputDevice
            String methodName = disabled ? "disableInputDevice" : "enableInputDevice";
            Method method = inputManager.getClass().getMethod(methodName, int.class);
            method.invoke(inputManager, deviceId);

            Log.d(TAG, "物理设备 " + deviceId + " 状态切换: disabled=" + disabled);
        } catch (Throwable e) {
            Log.e(TAG, "切换设备状态失败", e);
        } finally {
            Binder.restoreCallingIdentity(token);
        }
    }

    public static List<Integer> getMouseDeviceIdList() {
        Object im = null; // 或 Context.INPUT_SERVICE
        try {
            im = SysServiceObjUtil.getInputManager2();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        List<Integer> list = new ArrayList<>();
        if (im == null) return list;
        Method injectMethod = null;
        int[] deviceIds = null;
        try {
            injectMethod =
                    im.getClass().getMethod(
                            "getInputDeviceIds"
                    );
            deviceIds = (int[]) injectMethod.invoke(im);
        } catch (NoSuchMethodException | IllegalAccessException | InvocationTargetException e) {
            Log.e(TAG, "getInputDeviceIds e: "+e.getMessage());
            throw new RuntimeException(e);
        }
        Method injectMethod2 = null;
        for (int id : deviceIds) {
            InputDevice device = null;
            try {
                injectMethod2 =
                        im.getClass().getMethod(
                                "getInputDevice",
                                int.class
                        );
                device = (InputDevice) injectMethod2.invoke(im, id);
            } catch (NoSuchMethodException | IllegalAccessException | InvocationTargetException e) {
                Log.e(TAG, "getInputDevice e: "+e.getMessage());
                throw new RuntimeException(e);
            }
            if (device != null) {
                // 条件 1: 判定设备类别是否包含 鼠标/轨迹球
                if ((device.getSources() & InputDevice.SOURCE_MOUSE) == InputDevice.SOURCE_MOUSE) {
                    Log.d(TAG, "MouseFix 找到鼠标设备: id=" + id + ", name=" + device.getName());
                    list.add(id);
                }
            }
        }
        if (list.size() < 1){
            Log.e(TAG, "MouseFix 不能找到鼠标设备");
        }
        return list;
    }

}
