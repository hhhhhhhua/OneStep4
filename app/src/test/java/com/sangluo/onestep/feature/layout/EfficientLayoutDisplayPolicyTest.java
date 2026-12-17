package com.sangluo.onestep.feature.layout;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class EfficientLayoutDisplayPolicyTest {
    private static final float EPS = 1e-3f;

    @Test
    public void landscapeLayoutFillsPortraitSlotWhenRotated() {
        // Slot 1080x2400, layout 1920x1080. Rotated canvas is 1080x1920 at scale 1.
        int[] rect = EfficientLayoutDisplayPolicy.displayRect(
                1920, 1080, 0, 0, 1920, 1080, 1, 1080, 2400);
        assertEquals(0, rect[0]);
        assertEquals(240, rect[1]);
        assertEquals(1080, rect[2]);
        assertEquals(1920, rect[3]);
    }

    @Test
    public void quarterTurnsPlaceWindowsOnCorrespondingEdges() {
        // A window in the top-left corner of the design canvas.
        int[] top = EfficientLayoutDisplayPolicy.displayRect(
                200, 100, 0, 0, 50, 20, 0, 200, 100);
        int[] right = EfficientLayoutDisplayPolicy.displayRect(
                200, 100, 0, 0, 50, 20, 1, 100, 200);
        int[] bottom = EfficientLayoutDisplayPolicy.displayRect(
                200, 100, 0, 0, 50, 20, 2, 200, 100);
        int[] left = EfficientLayoutDisplayPolicy.displayRect(
                200, 100, 0, 0, 50, 20, 3, 100, 200);
        // q0: top-left
        assertEquals(0, top[0]);
        assertEquals(0, top[1]);
        // q1 (clockwise): top-right, swapped dimensions
        assertEquals(80, right[0]);
        assertEquals(0, right[1]);
        assertEquals(20, right[2]);
        assertEquals(50, right[3]);
        // q2: bottom-right
        assertEquals(150, bottom[0]);
        assertEquals(80, bottom[1]);
        // q3: bottom-left, swapped dimensions
        assertEquals(0, left[0]);
        assertEquals(150, left[1]);
        assertEquals(20, left[2]);
        assertEquals(50, left[3]);
    }

    @Test
    public void surfaceTransformRotatesBufferIntoRotatedViewRect() {
        int viewLeft = 1000;
        int viewTop = 500;
        int viewW = 200;
        int viewH = 400;
        float[] t = EfficientLayoutDisplayPolicy.surfaceTransform(
                1, viewW, viewH, viewLeft, viewTop);
        // SurfaceView scales buffer 800x400 -> view 200x400 with diag(0.25, 1).
        // Apply parent transform to child points p = viewOrigin + S * buffer.
        float childScaleX = viewW / 800f;
        float childScaleY = viewH / 400f;
        // Buffer top-left (0,0) lands at view top-right of the rotated rect.
        float[] topLeft = apply(t, viewLeft + childScaleX * 0f,
                viewTop + childScaleY * 0f);
        assertEquals(viewLeft + viewW, topLeft[0], 0.01f);
        assertEquals(viewTop, topLeft[1], 0.01f);
        // Buffer bottom-left (0,400) lands at view top-left.
        float[] bottomLeft = apply(t, viewLeft + childScaleX * 0f,
                viewTop + childScaleY * 400f);
        assertEquals(viewLeft, bottomLeft[0], 0.01f);
        assertEquals(viewTop, bottomLeft[1], 0.01f);
        // Buffer top-right (800,0) lands at view bottom-right.
        float[] topRight = apply(t, viewLeft + childScaleX * 800f,
                viewTop + childScaleY * 0f);
        assertEquals(viewLeft + viewW, topRight[0], 0.01f);
        assertEquals(viewTop + viewH, topRight[1], 0.01f);
    }

    @Test
    public void identityTransformForZeroTurns() {
        float[] t = EfficientLayoutDisplayPolicy.surfaceTransform(0, 300, 200, 40, 50);
        assertEquals(1f, t[0], EPS);
        assertEquals(0f, t[1], EPS);
        assertEquals(0f, t[2], EPS);
        assertEquals(1f, t[3], EPS);
        assertEquals(0f, t[4], EPS);
        assertEquals(0f, t[5], EPS);
    }

    @Test
    public void rotatedWindowsFitInsideContainer() {
        for (int turns = 0; turns < 4; turns++) {
            int[] rect = EfficientLayoutDisplayPolicy.displayRect(
                    1920, 1080, 1600, 800, 300, 250, turns, 1080, 2400);
            assertTrue(rect[0] >= 0);
            assertTrue(rect[1] >= 0);
            assertTrue(rect[0] + rect[2] <= 1080);
            assertTrue(rect[1] + rect[3] <= 2400);
        }
    }

    private static float[] apply(float[] t, float x, float y) {
        return new float[]{t[0] * x + t[2] * y + t[4], t[1] * x + t[3] * y + t[5]};
    }

    @Test
    public void touchMatrixMapsRotatedViewCornersBackToBufferCoords() {
        // Rotated view (q1) of an 800x400 display sits in a 400x800 view rect.
        float[] m = EfficientLayoutDisplayPolicy.touchMatrix(
                1, 0, 800f, 400f, 400f, 800f);
        float[] topLeft = apply3(m, 0f, 0f);
        assertEquals(0f, topLeft[0], 0.01f);
        assertEquals(400f, topLeft[1], 0.01f);
        float[] bottomRight = apply3(m, 400f, 800f);
        assertEquals(800f, bottomRight[0], 0.01f);
        assertEquals(0f, bottomRight[1], 0.01f);
        float[] center = apply3(m, 200f, 400f);
        assertEquals(400f, center[0], 0.01f);
        assertEquals(200f, center[1], 0.01f);
    }

    @Test
    public void touchMatrixMatchesScaleOnlyForZeroTurns() {
        float[] m = EfficientLayoutDisplayPolicy.touchMatrix(
                0, 0, 800f, 400f, 200f, 100f);
        float[] point = apply3(m, 100f, 50f);
        assertEquals(400f, point[0], 0.01f);
        assertEquals(200f, point[1], 0.01f);
    }

    @Test
    public void touchMatrixComposesDisplayRotation() {
        // q1 view in base space then display rotation 90.
        float[] m = EfficientLayoutDisplayPolicy.touchMatrix(
                1, 1, 800f, 400f, 400f, 800f);
        float[] center = apply3(m, 200f, 400f);
        // The logical display is swapped to 400x800 under rotation 90; its centre is
        // (200, 400).
        assertEquals(200f, center[0], 0.01f);
        assertEquals(400f, center[1], 0.01f);
    }

    private static float[] apply3(float[] m, float x, float y) {
        return new float[]{
                m[0] * x + m[1] * y + m[2],
                m[3] * x + m[4] * y + m[5]
        };
    }
}
