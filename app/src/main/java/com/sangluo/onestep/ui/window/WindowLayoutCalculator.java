package com.sangluo.onestep.ui.window;

import android.graphics.Rect;

import java.util.List;

/**
 * Calculates main and side-window frames without owning or mutating any views.
 *
 * <p>Every slot runs its hosted virtual display at the host display's native resolution, so a
 * window frame must keep that display aspect ratio. Otherwise the SurfaceView would stretch
 * the buffer (squashed / distorted content) or show letterbox bars. Frame sizes are therefore
 * derived from the display aspect and the available content height, never from a per-slot
 * display size. Moving an app between the main pane, a side slot and fullscreen is then only a
 * position plus uniform-scale change: the hosted app is never resized or relaunched.</p>
 *
 * <p>The main pane takes the largest display-aspect frame that fills the content height, and
 * the side rail takes all remaining width, so the panes tile the workspace without empty
 * bands. The main pane and the first side slot share the same top edge. The rail width fixes
 * each preview's aspect-correct size; the number of previews that fit completely inside the
 * rail is calculated for the current workspace instead of being a user setting.</p>
 */
public final class WindowLayoutCalculator {
    /** Lowest side rail width, as a fraction of the workspace width. */
    private static final float MIN_RAIL_WIDTH_RATIO = 0.08f;
    /** Highest side rail width, as a fraction of the workspace width. */
    private static final float MAX_RAIL_WIDTH_RATIO = 0.35f;

    private WindowLayoutCalculator() {
    }

    /**
     * Number of side slots that fit completely inside the side rail at the current workspace
     * size. Every slot keeps the display aspect ratio.
     */
    public static int calculateSideSlotCount(int workspaceWidth, int workspaceHeight,
                                             int topChromeHeight, boolean verticalLayout,
                                             float aspectRatio, int divider,
                                             int maxCount, int availableSlots) {
        if (workspaceWidth <= 0 || workspaceHeight <= 0 || aspectRatio <= 0f
                || maxCount <= 0 || availableSlots <= 0) {
            return 0;
        }
        int limit = Math.min(maxCount, availableSlots);
        int contentTop = contentTop(topChromeHeight, workspaceHeight);
        int contentHeight = Math.max(1, workspaceHeight - contentTop);
        if (verticalLayout) {
            // Bottom rail: preview width comes from the workspace width; the height follows
            // the display aspect and always leaves the main pane room above it.
            return limit;
        }
        int railWidth = horizontalRailWidth(workspaceWidth, contentHeight, divider,
                aspectRatio);
        int slotHeight = horizontalSlotSize(railWidth, contentHeight, aspectRatio)[1];
        int fit = (contentHeight + divider) / (slotHeight + divider);
        return Math.max(1, Math.min(limit, fit));
    }

    public static Rect[] calculate(int windowCount, int workspaceWidth, int workspaceHeight,
                                   int divider, int topChromeHeight, boolean multiWindowMode,
                                   boolean verticalLayout, int activeMainSlot,
                                   int firstMainSlot, int secondMainSlot,
                                   List<Integer> sideSlotOrder, int visibleSideCount,
                                   boolean mainOnLeft, int hiddenMargin,
                                   float aspectRatio) {
        Rect[] rects = new Rect[windowCount];
        if (windowCount <= 0 || workspaceWidth <= 0 || workspaceHeight <= 0) {
            return rects;
        }
        float aspect = aspectRatio > 0f
                ? aspectRatio
                : workspaceWidth / (float) Math.max(1, workspaceHeight);
        int workspaceContentTop = contentTop(topChromeHeight, workspaceHeight);
        // Side slots always use the OneStep content window, including while fullscreen keeps
        // them offscreen: entering OneStep then only slides them in, never rescales them.
        int sideContentHeight = Math.max(1, workspaceHeight - workspaceContentTop);
        int shownSideCount = sideSlotOrder == null
                ? 0 : Math.min(visibleSideCount, sideSlotOrder.size());
        boolean dualMain = secondMainSlot >= 0 && secondMainSlot != firstMainSlot;

        if (!multiWindowMode) {
            layoutFullscreen(rects, workspaceWidth, workspaceHeight, activeMainSlot,
                    sideSlotOrder, shownSideCount, divider, workspaceContentTop,
                    sideContentHeight, verticalLayout && !dualMain, mainOnLeft, hiddenMargin,
                    aspect);
        } else if (verticalLayout && !dualMain) {
            layoutVertical(rects, workspaceWidth, workspaceContentTop, workspaceHeight,
                    divider, activeMainSlot, sideSlotOrder, shownSideCount, hiddenMargin,
                    aspect);
        } else {
            layoutHorizontal(rects, workspaceWidth, workspaceContentTop, workspaceHeight,
                    divider, activeMainSlot, firstMainSlot, secondMainSlot, dualMain,
                    sideSlotOrder, shownSideCount, mainOnLeft, hiddenMargin, aspect);
        }
        fillMissing(rects, workspaceWidth, workspaceHeight, hiddenMargin);
        return rects;
    }

