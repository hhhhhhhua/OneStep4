package com.sangluo.onestep.feature.layout;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class EfficientLayoutPatternsTest {
    @Test
    public void presetsEnumerateEveryFactorPairForCountsTwoToEight() {
        int[] expectedCounts = {0, 0, 2, 2, 3, 2, 4, 2, 4};
        Set<String> ids = new HashSet<>();
        for (int count = 2; count <= 8; count++) {
            List<EfficientLayoutPatterns.Pattern> patterns =
                    EfficientLayoutPatterns.forCount(count);
            assertEquals("count " + count, expectedCounts[count], patterns.size());
            for (EfficientLayoutPatterns.Pattern pattern : patterns) {
                assertEquals(count, pattern.count);
                assertEquals(count, pattern.rows * pattern.cols);
                assertTrue(ids.add(pattern.id));
                assertNotNull(EfficientLayoutPatterns.byId(pattern.id));
            }
        }
        assertEquals(2, EfficientLayoutPatterns.forCount(2).size());
        assertEquals("2横", EfficientLayoutPatterns.forCount(2).get(0).label);
        assertEquals("2竖", EfficientLayoutPatterns.forCount(2).get(1).label);
        assertNotNull(EfficientLayoutPatterns.byId("grid_4_2x2"));
        assertEquals("2行2列", EfficientLayoutPatterns.byId("grid_4_2x2").label);
        assertEquals("4横", EfficientLayoutPatterns.byId("grid_4_1x4").label);
        assertEquals("4竖", EfficientLayoutPatterns.byId("grid_4_4x1").label);
    }

    @Test
    public void freeIsTheFallbackPattern() {
        assertEquals("自由", EfficientLayoutPatterns.labelFor(EfficientLayoutPatterns.FREE));
        assertEquals("自由", EfficientLayoutPatterns.labelFor(null));
        assertEquals("自由", EfficientLayoutPatterns.labelFor("unknown"));
        assertEquals(0, EfficientLayoutPatterns.countFor(EfficientLayoutPatterns.FREE));
        assertNull(EfficientLayoutPatterns.byId(EfficientLayoutPatterns.FREE));
        assertTrue(EfficientLayoutPatterns.cells(null, 1080, 2400).isEmpty());
    }

    @Test
    public void cellsAreOrderedLeftToRightThenTopToBottom() {
        EfficientLayoutPatterns.Pattern grid =
                EfficientLayoutPatterns.byId("grid_4_2x2");
        List<EfficientLayoutGeometry.Rect> cells =
                EfficientLayoutPatterns.cells(grid, 1080, 2400);
        assertEquals(4, cells.size());
        assertTrue(cells.get(1).left > cells.get(0).left);
        assertEquals(cells.get(0).top, cells.get(1).top);
        assertEquals(cells.get(0).left, cells.get(2).left);
        assertTrue(cells.get(2).top > cells.get(0).top);
        assertEquals(cells.get(1).left, cells.get(3).left);
        assertEquals(cells.get(2).top, cells.get(3).top);
    }

    @Test
    public void cellsStayInsideCanvasAndNeverOverlap() {
        EfficientLayoutPatterns.Pattern pattern =
                EfficientLayoutPatterns.byId("grid_6_2x3");
        List<EfficientLayoutGeometry.Rect> cells =
                EfficientLayoutPatterns.cells(pattern, 625, 1111);
        assertEquals(6, cells.size());
        for (int index = 0; index < cells.size(); index++) {
            EfficientLayoutGeometry.Rect cell = cells.get(index);
            assertTrue(cell.left >= 0 && cell.top >= 0);
            assertTrue(cell.right <= 625 && cell.bottom <= 1111);
            assertTrue(cell.width() > 0 && cell.height() > 0);
            for (int otherIndex = 0; otherIndex < index; otherIndex++) {
                EfficientLayoutGeometry.Rect other = cells.get(otherIndex);
                boolean overlap = cell.left < other.right && cell.right > other.left
                        && cell.top < other.bottom && cell.bottom > other.top;
                assertFalse("cell " + index + " overlaps " + otherIndex, overlap);
            }
        }
    }

    @Test
    public void gridCellsTileCanvasEdgeToEdgeWithoutGaps() {
        EfficientLayoutPatterns.Pattern pattern =
                EfficientLayoutPatterns.byId("grid_6_2x3");
        List<EfficientLayoutGeometry.Rect> cells =
                EfficientLayoutPatterns.cells(pattern, 3840, 1440);
        assertEquals(6, cells.size());
        int[] lefts = {0, 1280, 2560, 0, 1280, 2560};
        int[] tops = {0, 0, 0, 720, 720, 720};
        for (int index = 0; index < cells.size(); index++) {
            EfficientLayoutGeometry.Rect cell = cells.get(index);
            assertEquals(lefts[index], cell.left);
            assertEquals(tops[index], cell.top);
            assertEquals(1280, cell.width());
            assertEquals(720, cell.height());
        }
        assertEquals(0, cells.get(0).left);
        assertEquals(0, cells.get(0).top);
        assertEquals(3840, cells.get(2).right);
        assertEquals(1440, cells.get(5).bottom);
        assertEquals(cells.get(0).right, cells.get(1).left);
        assertEquals(cells.get(1).right, cells.get(2).left);
        assertEquals(cells.get(0).bottom, cells.get(3).top);
    }

    @Test
    public void applyingPresetCellsRefreshesSavedOldInsets() {
        EfficientLayout layout = EfficientLayout.create(3840, 1440);
        layout.patternId = "grid_6_2x3";
        for (int index = 0; index < 5; index++) {
            EfficientLayout.AppWindow window = new EfficientLayout.AppWindow();
            window.packageName = "pkg" + index;
            window.componentKey = "pkg" + index + "/.Main";
            window.x = 17;
            window.y = 17;
            window.width = 1257;
            window.height = 694;
            window.slotIndex = index;
            layout.apps.add(window);
        }
        assertTrue(EfficientLayoutPatterns.applyCellsToLayout(layout));
        assertEquals(0, layout.apps.get(0).x);
        assertEquals(0, layout.apps.get(0).y);
        assertEquals(1280, layout.apps.get(0).width);
        assertEquals(720, layout.apps.get(0).height);
        assertEquals(2560, layout.apps.get(2).x);
        assertEquals(0, layout.apps.get(3).x);
        assertEquals(720, layout.apps.get(3).y);
        assertEquals(1280, layout.apps.get(4).x);
        assertEquals(720, layout.apps.get(4).y);
    }

    @Test
    public void singleRowAndSingleColumnSplitEvenly() {
        List<EfficientLayoutGeometry.Rect> row =
                EfficientLayoutPatterns.cells(
                        EfficientLayoutPatterns.byId("grid_4_1x4"), 1080, 2400);
        assertEquals(4, row.size());
        for (int index = 1; index < row.size(); index++) {
            assertEquals(row.get(0).top, row.get(index).top);
            assertTrue(row.get(index).left > row.get(index - 1).left);
            assertEquals(row.get(0).width(), row.get(index).width());
        }
        List<EfficientLayoutGeometry.Rect> column =
                EfficientLayoutPatterns.cells(
                        EfficientLayoutPatterns.byId("grid_4_4x1"), 1080, 2400);
        assertEquals(4, column.size());
        for (int index = 1; index < column.size(); index++) {
            assertEquals(column.get(0).left, column.get(index).left);
            assertTrue(column.get(index).top > column.get(index - 1).top);
            assertEquals(column.get(0).height(), column.get(index).height());
        }
    }
}
