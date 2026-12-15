package com.sangluo.onestep.feature.layout;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;

public class EfficientLayoutGeometryTest {
    @Test
    public void fitCentresCanvasAndKeepsAspect() {
        EfficientLayoutGeometry.Fit fit = EfficientLayoutGeometry.fit(1000, 2000, 500, 2000);
        assertEquals(0.5f, fit.scale, 0.0001f);
        assertEquals(500, fit.canvasWidth);
        assertEquals(1000, fit.canvasHeight);
        assertEquals(0f, fit.offsetX, 0.0001f);
        assertEquals(500f, fit.offsetY, 0.0001f);
    }

    @Test
    public void sameResolutionKeepsSavedRectangles() {
        EfficientLayout layout = EfficientLayout.create(1080, 2400);
        layout.apps.add(window("a", 100, 200, 500, 600));
        List<EfficientLayoutGeometry.Rect> rects =
                EfficientLayoutGeometry.windowsForResolution(layout, 1080, 2400);
        assertEquals(1, rects.size());
        assertEquals(new EfficientLayoutGeometry.Rect(100, 200, 600, 800).toString(),
                rects.get(0).toString());
        assertTrue(EfficientLayoutGeometry.matchesResolution(layout, 1080, 2400));
    }

    @Test
    public void differentResolutionScalesWholeArrangement() {
        EfficientLayout layout = EfficientLayout.create(1000, 2000);
        layout.apps.add(window("a", 100, 200, 500, 600));
        // Target height is the limiting side: scale 0.5, canvas 500x1000, centred in 1200.
        List<EfficientLayoutGeometry.Rect> rects =
                EfficientLayoutGeometry.windowsForResolution(layout, 1200, 1000);
        assertEquals(1, rects.size());
        EfficientLayoutGeometry.Rect rect = rects.get(0);
        assertEquals(400, rect.left);
        assertEquals(100, rect.top);
        assertEquals(250, rect.width());
        assertEquals(300, rect.height());
        assertFalse(EfficientLayoutGeometry.matchesResolution(layout, 1200, 1000));
    }

    @Test
    public void defaultWindowStaysInsideCanvas() {
        EfficientLayoutGeometry.Rect rect =
                EfficientLayoutGeometry.defaultWindowBounds(1080, 2400, 5);
        assertTrue(rect.left >= 0);
        assertTrue(rect.top >= 0);
        assertTrue(rect.right <= 1080);
        assertTrue(rect.bottom <= 2400);
        assertTrue(rect.width() > 0);
        assertTrue(rect.height() > 0);
    }

    @Test
    public void moveAndResizeClampToCanvas() {
        EfficientLayoutGeometry.Rect moved =
                EfficientLayoutGeometry.move(-40, -50, 500, 600, 1080, 2400);
        assertEquals(0, moved.left);
        assertEquals(0, moved.top);
        assertEquals(500, moved.width());
        assertEquals(600, moved.height());

        EfficientLayoutGeometry.Rect resized =
                EfficientLayoutGeometry.resize(900, 2200, 500, 600, 1080, 2400);
        assertEquals(900, resized.left);
        assertEquals(2200, resized.top);
        assertEquals(180, resized.width());
        assertEquals(200, resized.height());
    }

    @Test
    public void placedWindowsDoNotOverlapEachOther() {
        java.util.List<EfficientLayoutGeometry.Rect> occupied = new java.util.ArrayList<>();
        for (int index = 0; index < 6; index++) {
            EfficientLayoutGeometry.Rect rect =
                    EfficientLayoutGeometry.placeWithoutOverlap(1080, 2400, occupied);
            assertTrue("placement " + index + " must fit", rect != null);
            assertTrue(rect.left >= 0 && rect.top >= 0);
            assertTrue(rect.right <= 1080 && rect.bottom <= 2400);
            for (EfficientLayoutGeometry.Rect other : occupied) {
                boolean overlap = rect.left < other.right && rect.right > other.left
                        && rect.top < other.bottom && rect.bottom > other.top;
                assertFalse("placement " + index + " overlaps an existing window", overlap);
            }
            occupied.add(rect);
        }
    }

    @Test
    public void placementAvoidsOccupiedCentre() {
        EfficientLayoutGeometry.Rect existing =
                new EfficientLayoutGeometry.Rect(227, 644, 852, 1755);
        java.util.List<EfficientLayoutGeometry.Rect> occupied = new java.util.ArrayList<>();
        occupied.add(existing);
        EfficientLayoutGeometry.Rect rect =
                EfficientLayoutGeometry.placeWithoutOverlap(1080, 2400, occupied);
        assertTrue(rect != null);
        boolean overlap = rect.left < existing.right && rect.right > existing.left
                && rect.top < existing.bottom && rect.bottom > existing.top;
        assertFalse(overlap);
        assertTrue(rect.width() >= EfficientLayoutGeometry.MIN_WINDOW_WIDTH_PX);
        assertTrue(rect.height() >= EfficientLayoutGeometry.MIN_WINDOW_HEIGHT_PX);
    }