    /** Fullscreen: the active main pane fills the workspace, every other slot stays hidden. */
    private static void layoutFullscreen(Rect[] rects, int workspaceWidth,
                                         int workspaceHeight, int activeMainSlot,
                                         List<Integer> sideSlotOrder, int shownSideCount,
                                         int divider, int sideContentTop,
                                         int sideContentHeight, boolean verticalLayout,
                                         boolean mainOnLeft, int hiddenMargin,
                                         float aspect) {
        int[] size = fitToAspect(workspaceWidth, workspaceHeight, aspect);
        int left = Math.max(0, (workspaceWidth - size[0]) / 2);
        int top = Math.max(0, (workspaceHeight - size[1]) / 2);
        rects[activeMainSlot] = new Rect(left, top, left + size[0], top + size[1]);
        if (sideSlotOrder == null || shownSideCount <= 0) {
            return;
        }
        if (verticalLayout) {
            // Park the bottom rail just below the workspace at its OneStep size.
            int railHeight = verticalRailHeight(workspaceWidth, shownSideCount, divider, aspect);
            layoutVerticalRail(rects, sideSlotOrder, shownSideCount, workspaceWidth,
                    workspaceHeight + railHeight + divider, divider, hiddenMargin, aspect,
                    workspaceWidth, workspaceHeight);
            return;
        }
        // Keep the rail at its OneStep size while it is parked offscreen, so switching modes
        // slides the side slots in/out without rescaling their hosted apps.
        int railWidth = horizontalRailWidth(workspaceWidth, sideContentHeight, divider,
                aspect);
        int railLeft = mainOnLeft ? workspaceWidth + divider : -railWidth - divider;
        layoutHorizontalRail(rects, sideSlotOrder, shownSideCount, railLeft, railWidth,
                sideContentTop, sideContentHeight, divider, aspect, hiddenMargin,
                workspaceWidth, workspaceHeight);
    }

    private static void layoutHorizontal(Rect[] rects, int workspaceWidth,
                                         int sideContentTop, int workspaceHeight,
                                         int divider, int activeMainSlot,
                                         int firstMainSlot, int secondMainSlot,
                                         boolean dualMain, List<Integer> sideSlotOrder,
                                         int shownSideCount, boolean mainOnLeft,
                                         int hiddenMargin, float aspect) {
        int contentHeight = Math.max(1, workspaceHeight - sideContentTop);
        int railWidth = shownSideCount > 0
                ? horizontalRailWidth(workspaceWidth, contentHeight, divider, aspect) : 0;
        boolean hasRail = shownSideCount > 0 && railWidth > 0;
        int mainRegionWidth = Math.max(1,
                workspaceWidth - (hasRail ? railWidth + divider : 0));
        int mainRegionLeft = mainOnLeft || !hasRail ? 0 : railWidth + divider;

        if (dualMain) {
            int paneRegionWidth = Math.max(1, (mainRegionWidth - divider) / 2);
            int[] paneSize = fitToAspect(paneRegionWidth, contentHeight, aspect);
            int groupWidth = paneSize[0] * 2 + divider;
            int groupLeft = mainRegionLeft
                    + Math.max(0, (mainRegionWidth - groupWidth) / 2);
            // Keep the main pane top aligned with the top-right side slot.
            int paneTop = sideContentTop;
            int leftMainSlot = mainOnLeft ? firstMainSlot : secondMainSlot;
            int rightMainSlot = mainOnLeft ? secondMainSlot : firstMainSlot;
            rects[leftMainSlot] = new Rect(groupLeft, paneTop,
                    groupLeft + paneSize[0], paneTop + paneSize[1]);
            int rightLeft = groupLeft + paneSize[0] + divider;
            rects[rightMainSlot] = new Rect(rightLeft, paneTop,
                    rightLeft + paneSize[0], paneTop + paneSize[1]);
        } else {
            int[] mainSize = fitToAspect(mainRegionWidth, contentHeight, aspect);
            int mainLeft = mainRegionLeft
                    + Math.max(0, (mainRegionWidth - mainSize[0]) / 2);
            // Keep the main pane top aligned with the top-right side slot.
            int mainTop = sideContentTop;
            rects[activeMainSlot] = new Rect(mainLeft, mainTop,
                    mainLeft + mainSize[0], mainTop + mainSize[1]);
        }

        if (!hasRail) {
            return;
        }
        int railLeft = mainOnLeft ? workspaceWidth - railWidth : 0;
        layoutHorizontalRail(rects, sideSlotOrder, shownSideCount, railLeft, railWidth,
                sideContentTop, contentHeight, divider, aspect, hiddenMargin,
                workspaceWidth, workspaceHeight);
    }

