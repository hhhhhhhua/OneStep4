package com.sangluo.onestep.ui.window;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class WindowLayoutCalculatorTest {
    private static final float PORTRAIT_ASPECT = 1080f / 2400f;

    @Test
    public void computesHowManyNativeAspectPreviewsFitTheRail() {
        // 1080x2400 display: content height 1800, main pane 810 wide, rail 268 wide.
        // Each preview is 268x596, so three previews fit completely.
        assertEquals(3, WindowLayoutCalculator.calculateSideSlotCount(
                1080, 2400, 600, false, PORTRAIT_ASPECT, 2, 6, 7));
    }

    @Test
    public void capsCountAtConfiguredMaximumWhenMoreFit() {
        // Shorter top chrome leaves a narrower rail, so six previews fit when six is the cap.
        assertEquals(6, WindowLayoutCalculator.calculateSideSlotCount(
                1080, 2400, 300, false, PORTRAIT_ASPECT, 2, 6, 7));
    }

    @Test
    public void usesEveryFittingPreviewWhenTheCapIsRaised() {
        // A short top chrome shrinks the previews, so many more than six fit the rail.
        int count = WindowLayoutCalculator.calculateSideSlotCount(
                1080, 2400, 234, false, PORTRAIT_ASPECT, 2, 12, 13);
        assertEquals(9, count);
    }

    @Test
    public void neverExceedsAvailableSideSlots() {
        int count = WindowLayoutCalculator.calculateSideSlotCount(
                1080, 2400, 300, false, PORTRAIT_ASPECT, 2, 6, 4);
        assertEquals(4, count);
    }

    @Test
    public void verticalLayoutUsesAvailableSideSlots() {
        assertEquals(5, WindowLayoutCalculator.calculateSideSlotCount(
                1080, 2400, 300, true, PORTRAIT_ASPECT, 2, 6, 5));
    }

    @Test
    public void alwaysFitsAtLeastOneSlotForValidWorkspace() {
        for (int chrome = 0; chrome < 2400; chrome += 150) {
            int count = WindowLayoutCalculator.calculateSideSlotCount(
                    1080, 2400, chrome, false, PORTRAIT_ASPECT, 2, 6, 7);
            assertTrue("chrome=" + chrome, count >= 1);
            assertTrue("chrome=" + chrome, count <= 6);
        }
    }

    @Test
    public void ignoresInvalidWorkspace() {
        assertEquals(0, WindowLayoutCalculator.calculateSideSlotCount(
                0, 2400, 300, false, PORTRAIT_ASPECT, 2, 6, 7));
        assertEquals(0, WindowLayoutCalculator.calculateSideSlotCount(
                1080, 2400, 300, false, PORTRAIT_ASPECT, 2, 6, 0));
    }
}
