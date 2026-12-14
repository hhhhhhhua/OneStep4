package com.sangluo.onestep.ui.virtualwindow;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class VirtualWindowGeometryPolicyTest {
    private static final float DELTA = 0.001f;

    private static float ratioOf(VirtualWindowBounds bounds) {
        return bounds.width() / (float) bounds.height();
    }

    @Test
    public void aspectRatiosFollowTheMenuEntryAndOrientation() {
        assertEquals(0f, VirtualWindowGeometryPolicy.aspectRatio(
                VirtualWindowState.ASPECT_FREE, true), DELTA);
        assertEquals(16f / 9f, VirtualWindowGeometryPolicy.aspectRatio(
                VirtualWindowState.ASPECT_16_9, true), DELTA);
        assertEquals(9f / 16f, VirtualWindowGeometryPolicy.aspectRatio(
                VirtualWindowState.ASPECT_16_9, false), DELTA);
        assertEquals(4f / 3f, VirtualWindowGeometryPolicy.aspectRatio(
                VirtualWindowState.ASPECT_4_3, true), DELTA);
        assertEquals(16f / 10f, VirtualWindowGeometryPolicy.aspectRatio(
                VirtualWindowState.ASPECT_16_10, true), DELTA);
    }

    @Test
    public void clampKeepsTheWindowInsideTheArea() {
        VirtualWindowBounds clamped = VirtualWindowGeometryPolicy.clampToArea(
                new VirtualWindowBounds(900, -40, 1500, 900), 1000, 800, 200, 150);

        assertEquals(600, clamped.width());
        assertEquals(800, clamped.height());
        assertTrue(clamped.left >= 0);
        assertTrue(clamped.top >= 0);
        assertTrue(clamped.right <= 1000);
        assertTrue(clamped.bottom <= 800);
    }

    @Test
    public void clampShrinksAnOversizedWindow() {
        VirtualWindowBounds clamped = VirtualWindowGeometryPolicy.clampToArea(
                new VirtualWindowBounds(0, 0, 3000, 2000), 1200, 900, 200, 150);

        assertEquals(1200, clamped.width());
        assertEquals(900, clamped.height());
    }

    @Test
    public void constrainPositionMovesWithoutResizing() {
        VirtualWindowBounds moved = VirtualWindowGeometryPolicy.constrainPosition(
                new VirtualWindowBounds(-50, 900, 450, 1400), 1000, 1000);

        assertEquals(500, moved.width());
        assertEquals(500, moved.height());
        assertEquals(0, moved.left);
        assertEquals(500, moved.top);
    }

    @Test
    public void applyAspectKeepsTheLockedRatio() {
        VirtualWindowBounds resized = VirtualWindowGeometryPolicy.applyAspect(
                new VirtualWindowBounds(100, 100, 1100, 700),
                16f / 9f, true, 2000, 1600, 200, 150);

        assertEquals(16f / 9f, ratioOf(resized), 0.01f);
        assertEquals(100, resized.left);
        assertEquals(100, resized.top);
    }

    @Test
    public void applyAspectShrinksToFitTheArea() {
        VirtualWindowBounds resized = VirtualWindowGeometryPolicy.applyAspect(
                new VirtualWindowBounds(500, 400, 1500, 1400),
                16f / 9f, true, 1000, 800, 100, 100);

        assertTrue(resized.right <= 1000);
        assertTrue(resized.bottom <= 800);
        assertTrue(resized.width() >= 1);
        assertTrue(resized.height() >= 1);
    }

    @Test
    public void resizeFromRightHonoursTheLockedAspect() {
        VirtualWindowBounds resized = VirtualWindowGeometryPolicy.resizeBy(
                VirtualWindowGeometryPolicy.HANDLE_RIGHT,
                new VirtualWindowBounds(100, 100, 900, 600),
                200, 0, 4f / 3f, 2000, 1600, 200, 150);

        assertEquals(1000, resized.width());
        assertEquals(4f / 3f, ratioOf(resized), 0.01f);
    }

    @Test
    public void resizeEnforcesTheMinimumSize() {
        VirtualWindowBounds resized = VirtualWindowGeometryPolicy.resizeBy(
                VirtualWindowGeometryPolicy.HANDLE_BOTTOM_RIGHT,
                new VirtualWindowBounds(0, 0, 800, 600),
                -1000, -1000, 0f, 2000, 1600, 320, 240);

        assertEquals(320, resized.width());
        assertEquals(240, resized.height());
    }

    @Test
    public void resizeFromBottomAppliesTheAspectToTheWidth() {
        VirtualWindowBounds resized = VirtualWindowGeometryPolicy.resizeBy(
                VirtualWindowGeometryPolicy.HANDLE_BOTTOM,
                new VirtualWindowBounds(50, 50, 850, 650),
                0, 250, 16f / 9f, 2000, 1600, 200, 150);

        assertEquals(850, resized.height());
        assertEquals(16f / 9f, ratioOf(resized), 0.01f);
    }

    @Test
    public void resizeFromTopLeftKeepsTheOppositeCornerAnchored() {
        VirtualWindowBounds resized = VirtualWindowGeometryPolicy.resizeBy(
                VirtualWindowGeometryPolicy.HANDLE_TOP_LEFT,
                new VirtualWindowBounds(400, 300, 1200, 900),
                -100, -50, 0f, 2000, 1600, 200, 150);

        assertEquals(1200, resized.right);
        assertEquals(900, resized.bottom);
        assertEquals(900, resized.width());
        assertEquals(650, resized.height());
        assertEquals(300, resized.left);
        assertEquals(250, resized.top);
    }

    @Test
    public void resizeFromTopRightHonoursTheLockedAspect() {
        VirtualWindowBounds resized = VirtualWindowGeometryPolicy.resizeBy(
                VirtualWindowGeometryPolicy.HANDLE_TOP_RIGHT,
                new VirtualWindowBounds(100, 100, 900, 700),
                200, 0, 16f / 9f, 2000, 1600, 200, 150);

        assertEquals(16f / 9f, ratioOf(resized), 0.01f);
        assertEquals(100, resized.left);
        assertEquals(700, resized.bottom);
    }

    @Test
    public void resizeFromBottomLeftKeepsTheTopRightCornerAnchored() {
        VirtualWindowBounds resized = VirtualWindowGeometryPolicy.resizeBy(
                VirtualWindowGeometryPolicy.HANDLE_BOTTOM_LEFT,
                new VirtualWindowBounds(400, 300, 1200, 900),
                -100, 50, 0f, 2000, 1600, 200, 150);

        assertEquals(1200, resized.right);
        assertEquals(300, resized.top);
        assertEquals(900, resized.width());
        assertEquals(650, resized.height());
    }

    @Test
    public void maximizeWithFreeAspectFillsTheWholeArea() {
        VirtualWindowBounds maximized =
                VirtualWindowGeometryPolicy.maximize(2000, 1200, 0, 0f);
        assertEquals(0, maximized.left);
        assertEquals(0, maximized.top);
        assertEquals(2000, maximized.right);
        assertEquals(1200, maximized.bottom);
    }

    @Test
    public void maximizeKeepsLandscapeAspectFlushWithTheScreenWidth() {
        VirtualWindowBounds maximized = VirtualWindowGeometryPolicy.maximize(
                2560, 1600, 0, 16f / 9f);
        assertEquals(0, maximized.left);
        assertEquals(2560, maximized.right);
        assertEquals(1440, maximized.height());
        assertEquals(80, maximized.top);
        assertEquals(1520, maximized.bottom);
    }

    @Test
    public void maximizeKeepsPortraitAspectFlushWithTheScreenHeight() {
        VirtualWindowBounds maximized = VirtualWindowGeometryPolicy.maximize(
                2560, 1600, 0, 9f / 16f);
        assertEquals(0, maximized.top);
        assertEquals(1600, maximized.bottom);
        assertEquals(900, maximized.width());
        assertEquals(830, maximized.left);
    }

    @Test
    public void maximizeFillsTheAreaWithAnInset() {
        VirtualWindowBounds maximized = VirtualWindowGeometryPolicy.maximize(2000, 1200, 20);

        assertEquals(20, maximized.left);
        assertEquals(20, maximized.top);
        assertEquals(1980, maximized.right);
        assertEquals(1180, maximized.bottom);
    }

    @Test
    public void nearestEdgeFollowsTheWindowCentre() {
        assertEquals(VirtualWindowGeometryPolicy.EDGE_LEFT,
                VirtualWindowGeometryPolicy.nearestEdge(
                        new VirtualWindowBounds(0, 100, 400, 500), 1000));
        assertEquals(VirtualWindowGeometryPolicy.EDGE_RIGHT,
                VirtualWindowGeometryPolicy.nearestEdge(
                        new VirtualWindowBounds(700, 100, 1100, 500), 1000));
    }

    @Test
    public void chipDocksToTheRequestedEdgeAndStaysOnScreen() {
        VirtualWindowBounds chip = VirtualWindowGeometryPolicy.minimizedUnitBounds(
                VirtualWindowGeometryPolicy.EDGE_RIGHT, -1f, 500, 72, 72, 1000, 800, 8);

        assertEquals(72, chip.width());
        assertEquals(72, chip.height());
        assertEquals(1000 - 72 - 8, chip.left);
        assertEquals(500 - 36, chip.top);

        VirtualWindowBounds clamped = VirtualWindowGeometryPolicy.minimizedUnitBounds(
                VirtualWindowGeometryPolicy.EDGE_LEFT, -1f, -100, 72, 72, 1000, 800, 8);
        assertEquals(8, clamped.left);
        assertEquals(8, clamped.top);
    }

    @Test
    public void chipFollowsTheDragRatioAcrossTheScreen() {
        VirtualWindowBounds left = VirtualWindowGeometryPolicy.minimizedUnitBounds(
                VirtualWindowGeometryPolicy.EDGE_LEFT, 0.25f, 400, 72, 72, 1000, 800, 8);
        assertEquals(250 - 36, left.left);

        VirtualWindowBounds right = VirtualWindowGeometryPolicy.minimizedUnitBounds(
                VirtualWindowGeometryPolicy.EDGE_LEFT, 1f, 400, 72, 72, 1000, 800, 8);
        assertEquals(1000 - 72 - 8, right.left);
    }

    @Test
    public void rotateSwapsWidthAndHeightAroundTheCentre() {
        VirtualWindowBounds rotated = VirtualWindowGeometryPolicy.rotate(
                new VirtualWindowBounds(100, 200, 500, 400), 1000, 800, 1, 1);

        assertEquals(200, rotated.width());
        assertEquals(400, rotated.height());
        assertEquals(300, rotated.centerX());
        assertEquals(300, rotated.centerY());
        assertEquals(200, rotated.left);
        assertEquals(100, rotated.top);
    }

    @Test
    public void rotateScalesDownProportionallyWhenTheSwappedSizeDoesNotFit() {
        // 900x300 becomes 300x900, taller than the 600px area: scale by 2/3.
        VirtualWindowBounds rotated = VirtualWindowGeometryPolicy.rotate(
                new VirtualWindowBounds(50, 100, 950, 400), 1000, 600, 1, 1);

        assertEquals(200, rotated.width());
        assertEquals(600, rotated.height());
        assertEquals(0, rotated.top);
        assertEquals(600, rotated.bottom);
        assertTrue(rotated.left >= 0);
        assertTrue(rotated.right <= 1000);
    }

    @Test
    public void rotateGrowsEvenlyWhenTheSwappedSizeIsBelowTheMinimum() {
        // A 200x120 window swaps to 120x200, narrower than the 150px minimum width.
        VirtualWindowBounds rotated = VirtualWindowGeometryPolicy.rotate(
                new VirtualWindowBounds(100, 100, 300, 220), 1000, 800, 150, 100);

        assertEquals(150, rotated.width());
        assertEquals(250, rotated.height());
        assertEquals(0.6f, ratioOf(rotated), 0.01f);
    }

    @Test
    public void stateLabelMatchesTheSelectedAspect() {
        VirtualWindowState state = new VirtualWindowState();
        assertEquals("自由", state.aspectLabel());

        state.aspectIndex = VirtualWindowState.ASPECT_16_9;
        state.landscape = false;
        assertEquals("9:16", state.aspectLabel());

        state.landscape = true;
        assertEquals("16:9", state.aspectLabel());
    }
}
