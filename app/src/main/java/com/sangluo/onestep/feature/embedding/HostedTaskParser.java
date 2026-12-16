package com.sangluo.onestep.feature.embedding;

import java.util.ArrayList;
import java.util.List;

/** Parses `am stack list` output to locate an app task hosted on a display. */
public final class HostedTaskParser {
    private HostedTaskParser() {
    }

    public static int findHostedTaskId(String stackList, int targetDisplayId,
                                       String packageName) {
        if (stackList == null || packageName == null || packageName.isEmpty()) {
            return -1;
        }
        int rootDisplayId = -1;
        int fallbackTaskId = -1;
        String[] lines = stackList.split("\\n");
        for (String rawLine : lines) {
            String line = rawLine.trim();
            if (isDisplayContainerLine(line)) {
                rootDisplayId = parseIntAfter(line, "displayId=");
                continue;
            }
            if (rootDisplayId == targetDisplayId
                    && line.startsWith("taskId=")
                    && line.contains(packageName + "/")) {
                int taskId = parseIntAfter(line, "taskId=");
                if (line.contains("visible=true")) {
                    return taskId;
                }
                if (fallbackTaskId <= 0) {
                    fallbackTaskId = taskId;
                }
            }
        }
        return fallbackTaskId;
    }

    public static int findVisibleHostedTaskId(String stackList, int targetDisplayId,
                                              String packageName) {
        if (stackList == null || packageName == null || packageName.isEmpty()) {
            return -1;
        }
        int rootDisplayId = -1;
        String[] lines = stackList.split("\\n");
        for (String rawLine : lines) {
            String line = rawLine.trim();
            if (isDisplayContainerLine(line)) {
                rootDisplayId = parseIntAfter(line, "displayId=");
                continue;
            }
            if (rootDisplayId == targetDisplayId
                    && line.startsWith("taskId=")
                    && line.contains("visible=true")
                    && line.contains(packageName + "/")) {
                return parseIntAfter(line, "taskId=");
            }
        }
        return -1;
    }

    public static int findHostedTaskIdForComponent(String stackList, int targetDisplayId,
                                                   String packageName, String className) {
        if (stackList == null || packageName == null || packageName.isEmpty()
                || className == null || className.isEmpty()) {
            return -1;
        }
        String fullComponent = packageName + "/" + className;
        String shortComponent = className.startsWith(packageName + ".")
                ? packageName + "/." + className.substring(packageName.length() + 1)
                : fullComponent;
        int rootDisplayId = -1;
        int fallbackTaskId = -1;
        String[] lines = stackList.split("\\n");
        for (String rawLine : lines) {
            String line = rawLine.trim();
            if (isDisplayContainerLine(line)) {
                rootDisplayId = parseIntAfter(line, "displayId=");
                continue;
            }
            if (rootDisplayId != targetDisplayId || !line.startsWith("taskId=")
                    || (!line.contains(fullComponent) && !line.contains(shortComponent))) {
                continue;
            }
            int taskId = parseIntAfter(line, "taskId=");
            if (line.contains("visible=true")) {
                return taskId;
            }
            if (fallbackTaskId <= 0) {
                fallbackTaskId = taskId;
            }
        }
        return fallbackTaskId;
    }

    public static int findVisibleHostedTaskIdForComponent(
            String stackList, int targetDisplayId, String packageName, String className) {
        if (stackList == null || packageName == null || packageName.isEmpty()
                || className == null || className.isEmpty()) {
            return -1;
        }
        String fullComponent = packageName + "/" + className;
        String shortComponent = className.startsWith(packageName + ".")
                ? packageName + "/." + className.substring(packageName.length() + 1)
                : fullComponent;
        int rootDisplayId = -1;
        String[] lines = stackList.split("\\n");
        for (String rawLine : lines) {
            String line = rawLine.trim();
            if (isDisplayContainerLine(line)) {
                rootDisplayId = parseIntAfter(line, "displayId=");
                continue;
            }
            if (rootDisplayId == targetDisplayId && line.startsWith("taskId=")
                    && line.contains("visible=true")
                    && (line.contains(fullComponent) || line.contains(shortComponent))) {
                return parseIntAfter(line, "taskId=");
            }
        }
        return -1;
    }

