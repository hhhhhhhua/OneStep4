package com.sangluo.onestep.feature.audio;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Recovers the real hardware address of each audio output from
 * {@code dumpsys media.audio_policy}.
 *
 * <p>{@link android.media.AudioDeviceInfo#getAddress()} is redacted for Bluetooth devices
 * unless the app holds {@code BLUETOOTH_CONNECT}; without the address
 * {@code cmd audio set-preferred-output-device} can only target a device type, and the
 * system then picks whichever device of that type is active. The audio policy dump is
 * readable through the privileged shell and lists the same port ids that
 * {@code AudioDeviceInfo.getId()} returns, together with their unredacted addresses.</p>
 */
final class AudioOutputAddressParser {
    /**
     * Matches a dumped output port line, for example:
     * {@code 1. Port ID: 577; "bt_a2dp_out"; {AUDIO_DEVICE_OUT_BLUETOOTH_A2DP, @:18:AA:0F:B8:A9:03}}
     */
    private static final Pattern PORT_ADDRESS = Pattern.compile(
            "Port ID:\\s*(\\d+);[^\\n]*?@:((?:[0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2})");

    private AudioOutputAddressParser() {
    }

    /** Port id to uppercase hardware address; empty when the dump is unavailable. */
    static Map<Integer, String> parse(String dump) {
        if (dump == null || dump.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Integer, String> addresses = new LinkedHashMap<>();
        Matcher matcher = PORT_ADDRESS.matcher(dump);
        while (matcher.find()) {
            try {
                addresses.put(Integer.parseInt(matcher.group(1)),
                        matcher.group(2).toUpperCase(Locale.US));
            } catch (NumberFormatException ignored) {
                // Not a usable port line.
            }
        }
        return addresses;
    }

    static String dumpCommand() {
        return "dumpsys media.audio_policy";
    }
}
