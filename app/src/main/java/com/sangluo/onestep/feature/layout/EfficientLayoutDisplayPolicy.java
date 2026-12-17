package com.sangluo.onestep.feature.layout;

/**
 * Geometry for rotating a 高效布局 slot's whole composition by quarter turns while
 * keeping every child virtual display at its original resolution.
 *
 * <p>Child views are re-laid out at their rotated rectangles (so SurfaceView holes and
 * touch hit-testing follow the rotated layout), and each child's SurfaceControl gets a
 * compensating parent-leash matrix that cancels the SurfaceView's own non-uniform view
 * scale and applies the rotation to the rendered image.</p>
 */
public final class EfficientLayoutDisplayPolicy {
    private EfficientLayoutDisplayPolicy() {
    }

    public static int normalizeTurns(int quarterTurns) {
        return ((quarterTurns % 4) + 4) % 4;
    }

    /**
     * Rotated on-screen rectangle of a layout window in container pixels.
     *
     * @return {left, top, width, height} relative to the container.
     */
    public static int[] displayRect(int targetWidth, int targetHeight,
                                    int x, int y, int width, int height,
                                    int quarterTurns,
                                    int containerWidth, int containerHeight) {
        if (targetWidth <= 0 || targetHeight <= 0
                || containerWidth <= 0 || containerHeight <= 0) {
            return new int[]{0, 0, 1, 1};
        }
        int turns = normalizeTurns(quarterTurns);
        int rotatedX;
        int rotatedY;
        int rotatedWidth;
        int rotatedHeight;
        int canvasWidth;
        int canvasHeight;
        if ((turns & 1) == 1) {
            if (turns == 1) {
                rotatedX = targetHeight - (y + height);
                rotatedY = x;
            } else {
                rotatedX = y;
                rotatedY = targetWidth - (x + width);
            }
            rotatedWidth = height;
            rotatedHeight = width;
            canvasWidth = targetHeight;
            canvasHeight = targetWidth;
        } else {
            if (turns == 2) {
                rotatedX = targetWidth - (x + width);
                rotatedY = targetHeight - (y + height);
            } else {
                rotatedX = x;
                rotatedY = y;
            }
            rotatedWidth = width;
            rotatedHeight = height;
            canvasWidth = targetWidth;
            canvasHeight = targetHeight;
        }
        float scale = Math.min(containerWidth / (float) canvasWidth,
                containerHeight / (float) canvasHeight);
        if (!(scale > 0f) || Float.isInfinite(scale) || Float.isNaN(scale)) {
            scale = 1f;
        }
        float offsetX = (containerWidth - canvasWidth * scale) / 2f;
        float offsetY = (containerHeight - canvasHeight * scale) / 2f;
        int left = Math.round(offsetX + rotatedX * scale);
        int top = Math.round(offsetY + rotatedY * scale);
        int pixelWidth = Math.max(1, Math.round(rotatedWidth * scale));
        int pixelHeight = Math.max(1, Math.round(rotatedHeight * scale));
        return new int[]{left, top, pixelWidth, pixelHeight};
    }