    public static boolean containsTaskOnDisplay(String stackList, int targetDisplayId,
                                                int targetTaskId) {
        if (stackList == null || targetTaskId <= 0) {
            return false;
        }
        int rootDisplayId = -1;
        String[] lines = stackList.split("\\n");
        for (String rawLine : lines) {
            String line = rawLine.trim();
            if (isDisplayContainerLine(line)) {
                rootDisplayId = parseIntAfter(line, "displayId=");
                continue;
            }
            if (rootDisplayId == targetDisplayId
                    && line.startsWith("taskId=")
                    && parseIntAfter(line, "taskId=") == targetTaskId
                    && hasDisplayableTopActivity(line)) {
                return true;
            }
        }
        return false;
    }

    /**
     * True once the launch on {@code targetDisplayId} has moved past the initial
     * launcher activity (for example a shortcut splash that starts the real app).
     * Apps that start their next activity from a service/application context may
     * otherwise attribute that activity to another display owned by the same process.
     */
    public static boolean hasTaskBeyondComponent(String stackList, int targetDisplayId,
                                                 String packageName,
                                                 String initialComponent) {
        String normalizedInitial = normalizeComponent(initialComponent);
        if (stackList == null || packageName == null || packageName.isEmpty()
                || normalizedInitial.isEmpty()) {
            return false;
        }
        int rootDisplayId = -1;
        String[] lines = stackList.split("\n");
        for (String rawLine : lines) {
            String line = rawLine.trim();
            if (isDisplayContainerLine(line)) {
                rootDisplayId = parseIntAfter(line, "displayId=");
                continue;
            }
            if (rootDisplayId != targetDisplayId || !line.startsWith("taskId=")
                    || !hasDisplayableTopActivity(line)) {
                continue;
            }
            String top = normalizeComponent(parseTopActivity(line));
            if (top.startsWith(packageName + "/") && !normalizedInitial.equals(top)) {
                return true;
            }
        }
        return false;
    }

    /** One task of a package as reported by {@code am stack list}. */
    public static final class PackageTask {
        public final int taskId;
        public final int displayId;
        /** Fully-qualified normalized top component, e.g. {@code pkg/pkg.Activity}. */
        public final String topActivity;

        PackageTask(int taskId, int displayId, String topActivity) {
            this.taskId = taskId;
            this.displayId = displayId;
            this.topActivity = topActivity;
        }
    }

    /** Lists every task belonging to {@code packageName} with its current display. */
    public static List<PackageTask> findPackageTasks(String stackList, String packageName) {
        List<PackageTask> result = new ArrayList<>();
        if (stackList == null || packageName == null || packageName.isEmpty()) {
            return result;
        }
        int rootDisplayId = -1;
        String[] lines = stackList.split("\n");
        for (String rawLine : lines) {
            String line = rawLine.trim();
            if (isDisplayContainerLine(line)) {
                rootDisplayId = parseIntAfter(line, "displayId=");
                continue;
            }
            if (rootDisplayId < 0 || !line.startsWith("taskId=")
                    || !hasDisplayableTopActivity(line)) {
                continue;
            }
            int colon = line.indexOf(':', "taskId=".length());
            if (colon <= "taskId=".length()) {
                continue;
            }
            String baseComponent = line.substring(colon + 1).trim();
            if (!baseComponent.startsWith(packageName + "/")) {
                continue;
            }
            int taskId = parseIntAfter(line, "taskId=");
            String top = normalizeComponent(parseTopActivity(line));
            if (taskId > 0 && !top.isEmpty()) {
                result.add(new PackageTask(taskId, rootDisplayId, top));
            }
        }
        return result;
    }

    public static String normalizeComponent(String component) {
        if (component == null) {
            return "";
        }
        String value = component.trim();
        int slash = value.indexOf('/');
        if (slash <= 0 || slash + 1 >= value.length()) {
            return value;
        }
        String packageName = value.substring(0, slash);
        String className = value.substring(slash + 1);
        if (className.startsWith(".")) {
            className = packageName + className;
        } else if (!className.contains(".")) {
            className = packageName + "." + className;
        }
        return packageName + "/" + className;
    }

