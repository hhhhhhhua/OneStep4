package com.sangluo.onestep.ui.performance;

import android.app.Dialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.sangluo.onestep.R;
import com.sangluo.onestep.system.root.ShellCommandResult;
import com.sangluo.onestep.ui.widget.FixedViewportFrameLayout;
import com.sangluo.onestep.ui.window.OneStepWindowView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

/** Full-page performance monitor overlay with live CPU/memory/temperature/app usage. */
public final class PerformanceMonitorController {
    public interface Callbacks {
        OneStepWindowView activeMainWindowView();

        ShellCommandResult runPrivilegedCommand(String command, String description,
                                                boolean logOutput);

        String shellQuote(String value);
    }

    private static final long POLL_INTERVAL_MS = 500L;
    private static final int PAGE_BG = 0xfff2f3f5;
    private static final int CARD_BG = 0xffffffff;
    private static final int TEXT_PRIMARY = 0xff222222;
    private static final int TEXT_SECONDARY = 0xff777777;
    private static final int ACCENT = 0xff2f7df6;
    private static final int KILL_COLOR = 0xffe5484d;

    private static final String SAMPLE_COMMAND =
            "echo @@TOP@@; top -b -n 1 -m 200 2>/dev/null; "
            + "echo @@THERMAL@@; for z in /sys/class/thermal/thermal_zone*; do "
            + "read t < $z/type 2>/dev/null; read v < $z/temp 2>/dev/null; "
            + "echo \"$t $v\"; done; "
            + "echo @@MEM@@; grep -E '^(MemTotal|MemAvailable):' /proc/meminfo; "
            + "echo @@BATTERY@@; dumpsys battery 2>/dev/null";

    private static final class AppMeta {
        final String label;
        final Drawable icon;

        AppMeta(String label, Drawable icon) {
            this.label = label;
            this.icon = icon;
        }
    }

    private static final class AppUsage {
        final String packageName;
        final String label;
        final Drawable icon;
        double cpuPercent;
        double memoryPercent;

        AppUsage(String packageName, String label, Drawable icon) {
            this.packageName = packageName;
            this.label = label;
            this.icon = icon;
        }
    }

    private static final class Sample {
        double cpuPercent;
        double memoryPercent;
        double powerWatts;
        double cpuTempC = -1;
        double batteryTempC = -1;
        double batteryCurrentMa = -1;
        int batteryVoltageMv;
        int batteryTempTenths;
        final List<AppUsage> apps = new ArrayList<>();
    }

    private final Context context;
    private final Callbacks callbacks;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Map<String, AppMeta> metaCache = new HashMap<>();

    private FixedViewportFrameLayout page;
    private Dialog dialog;
    private TextView cpuSummaryValue;
    private TextView memorySummaryValue;
    private TextView powerSummaryValue;
    private TextView cpuTempSummaryValue;
    private TextView batteryTempSummaryValue;
    private TextView cpuSortHeader;
    private TextView memorySortHeader;
    private TextView updateView;
    private ScrollView appScroll;
    private LinearLayout appListContainer;

    private boolean visible;
    private int pollGeneration;
    private boolean sortByMemory;
    private boolean sortDescending = true;
    private Sample lastSample;
    private BroadcastReceiver batteryReceiver;
    private volatile int batteryVoltageMv;
    private volatile int batteryTempTenths;

    public PerformanceMonitorController(Context context, Callbacks callbacks) {
        this.context = context;
        this.callbacks = callbacks;
    }

    public boolean isVisible() {
        return dialog != null && dialog.isShowing();
    }

    public void show() {
        if (isVisible()) {
            return;
        }
        teardownDialog();
        page = createPage();
        dialog = new Dialog(context);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(page);
        dialog.setCanceledOnTouchOutside(true);
        dialog.setOnDismissListener(d -> {
            if (dialog != null && d == dialog) {
                teardownDialog();
            }
        });
        visible = true;
        dialog.show();
        applyDialogWindowLayout();
        registerBatteryReceiver();
        int generation = ++pollGeneration;
        pollNow(generation);
    }

    public void hide() {
        teardownDialog();
    }

