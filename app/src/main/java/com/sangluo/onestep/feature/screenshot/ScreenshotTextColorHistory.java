package com.sangluo.onestep.feature.screenshot;

import java.util.ArrayList;
import java.util.List;

/**
 * Recently used text colours for the screenshot editor. The newest colour is first;
 * colours are opaque and de-duplicated, and the list is capped so it fits one row.
 */
public final class ScreenshotTextColorHistory {
    public static final int MAX_RECENT_COLORS = 8;

    private ScreenshotTextColorHistory() {
    }

    /** Moves {@code color} to the front, dropping duplicates and older entries. */
    public static List<Integer> push(List<Integer> history, int color, int limit) {
        int opaque = color | 0xff000000;
        int max = Math.max(1, limit);
        List<Integer> result = new ArrayList<>();
        result.add(opaque);
        if (history == null) {
            return result;
        }
        for (Integer existing : history) {
            if (existing == null) {
                continue;
            }
            int value = existing | 0xff000000;
            if (value != opaque && !result.contains(value) && result.size() < max) {
                result.add(value);
            }
        }
        return result;
    }

    /** Comma-separated ARGB integers, the format stored in preferences. */
    public static String encode(List<Integer> colors) {
        if (colors == null || colors.isEmpty()) {
            return "";
        }
        StringBuilder builder = new StringBuilder();
        for (Integer color : colors) {
            if (color == null) {
                continue;
            }
            if (builder.length() > 0) {
                builder.append(',');
            }
            builder.append(color | 0xff000000);
        }
        return builder.toString();
    }

    /** Parses {@link #encode(List)} output, skipping malformed entries. */
    public static List<Integer> decode(String raw, int limit) {
        List<Integer> result = new ArrayList<>();
        if (raw == null || raw.isEmpty()) {
            return result;
        }
        int max = Math.max(1, limit);
        for (String part : raw.split(",")) {
            if (result.size() >= max) {
                break;
            }
            try {
                int color = Integer.parseInt(part.trim()) | 0xff000000;
                if (!result.contains(color)) {
                    result.add(color);
                }
            } catch (NumberFormatException ignored) {
                // Skip corrupted preference entries instead of failing the editor.
            }
        }
        return result;
    }
}