    public static String findVisibleTopActivity(
            String stackList, int targetDisplayId, String packageName) {
        if (stackList == null || packageName == null || packageName.isEmpty()) {
            return "";
        }
        int rootDisplayId = -1;
        String[] lines = stackList.split("\n");
        for (String rawLine : lines) {
            String line = rawLine.trim();
            if (isDisplayContainerLine(line)) {
                rootDisplayId = parseIntAfter(line, "displayId=");
                continue;
            }
            if (rootDisplayId != targetDisplayId || !line.startsWith("taskId=")
                    || !line.contains("visible=true")) {
                continue;
            }
            String component = parseTopActivity(line);
            if (component.startsWith(packageName + "/")) {
                return component;
            }
        }
        return "";
    }

    /**
     * Component of the topmost visible activity on {@code targetDisplayId}, regardless of
     * package, or {@code ""} when the display has no visible task. The stack listing prints
     * a display's tasks from top to bottom, so the first visible entry is the top app.
     */
    public static String findTopVisibleActivity(String stackList, int targetDisplayId) {
        if (stackList == null) {
            return "";
        }
        int rootDisplayId = -1;
        String[] lines = stackList.split("\\n");
        for (String rawLine : lines) {
            String line = rawLine.trim();
            if (isDisplayContainerLine(line)) {
                rootDisplayId = parseIntAfter(line, "displayId=");
                continue;
            }
            if (rootDisplayId != targetDisplayId || !line.startsWith("taskId=")
                    || !line.contains("visible=true")
                    || !hasDisplayableTopActivity(line)) {
                continue;
            }
            String component = parseTopActivity(line);
            if (!component.isEmpty()) {
                return component;
            }
        }
        return "";
    }

    private static String parseTopActivity(String taskLine) {
        int marker = taskLine.indexOf("topActivity=");
        if (marker < 0) {
            return "";
        }
        int start = marker + "topActivity=".length();
        String prefix = "ComponentInfo{";
        if (taskLine.startsWith(prefix, start)) {
            start += prefix.length();
            int end = taskLine.indexOf('}', start);
            return end > start ? taskLine.substring(start, end) : "";
        }
        int end = start;
        while (end < taskLine.length()
                && !Character.isWhitespace(taskLine.charAt(end))) {
            end++;
        }
        return end > start ? taskLine.substring(start, end) : "";
    }

    private static boolean hasDisplayableTopActivity(String taskLine) {
        int marker = taskLine.indexOf("topActivity=");
        if (marker < 0) {
            // Older Android releases print the component directly on the task line.
            return taskLine.contains("/");
        }
        String value = taskLine.substring(marker + "topActivity=".length()).trim();
        return !value.isEmpty()
                && !value.startsWith("null")
                && !value.startsWith("unknown");
    }

    private static boolean isDisplayContainerLine(String line) {
        return line.startsWith("RootTask id=") || line.startsWith("Stack id=");
    }

    public static int findTaskActivityCount(String activitiesDump, int targetTaskId) {
        if (activitiesDump == null || targetTaskId <= 0) {
            return -1;
        }
        String[] lines = activitiesDump.split("\\n");
        for (String rawLine : lines) {
            String line = rawLine.trim();
            if (!line.contains("Task{")
                    || parseIntAfter(line, "#") != targetTaskId) {
                continue;
            }
            int size = parseIntAfter(line, "sz=");
            if (size >= 0) {
                return size;
            }
        }
        return -1;
    }

    static int parseIntAfter(String text, String marker) {
        int start = text.indexOf(marker);
        if (start < 0) {
            return -1;
        }
        start += marker.length();
        int end = start;
        while (end < text.length() && Character.isDigit(text.charAt(end))) {
            end++;
        }
        if (end == start) {
            return -1;
        }
        try {
            return Integer.parseInt(text.substring(start, end));
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