    private static void layoutVertical(Rect[] rects, int workspaceWidth,
                                       int sideContentTop, int workspaceHeight,
                                       int divider, int activeMainSlot,
                                       List<Integer> sideSlotOrder, int shownSideCount,
                                       int hiddenMargin, float aspect) {
        int contentHeight = Math.max(1, workspaceHeight - sideContentTop);
        int railHeight = 0;
        if (shownSideCount > 0) {
            railHeight = verticalRailHeight(workspaceWidth, shownSideCount, divider, aspect);
        }
        int mainRegionHeight = Math.max(1,
                contentHeight - (shownSideCount > 0 ? railHeight + divider : 0));
        int[] mainSize = fitToAspect(workspaceWidth, mainRegionHeight, aspect);
        int mainLeft = Math.max(0, (workspaceWidth - mainSize[0]) / 2);
        int mainTop = sideContentTop
                + Math.max(0, (mainRegionHeight - mainSize[1]) / 2);
        rects[activeMainSlot] = new Rect(mainLeft, mainTop,
                mainLeft + mainSize[0], mainTop + mainSize[1]);

        if (shownSideCount <= 0) {
            return;
        }
        layoutVerticalRail(rects, sideSlotOrder, shownSideCount, workspaceWidth,
                workspaceHeight, divider, hiddenMargin, aspect, workspaceWidth,
                workspaceHeight);
    }

    private static int verticalRailHeight(int workspaceWidth, int shownSideCount,
                                          int divider, float aspect) {
        int widestSlot = Math.max(1,
                (workspaceWidth - divider * Math.max(0, shownSideCount - 1)
                        + Math.max(1, shownSideCount) - 1) / shownSideCount);
        return Math.max(1, Math.round(widestSlot / aspect));
    }

    private static void layoutVerticalRail(Rect[] rects, List<Integer> sideSlotOrder,
                                           int shownSideCount, int workspaceWidth,
                                           int railBottom, int divider, int hiddenMargin,
                                           float aspect, int layoutWidth, int layoutHeight) {
        int availableWidth = Math.max(1,
                workspaceWidth - divider * Math.max(0, shownSideCount - 1));
        int baseWidth = availableWidth / shownSideCount;
        int remainder = availableWidth % shownSideCount;
        for (int index = 0; index < sideSlotOrder.size(); index++) {
            int slot = sideSlotOrder.get(index);
            if (index >= shownSideCount) {
                rects[slot] = hiddenRect(layoutWidth, layoutHeight, hiddenMargin);
                continue;
            }
            int slotWidth = Math.max(1, baseWidth + (index < remainder ? 1 : 0));
            int slotHeight = Math.max(1, Math.round(slotWidth / aspect));
            int left = index * baseWidth + Math.min(index, remainder) + index * divider;
            int top = Math.max(0, railBottom - slotHeight);
            rects[slot] = new Rect(left, top, left + slotWidth, top + slotHeight);
        }
    }

