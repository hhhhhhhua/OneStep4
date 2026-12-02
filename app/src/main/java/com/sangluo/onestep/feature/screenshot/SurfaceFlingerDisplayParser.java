package com.sangluo.onestep.feature.screenshot;

/**
 * Maps a logical display name to the SurfaceFlinger display token accepted by
 * {@code screencap -d}. Tokens are the numeric ids printed by
 * {@code dumpsys SurfaceFlinger --display-id}, not the logical display ids.
 */
public final class SurfaceFlingerDisplayParser {
    private SurfaceFlingerDisplayParser() {
    }

    /**
     * SurfaceFlinger token for a logical display id parsed from {@code cmd display get-displays},
     * whose DisplayInfo entries carry both {@code displayId} and the stable unique id.
     *
     * <p>External screens report an empty {@code displayName} in
     * {@code dumpsys SurfaceFlinger --display-id}, so the name lookup cannot find them.</p>
     */
    public static String tokenForDisplayId(String dump, int displayId) {
        if (dump == null || displayId < 0) {
            return null;
        }
        String header = "Display id " + displayId + ":";
        String marker = "uniqueId \"";
        for (String rawLine : dump.split("\n")) {
            String line = rawLine.trim();
            if (!line.startsWith(header)) {
                continue;
            }
            int markerIndex = line.indexOf(marker);
            if (markerIndex < 0) {
                return null;
            }
            int start = markerIndex + marker.length();
            int end = line.indexOf('"', start);
            if (end <= start) {
                return null;
            }
            return tokenForUniqueId(line.substring(start, end));
        }
        return null;
    }

    /**
     * SurfaceFlinger token carried by a {@code DisplayInfo.uniqueId} value.
     *
     * <p>Physical displays report {@code local:<token>}, and that token is exactly what
     * {@code screencap -d} expects. External screens frequently report an empty
     * {@code displayName} in the {@code dumpsys SurfaceFlinger --display-id} listing, so the
     * name lookup cannot find them; the unique id can.</p>
     */
    public static String tokenForUniqueId(String uniqueId) {
        if (uniqueId == null || !uniqueId.startsWith("local:")) {
            return null;
        }
        String token = uniqueId.substring("local:".length()).trim();
        if (token.isEmpty()) {
            return null;
        }
        for (int index = 0; index < token.length(); index++) {
            if (token.charAt(index) < '0' || token.charAt(index) > '9') {
                return null;
            }
        }
        return token;
    }

    /** SurfaceFlinger display token for {@code displayName}, or null when absent. */
    public static String tokenFor(String dump, String displayName) {
        if (dump == null || displayName == null || displayName.isEmpty()) {
            return null;
        }
        String needle = "displayName=\"" + displayName + "\"";
        String[] lines = dump.split("\n");
        for (String rawLine : lines) {
            String line = rawLine.trim();
            if (!line.startsWith("Display ") || !line.contains(needle)) {
                continue;
            }
            String[] parts = line.split("\\s+");
            if (parts.length >= 2 && !parts[1].isEmpty()) {
                return parts[1];
            }
        }
        return null;
    }
}
