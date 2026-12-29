package com.sangluo.onestep.feature.tasks;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Extracts the activities that are still present in the system's activity history.
 *
 * <p>{@code dumpsys activity activities} prints one {@code ActivityRecord{...}} header for
 * every live activity record, grouped under {@code Display #N} sections. The record text
 * carries the owning package, activity class and task id in the form
 * {@code u0 com.example/.MainActivity t123}, and the order of the dump (topmost task
 * first) is preserved.</p>
 */
public final class RunningActivityCatalog {
    private static final Pattern DISPLAY_HEADER = Pattern.compile("Display #(\\d+)");
    private static final Pattern ACTIVITY_RECORD = Pattern.compile(
            "ActivityRecord\\{[^{}]*\\su(\\d+)\\s+([^\\s}/]+)/([^\\s}]+)\\s+t(\\d+)");

    private RunningActivityCatalog() {
    }

    public static final class ActivityEntry {
        public final String packageName;
        public final String className;
        public final int taskId;
        public final int displayId;

        public ActivityEntry(String packageName, String className) {
            this(packageName, className, -1, 0);
        }

        public ActivityEntry(String packageName, String className, int taskId, int displayId) {
            this.packageName = packageName == null ? "" : packageName;
            this.className = className == null ? "" : className;
            this.taskId = taskId;
            this.displayId = displayId;
        }

        public String componentKey() {
            return packageName + "/" + className;
        }
    }

    /** All live activity records in dump order, without duplicate components. */
    public static List<ActivityEntry> activitiesFromDump(String dump) {
        List<ActivityEntry> result = new ArrayList<>();
        if (dump == null || dump.isEmpty()) {
            return result;
        }
        Set<String> seen = new LinkedHashSet<>();
        int currentDisplayId = 0;
        for (String rawLine : dump.split("\n")) {
            Matcher displayMatcher = DISPLAY_HEADER.matcher(rawLine);
            if (displayMatcher.find()) {
                currentDisplayId = parseDisplayId(displayMatcher.group(1));
            }
            Matcher matcher = ACTIVITY_RECORD.matcher(rawLine);
            while (matcher.find()) {
                String packageName = matcher.group(2);
                String className = resolveClassName(packageName, matcher.group(3));
                int taskId = parseTaskId(matcher.group(4));
                if (packageName.isEmpty() || className.isEmpty()) {
                    continue;
                }
                ActivityEntry entry = new ActivityEntry(
                        packageName, className, taskId, currentDisplayId);
                if (seen.add(entry.componentKey())) {
                    result.add(entry);
                }
            }
        }
        return result;
    }

    /** Live activities grouped by owning package, each group in dump order. */
    public static Map<String, List<ActivityEntry>> activitiesByPackage(String dump) {
        List<ActivityEntry> activities = activitiesFromDump(dump);
        if (activities.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<String, List<ActivityEntry>> grouped = new LinkedHashMap<>();
        for (ActivityEntry activity : activities) {
            List<ActivityEntry> list = grouped.get(activity.packageName);
            if (list == null) {
                list = new ArrayList<>();
                grouped.put(activity.packageName, list);
            }
            list.add(activity);
        }
        return grouped;
    }

    private static int parseDisplayId(String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static int parseTaskId(String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static String resolveClassName(String packageName, String rawClassName) {
        String className = rawClassName.trim();
        if (className.isEmpty()) {
            return "";
        }
        if (className.charAt(0) == '.') {
            return packageName + className;
        }
        if (className.indexOf('.') < 0) {
            return packageName + "." + className;
        }
        return className;
    }
}