    private static void layoutHorizontalRail(Rect[] rects, List<Integer> sideSlotOrder,
                                             int shownSideCount, int railLeft,
                                             int railWidth, int contentTop,
                                             int contentHeight, int divider, float aspect,
                                             int hiddenMargin, int workspaceWidth,
                                             int workspaceHeight) {
        if (shownSideCount <= 0) {
            return;
        }
        int[] slotSize = horizontalSlotSize(railWidth, contentHeight, aspect);
        int slotWidth = slotSize[0];
        int slotHeight = slotSize[1];
        int gap = 0;
        int stackHeight = slotHeight * shownSideCount;
        if (shownSideCount > 1) {
            gap = Math.max(divider,
                    (contentHeight - stackHeight) / (shownSideCount - 1));
            stackHeight += gap * (shownSideCount - 1);
        }
        // The first side slot starts level with the main pane's top edge.
        int top = contentTop;
        for (int index = 0; index < sideSlotOrder.size(); index++) {
            int slot = sideSlotOrder.get(index);
            if (index >= shownSideCount) {
                rects[slot] = hiddenRect(workspaceWidth, workspaceHeight, hiddenMargin);
                continue;
            }
            int slotTop = top + index * (slotHeight + gap);
            rects[slot] = new Rect(railLeft, slotTop,
                    railLeft + slotWidth, slotTop + slotHeight);
        }
    }

    /**
     * Aspect-correct preview size inside the rail: as wide as the rail allows, but never
     * taller than the content window so at least one preview always displays completely.
     */
    private static int[] horizontalSlotSize(int railWidth, int contentHeight, float aspect) {
        int width = Math.max(1, Math.min(railWidth,
                Math.max(1, Math.round(contentHeight * aspect))));
        int height = Math.max(1, Math.min(contentHeight,
                Math.round(width / aspect)));
        width = Math.max(1, Math.min(width, Math.round(height * aspect)));
        return new int[] {width, height};
    }

    /**
     * Side rail width for the horizontal layout: everything the display-aspect main pane does
     * not use, clamped so the rail stays usable and at least one preview fits vertically.
     */
    private static int horizontalRailWidth(int workspaceWidth, int contentHeight,
                                           int divider, float aspect) {
        int mainWidth = Math.max(1, Math.round(contentHeight * aspect));
        int railWidth = workspaceWidth - mainWidth - divider;
        int minRail = Math.max(1, Math.round(workspaceWidth * MIN_RAIL_WIDTH_RATIO));
        int maxRail = Math.max(minRail, Math.round(workspaceWidth * MAX_RAIL_WIDTH_RATIO));
        railWidth = Math.max(minRail, Math.min(maxRail, railWidth));
        return Math.max(1, Math.min(railWidth, mainWidth));
    }

    private static int contentTop(int topChromeHeight, int workspaceHeight) {
        return Math.min(Math.max(0, topChromeHeight), Math.max(0, workspaceHeight - 1));
    }

    /**
     * Largest width/height with the requested aspect that fits the region. Rounding never
     * lets a dimension exceed the region.
     */
    private static int[] fitToAspect(int regionWidth, int regionHeight, float aspect) {
        regionWidth = Math.max(1, regionWidth);
        regionHeight = Math.max(1, regionHeight);
        int width = regionWidth;
        int height = Math.max(1, Math.round(width / aspect));
        if (height > regionHeight) {
            height = regionHeight;
            width = Math.max(1, Math.round(height * aspect));
        }
        return new int[] {Math.min(width, regionWidth), Math.min(height, regionHeight)};
    }

    private static void fillMissing(Rect[] rects, int workspaceWidth, int workspaceHeight,
                                    int hiddenMargin) {
        Rect hiddenRect = hiddenRect(workspaceWidth, workspaceHeight, hiddenMargin);
        for (int slot = 0; slot < rects.length; slot++) {
            if (rects[slot] == null) {
                rects[slot] = new Rect(hiddenRect);
            }
        }
    }

    private static Rect hiddenRect(int workspaceWidth, int workspaceHeight, int hiddenMargin) {
        int left = workspaceWidth + hiddenMargin;
        int top = workspaceHeight + hiddenMargin;
        return new Rect(left, top, left + 1, top + 1);
    }
}