    private void teardownDialog() {
        pollGeneration++;
        visible = false;
        unregisterBatteryReceiver();
        Dialog current = dialog;
        dialog = null;
        if (current != null) {
            current.setOnDismissListener(null);
            try {
                if (current.isShowing()) {
                    current.dismiss();
                }
            } catch (RuntimeException ignored) {
            }
        }
        page = null;
        cpuSummaryValue = null;
        memorySummaryValue = null;
        powerSummaryValue = null;
        cpuTempSummaryValue = null;
        batteryTempSummaryValue = null;
        cpuSortHeader = null;
        memorySortHeader = null;
        updateView = null;
        appScroll = null;
        appListContainer = null;
    }

    private void handleDialogDismissed() {
        pollGeneration++;
        visible = false;
        unregisterBatteryReceiver();
    }

    private void applyDialogWindowLayout() {
        Window window = dialog == null ? null : dialog.getWindow();
        if (window == null) {
            return;
        }
        DisplayMetrics metrics = context.getResources().getDisplayMetrics();
        int width = Math.min(dp(900), Math.max(dp(320),
                Math.round(metrics.widthPixels * 0.92f)));
        int height = Math.min(dp(900), Math.max(dp(420),
                Math.round(metrics.heightPixels * 0.84f)));
        WindowManager.LayoutParams params = window.getAttributes();
        params.gravity = Gravity.CENTER;
        params.width = width;
        params.height = height;
        params.dimAmount = 0.35f;
        window.setAttributes(params);
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        View decorView = window.getDecorView();
        decorView.setBackground(roundedBackground(PAGE_BG, dp(18)));
        decorView.setClipToOutline(true);
        decorView.setElevation(dp(12));
    }

    public void release() {
        teardownDialog();
        executor.shutdownNow();
    }