    /**
     * Touch mapping from a rotated child view's local pixels to the virtual display's
     * logical input coordinates, matching the view rotation and the display's own
     * content rotation (0/1/2/3 = Surface.ROTATION_0/90/180/270).
     *
     * @return 3x3 row-major matrix values suitable for android.graphics.Matrix#setValues.
     */
    public static float[] touchMatrix(int quarterTurns, int displayRotation,
                                      float displayWidth, float displayHeight,
                                      float viewWidth, float viewHeight) {
        float dw = Math.max(1f, displayWidth);
        float dh = Math.max(1f, displayHeight);
        float vw = Math.max(1f, viewWidth);
        float vh = Math.max(1f, viewHeight);
        int turns = normalizeTurns(quarterTurns);
        float[] layout;
        switch (turns) {
            case 1:
                layout = new float[]{
                        0f, dw / vh, 0f,
                        -dh / vw, 0f, dh,
                        0f, 0f, 1f
                };
                break;
            case 2:
                layout = new float[]{
                        -dw / vw, 0f, dw,
                        0f, -dh / vh, dh,
                        0f, 0f, 1f
                };
                break;
            case 3:
                layout = new float[]{
                        0f, -dw / vh, dw,
                        dh / vw, 0f, 0f,
                        0f, 0f, 1f
                };
                break;
            default:
                layout = new float[]{
                        dw / vw, 0f, 0f,
                        0f, dh / vh, 0f,
                        0f, 0f, 1f
                };
                break;
        }
        float[] display;
        int rotation = normalizeTurns(displayRotation);
        if (rotation == 1) {
            display = new float[]{
                    0f, 1f, 0f,
                    -1f, 0f, Math.max(0f, dw - 0.001f),
                    0f, 0f, 1f
            };
        } else if (rotation == 2) {
            display = new float[]{
                    -1f, 0f, Math.max(0f, dw - 0.001f),
                    0f, -1f, Math.max(0f, dh - 0.001f),
                    0f, 0f, 1f
            };
        } else if (rotation == 3) {
            display = new float[]{
                    0f, -1f, Math.max(0f, dh - 0.001f),
                    1f, 0f, 0f,
                    0f, 0f, 1f
            };
        } else {
            display = new float[]{
                    1f, 0f, 0f,
                    0f, 1f, 0f,
                    0f, 0f, 1f
            };
        }
        return multiply3x3(display, layout);
    }

    private static float[] multiply3x3(float[] first, float[] second) {
        float[] result = new float[9];
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 3; col++) {
                float value = 0f;
                for (int k = 0; k < 3; k++) {
                    value += first[row * 3 + k] * second[k * 3 + col];
                }
                result[row * 3 + col] = value;
            }
        }
        return result;
    }

    /**
     * Parent SurfaceControl transform that turns a child surface at its rotated view
     * rectangle into the rotated image of its fixed-resolution buffer.
     *
     * <p>SurfaceView positions its surface at the view rectangle and scales the buffer
     * by {@code diag(viewW / bufferW, viewH / bufferH)}. This matrix cancels that scale
     * and replaces it with the 90-degree rotation (or 180-degree flip) around the view
     * rect, leaving the virtual-display buffer untouched.</p>
     *
     * @return {dsdx, dtdx, dtdy, dsdy, tx, ty} in SurfaceControl.Transaction#setMatrix
     *         convention: {@code x' = dsdx*x + dtdy*y + tx}, {@code y' = dtdx*x + dsdy*y + ty}.
     */
    public static float[] surfaceTransform(int quarterTurns, int viewWidth, int viewHeight,
                                           int viewLeft, int viewTop) {
        int turns = normalizeTurns(quarterTurns);
        float w = Math.max(1, viewWidth);
        float h = Math.max(1, viewHeight);
        float dsdx;
        float dtdx;
        float dtdy;
        float dsdy;
        float offsetX;
        float offsetY;
        switch (turns) {
            case 1:
                dsdx = 0f;
                dtdx = h / w;
                dtdy = -w / h;
                dsdy = 0f;
                offsetX = w;
                offsetY = 0f;
                break;
            case 2:
                dsdx = -1f;
                dtdx = 0f;
                dtdy = 0f;
                dsdy = -1f;
                offsetX = w;
                offsetY = h;
                break;
            case 3:
                dsdx = 0f;
                dtdx = -h / w;
                dtdy = w / h;
                dsdy = 0f;
                offsetX = 0f;
                offsetY = h;
                break;
            default:
                dsdx = 1f;
                dtdx = 0f;
                dtdy = 0f;
                dsdy = 1f;
                offsetX = 0f;
                offsetY = 0f;
                break;
        }
        float tx = viewLeft + offsetX - (dsdx * viewLeft + dtdy * viewTop);
        float ty = viewTop + offsetY - (dtdx * viewLeft + dsdy * viewTop);
        return new float[]{dsdx, dtdx, dtdy, dsdy, tx, ty};
    }
}