    @Test
    public void maximizedWindowOpensAcrossTheWholeCanvas() {
        EfficientLayout layout = EfficientLayout.create(1080, 2400);
        EfficientLayout.AppWindow maximized = window("a", 100, 200, 500, 600);
        maximized.maximized = true;
        layout.apps.add(maximized);
        List<EfficientLayoutGeometry.Rect> same =
                EfficientLayoutGeometry.windowsForResolution(layout, 1080, 2400);
        assertEquals(1, same.size());
        assertEquals("[0,0,1080,2400]", same.get(0).toString());

        // On a differently shaped display the maximized app fills the fitted canvas.
        EfficientLayoutGeometry.Fit fit = EfficientLayoutGeometry.fit(1080, 2400, 800, 2400);
        List<EfficientLayoutGeometry.Rect> scaled =
                EfficientLayoutGeometry.windowsForResolution(layout, 800, 2400);
        assertEquals(1, scaled.size());
        assertEquals(Math.round(fit.offsetX), scaled.get(0).left);
        assertEquals(Math.round(fit.offsetY), scaled.get(0).top);
        assertEquals(fit.canvasWidth, scaled.get(0).width());
        assertEquals(fit.canvasHeight, scaled.get(0).height());
    }

    @Test
    public void restoreRectMapsSavedConfigIndependentlyOfMaximize() {
        EfficientLayout layout = EfficientLayout.create(1000, 2000);
        EfficientLayout.AppWindow normal = window("a", 100, 200, 500, 600);
        EfficientLayout.AppWindow full = window("b", 40, 80, 300, 400);
        full.maximized = true;
        layout.apps.add(normal);
        layout.apps.add(full);

        EfficientLayoutGeometry.Rect canvas =
                EfficientLayoutGeometry.canvasRect(layout, 1200, 1000);
        assertEquals("[350,0,850,1000]", canvas.toString());
        assertEquals("[400,100,650,400]",
                EfficientLayoutGeometry.restoreRect(layout, normal, 1200, 1000).toString());
        // Restoring the saved fullscreen window returns to the rect saved in the layout,
        // not to the full canvas it currently occupies when opened.
        assertEquals("[370,40,520,240]",
                EfficientLayoutGeometry.restoreRect(layout, full, 1200, 1000).toString());

        List<EfficientLayoutGeometry.Rect> opened =
                EfficientLayoutGeometry.windowsForResolution(layout, 1200, 1000);
        assertEquals("[400,100,650,400]", opened.get(0).toString());
        assertEquals("[350,0,850,1000]", opened.get(1).toString());
    }

    @Test
    public void copyKeepsEmptySlotsPinAndMaximizedFlags() {
        EfficientLayout layout = EfficientLayout.create(1080, 2400);
        EfficientLayout.AppWindow item = window("a", 100, 200, 500, 600);
        item.pinned = true;
        item.maximized = true;
        layout.apps.add(item);
        EfficientLayout.EmptySlot slot = new EfficientLayout.EmptySlot();
        slot.x = 10;
        slot.y = 20;
        slot.width = 300;
        slot.height = 400;
        layout.emptySlots.add(slot);
        EfficientLayout copy = layout.copy();
        assertEquals(1, copy.apps.size());
        assertTrue(copy.apps.get(0).pinned);
        assertTrue(copy.apps.get(0).maximized);
        assertEquals(1, copy.emptySlots.size());
        assertEquals(300, copy.emptySlots.get(0).width);
    }

    @Test
    public void rotateSwapsWidthAndHeightAroundCentre() {
        EfficientLayoutGeometry.Rect canvas =
                new EfficientLayoutGeometry.Rect(0, 0, 2560, 1600);
        EfficientLayoutGeometry.Rect portrait =
                new EfficientLayoutGeometry.Rect(655, 19, 1906, 1581);
        EfficientLayoutGeometry.Rect rotated =
                EfficientLayoutGeometry.rotate(portrait, canvas);
        assertEquals(1562, rotated.width());
        assertEquals(1251, rotated.height());
        // Same centre as the original window, and fully inside the canvas.
        assertEquals(portrait.left + portrait.width() / 2,
                rotated.left + rotated.width() / 2);
        assertEquals(portrait.top + portrait.height() / 2,
                rotated.top + rotated.height() / 2);
        assertTrue(rotated.left >= canvas.left && rotated.right <= canvas.right);
        assertTrue(rotated.top >= canvas.top && rotated.bottom <= canvas.bottom);
    }

    @Test
    public void rotateScalesDownToFitCanvas() {
        EfficientLayoutGeometry.Rect canvas =
                new EfficientLayoutGeometry.Rect(0, 0, 1600, 1000);
        EfficientLayoutGeometry.Rect fullCanvas =
                new EfficientLayoutGeometry.Rect(0, 0, 1600, 1000);
        EfficientLayoutGeometry.Rect rotated =
                EfficientLayoutGeometry.rotate(fullCanvas, canvas);
        assertTrue(rotated.width() <= canvas.width());
        assertTrue(rotated.height() <= canvas.height());
        assertEquals(625, rotated.width());
        assertEquals(1000, rotated.height());
        assertEquals(488, rotated.left);
        assertEquals(0, rotated.top);
    }

    private static EfficientLayout.AppWindow window(String key, int x, int y, int w, int h) {
        EfficientLayout.AppWindow window = new EfficientLayout.AppWindow();
        window.instanceKey = key;
        window.componentKey = "pkg/.Main@" + key;
        window.packageName = "pkg";
        window.label = key;
        window.x = x;
        window.y = y;
        window.width = w;
        window.height = h;
        return window;
    }
}