    private void registerBatteryReceiver() {
        if (batteryReceiver != null) {
            return;
        }
        batteryReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent intent) {
                updateBatteryValues(intent);
            }
        };
        Intent sticky = null;
        try {
            sticky = ContextCompat.registerReceiver(context, batteryReceiver,
                    new IntentFilter(Intent.ACTION_BATTERY_CHANGED),
                    ContextCompat.RECEIVER_EXPORTED);
        } catch (RuntimeException e) {
            batteryReceiver = null;
        }
        if (sticky != null) {
            updateBatteryValues(sticky);
        }
    }

    private void unregisterBatteryReceiver() {
        if (batteryReceiver == null) {
            return;
        }
        try {
            context.unregisterReceiver(batteryReceiver);
        } catch (RuntimeException ignored) {
        }
        batteryReceiver = null;
    }

    private void updateBatteryValues(Intent intent) {
        if (intent == null) {
            return;
        }
        int voltage = intent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1);
        if (voltage > 0) {
            batteryVoltageMv = voltage;
        }
        int temperature = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Integer.MIN_VALUE);
        if (temperature != Integer.MIN_VALUE) {
            batteryTempTenths = temperature;
        }
    }

    private void pollNow(int generation) {
        if (!visible || generation != pollGeneration) {
            return;
        }
        try {
            executor.execute(() -> {
                if (!visible || generation != pollGeneration) {
                    return;
                }
                Sample sample = collectSample();
                mainHandler.post(() -> {
                    if (!visible || generation != pollGeneration) {
                        return;
                    }
                    if (sample != null) {
                        lastSample = sample;
                        renderSample(sample);
                    }
                    mainHandler.postDelayed(() -> pollNow(generation), POLL_INTERVAL_MS);
                });
            });
        } catch (RejectedExecutionException ignored) {
        }
    }

    private Sample collectSample() {
        Sample sample = new Sample();
        try {
            ShellCommandResult result = callbacks.runPrivilegedCommand(
                    SAMPLE_COMMAND, "sample performance monitor", false);
            if (result == null || !result.isSuccess() || TextUtils.isEmpty(result.output)) {
                return null;
            }
            parseSample(result.output, sample);
        } catch (RuntimeException e) {
            return null;
        }
        int voltageMv = sample.batteryVoltageMv > 0 ? sample.batteryVoltageMv
                : batteryVoltageMv > 0 ? batteryVoltageMv : 4000;
        double powerWatts = -1;
        if (sample.batteryCurrentMa >= 0) {
            // OPLUS/ColorOS reports battery current in mA in dumpsys battery.
            powerWatts = Math.min(30.0,
                    Math.abs(sample.batteryCurrentMa) * voltageMv / 1_000_000.0);
        }
        if (powerWatts < 0) {
            BatteryManager batteryManager = (BatteryManager) context.getSystemService(
                    Context.BATTERY_SERVICE);
            long currentUa = 0;
            if (batteryManager != null) {
                int raw = batteryManager.getIntProperty(
                        BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
                if (raw != 0 && raw != Integer.MIN_VALUE) {
                    currentUa = Math.min(20_000_000L, Math.abs((long) raw));
                }
            }
            powerWatts = currentUa * (double) voltageMv / 1_000_000_000.0;
        }
        sample.powerWatts = Math.max(0, powerWatts);
        int tempTenths = sample.batteryTempTenths != 0
                ? sample.batteryTempTenths : batteryTempTenths;
        if (tempTenths != 0) {
            sample.batteryTempC = tempTenths / 10.0;
        }
        return sample;
    }

    private void parseSample(String output, Sample sample) {
        int section = 0;
        double cpuTotal = -1;
        double cpuIdle = -1;
        double maxCpuTemp = -1;
        double maxFallbackTemp = -1;
        long memTotalKb = 0;
        long memAvailableKb = 0;
        boolean inTopTable = false;
        Map<String, AppUsage> appMap = new LinkedHashMap<>();

        for (String rawLine : output.split("\n")) {
            String line = rawLine.replace("\r", "").trim();
            if (line.isEmpty()) {
                continue;
            }
            if (line.contains("@@TOP@@")) {
                section = 1;
                inTopTable = false;
                continue;
            }
            if (line.contains("@@THERMAL@@")) {
                section = 2;
                continue;
            }
            if (line.contains("@@MEM@@")) {
                section = 3;
                continue;
            }
            if (line.contains("@@BATTERY@@")) {
                section = 4;
                continue;
            }
            if (section == 1) {
                if (line.contains("%cpu") && line.contains("%idle")) {
                    String[] tokens = line.split("\\s+");
                    for (String token : tokens) {
                        if (token.endsWith("%cpu")) {
                            cpuTotal = parseLeadingNumber(token);
                        } else if (token.endsWith("%idle")) {
                            cpuIdle = parseLeadingNumber(token);
                        }
                    }
                    inTopTable = false;
                    continue;
                }
                if (line.contains("%CPU") && line.contains("%MEM")) {
                    inTopTable = true;
                    continue;
                }
                if (inTopTable) {
                    parseTopProcessLine(line, appMap);
                }
            } else if (section == 2) {
                String[] parts = line.split("\\s+");
                if (parts.length < 2) {
                    continue;
                }
                double temp = parseDouble(parts[parts.length - 1], Double.NaN);
                if (Double.isNaN(temp) || temp <= 0) {
                    continue;
                }
                if (temp > 1000) {
                    temp /= 1000.0;
                }
                if (temp <= 0 || temp > 150) {
                    continue;
                }
                String type = parts[0].toLowerCase(Locale.US);
                if (type.contains("cpu")) {
                    maxCpuTemp = Math.max(maxCpuTemp, temp);
                } else if (type.contains("soc") || type.contains("tsens")) {
                    maxFallbackTemp = Math.max(maxFallbackTemp, temp);
                }
            } else if (section == 3) {
                if (line.startsWith("MemTotal:")) {
                    memTotalKb = parseLongAfterColon(line);
                } else if (line.startsWith("MemAvailable:")) {
                    memAvailableKb = parseLongAfterColon(line);
                }
            } else if (section == 4) {
                if (line.contains("Battery current") && line.contains(":")) {
                    double value = parseDoubleAfterLastColon(line, Double.NaN);
                    if (!Double.isNaN(value)) {
                        sample.batteryCurrentMa = value;
                    }
                } else if (line.startsWith("voltage:")) {
                    int value = (int) parseDoubleAfterLastColon(line, 0);
                    if (value > 0) {
                        sample.batteryVoltageMv = value;
                    }
                } else if (line.startsWith("temperature:")) {
                    int value = (int) parseDoubleAfterLastColon(line, 0);
                    if (value != 0) {
                        sample.batteryTempTenths = value;
                    }
                }
            }
        }
        if (cpuTotal > 0 && cpuIdle >= 0) {
            sample.cpuPercent = Math.max(0,
                    Math.min(100, (cpuTotal - cpuIdle) * 100.0 / cpuTotal));
        }
        if (memTotalKb > 0) {
            long used = Math.max(0, memTotalKb - memAvailableKb);
            sample.memoryPercent = used * 100.0 / memTotalKb;
        }
        sample.cpuTempC = maxCpuTemp > 0 ? maxCpuTemp : maxFallbackTemp;
        sample.apps.addAll(appMap.values());
    }

    private void parseTopProcessLine(String line, Map<String, AppUsage> appMap) {
        String[] tokens = line.split("\\s+");
        if (tokens.length < 12 || !isDigits(tokens[0])) {
            return;
        }
        double cpu = parseDouble(tokens[8], Double.NaN);
        double mem = parseDouble(tokens[9], Double.NaN);
        if (Double.isNaN(cpu) || Double.isNaN(mem)) {
            return;
        }
        String packageName = extractProcessPackage(tokens[11]);
        if (packageName == null) {
            return;
        }
        AppMeta meta = resolveMeta(packageName);
        if (meta == null) {
            return;
        }
        AppUsage usage = appMap.get(packageName);
        if (usage == null) {
            usage = new AppUsage(packageName, meta.label, meta.icon);
            appMap.put(packageName, usage);
        }
        usage.cpuPercent += cpu;
        usage.memoryPercent += mem;
    }

    private String extractProcessPackage(String processArg) {
        if (TextUtils.isEmpty(processArg)) {
            return null;
        }
        String name = processArg;
        int colon = name.indexOf(':');
        if (colon > 0) {
            name = name.substring(0, colon);
        }
        if (!name.contains(".") || name.startsWith("/") || name.startsWith("[")) {
            return null;
        }
        return name;
    }

    private AppMeta resolveMeta(String packageName) {
        if (metaCache.containsKey(packageName)) {
            return metaCache.get(packageName);
        }
        AppMeta meta = null;
        try {
            PackageManager pm = context.getPackageManager();
            ApplicationInfo info = pm.getApplicationInfo(packageName, 0);
            CharSequence label = info.loadLabel(pm);
            Drawable icon = info.loadIcon(pm);
            meta = new AppMeta(label == null ? packageName : label.toString().trim(), icon);
        } catch (PackageManager.NameNotFoundException | RuntimeException ignored) {
        }
        metaCache.put(packageName, meta);
        return meta;
    }

    private static boolean isDigits(String value) {
        if (value == null || value.isEmpty()) {
            return false;
        }
        for (int i = 0; i < value.length(); i++) {
            if (!Character.isDigit(value.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    private static double parseLeadingNumber(String token) {
        int end = 0;
        while (end < token.length()) {
            char c = token.charAt(end);
            if (Character.isDigit(c) || c == '.' || (c == '-' && end == 0)) {
                end++;
            } else {
                break;
            }
        }
        return parseDouble(token.substring(0, end), 0);
    }

    private static double parseDouble(String value, double fallback) {
        try {
            return Double.parseDouble(value);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static double parseDoubleAfterLastColon(String line, double fallback) {
        int separator = line.lastIndexOf(':');
        if (separator < 0 || separator + 1 >= line.length()) {
            return fallback;
        }
        String value = line.substring(separator + 1).trim();
        String[] parts = value.split("\\s+");
        return parseDouble(parts[0], fallback);
    }

    private static long parseLongAfterColon(String line) {
        String value = line.substring(line.indexOf(':') + 1).trim();
        String[] parts = value.split("\\s+");
        try {
            return Long.parseLong(parts[0]);
        } catch (RuntimeException e) {
            return 0;
        }
    }

    private FixedViewportFrameLayout createPage() {
        FixedViewportFrameLayout root = new FixedViewportFrameLayout(context);
        root.setBackgroundColor(PAGE_BG);
        root.setClickable(true);
        FrameLayout viewport = root.getViewport();

        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        viewport.addView(content, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        FrameLayout header = new FrameLayout(context);
        header.setBackgroundColor(Color.WHITE);
        content.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));

        ImageView close = new ImageView(context);
        close.setImageResource(R.drawable.ic_performance_back);
        close.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        close.setPadding(dp(9), dp(9), dp(9), dp(9));
        TypedValue ripple = new TypedValue();
        if (context.getTheme().resolveAttribute(
                android.R.attr.selectableItemBackgroundBorderless, ripple, true)) {
            close.setBackgroundResource(ripple.resourceId);
        }
        close.setContentDescription("关闭性能监控");
        close.setClickable(true);
        close.setFocusable(true);
        close.setOnClickListener(v -> hide());
        header.addView(close, new FrameLayout.LayoutParams(dp(40), dp(40),
                Gravity.START | Gravity.CENTER_VERTICAL));

        TextView title = new TextView(context);
        title.setText("性能监控");
        title.setGravity(Gravity.CENTER);
        title.setTextColor(TEXT_PRIMARY);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setSingleLine(true);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        header.addView(title, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        updateView = new TextView(context);
        updateView.setText("采样中…");
        updateView.setTextColor(TEXT_SECONDARY);
        updateView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        updateView.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout.LayoutParams updateLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.END | Gravity.CENTER_VERTICAL);
        updateLp.rightMargin = dp(12);
        header.addView(updateView, updateLp);

        ScrollView scroll = new ScrollView(context);
        scroll.setFillViewport(true);
        content.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        appScroll = scroll;

        LinearLayout list = new LinearLayout(context);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(14), dp(12), dp(14), dp(18));
        scroll.addView(list, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout summaryRow1 = new LinearLayout(context);
        summaryRow1.setOrientation(LinearLayout.HORIZONTAL);
        cpuSummaryValue = new TextView(context);
        memorySummaryValue = new TextView(context);
        powerSummaryValue = new TextView(context);
        addMetricCard(summaryRow1, "CPU占用率", cpuSummaryValue, 0, 0, dp(5), 0);
        addMetricCard(summaryRow1, "内存占用率", memorySummaryValue, dp(5), 0, dp(5), 0);
        addMetricCard(summaryRow1, "功耗", powerSummaryValue, dp(5), 0, 0, 0);
        list.addView(summaryRow1, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout summaryRow2 = new LinearLayout(context);
        summaryRow2.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams row2Lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        row2Lp.topMargin = dp(10);
        list.addView(summaryRow2, row2Lp);
        cpuTempSummaryValue = new TextView(context);
        batteryTempSummaryValue = new TextView(context);
        addMetricCard(summaryRow2, "CPU温度", cpuTempSummaryValue, 0, 0, dp(5), 0);
        addMetricCard(summaryRow2, "电池温度", batteryTempSummaryValue, dp(5), 0, 0, 0);

        TextView sectionTitle = new TextView(context);
        sectionTitle.setText("应用占用详情");
        sectionTitle.setTextColor(TEXT_PRIMARY);
        sectionTitle.setTypeface(Typeface.DEFAULT_BOLD);
        sectionTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        LinearLayout.LayoutParams sectionLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sectionLp.topMargin = dp(16);
        sectionLp.bottomMargin = dp(8);
        list.addView(sectionTitle, sectionLp);

        LinearLayout tableHeader = new LinearLayout(context);
        tableHeader.setOrientation(LinearLayout.HORIZONTAL);
        tableHeader.setGravity(Gravity.CENTER_VERTICAL);
        tableHeader.setPadding(dp(8), dp(8), dp(8), dp(8));
        tableHeader.setBackground(roundedBackground(CARD_BG, dp(8)));
        LinearLayout.LayoutParams headerLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        headerLp.bottomMargin = dp(6);
        list.addView(tableHeader, headerLp);

        TextView appHeader = new TextView(context);
        appHeader.setText("应用");
        appHeader.setTextColor(TEXT_SECONDARY);
        appHeader.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        appHeader.setGravity(Gravity.CENTER_VERTICAL);
        tableHeader.addView(appHeader, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        cpuSortHeader = new TextView(context);
        cpuSortHeader.setGravity(Gravity.CENTER);
        cpuSortHeader.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        cpuSortHeader.setTypeface(Typeface.DEFAULT_BOLD);
        cpuSortHeader.setClickable(true);
        cpuSortHeader.setOnClickListener(v -> toggleSort(false));
        tableHeader.addView(cpuSortHeader, new LinearLayout.LayoutParams(
                dp(82), ViewGroup.LayoutParams.WRAP_CONTENT));

        memorySortHeader = new TextView(context);
        memorySortHeader.setGravity(Gravity.CENTER);
        memorySortHeader.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        memorySortHeader.setTypeface(Typeface.DEFAULT_BOLD);
        memorySortHeader.setClickable(true);
        memorySortHeader.setOnClickListener(v -> toggleSort(true));
        tableHeader.addView(memorySortHeader, new LinearLayout.LayoutParams(
                dp(82), ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView killHeader = new TextView(context);
        tableHeader.addView(killHeader, new LinearLayout.LayoutParams(
                dp(32), ViewGroup.LayoutParams.WRAP_CONTENT));
        updateSortHeaders();

        appListContainer = new LinearLayout(context);
        appListContainer.setOrientation(LinearLayout.VERTICAL);
        list.addView(appListContainer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView empty = new TextView(context);
        empty.setText("正在读取性能数据…");
        empty.setTextColor(TEXT_SECONDARY);
        empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(0, dp(24), 0, dp(24));
        appListContainer.addView(empty, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        return root;
    }

    private void addMetricCard(LinearLayout row, String titleText, TextView valueView,
                               int marginLeft, int marginTop, int marginRight, int marginBottom) {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(12), dp(10), dp(12), dp(10));
        card.setBackground(roundedBackground(CARD_BG, dp(10)));
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        cardLp.setMargins(marginLeft, marginTop, marginRight, marginBottom);
        row.addView(card, cardLp);

        TextView title = new TextView(context);
        title.setText(titleText);
        title.setTextColor(TEXT_SECONDARY);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        card.addView(title, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        valueView.setText("--");
        valueView.setTextColor(TEXT_PRIMARY);
        valueView.setTypeface(Typeface.DEFAULT_BOLD);
        valueView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        valueView.setSingleLine(true);
        LinearLayout.LayoutParams valueLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        valueLp.topMargin = dp(4);
        card.addView(valueView, valueLp);
    }

    private void toggleSort(boolean byMemory) {
        if (byMemory == sortByMemory) {
            sortDescending = !sortDescending;
        } else {
            sortByMemory = byMemory;
            sortDescending = true;
        }
        updateSortHeaders();
        if (lastSample != null) {
            renderAppRows(lastSample);
        }
    }

    private void updateSortHeaders() {
        if (cpuSortHeader == null || memorySortHeader == null) {
            return;
        }
        String arrow = sortDescending ? " ▼" : " ▲";
        cpuSortHeader.setText(sortByMemory ? "CPU占用率" : "CPU占用率" + arrow);
        memorySortHeader.setText(sortByMemory ? "内存占用率" + arrow : "内存占用率");
        cpuSortHeader.setTextColor(sortByMemory ? TEXT_SECONDARY : ACCENT);
        memorySortHeader.setTextColor(sortByMemory ? ACCENT : TEXT_SECONDARY);
    }

    private void renderSample(Sample sample) {
        if (cpuSummaryValue == null) {
            return;
        }
        cpuSummaryValue.setText(String.format(Locale.US, "%.1f%%", sample.cpuPercent));
        memorySummaryValue.setText(String.format(Locale.US, "%.1f%%", sample.memoryPercent));
        powerSummaryValue.setText(String.format(Locale.US, "%.2f W", sample.powerWatts));
        cpuTempSummaryValue.setText(sample.cpuTempC > 0
                ? String.format(Locale.US, "%.1f°C", sample.cpuTempC) : "--");
        batteryTempSummaryValue.setText(sample.batteryTempC > 0
                ? String.format(Locale.US, "%.1f°C", sample.batteryTempC) : "--");
        updateView.setText("更新 " + new SimpleDateFormat("HH:mm:ss", Locale.US)
                .format(new Date()));
        renderAppRows(sample);
    }

    private void renderAppRows(Sample sample) {
        if (appListContainer == null) {
            return;
        }
        int scrollY = appScroll == null ? 0 : appScroll.getScrollY();
        appListContainer.removeAllViews();
        List<AppUsage> apps = new ArrayList<>(sample.apps);
        Collections.sort(apps, new Comparator<AppUsage>() {
            @Override
            public int compare(AppUsage first, AppUsage second) {
                double a = sortByMemory ? first.memoryPercent : first.cpuPercent;
                double b = sortByMemory ? second.memoryPercent : second.cpuPercent;
                int result = Double.compare(b, a);
                if (result == 0) {
                    result = String.CASE_INSENSITIVE_ORDER.compare(first.label, second.label);
                }
                return sortDescending ? result : -result;
            }
        });
        if (apps.isEmpty()) {
            TextView empty = new TextView(context);
            empty.setText("暂无应用占用数据");
            empty.setTextColor(TEXT_SECONDARY);
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(0, dp(24), 0, dp(24));
            appListContainer.addView(empty, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        } else {
            for (AppUsage app : apps) {
                LinearLayout row = createAppRow(app);
                LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
                rowLp.bottomMargin = dp(6);
                appListContainer.addView(row, rowLp);
            }
        }
        if (appScroll != null) {
            appScroll.post(() -> {
                if (appScroll != null) {
                    appScroll.scrollTo(0, scrollY);
                }
            });
        }
    }

    private LinearLayout createAppRow(AppUsage app) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(8), dp(7), dp(8), dp(7));
        row.setBackground(roundedBackground(CARD_BG, dp(8)));

        ImageView icon = new ImageView(context);
        Drawable drawable = app.icon != null ? app.icon
                : context.getPackageManager().getDefaultActivityIcon();
        icon.setImageDrawable(drawable);
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(28), dp(28));
        iconLp.rightMargin = dp(8);
        row.addView(icon, iconLp);

        LinearLayout textColumn = new LinearLayout(context);
        textColumn.setOrientation(LinearLayout.VERTICAL);
        row.addView(textColumn, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView label = new TextView(context);
        label.setText(app.label);
        label.setTextColor(TEXT_PRIMARY);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        textColumn.addView(label, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView packageView = new TextView(context);
        packageView.setText(app.packageName);
        packageView.setTextColor(TEXT_SECONDARY);
        packageView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        packageView.setSingleLine(true);
        packageView.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        textColumn.addView(packageView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView cpu = new TextView(context);
        cpu.setText(String.format(Locale.US, "%.1f%%", app.cpuPercent));
        cpu.setTextColor(TEXT_PRIMARY);
        cpu.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        cpu.setGravity(Gravity.CENTER);
        row.addView(cpu, new LinearLayout.LayoutParams(
                dp(82), ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView memory = new TextView(context);
        memory.setText(String.format(Locale.US, "%.1f%%", app.memoryPercent));
        memory.setTextColor(TEXT_PRIMARY);
        memory.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        memory.setGravity(Gravity.CENTER);
        row.addView(memory, new LinearLayout.LayoutParams(
                dp(82), ViewGroup.LayoutParams.WRAP_CONTENT));

        ImageView kill = new ImageView(context);
        kill.setImageResource(R.drawable.trash);
        kill.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        kill.setPadding(dp(5), dp(5), dp(5), dp(5));
        kill.setColorFilter(KILL_COLOR);
        boolean self = app.packageName.equals(context.getPackageName());
        kill.setContentDescription(self ? "不能结束 OneStep 自身" : "结束 " + app.label);
        kill.setClickable(!self);
        kill.setFocusable(!self);
        if (self) {
            kill.setEnabled(false);
            kill.setAlpha(0.25f);
        } else {
            kill.setOnClickListener(v -> {
                kill.setEnabled(false);
                kill.setAlpha(0.4f);
                final int generation = pollGeneration;
                executor.execute(() -> {
                    try {
                        callbacks.runPrivilegedCommand(
                                "am force-stop " + callbacks.shellQuote(app.packageName),
                                "force-stop app from performance monitor "
                                        + app.packageName, true);
                    } catch (RuntimeException ignored) {
                    }
                    mainHandler.post(() -> {
                        if (visible && generation == pollGeneration) {
                            pollNow(generation);
                        }
                    });
                });
            });
        }
        row.addView(kill, new LinearLayout.LayoutParams(dp(32), dp(32)));
        return row;
    }

    private GradientDrawable roundedBackground(int color, int radius) {
        GradientDrawable background = new GradientDrawable();
        background.setShape(GradientDrawable.RECTANGLE);
        background.setColor(color);
        background.setCornerRadius(radius);
        return background;
    }

    private int dp(float value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
