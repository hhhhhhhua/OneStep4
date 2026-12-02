package com.sangluo.onestep.feature.screenshot;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class ScreenshotTextColorHistoryTest {
    @Test
    public void newestColorMovesToTheFrontWithoutDuplicates() {
        List<Integer> history = new ArrayList<>(Arrays.asList(0xffff0000, 0xff00ff00));

        List<Integer> updated = ScreenshotTextColorHistory.push(history, 0xff00ff00, 8);

        assertEquals(Arrays.asList(0xff00ff00, 0xffff0000), updated);
    }

    @Test
    public void pushForcesOpaqueColorsAndCapsTheList() {
        List<Integer> updated = ScreenshotTextColorHistory.push(null, 0x00123456, 2);
        updated = ScreenshotTextColorHistory.push(updated, 0xff111111, 2);
        updated = ScreenshotTextColorHistory.push(updated, 0xff222222, 2);

        assertEquals(Arrays.asList(0xff222222, 0xff111111), updated);
    }

    @Test
    public void encodeDecodeRoundTrips() {
        List<Integer> colors = Arrays.asList(0xffffffff, 0xff123456);

        List<Integer> decoded = ScreenshotTextColorHistory.decode(
                ScreenshotTextColorHistory.encode(colors), 8);

        assertEquals(colors, decoded);
    }

    @Test
    public void decodeIgnoresGarbageAndLimitsSize() {
        assertEquals(new ArrayList<Integer>(),
                ScreenshotTextColorHistory.decode("abc,,", 8));
        assertEquals(Arrays.asList(0xff000001, 0xff000002),
                ScreenshotTextColorHistory.decode("1,2,3", 2));
        assertTrue(ScreenshotTextColorHistory.decode(null, 8).isEmpty());
    }
}
