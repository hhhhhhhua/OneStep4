package com.sangluo.onestep.feature.layout;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;

import com.sangluo.onestep.data.apps.LauncherAppRepository;
import com.sangluo.onestep.data.settings.EfficientLayoutStore;
import com.sangluo.onestep.data.settings.OneStepSettingsStore;
import com.sangluo.onestep.data.settings.SlotLayoutStore;
import com.sangluo.onestep.model.LauncherApp;
import com.sangluo.onestep.ui.virtualwindow.MinimizedWindowDock;
import com.sangluo.onestep.ui.virtualwindow.VirtualDisplayContent;
import com.sangluo.onestep.ui.virtualwindow.VirtualWindowController;
import com.sangluo.onestep.ui.virtualwindow.VirtualWindowState;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Owns the 高效布局 page: the layout list home and the single active layout editor.
 *
 * <p>The page is a {@code TYPE_APPLICATION_OVERLAY} window so it sits above the whole
 * OneStep surface, and the editor opens real {@link VirtualWindowController} windows
 * inside a design canvas. Layout window configurations are stored under a draft
 * namespace while editing and copied into the layout on save, which keeps every layout
 * isolated from the other layouts and from the independent floating windows.</p>
 */
public final class EfficientLayoutController {
    private static final String TAG = "OneStepEfficientLayout";
    private static final String EDITOR_NAMESPACE_PREFIX = "editor:";
    private static final int HOME_THUMB_WIDTH = 144;
    private static final int HOME_THUMB_HEIGHT = 104;
    private static final int MAX_EDITOR_APPS = 16;
    /** Fallback prefill for a new layout; the user edits it in the resolution dialog. */
    private static final int NEW_LAYOUT_DEFAULT_WIDTH = 1920;
    private static final int NEW_LAYOUT_DEFAULT_HEIGHT = 1080;

    public interface Host {
        Context context();

        WindowManager windowManager();

        IBinder windowToken();

        /** Full display size the page and its editor windows are laid out on. */
        int displayWidth();

        int displayHeight();

        int displayLeft();

        int displayTop();

        String displayKey();

        int dp(float value);

        OneStepSettingsStore settingsStore();

        LauncherAppRepository launcherAppRepository();

        List<String> runningPackages();

        List<LauncherApp> pickerApps();

        LauncherApp resolveApp(EfficientLayout.AppWindow window);

        /** Redirects the page to the list after a layout was saved. */
        void onLayoutSaved(EfficientLayout layout);

        /** The user pressed 打开 on a layout row. */
        void onOpenLayout(String layoutId);

        /** The page should close (X on the home page). */
        void onPageDismissed();

        /** The user tapped an app inside the editor; MainActivity may focus its display. */
        void onEditorAppFocused(String instanceKey);

        /** The layout page or its editor windows were attached; restack them. */
        void onLayoutLayersChanged();

        /** One editor window raised itself after a gesture; keep the ball above it. */
        void onEditorWindowRaised();

        void showToast(String message);

        /** Runs a system dialog above the page: the page detaches while it is visible. */
        void showAppPicker(String title, List<LauncherApp> candidates, int maxCount,
                           AppPickerCallback callback);

        /** Chooses whether a slot should hold an app or a saved 高效布局. */
        void showSlotSourceDialog(boolean hasLayouts, SlotSourceCallback callback);

        /** Lets the user pick one saved 高效布局 for a slot. */
        void showEfficientLayoutPicker(List<EfficientLayout> layouts,
                                       LayoutPickCallback callback);

        /** Asks the user to confirm opening a slot layout over occupied slots. */
        void showSlotLayoutOpenConfirm(String message, Runnable onConfirm, Runnable onCancel);

        void showNoteDialog(String currentNote, NoteCallback callback);

        /** Asks the user for the design resolution of a new layout before opening it. */
        void showNewLayoutResolutionDialog(int defaultWidth, int defaultHeight,
                                          ResolutionCallback callback);

        /** Asks the user to confirm deleting a saved layout from the home list. */
        void showDeleteLayoutConfirm(String layoutNote, Runnable onConfirm, Runnable onCancel);

        void forceStopPackages(Collection<String> packages, Runnable onFinished);

        /** The user pressed 打开 on a slot-layout row. */
        void onOpenSlotLayout(String layoutId);

        /** A slot layout was saved from the editor. */
        void onSlotLayoutSaved(SlotLayout layout);

        /** Describes apps currently occupying slots (empty when none), for the open prompt. */
        String describeSlotOccupants();
    }

    public interface AppPickerCallback {
        /** The apps the user selected, in selection order. */
        void onPicked(List<LauncherApp> apps);
    }

    public interface SlotSourceCallback {
        void onApp();

        void onLayout();

        void onCancel();
    }

    public interface LayoutPickCallback {
        void onPicked(EfficientLayout layout);
    }

    public interface NoteCallback {
        void onNote(String note);
    }

    public interface ResolutionCallback {
        /** Width/height in design pixels; 0 x 0 when the dialog was cancelled. */
        void onResolution(int width, int height);
    }

    private final Host host;
    private final EfficientLayoutStore store;
    private final SlotLayoutStore slotLayoutStore;
    private final Handler handler = new Handler();

    private EfficientLayoutOverlayView page;
    private WindowManager.LayoutParams pageParams;
    private boolean pageAttached;
    private Bitmap background;
    private Paint thumbnailPaint;

    private List<EfficientLayout> layouts = new ArrayList<>();
    private EfficientLayout editingLayout;
    private String editorNamespace = "";
    private String homeTitleNote = "";
    private Bitmap editorBackground;
    private RectF editorCanvas = new RectF();
    private boolean editorSuspended;

    private boolean slotHomeMode;
    private List<SlotLayout> slotLayouts = new ArrayList<>();
    private SlotLayout editingSlotLayout;
    private final Map<String, Drawable> slotLayoutIcons = new HashMap<>();
    private final List<SlotFloatingEntry> slotFloatingEntries = new ArrayList<>();
    private final Set<String> slotFloatingOpenedPackages = new LinkedHashSet<>();
    private MinimizedWindowDock slotFloatingDock;
    private final List<VirtualWindowController> slotFloatingDockControllers =
            new ArrayList<>();

    private final List<EditorWindow> editorWindows = new ArrayList<>();
    /** Live editor windows in current bottom-to-top stacking order. */
    private final List<EditorWindow> editorWindowOrder = new ArrayList<>();
    private final Set<String> openedPackages = new LinkedHashSet<>();
    private String focusedEditorInstance = "";

    private static final class EditorWindow {
        EfficientLayout.AppWindow window;
        LauncherApp app;
        VirtualWindowController controller;
        LayoutWindowHost windowHost;
    }

    private static final class SlotFloatingEntry {
        SlotLayout.FloatingWindow window;
        LauncherApp app;
        VirtualWindowController controller;
        SlotFloatHost host;
        boolean ignoreClose;
    }

    public EfficientLayoutController(Host host) {
        this.host = host;
        this.store = new EfficientLayoutStore(host.context());
        this.slotLayoutStore = new SlotLayoutStore(host.context());
        this.layouts = store.loadLayouts();
        this.slotLayouts = slotLayoutStore.loadLayouts();
        thumbnailPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        thumbnailPaint.setFilterBitmap(true);
    }

    public boolean isShowing() {
        return pageAttached;
    }

    public boolean isEditing() {
        return pageAttached && page != null
                && (page.mode() == EfficientLayoutOverlayView.Mode.EDITOR
                || page.mode() == EfficientLayoutOverlayView.Mode.SLOT_EDITOR);
    }

    public boolean isHomeShowing() {
        return pageAttached && page != null
                && (page.mode() == EfficientLayoutOverlayView.Mode.HOME
                || page.mode() == EfficientLayoutOverlayView.Mode.SLOT_HOME);
    }

    public boolean isSlotEditing() {
        return pageAttached && page != null && editingSlotLayout != null
                && page.mode() == EfficientLayoutOverlayView.Mode.SLOT_EDITOR;
    }

    public EfficientLayout editingLayout() {
        return editingLayout;
    }

    /** Opens the home page, or closes the whole page when it is already open. */
    public void toggleHome(Bitmap oneStepBackdrop) {
        if (pageAttached) {
            dismissPage();
            return;
        }
        showHome(oneStepBackdrop);
    }

    public void showHome(Bitmap oneStepBackdrop) {
        if (oneStepBackdrop != null) {
            background = oneStepBackdrop;
        }
        leaveEditor(false);
        leaveSlotEditor(false);
        slotHomeMode = false;
        layouts = store.loadLayouts();
        slotLayouts = slotLayoutStore.loadLayouts();
        editingLayout = null;
        editingSlotLayout = null;
        focusedEditorInstance = "";
        ensurePageAttached();
        recycleHomeThumbnails();
        page.setHome(buildHomeRows(), false);
        Log.i(TAG, "Layout home shown, layouts=" + layouts.size());
    }

    public void dismissPage() {
        final Set<String> killPackages = new HashSet<>(openedPackages);
        killPackages.addAll(slotFloatingOpenedPackages);
        boolean wasEditing = editingLayout != null || editingSlotLayout != null;
        leaveEditor(false);
        leaveSlotEditor(false);
        detachPage();
        recycleHomeThumbnails();
        host.onPageDismissed();
        if (wasEditing && !killPackages.isEmpty()) {
            host.forceStopPackages(killPackages, null);
        }
    }

    public void refreshAppCatalog() {
        if (pageAttached) {
            page.invalidate();
        }
    }

    /** Back key / gesture: leaves the editor first, then closes the home page. */
    public boolean handleBack() {
        if (!pageAttached) {
            return false;
        }
        if (page != null && page.dismissChooser()) {
            return true;
        }
        if (isSlotEditing()) {
            closeSlotEditor();
            return true;
        }
        if (isEditing()) {
            closeEditor();
            return true;
        }
        dismissPage();
        return true;
    }

    // -------------------------------------------------------------- editor

    /** Opens the editor for a saved layout, or asks for a resolution for a new one. */
    public void openEditor(String layoutId, Bitmap oneStepBackdrop) {
        if (TextUtils.isEmpty(layoutId)) {
            suspendPageForDialog();
            host.showNewLayoutResolutionDialog(NEW_LAYOUT_DEFAULT_WIDTH,
                    NEW_LAYOUT_DEFAULT_HEIGHT, (width, height) -> {
                        if (width <= 0 || height <= 0) {
                            resumePageAfterDialog();
                            return;
                        }
                        editorSuspended = false;
                        leaveEditor(false);
                        beginEditor(null, width, height, oneStepBackdrop);
                    });
            return;
        }
        leaveEditor(false);
        beginEditor(layoutId, 0, 0, oneStepBackdrop);
    }

    private void beginEditor(String layoutId, int newWidth, int newHeight,
                             Bitmap oneStepBackdrop) {
        EfficientLayout layout;
        if (TextUtils.isEmpty(layoutId)) {
            layouts = store.loadLayouts();
            layout = EfficientLayout.create(newWidth, newHeight);
            layout.note = "布局 " + (layouts.size() + 1);
        } else {
            layout = store.loadLayout(layoutId);
            if (layout == null) {
                host.showToast("布局不存在");
                return;
            }
            if (layout.resolutionWidth <= 0) {
                layout.resolutionWidth = NEW_LAYOUT_DEFAULT_WIDTH;
            }
            if (layout.resolutionHeight <= 0) {
                layout.resolutionHeight = NEW_LAYOUT_DEFAULT_HEIGHT;
            }
        }
        normalizePresetLayout(layout);
        editingLayout = layout;
        editorNamespace = EDITOR_NAMESPACE_PREFIX + layout.id + ":" + System.nanoTime();
        openedPackages.clear();
        editorBackground = oneStepBackdrop != null ? oneStepBackdrop : background;
        ensurePageAttached();
        renderEditor(true);
        Log.i(TAG, "Layout editor opened: id=" + layout.id
                + " resolution=" + layout.resolutionWidth + "x" + layout.resolutionHeight
                + " apps=" + layout.apps.size());
    }

    /** Adds an app to the edited layout and opens it as an (empty) small window. */
    public void addEditorApp(LauncherApp app) {
        addEditorAppInternal(app, -1, -1);
    }

    private void addEditorAppInternal(LauncherApp app, int preferredSlot,
                                      int preferredEmptyIndex) {
        if (editingLayout == null || app == null) {
            return;
        }
        if (editingLayout.indexOfInstance(app.instanceKey()) >= 0) {
            host.showToast("布局中已有该应用");
            return;
        }
        if (editingLayout.apps.size() >= MAX_EDITOR_APPS) {
            host.showToast("一个布局最多添加 " + MAX_EDITOR_APPS + " 个应用");
            return;
        }
        EfficientLayoutPatterns.Pattern pattern =
                EfficientLayoutPatterns.byId(editingLayout.patternId);
        int slotIndex = -1;
        int left;
        int top;
        int width;
        int height;
        if (pattern != null) {
            boolean[] used = new boolean[pattern.count];
            for (EfficientLayout.AppWindow existing : editingLayout.apps) {
                if (existing != null && existing.slotIndex >= 0
                        && existing.slotIndex < pattern.count) {
                    used[existing.slotIndex] = true;
                }
            }
            if (preferredSlot >= 0 && preferredSlot < pattern.count
                    && !used[preferredSlot]) {
                slotIndex = preferredSlot;
            } else {
                for (int index = 0; index < pattern.count; index++) {
                    if (!used[index]) {
                        slotIndex = index;
                        break;
                    }
                }
            }
            if (slotIndex < 0) {
                host.showToast("当前布局的 " + pattern.count
                        + " 个窗口已满，请切换布局样式");
                return;
            }
            // Fill the chosen cell directly; cells are ordered left-to-right.
            List<EfficientLayoutGeometry.Rect> cells = EfficientLayoutPatterns.cells(
                    pattern, editingLayout.resolutionWidth, editingLayout.resolutionHeight);
            EfficientLayoutGeometry.Rect cell = cells.get(slotIndex);
            left = cell.left;
            top = cell.top;
            width = cell.width();
            height = cell.height();
        } else {
            int emptyIndex = -1;
            if (preferredEmptyIndex >= 0
                    && preferredEmptyIndex < editingLayout.emptySlots.size()) {
                emptyIndex = preferredEmptyIndex;
            } else if (!editingLayout.emptySlots.isEmpty()) {
                emptyIndex = 0;
            }
            EfficientLayoutGeometry.Rect bounds = null;
            if (emptyIndex >= 0) {
                EfficientLayout.EmptySlot slot = editingLayout.emptySlots.remove(emptyIndex);
                if (slot != null && slot.isValid()) {
                    bounds = new EfficientLayoutGeometry.Rect(
                            slot.x, slot.y, slot.x + slot.width, slot.y + slot.height);
                }
            }
            if (bounds == null) {
                bounds = EfficientLayoutGeometry.placeWithoutOverlap(
                        editingLayout.resolutionWidth, editingLayout.resolutionHeight,
                        occupiedRects());
            }
            if (bounds == null) {
                // 自由布局不限制数量：没有空位时回退到默认窗口位置（可手动拖动）。
                bounds = fallbackPlacement();
            }
            left = bounds.left;
            top = bounds.top;
            width = bounds.width();
            height = bounds.height();
        }
        EfficientLayout.AppWindow window = new EfficientLayout.AppWindow();
        window.instanceKey = app.instanceKey();
        window.componentKey = app.componentKey();
        window.packageName = app.packageName;
        window.label = app.label == null ? app.packageName : app.label;
        window.userId = app.userId();
        window.x = left;
        window.y = top;
        window.width = width;
        window.height = height;
        window.slotIndex = slotIndex;
        if (pattern != null) {
            window.landscape = width >= height;
        }
        editingLayout.apps.add(window);
        if (pattern != null) {
            sortAppsBySlot(editingLayout);
        }
        openedPackages.add(app.packageName);
        renderEditor(false);
        openEditorWindow(window);
        applyEditorWindowZOrder();
        if (page != null) {
            page.invalidate();
        }
        Log.i(TAG, "Layout editor app added: " + app.packageName
                + " bounds=" + left + "," + top + " " + width + "x" + height
                + " slot=" + slotIndex);
    }

    /** Occupied rectangles in design pixels: every app plus reserved empty slots. */
    private List<EfficientLayoutGeometry.Rect> occupiedRects() {
        List<EfficientLayoutGeometry.Rect> occupied = new ArrayList<>();
        if (editingLayout == null) {
            return occupied;
        }
        for (EfficientLayout.AppWindow existing : editingLayout.apps) {
            if (existing != null && existing.isValid()) {
                occupied.add(new EfficientLayoutGeometry.Rect(
                        existing.x, existing.y,
                        existing.x + existing.width, existing.y + existing.height));
            }
        }
        for (EfficientLayout.EmptySlot slot : editingLayout.emptySlots) {
            if (slot != null && slot.isValid()) {
                occupied.add(new EfficientLayoutGeometry.Rect(
                        slot.x, slot.y, slot.x + slot.width, slot.y + slot.height));
            }
        }
        return occupied;
    }

    /** Default window rectangle used when the canvas has no non-overlapping gap left. */
    private EfficientLayoutGeometry.Rect fallbackPlacement() {
        int index = editingLayout.apps.size() + editingLayout.emptySlots.size();
        return EfficientLayoutGeometry.defaultWindowBounds(
                editingLayout.resolutionWidth, editingLayout.resolutionHeight, index);
    }

    /**
     * Adds one empty slot below the thumbnail list. Fixed layouts turn into 自由 first,
     * keeping their empty preset cells as free slots, then the new slot is placed in
     * the first free spot of the canvas.
     */
    public void addEditorSlot() {
        if (editingLayout == null) {
            return;
        }
        EfficientLayoutPatterns.Pattern pattern =
                EfficientLayoutPatterns.byId(editingLayout.patternId);
        if (pattern != null) {
            List<EfficientLayoutGeometry.Rect> cells = EfficientLayoutPatterns.cells(
                    pattern, editingLayout.resolutionWidth, editingLayout.resolutionHeight);
            boolean[] used = new boolean[pattern.count];
            for (EfficientLayout.AppWindow window : editingLayout.apps) {
                if (window != null && window.slotIndex >= 0
                        && window.slotIndex < pattern.count) {
                    used[window.slotIndex] = true;
                }
            }
            editingLayout.emptySlots.clear();
            for (int index = 0; index < cells.size(); index++) {
                if (used[index]) {
                    continue;
                }
                EfficientLayoutGeometry.Rect cell = cells.get(index);
                EfficientLayout.EmptySlot slot = new EfficientLayout.EmptySlot();
                slot.x = cell.left;
                slot.y = cell.top;
                slot.width = cell.width();
                slot.height = cell.height();
                editingLayout.emptySlots.add(slot);
            }
            editingLayout.patternId = EfficientLayoutPatterns.FREE;
            for (EfficientLayout.AppWindow window : editingLayout.apps) {
                if (window != null) {
                    window.slotIndex = -1;
                }
            }
        }
        EfficientLayoutGeometry.Rect bounds = EfficientLayoutGeometry.placeWithoutOverlap(
                editingLayout.resolutionWidth, editingLayout.resolutionHeight,
                occupiedRects());
        if (bounds == null) {
            // 自由布局不限制槽位数量：没有空位时回退到默认窗口位置（可手动拖动）。
            bounds = fallbackPlacement();
        }
        EfficientLayout.EmptySlot slot = new EfficientLayout.EmptySlot();
        slot.x = bounds.left;
        slot.y = bounds.top;
        slot.width = bounds.width();
        slot.height = bounds.height();
        editingLayout.emptySlots.add(slot);
        renderEditor(false);
        Log.i(TAG, "Layout editor empty slot added: bounds=" + bounds.left + ","
                + bounds.top + " " + bounds.width() + "x" + bounds.height()
                + " pattern=" + editingLayout.patternId);
    }

    private void normalizePresetLayout(EfficientLayout layout) {
        if (layout == null) {
            return;
        }
        EfficientLayoutPatterns.Pattern pattern =
                EfficientLayoutPatterns.byId(layout.patternId);
        if (pattern == null) {
            layout.patternId = EfficientLayoutPatterns.FREE;
            for (EfficientLayout.AppWindow window : layout.apps) {
                if (window != null) {
                    window.slotIndex = -1;
                }
            }
            return;
        }
        boolean valid = layout.apps.size() <= pattern.count;
        boolean[] used = new boolean[pattern.count];
        if (valid) {
            for (EfficientLayout.AppWindow window : layout.apps) {
                if (window == null) {
                    continue;
                }
                int slot = window.slotIndex;
                if (slot < 0 || slot >= pattern.count || used[slot]) {
                    valid = false;
                    break;
                }
                used[slot] = true;
            }
        }
        if (!valid) {
            layout.patternId = EfficientLayoutPatterns.FREE;
            for (EfficientLayout.AppWindow window : layout.apps) {
                if (window != null) {
                    window.slotIndex = -1;
                }
            }
        } else {
            layout.emptySlots.clear();
            sortAppsBySlot(layout);
        }
    }

    private void sortAppsBySlot(EfficientLayout layout) {
        if (layout == null) {
            return;
        }
        Collections.sort(layout.apps, (first, second) -> {
            int firstSlot = first == null || first.slotIndex < 0
                    ? Integer.MAX_VALUE : first.slotIndex;
            int secondSlot = second == null || second.slotIndex < 0
                    ? Integer.MAX_VALUE : second.slotIndex;
            return Integer.compare(firstSlot, secondSlot);
        });
    }

    /** Called by MainActivity after the user typed a note for the layout. */
    public void setEditingNote(String note) {
        if (editingLayout == null) {
            return;
        }
        editingLayout.note = note == null ? "" : note.trim();
        renderEditor(false);
    }

    public void editNote() {
        if (editingLayout == null) {
            return;
        }
        suspendPageForDialog();
        host.showNoteDialog(editingLayout.note, note -> {
            resumePageAfterDialog();
            if (editingLayout != null) {
                setEditingNote(note);
            }
        });
    }

    public void addEditorAppFromPicker() {
        addEditorAppFromPickerInternal(-1, -1);
    }

    /** Picker opened from a sidebar placeholder: "slot:N" or "empty:N". */
    public void addEditorAppFromPicker(String itemKey) {
        int preferredSlot = -1;
        int preferredEmpty = -1;
        if (itemKey != null) {
            try {
                if (itemKey.startsWith("slot:")) {
                    preferredSlot = Integer.parseInt(itemKey.substring(5));
                } else if (itemKey.startsWith("empty:")) {
                    preferredEmpty = Integer.parseInt(itemKey.substring(6));
                }
            } catch (NumberFormatException ignored) {
            }
        }
        addEditorAppFromPickerInternal(preferredSlot, preferredEmpty);
    }

    private void addEditorAppFromPickerInternal(int preferredSlot,
                                                int preferredEmpty) {
        if (editingLayout == null) {
            return;
        }
        int remaining = Math.max(1, MAX_EDITOR_APPS - editingLayout.apps.size());
        suspendPageForDialog();
        host.showAppPicker("添加应用到布局（可多选）", host.pickerApps(), remaining, apps -> {
            resumePageAfterDialog();
            if (apps != null) {
                int slot = preferredSlot;
                int empty = preferredEmpty;
                for (LauncherApp app : apps) {
                    addEditorAppInternal(app, slot, empty);
                    slot = -1;
                    empty = -1;
                }
            }
        });
    }

    /** Applies a built-in arrangement preset (or 自由) to the edited layout. */
    public void applyPattern(String patternId) {
        if (editingLayout == null) {
            return;
        }
        if (EfficientLayoutPatterns.FREE.equals(patternId)) {
            EfficientLayoutPatterns.Pattern current =
                    EfficientLayoutPatterns.byId(editingLayout.patternId);
            if (current != null) {
                List<EfficientLayoutGeometry.Rect> cells = EfficientLayoutPatterns.cells(
                        current, editingLayout.resolutionWidth,
                        editingLayout.resolutionHeight);
                boolean[] used = new boolean[current.count];
                for (EfficientLayout.AppWindow window : editingLayout.apps) {
                    if (window != null && window.slotIndex >= 0
                            && window.slotIndex < current.count) {
                        used[window.slotIndex] = true;
                    }
                }
                editingLayout.emptySlots.clear();
                for (int index = 0; index < cells.size(); index++) {
                    if (used[index]) {
                        continue;
                    }
                    EfficientLayoutGeometry.Rect cell = cells.get(index);
                    EfficientLayout.EmptySlot slot = new EfficientLayout.EmptySlot();
                    slot.x = cell.left;
                    slot.y = cell.top;
                    slot.width = cell.width();
                    slot.height = cell.height();
                    editingLayout.emptySlots.add(slot);
                }
            }
            editingLayout.patternId = EfficientLayoutPatterns.FREE;
            for (EfficientLayout.AppWindow window : editingLayout.apps) {
                if (window != null) {
                    window.slotIndex = -1;
                }
            }
            renderEditor(false);
            return;
        }
        EfficientLayoutPatterns.Pattern pattern = EfficientLayoutPatterns.byId(patternId);
        if (pattern == null) {
            return;
        }
        if (editingLayout.apps.size() > pattern.count) {
            host.showToast("当前有 " + editingLayout.apps.size()
                    + " 个应用，超过该布局的 " + pattern.count + " 个窗口");
            return;
        }
        editingLayout.patternId = pattern.id;
        editingLayout.emptySlots.clear();
        sortAppsBySlot(editingLayout);
        List<EfficientLayoutGeometry.Rect> cells = EfficientLayoutPatterns.cells(
                pattern, editingLayout.resolutionWidth, editingLayout.resolutionHeight);
        for (int index = 0; index < editingLayout.apps.size(); index++) {
            EfficientLayout.AppWindow window = editingLayout.apps.get(index);
            if (window == null) {
                continue;
            }
            EfficientLayoutGeometry.Rect cell = cells.get(index);
            window.slotIndex = index;
            window.x = cell.left;
            window.y = cell.top;
            window.width = cell.width();
            window.height = cell.height();
            window.aspectIndex = VirtualWindowState.ASPECT_FREE;
            window.landscape = cell.width() >= cell.height();
            window.maximized = false;
        }
        syncLiveEditorWindows();
        applyEditorWindowZOrder();
        renderEditor(false);
        Log.i(TAG, "Layout pattern applied: " + pattern.id
                + " apps=" + editingLayout.apps.size());
    }

    /** Kills one editor app and removes it from the layout; its preset slot becomes empty. */
    public void killEditorApp(String instanceKey) {
        if (editingLayout == null || TextUtils.isEmpty(instanceKey)) {
            return;
        }
        EditorWindow target = null;
        for (EditorWindow entry : editorWindows) {
            if (entry.window != null
                    && instanceKey.equals(entry.window.instanceKey)) {
                target = entry;
                break;
            }
        }
        if (target == null) {
            int index = editingLayout.indexOfInstance(instanceKey);
            if (index >= 0) {
                editingLayout.apps.remove(index);
            }
            renderEditor(false);
            return;
        }
        String packageName = target.window.packageName;
        removeEditorDraft(target);
        if (target.windowHost != null) {
            target.windowHost.closeHandled = true;
        }
        if (target.controller != null) {
            target.controller.setLayoutSaveCallback(null);
            target.controller.closeWindow(false, true);
        }
        editorWindows.remove(target);
        editorWindowOrder.remove(target);
        editingLayout.apps.remove(target.window);
        boolean stillUsed = false;
        for (EfficientLayout.AppWindow window : editingLayout.apps) {
            if (window != null && packageName.equals(window.packageName)) {
                stillUsed = true;
                break;
            }
        }
        if (!stillUsed) {
            openedPackages.remove(packageName);
            if (!TextUtils.isEmpty(packageName)) {
                host.forceStopPackages(Collections.singleton(packageName), null);
            }
        }
        if (instanceKey.equals(focusedEditorInstance)) {
            focusedEditorInstance = "";
            host.onEditorAppFocused("");
        }
        renderEditor(false);
        Log.i(TAG, "Layout editor app killed: " + packageName);
    }

    /** Brings one editor app window to the top (sidebar thumbnail tap). */
    public void raiseEditorApp(String instanceKey) {
        if (editingLayout == null || TextUtils.isEmpty(instanceKey)) {
            return;
        }
        focusedEditorInstance = instanceKey;
        if (page != null) {
            page.setFocusedInstanceKey(instanceKey);
        }
        for (EditorWindow entry : editorWindows) {
            if (entry.window != null && instanceKey.equals(entry.window.instanceKey)) {
                if (entry.controller != null) {
                    // The tapped app always goes to the very top, even above a
                    // fullscreen or pinned window.
                    entry.controller.activate();
                }
                break;
            }
        }
        host.onEditorAppFocused(instanceKey);
    }

    /** Toggles the pin (top z-order) flag of one editor app. */
    public void toggleEditorAppPin(String instanceKey) {
        if (editingLayout == null || TextUtils.isEmpty(instanceKey)) {
            return;
        }
        for (EfficientLayout.AppWindow window : editingLayout.apps) {
            if (window != null && instanceKey.equals(window.instanceKey)) {
                window.pinned = !window.pinned;
                break;
            }
        }
        applyEditorWindowZOrder();
        renderEditor(false);
        Log.i(TAG, "Layout editor app pin toggled: " + instanceKey);
    }

    /**
     * Stacking order inside the editor: normal windows below maximised windows, and
     * pinned windows on the very top. A sidebar tap temporarily raises the tapped app
     * above everything else.
     */
    private void applyEditorWindowZOrder() {
        for (EditorWindow entry : editorWindows) {
            if (entry.window != null && entry.window.maximized
                    && !entry.window.pinned) {
                bringEditorWindowToFront(entry);
            }
        }
        for (EditorWindow entry : editorWindows) {
            if (entry.window != null && entry.window.pinned) {
                bringEditorWindowToFront(entry);
            }
        }
    }

    /** Raises one editor window and keeps the tracked stacking order in sync. */
    private void bringEditorWindowToFront(EditorWindow entry) {
        if (entry == null || entry.controller == null) {
            return;
        }
        editorWindowOrder.remove(entry);
        editorWindowOrder.add(entry);
        entry.controller.bringToFront();
    }

    /** Moves an editor window to the top of the tracked order after a user focus. */
    private void noteEditorWindowFocused(EditorWindow entry) {
        if (entry == null || !editorWindowOrder.remove(entry)) {
            return;
        }
        editorWindowOrder.add(entry);
    }

    /**
     * Swaps the window position and configuration of two editor apps. Identity (app,
     * instance) stays with the tile the user dragged; only geometry/config move.
     */
    public void swapEditorApps(String firstKey, String secondKey) {
        if (editingLayout == null || TextUtils.isEmpty(firstKey)
                || TextUtils.isEmpty(secondKey) || firstKey.equals(secondKey)) {
            return;
        }
        EfficientLayout.AppWindow first = null;
        EfficientLayout.AppWindow second = null;
        for (EfficientLayout.AppWindow window : editingLayout.apps) {
            if (window == null) {
                continue;
            }
            if (firstKey.equals(window.instanceKey)) {
                first = window;
            }
            if (secondKey.equals(window.instanceKey)) {
                second = window;
            }
        }
        if (first == null || second == null) {
            return;
        }
        int x = first.x;
        int y = first.y;
        int width = first.width;
        int height = first.height;
        int densityDpi = first.densityDpi;
        int aspectIndex = first.aspectIndex;
        boolean landscape = first.landscape;
        int contentRotation = first.contentRotation;
        int slotIndex = first.slotIndex;
        boolean pinned = first.pinned;
        boolean maximized = first.maximized;
        first.x = second.x;
        first.y = second.y;
        first.width = second.width;
        first.height = second.height;
        first.densityDpi = second.densityDpi;
        first.aspectIndex = second.aspectIndex;
        first.landscape = second.landscape;
        first.contentRotation = second.contentRotation;
        first.slotIndex = second.slotIndex;
        first.pinned = second.pinned;
        first.maximized = second.maximized;
        second.x = x;
        second.y = y;
        second.width = width;
        second.height = height;
        second.densityDpi = densityDpi;
        second.aspectIndex = aspectIndex;
        second.landscape = landscape;
        second.contentRotation = contentRotation;
        second.slotIndex = slotIndex;
        second.pinned = pinned;
        second.maximized = maximized;
        EfficientLayoutPatterns.Pattern pattern =
                EfficientLayoutPatterns.byId(editingLayout.patternId);
        if (pattern != null) {
            sortAppsBySlot(editingLayout);
        }
        syncLiveEditorWindows();
        applyEditorWindowZOrder();
        renderEditor(false);
        Log.i(TAG, "Layout editor apps swapped: " + firstKey + " <-> " + secondKey);
    }

    /** Pushes current model geometry into every live editor window. */
    private void syncLiveEditorWindows() {
        for (EditorWindow entry : editorWindows) {
            if (entry.controller != null) {
                entry.controller.setLayoutSaveCallback(null);
            }
        }
        for (EditorWindow entry : editorWindows) {
            if (entry.controller != null && entry.window != null) {
                entry.controller.replaceState(buildEditorWindowState(entry.window));
                entry.controller.setLayoutContentSize(
                        entry.window.width, entry.window.height);
            }
        }
        for (final EditorWindow entry : editorWindows) {
            if (entry.controller != null && entry.window != null) {
                entry.controller.setLayoutSaveCallback(
                        () -> onEditorWindowGeometryChanged(entry));
            }
        }
    }

    public void suspendPageForDialog() {
        if (!pageAttached || editorSuspended) {
            return;
        }
        editorSuspended = true;
        for (EditorWindow window : editorWindows) {
            if (window.controller != null) {
                window.controller.hideForHostedPage();
            }
        }
        for (SlotFloatingEntry entry : slotFloatingEntries) {
            if (entry.controller != null) {
                entry.controller.hideForHostedPage();
            }
        }
        if (slotFloatingDock != null) {
            slotFloatingDock.suspend();
        }
        detachPage();
    }

    public void resumePageAfterDialog() {
        if (!editorSuspended) {
            return;
        }
        editorSuspended = false;
        if (editingLayout == null && editingSlotLayout == null) {
            ensurePageAttached();
            if (page != null) {
                recycleHomeThumbnails();
                page.setHome(slotHomeMode ? buildSlotHomeRows() : buildHomeRows(),
                        slotHomeMode);
            }
            return;
        }
        if (editingSlotLayout != null) {
            ensurePageAttached();
            renderSlotEditor(false);
            for (SlotFloatingEntry entry : slotFloatingEntries) {
                if (entry.controller != null) {
                    entry.controller.showAfterHostedPage();
                }
            }
            if (slotFloatingDock != null) {
                slotFloatingDock.resume();
            }
            return;
        }
        ensurePageAttached();
        renderEditor(false);
        for (EditorWindow window : editorWindows) {
            if (window.controller != null) {
                window.controller.showAfterHostedPage();
            }
        }
    }

    /** Saves the layout, kills every app opened while configuring it, then shows home. */
    public void saveEditor() {
        if (editingLayout == null) {
            return;
        }
        captureEditorWindows();
        editingLayout.updatedAt = System.currentTimeMillis();
        store.saveLayout(editingLayout);
        final EfficientLayout saved = editingLayout.copy();
        final Set<String> killPackages = new HashSet<>(openedPackages);
        releaseEditorWindows();
        editingLayout = null;
        focusedEditorInstance = "";
        host.forceStopPackages(killPackages, () -> handler.post(() -> {
            layouts = store.loadLayouts();
            ensurePageAttached();
            page.setHome(buildHomeRows(), false);
            host.onLayoutSaved(saved);
            Log.i(TAG, "Layout saved: " + saved.id + " killed=" + killPackages.size());
        }));
    }

    /** Discards unsaved edits and ends every app opened for configuration. */
    public void closeEditor() {
        final Set<String> killPackages = new HashSet<>(openedPackages);
        releaseEditorWindows();
        editingLayout = null;
        focusedEditorInstance = "";
        openedPackages.clear();
        host.forceStopPackages(killPackages, () -> handler.post(() -> {
            layouts = store.loadLayouts();
            ensurePageAttached();
            if (page != null) {
                page.setHome(buildHomeRows(), false);
            }
        }));
    }

    /**
     * Closes the editor and all its windows without touching app processes. Used when
     * the page is dismissed or when a layout is opened.
     */
    public void leaveEditor(boolean keepPage) {
        releaseEditorWindows();
        editingLayout = null;
        focusedEditorInstance = "";
        openedPackages.clear();
        if (!keepPage) {
            editorCanvas.setEmpty();
        }
    }

    /** Releases the slot-layout editor's floating windows without touching processes. */
    private void leaveSlotEditor(boolean keepPage) {
        releaseSlotFloatingWindows();
        editingSlotLayout = null;
    }

    // -------------------------------------------------------------- page

    private void ensurePageAttached() {
        if (pageAttached && page != null) {
            return;
        }
        WindowManager manager = host.windowManager();
        if (manager == null) {
            return;
        }
        page = new EfficientLayoutOverlayView(host.context());
        page.setListener(pageListener);
        pageParams = createPageParams();
        try {
            manager.addView(page, pageParams);
            pageAttached = true;
        } catch (RuntimeException e) {
            Log.w(TAG, "Layout page overlay rejected: " + e.getClass().getSimpleName());
            pageParams.type = WindowManager.LayoutParams.TYPE_APPLICATION_ATTACHED_DIALOG;
            pageParams.token = host.windowToken();
            try {
                manager.addView(page, pageParams);
                pageAttached = true;
            } catch (RuntimeException second) {
                pageParams.type = WindowManager.LayoutParams.TYPE_APPLICATION_PANEL;
                try {
                    manager.addView(page, pageParams);
                    pageAttached = true;
                } catch (RuntimeException third) {
                    Log.w(TAG, "Layout page unavailable: "
                            + third.getClass().getSimpleName());
                    page = null;
                    pageParams = null;
                }
            }
        }
        if (pageAttached) {
            host.onLayoutLayersChanged();
        }
    }

    private void detachPage() {
        if (!pageAttached || page == null) {
            pageAttached = false;
            return;
        }
        pageAttached = false;
        try {
            host.windowManager().removeViewImmediate(page);
        } catch (RuntimeException e) {
            Log.w(TAG, "Remove layout page failed: " + e.getClass().getSimpleName());
        }
    }

    /**
     * Re-attaches the page above newly added overlays without losing its state, then
     * puts the editor app windows back above the page in their tracked z-order.
     */
    public void raise() {
        if (!pageAttached || page == null || pageParams == null) {
            return;
        }
        WindowManager manager = host.windowManager();
        if (manager == null) {
            return;
        }
        try {
            manager.removeViewImmediate(page);
            manager.addView(page, pageParams);
        } catch (RuntimeException e) {
            Log.w(TAG, "Raise layout page failed: " + e.getClass().getSimpleName());
        }
        for (EditorWindow entry : new ArrayList<>(editorWindowOrder)) {
            if (entry != null && editorWindows.contains(entry)
                    && entry.controller != null) {
                entry.controller.bringToFront();
            }
        }
        for (SlotFloatingEntry entry : new ArrayList<>(slotFloatingEntries)) {
            if (entry != null && slotFloatingEntries.contains(entry)
                    && entry.controller != null) {
                entry.controller.bringToFront();
            }
        }
        if (slotFloatingDock != null && slotFloatingDock.isAttached()) {
            slotFloatingDock.raise();
        }
    }

    public void hideForHostedPage() {
        if (pageAttached) {
            detachPage();
        }
        for (EditorWindow window : editorWindows) {
            if (window.controller != null) {
                window.controller.hideForHostedPage();
            }
        }
        for (SlotFloatingEntry entry : slotFloatingEntries) {
            if (entry.controller != null) {
                entry.controller.hideForHostedPage();
            }
        }
        if (slotFloatingDock != null) {
            slotFloatingDock.suspend();
        }
    }

    public void showAfterHostedPage() {
        if (editingLayout != null || editingSlotLayout != null) {
            return;
        }
        if (!pageAttached && page != null) {
            ensurePageAttached();
        }
    }

    private WindowManager.LayoutParams createPageParams() {
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                Math.max(1, host.displayWidth()), Math.max(1, host.displayHeight()),
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        params.x = host.displayLeft();
        params.y = host.displayTop();
        params.setTitle("OneStep efficient layout");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            params.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            params.setFitInsetsTypes(0);
        }
        return params;
    }

    // ------------------------------------------------------------ home data

    private List<EfficientLayoutOverlayView.HomeRow> homeRows = new ArrayList<>();
    private List<EfficientLayoutOverlayView.HomeRow> slotHomeRows = new ArrayList<>();

    private List<EfficientLayoutOverlayView.HomeRow> buildHomeRows() {
        List<EfficientLayoutOverlayView.HomeRow> rows = new ArrayList<>();
        for (EfficientLayout layout : layouts) {
            rows.add(new EfficientLayoutOverlayView.HomeRow(
                    layout.id,
                    layout.displayNote(),
                    layout.resolutionLabel(),
                    renderThumbnail(layout),
                    layout.appCount()));
        }
        homeRows = rows;
        return rows;
    }

    private List<EfficientLayoutOverlayView.HomeRow> buildSlotHomeRows() {
        List<EfficientLayoutOverlayView.HomeRow> rows = new ArrayList<>();
        for (SlotLayout layout : slotLayouts) {
            rows.add(new EfficientLayoutOverlayView.HomeRow(
                    layout.id,
                    layout.displayNote(),
                    "",
                    renderSlotLayoutThumbnail(layout),
                    layout.contentCount() + layout.floatingWindowCount()));
        }
        slotHomeRows = rows;
        return rows;
    }

    private void recycleHomeThumbnails() {
        for (EfficientLayoutOverlayView.HomeRow row : homeRows) {
            if (row != null && row.thumbnail != null && !row.thumbnail.isRecycled()) {
                row.thumbnail.recycle();
            }
        }
        homeRows.clear();
        for (EfficientLayoutOverlayView.HomeRow row : slotHomeRows) {
            if (row != null && row.thumbnail != null && !row.thumbnail.isRecycled()) {
                row.thumbnail.recycle();
            }
        }
        slotHomeRows.clear();
    }

    /** Small preview of a slot layout: side slots on the left, the main slot on the right. */
    private Bitmap renderSlotLayoutThumbnail(SlotLayout layout) {
        Bitmap bitmap = Bitmap.createBitmap(HOME_THUMB_WIDTH, HOME_THUMB_HEIGHT,
                Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.drawColor(0xff05070a);
        thumbnailPaint.setColor(0xff0b0f14);
        canvas.drawRect(4, 4, HOME_THUMB_WIDTH - 4, HOME_THUMB_HEIGHT - 4,
                thumbnailPaint);
        float mainLeft = HOME_THUMB_WIDTH * 0.66f;
        float mainW = HOME_THUMB_WIDTH - mainLeft - 10;
        float mainH = HOME_THUMB_HEIGHT - 16;
        if (mainH > mainW * 16f / 9f) {
            mainH = mainW * 16f / 9f;
        }
        float mainTop = 8 + (HOME_THUMB_HEIGHT - 16 - mainH) / 2f;
        thumbnailPaint.setColor(0xff23303c);
        canvas.drawRect(mainLeft, mainTop, mainLeft + mainW, mainTop + mainH,
                thumbnailPaint);
        drawSlotThumbIcon(canvas, layout.mainSlot, mainLeft, mainTop, mainW, mainH);
        int sideCount = Math.min(6, layout.sideSlotCount());
        float pad = 6;
        float gap = 3;
        float tileW = (mainLeft - pad - gap - 4) / 2f;
        float tileH = Math.min(28, (HOME_THUMB_HEIGHT - pad * 2 - gap * 2) / 3f);
        for (int index = 0; index < sideCount; index++) {
            int row = index / 2;
            int col = index % 2;
            float left = pad + col * (tileW + gap);
            float top = pad + row * (tileH + gap);
            thumbnailPaint.setColor(0xff1b2630);
            canvas.drawRect(left, top, left + tileW, top + tileH, thumbnailPaint);
            drawSlotThumbIcon(canvas, layout.contentAt(index), left, top, tileW, tileH);
        }
        return bitmap;
    }

    private void drawSlotThumbIcon(Canvas canvas, SlotLayout.SlotContent content,
                                   float left, float top, float width, float height) {
        if (content == null || !content.isValid() || width <= 1 || height <= 1) {
            return;
        }
        Drawable icon = slotContentIcon(content);
        if (icon == null) {
            return;
        }
        int iconSize = Math.max(3, Math.round(Math.min(width, height) * 0.62f));
        int iconLeft = Math.round(left + (width - iconSize) / 2f);
        int iconTop = Math.round(top + (height - iconSize) / 2f);
        icon.setBounds(iconLeft, iconTop, iconLeft + iconSize, iconTop + iconSize);
        icon.draw(canvas);
    }

    private Drawable slotContentIcon(SlotLayout.SlotContent content) {
        if (content == null || !content.isValid()) {
            return null;
        }
        if (content.isLayout()) {
            return layoutThumbDrawable(content.layoutId);
        }
        LauncherApp app = resolveSlotContentApp(content);
        return app == null ? null : app.icon;
    }

    private LauncherApp resolveSlotContentApp(SlotLayout.SlotContent content) {
        if (content == null || !content.isApp()) {
            return null;
        }
        EfficientLayout.AppWindow temp = new EfficientLayout.AppWindow();
        temp.instanceKey = content.instanceKey;
        temp.componentKey = content.componentKey;
        temp.packageName = content.packageName;
        temp.label = content.label;
        temp.userId = content.userId;
        return host.resolveApp(temp);
    }

    private Drawable layoutThumbDrawable(String layoutId) {
        if (TextUtils.isEmpty(layoutId)) {
            return null;
        }
        Drawable cached = slotLayoutIcons.get(layoutId);
        if (cached != null) {
            return cached;
        }
        EfficientLayout layout = store.loadLayout(layoutId);
        if (layout == null) {
            return null;
        }
        Bitmap bitmap = renderThumbnail(layout);
        if (bitmap == null) {
            return null;
        }
        Drawable drawable = new BitmapDrawable(host.context().getResources(), bitmap);
        slotLayoutIcons.put(layoutId, drawable);
        return drawable;
    }

    private Bitmap renderThumbnail(EfficientLayout layout) {
        if (layout == null || layout.isEmpty()) {
            return null;
        }
        Bitmap bitmap = Bitmap.createBitmap(HOME_THUMB_WIDTH, HOME_THUMB_HEIGHT,
                Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.drawColor(0xff05070a);
        EfficientLayoutGeometry.Fit fit = EfficientLayoutGeometry.fit(
                layout.resolutionWidth, layout.resolutionHeight,
                HOME_THUMB_WIDTH, HOME_THUMB_HEIGHT);
        thumbnailPaint.setColor(0xff0b0f14);
        canvas.drawRect(fit.offsetX, fit.offsetY,
                fit.offsetX + fit.canvasWidth, fit.offsetY + fit.canvasHeight,
                thumbnailPaint);
        for (EfficientLayout.AppWindow window : layout.apps) {
            if (window == null || !window.isValid()) {
                continue;
            }
            EfficientLayoutGeometry.Rect rect = window.maximized
                    ? fit.map(0, 0, layout.resolutionWidth, layout.resolutionHeight)
                    : fit.map(window.x, window.y,
                    window.x + window.width, window.y + window.height);
            thumbnailPaint.setColor(0xff23303c);
            canvas.drawRect(rect.left, rect.top, rect.right, rect.bottom, thumbnailPaint);
            thumbnailPaint.setColor(0xff3b4d5e);
            int iconSize = Math.max(2, Math.min(HOME_THUMB_WIDTH / 6,
                    Math.min(rect.width(), rect.height()) / 2));
            canvas.drawRect(rect.left + 2, rect.top + 2,
                    rect.left + 2 + iconSize, rect.top + 2 + iconSize, thumbnailPaint);
            LauncherApp app = host.resolveApp(window);
            if (app != null && app.icon != null) {
                app.icon.setBounds(rect.left + 2, rect.top + 2,
                        rect.left + 2 + iconSize, rect.top + 2 + iconSize);
                app.icon.draw(canvas);
            }
        }
        return bitmap;
    }

    // ----------------------------------------------------------- slot layout

    /** Switches the home page to the 高效布局 tab. */
    public void showEfficientHomeTab() {
        if (!pageAttached) {
            return;
        }
        leaveEditor(false);
        leaveSlotEditor(false);
        slotHomeMode = false;
        layouts = store.loadLayouts();
        editingLayout = null;
        editingSlotLayout = null;
        ensurePageAttached();
        recycleHomeThumbnails();
        page.setHome(buildHomeRows(), false);
    }

    /** Switches the home page to the slot布局 tab on the right of 高效布局. */
    public void showSlotHomeTab() {
        if (!pageAttached) {
            return;
        }
        leaveEditor(false);
        leaveSlotEditor(false);
        slotHomeMode = true;
        slotLayouts = slotLayoutStore.loadLayouts();
        editingLayout = null;
        editingSlotLayout = null;
        ensurePageAttached();
        recycleHomeThumbnails();
        page.setHome(buildSlotHomeRows(), true);
    }

    /** Opens the slot-layout editor directly; no resolution dialog is involved. */
    public void openSlotEditor(String layoutId, Bitmap oneStepBackdrop) {
        leaveEditor(false);
        leaveSlotEditor(false);
        SlotLayout layout;
        if (TextUtils.isEmpty(layoutId)) {
            slotLayouts = slotLayoutStore.loadLayouts();
            layout = SlotLayout.create();
            layout.note = "slot布局 " + (slotLayouts.size() + 1);
        } else {
            layout = slotLayoutStore.loadLayout(layoutId);
            if (layout == null) {
                host.showToast("布局不存在");
                return;
            }
            layout.ensureSideSlotCount(Math.max(1, layout.sideSlotCount()));
        }
        editingSlotLayout = layout;
        editorBackground = oneStepBackdrop != null ? oneStepBackdrop : background;
        ensurePageAttached();
        renderSlotEditor(true);
        Log.i(TAG, "Slot layout editor opened: id=" + layout.id
                + " sides=" + layout.sideSlotCount()
                + " contents=" + layout.contentCount()
                + " floats=" + layout.floatingWindowCount());
    }

    private String slotEditorTitle() {
        if (editingSlotLayout == null) {
            return "新建slot布局";
        }
        boolean saved = !TextUtils.isEmpty(editingSlotLayout.id)
                && slotLayoutStore.loadLayout(editingSlotLayout.id) != null;
        return saved ? "编辑slot布局" : "新建slot布局";
    }

    private void renderSlotEditor(boolean rebuildWindows) {
        if (editingSlotLayout == null) {
            return;
        }
        ensurePageAttached();
        if (page == null) {
            return;
        }
        if (rebuildWindows) {
            releaseSlotFloatingWindows();
            for (SlotLayout.FloatingWindow window
                    : new ArrayList<>(editingSlotLayout.floatingWindows)) {
                openSlotFloatingWindow(window);
            }
        }
        page.setSlotEditor(slotEditorTitle(), editingSlotLayout, editorBackground,
                buildSlotTiles(), buildSlotMainTile());
        for (SlotFloatingEntry entry : slotFloatingEntries) {
            if (entry != null && entry.controller != null) {
                entry.controller.bringToFront();
            }
        }
        host.onLayoutLayersChanged();
    }

    private List<EfficientLayoutOverlayView.SlotTile> buildSlotTiles() {
        List<EfficientLayoutOverlayView.SlotTile> tiles = new ArrayList<>();
        if (editingSlotLayout == null) {
            return tiles;
        }
        for (int index = 0; index < editingSlotLayout.sideSlotCount(); index++) {
            tiles.add(buildSlotTile("side:" + index,
                    editingSlotLayout.contentAt(index)));
        }
        return tiles;
    }

    private EfficientLayoutOverlayView.SlotTile buildSlotMainTile() {
        return buildSlotTile("main",
                editingSlotLayout == null ? null : editingSlotLayout.mainSlot);
    }

    private EfficientLayoutOverlayView.SlotTile buildSlotTile(String key,
                                                              SlotLayout.SlotContent content) {
        if (content == null || !content.isValid()) {
            return new EfficientLayoutOverlayView.SlotTile(key, "", "", null, true);
        }
        if (content.isLayout()) {
            EfficientLayout layout = store.loadLayout(content.layoutId);
            String label = layout != null ? layout.displayNote()
                    : (!TextUtils.isEmpty(content.label) ? content.label : "布局已删除");
            return new EfficientLayoutOverlayView.SlotTile(key, label, "高效布局",
                    layout == null ? null : layoutThumbDrawable(content.layoutId), false);
        }
        LauncherApp app = resolveSlotContentApp(content);
        String label = !TextUtils.isEmpty(content.label) ? content.label
                : app != null && !TextUtils.isEmpty(app.label) ? app.label
                : content.packageName;
        return new EfficientLayoutOverlayView.SlotTile(key, label, "",
                app == null ? null : app.icon, false);
    }

    /** Slot tile tapped: choose an app or a saved 高效布局 for that slot. */
    public void pickSlotContent(String key) {
        if (editingSlotLayout == null || editingSlotLayout.contentAt(key) == null) {
            return;
        }
        boolean hasLayouts = !store.loadLayouts().isEmpty();
        suspendPageForDialog();
        host.showSlotSourceDialog(hasLayouts, new SlotSourceCallback() {
            @Override
            public void onApp() {
                host.showAppPicker("选择应用", host.pickerApps(), 1, apps -> {
                    if (editingSlotLayout != null && apps != null && !apps.isEmpty()) {
                        assignSlotApp(key, apps.get(0));
                    }
                    resumePageAfterDialog();
                });
            }

            @Override
            public void onLayout() {
                List<EfficientLayout> available = store.loadLayouts();
                host.showEfficientLayoutPicker(available, layout -> {
                    if (editingSlotLayout != null && layout != null) {
                        assignSlotLayout(key, layout);
                    }
                    resumePageAfterDialog();
                });
            }

            @Override
            public void onCancel() {
                resumePageAfterDialog();
            }
        });
    }

    public void assignSlotApp(String key, LauncherApp app) {
        if (editingSlotLayout == null || app == null) {
            return;
        }
        SlotLayout.SlotContent target = editingSlotLayout.contentAt(key);
        if (target == null) {
            return;
        }
        setSlotAppContent(target, app);
        renderSlotEditor(false);
    }

    private static void setSlotAppContent(SlotLayout.SlotContent target,
                                          LauncherApp app) {
        resetSlotContent(target);
        target.kind = SlotLayout.KIND_APP;
        target.instanceKey = app.instanceKey();
        target.componentKey = app.componentName == null ? ""
                : app.componentName.flattenToString();
        target.packageName = app.packageName == null ? "" : app.packageName;
        target.label = app.label == null ? target.packageName : app.label;
        target.userId = app.userId();
    }

    public void assignSlotLayout(String key, EfficientLayout layout) {
        if (editingSlotLayout == null || layout == null) {
            return;
        }
        SlotLayout.SlotContent target = editingSlotLayout.contentAt(key);
        if (target == null) {
            return;
        }
        resetSlotContent(target);
        target.kind = SlotLayout.KIND_LAYOUT;
        target.layoutId = layout.id;
        target.label = layout.displayNote();
        renderSlotEditor(false);
    }

    public void clearSlotContent(String key) {
        if (editingSlotLayout == null) {
            return;
        }
        SlotLayout.SlotContent target = editingSlotLayout.contentAt(key);
        if (target == null) {
            return;
        }
        resetSlotContent(target);
        renderSlotEditor(false);
    }

    private static void resetSlotContent(SlotLayout.SlotContent content) {
        content.kind = SlotLayout.KIND_EMPTY;
        content.instanceKey = "";
        content.componentKey = "";
        content.packageName = "";
        content.label = "";
        content.userId = 0;
        content.layoutId = "";
    }

    private static void copySlotContent(SlotLayout.SlotContent target,
                                        SlotLayout.SlotContent source) {
        target.kind = source.kind;
        target.instanceKey = source.instanceKey;
        target.componentKey = source.componentKey;
        target.packageName = source.packageName;
        target.label = source.label;
        target.userId = source.userId;
        target.layoutId = source.layoutId;
    }

    public void swapSlotContents(String firstKey, String secondKey) {
        if (editingSlotLayout == null || TextUtils.isEmpty(firstKey)
                || TextUtils.isEmpty(secondKey) || firstKey.equals(secondKey)) {
            return;
        }
        SlotLayout.SlotContent first = editingSlotLayout.contentAt(firstKey);
        SlotLayout.SlotContent second = editingSlotLayout.contentAt(secondKey);
        if (first == null || second == null) {
            return;
        }
        SlotLayout.SlotContent temp = first.copy();
        copySlotContent(first, second);
        copySlotContent(second, temp);
        renderSlotEditor(false);
        Log.i(TAG, "Slot layout contents swapped: " + firstKey + " <-> " + secondKey);
    }

    public void addSlotLayoutSideSlot() {
        if (editingSlotLayout == null) {
            return;
        }
        if (editingSlotLayout.sideSlotCount() >= SlotLayout.MAX_SIDE_SLOTS) {
            host.showToast("最多添加 " + SlotLayout.MAX_SIDE_SLOTS + " 个侧边slot");
            return;
        }
        editingSlotLayout.sideSlots.add(new SlotLayout.SlotContent());
        renderSlotEditor(false);
    }

    public void editSlotNote() {
        if (editingSlotLayout == null) {
            return;
        }
        suspendPageForDialog();
        host.showNoteDialog(editingSlotLayout.note, note -> {
            resumePageAfterDialog();
            if (editingSlotLayout != null) {
                editingSlotLayout.note = note == null ? "" : note.trim();
                renderSlotEditor(false);
            }
        });
    }

    public void saveSlotEditor() {
        if (editingSlotLayout == null) {
            return;
        }
        captureSlotFloatingStates();
        editingSlotLayout.updatedAt = System.currentTimeMillis();
        slotLayoutStore.saveLayout(editingSlotLayout);
        final SlotLayout saved = editingSlotLayout.copy();
        final Set<String> killPackages = new HashSet<>(slotFloatingOpenedPackages);
        leaveSlotEditor(false);
        host.forceStopPackages(killPackages, () -> handler.post(() -> {
            slotLayouts = slotLayoutStore.loadLayouts();
            ensurePageAttached();
            if (page != null) {
                page.setHome(buildSlotHomeRows(), true);
            }
            host.onSlotLayoutSaved(saved);
            Log.i(TAG, "Slot layout saved: " + saved.id + " killed=" + killPackages.size());
        }));
    }

    /** Discards unsaved slot-layout edits and ends its floating-window apps. */
    public void closeSlotEditor() {
        if (editingSlotLayout == null) {
            return;
        }
        final Set<String> killPackages = new HashSet<>(slotFloatingOpenedPackages);
        leaveSlotEditor(false);
        host.forceStopPackages(killPackages, () -> handler.post(() -> {
            slotLayouts = slotLayoutStore.loadLayouts();
            ensurePageAttached();
            if (page != null) {
                page.setHome(buildSlotHomeRows(), true);
            }
        }));
    }

    public void requestDeleteSlotLayout(String layoutId) {
        if (TextUtils.isEmpty(layoutId) || editingSlotLayout != null) {
            return;
        }
        SlotLayout target = null;
        for (SlotLayout layout : slotLayouts) {
            if (layout != null && layoutId.equals(layout.id)) {
                target = layout;
                break;
            }
        }
        if (target == null) {
            return;
        }
        final String id = target.id;
        final String label = target.displayNote();
        suspendPageForDialog();
        host.showDeleteLayoutConfirm(label, () -> {
            deleteSlotLayout(id);
            resumePageAfterDialog();
        }, this::resumePageAfterDialog);
    }

    private void deleteSlotLayout(String layoutId) {
        slotLayoutStore.delete(layoutId);
        slotLayouts = slotLayoutStore.loadLayouts();
        recycleHomeThumbnails();
        if (pageAttached && page != null) {
            page.setHome(buildSlotHomeRows(), true);
        }
        Log.i(TAG, "Slot layout deleted: id=" + layoutId
                + " remaining=" + slotLayouts.size());
    }

    private void reorderSlotLayouts(List<String> orderedIds) {
        if (orderedIds == null || orderedIds.isEmpty()) {
            return;
        }
        Map<String, SlotLayout> byId = new HashMap<>();
        for (SlotLayout layout : slotLayouts) {
            byId.put(layout.id, layout);
        }
        List<SlotLayout> reordered = new ArrayList<>();
        for (String id : orderedIds) {
            SlotLayout layout = byId.remove(id);
            if (layout != null) {
                reordered.add(layout);
            }
        }
        reordered.addAll(byId.values());
        slotLayouts = reordered;
        slotLayoutStore.saveLayouts(slotLayouts);
    }

    /** Opens a saved slot layout after prompting when apps already occupy slots. */
    public void requestOpenSlotLayout(String layoutId) {
        if (TextUtils.isEmpty(layoutId)) {
            return;
        }
        String occupants = host.describeSlotOccupants();
        if (TextUtils.isEmpty(occupants)) {
            host.onOpenSlotLayout(layoutId);
            return;
        }
        suspendPageForDialog();
        host.showSlotLayoutOpenConfirm(occupants, () -> {
            resumePageAfterDialog();
            host.onOpenSlotLayout(layoutId);
        }, this::resumePageAfterDialog);
    }

    // ------------------------------------------------ slot layout floats

    public void addSlotFloatingWindow() {
        if (editingSlotLayout == null) {
            return;
        }
        suspendPageForDialog();
        host.showAppPicker("选择浮窗应用", host.pickerApps(), 1, apps -> {
            resumePageAfterDialog();
            if (editingSlotLayout == null || apps == null || apps.isEmpty()) {
                return;
            }
            addSlotFloatingWindow(apps.get(0));
        });
    }

    private void addSlotFloatingWindow(LauncherApp app) {
        if (editingSlotLayout == null || app == null) {
            return;
        }
        int existing = editingSlotLayout.indexOfFloatingWindow(
                app.instanceKey(), app.packageName);
        if (existing >= 0) {
            SlotLayout.FloatingWindow window = editingSlotLayout.floatingWindows.get(existing);
            for (SlotFloatingEntry entry : slotFloatingEntries) {
                if (entry.window == window && entry.controller != null) {
                    entry.controller.activate();
                    return;
                }
            }
            openSlotFloatingWindow(window);
            return;
        }
        SlotLayout.FloatingWindow window = new SlotLayout.FloatingWindow();
        window.instanceKey = app.instanceKey();
        window.componentKey = app.componentName == null ? ""
                : app.componentName.flattenToString();
        window.packageName = app.packageName == null ? "" : app.packageName;
        window.label = app.label == null ? window.packageName : app.label;
        window.userId = app.userId();
        window.state = null;
        editingSlotLayout.floatingWindows.add(window);
        openSlotFloatingWindow(window);
        renderSlotEditor(false);
    }

    private LauncherApp resolveSlotFloatingApp(SlotLayout.FloatingWindow window) {
        if (window == null) {
            return null;
        }
        EfficientLayout.AppWindow temp = new EfficientLayout.AppWindow();
        temp.instanceKey = window.instanceKey;
        temp.componentKey = window.componentKey;
        temp.packageName = window.packageName;
        temp.label = window.label;
        temp.userId = window.userId;
        return host.resolveApp(temp);
    }

    private void openSlotFloatingWindow(final SlotLayout.FloatingWindow window) {
        if (window == null || !window.isValid() || editingSlotLayout == null) {
            return;
        }
        for (SlotFloatingEntry existing : slotFloatingEntries) {
            if (existing.window == window) {
                return;
            }
        }
        LauncherApp app = resolveSlotFloatingApp(window);
        if (app == null) {
            host.showToast("应用未安装：" + window.packageName);
            return;
        }
        final SlotFloatHost windowHost = new SlotFloatHost();
        VirtualWindowController controller = new VirtualWindowController(windowHost,
                (context, target, restartApp) -> {
                    LayoutContentFactory contentFactory = factory;
                    if (contentFactory == null) {
                        return null;
                    }
                    return contentFactory.create(context, target);
                });
        windowHost.controller = controller;
        SlotFloatingEntry entry = new SlotFloatingEntry();
        entry.window = window;
        entry.app = app;
        entry.controller = controller;
        entry.host = windowHost;
        windowHost.entry = entry;
        slotFloatingEntries.add(entry);
        boolean shown = controller.showApp(app, true);
        if (!shown) {
            windowHost.ignoreClose = true;
            slotFloatingEntries.remove(entry);
            if (editingSlotLayout != null) {
                editingSlotLayout.floatingWindows.remove(window);
            }
            refreshSlotFloatingDock();
            return;
        }
        slotFloatingOpenedPackages.add(app.packageName);
        controller.bringToFront();
        host.onLayoutLayersChanged();
        Log.i(TAG, "Slot layout floating window opened: " + app.packageName);
    }

    private void captureSlotFloatingStates() {
        for (SlotFloatingEntry entry : slotFloatingEntries) {
            if (entry == null || entry.window == null || entry.controller == null) {
                continue;
            }
            VirtualWindowState state = entry.controller.currentState();
            if (state != null) {
                entry.window.state = state.copy();
            }
        }
    }

    private Set<String> releaseSlotFloatingWindows() {
        Set<String> packages = new HashSet<>(slotFloatingOpenedPackages);
        List<SlotFloatingEntry> closing = new ArrayList<>(slotFloatingEntries);
        slotFloatingEntries.clear();
        for (SlotFloatingEntry entry : closing) {
            entry.ignoreClose = true;
            if (entry.controller != null) {
                entry.controller.setLayoutSaveCallback(null);
                entry.controller.closeWindow(false);
            }
        }
        slotFloatingOpenedPackages.clear();
        if (slotFloatingDock != null) {
            slotFloatingDock.release();
            slotFloatingDock = null;
        }
        slotFloatingDockControllers.clear();
        return packages;
    }

    private void onSlotFloatingWindowClosed(SlotFloatingEntry entry) {
        if (entry == null || !slotFloatingEntries.remove(entry)) {
            return;
        }
        if (entry.window != null && editingSlotLayout != null) {
            editingSlotLayout.floatingWindows.remove(entry.window);
        }
        if (entry.app != null) {
            slotFloatingOpenedPackages.remove(entry.app.packageName);
        }
        if (entry.controller != null) {
            entry.controller.setLayoutSaveCallback(null);
        }
        refreshSlotFloatingDock();
        if (pageAttached && editingSlotLayout != null) {
            renderSlotEditor(false);
        }
    }

    private void refreshSlotFloatingDock() {
        if (editingSlotLayout == null) {
            if (slotFloatingDock != null) {
                slotFloatingDock.release();
                slotFloatingDock = null;
            }
            slotFloatingDockControllers.clear();
            return;
        }
        List<MinimizedWindowDock.Item> items = new ArrayList<>();
        slotFloatingDockControllers.clear();
        for (SlotFloatingEntry entry : slotFloatingEntries) {
            if (entry == null || entry.controller == null
                    || !entry.controller.isMinimized()) {
                continue;
            }
            LauncherApp app = entry.app != null ? entry.app : entry.controller.currentApp();
            if (app == null) {
                continue;
            }
            items.add(new MinimizedWindowDock.Item(app.packageName, app.icon));
            slotFloatingDockControllers.add(entry.controller);
        }
        if (items.isEmpty()) {
            if (slotFloatingDock != null) {
                slotFloatingDock.setItems(Collections.<MinimizedWindowDock.Item>emptyList());
            }
            return;
        }
        if (slotFloatingDock == null) {
            slotFloatingDock = new MinimizedWindowDock(new MinimizedWindowDock.Host() {
                @Override
                public Context context() {
                    return host.context();
                }

                @Override
                public WindowManager windowManager() {
                    return host.windowManager();
                }

                @Override
                public IBinder windowToken() {
                    return host.windowToken();
                }

                @Override
                public int areaWidth() {
                    return host.displayWidth();
                }

                @Override
                public int areaHeight() {
                    return host.displayHeight();
                }

                @Override
                public int dp(float value) {
                    return host.dp(value);
                }

                @Override
                public boolean floatingBallOnRight() {
                    return false;
                }

                @Override
                public void onRestore(int index) {
                    VirtualWindowController controller =
                            index >= 0 && index < slotFloatingDockControllers.size()
                                    ? slotFloatingDockControllers.get(index) : null;
                    if (controller != null) {
                        controller.restoreFromMinimized();
                    }
                }
            });
        }
        slotFloatingDock.setItems(items);
        slotFloatingDock.raise();
    }

    private final class SlotFloatHost implements VirtualWindowController.Host {
        SlotFloatingEntry entry;
        VirtualWindowController controller;
        boolean ignoreClose;

        @Override
        public Context context() {
            return host.context();
        }

        @Override
        public WindowManager windowManager() {
            return host.windowManager();
        }

        @Override
        public IBinder windowToken() {
            return host.windowToken();
        }

        @Override
        public int areaWidth() {
            return Math.max(1, host.displayWidth());
        }

        @Override
        public int areaHeight() {
            return Math.max(1, host.displayHeight());
        }

        @Override
        public int areaLeft() {
            return host.displayLeft();
        }

        @Override
        public int areaTop() {
            return host.displayTop();
        }

        @Override
        public String displayKey() {
            return host.displayKey();
        }

        @Override
        public OneStepSettingsStore settingsStore() {
            return host.settingsStore();
        }

        @Override
        public LauncherAppRepository launcherAppRepository() {
            return host.launcherAppRepository();
        }

        @Override
        public int dp(float value) {
            return host.dp(value);
        }

        @Override
        public void onWindowVisibilityChanged(boolean visible) {
            if (visible) {
                return;
            }
            handler.post(() -> {
                if (ignoreClose || entry == null || entry.controller == null) {
                    return;
                }
                if (entry.controller.isMinimized()) {
                    refreshSlotFloatingDock();
                } else if (!entry.controller.isShowing()) {
                    onSlotFloatingWindowClosed(entry);
                }
            });
        }

        @Override
        public void onWindowFocused() {
        }

        @Override
        public void onWindowStateChanged() {
            // Restore can start from the dock's own tap: update it after the touch
            // dispatch instead of detaching it mid-gesture.
            handler.post(EfficientLayoutController.this::refreshSlotFloatingDock);
        }

        @Override
        public void onWindowRaised() {
            host.onEditorWindowRaised();
        }

        @Override
        public boolean isTopFloatingWindow() {
            return false;
        }

        @Override
        public int floatingWindowIndex() {
            int index = slotFloatingEntries.indexOf(entry);
            return Math.max(0, index);
        }

        @Override
        public void onOpenFailed(String packageName, String reason) {
            host.showToast("无法打开 " + packageName
                    + (TextUtils.isEmpty(reason) ? "" : "：" + reason));
            onSlotFloatingWindowClosed(entry);
        }

        @Override
        public void onMoveToSideSlot(LauncherApp app) {
            host.showToast("slot布局编辑器不支持此操作");
        }

        @Override
        public VirtualWindowState loadWindowState(String packageKey) {
            SlotLayout.FloatingWindow window = entry == null ? null : entry.window;
            return window == null || window.state == null ? null : window.state.copy();
        }

        @Override
        public void saveWindowState(String packageKey, VirtualWindowState state) {
            if (entry == null || entry.window == null || state == null) {
                return;
            }
            entry.window.state = state.copy();
            handler.post(EfficientLayoutController.this::refreshSlotFloatingDock);
        }
    }

    // ---------------------------------------------------------- editor page

    private void renderEditor(boolean rebuildWindows) {
        if (editingLayout == null) {
            return;
        }
        ensurePageAttached();
        if (page == null) {
            return;
        }
        int width = page.getWidth() > 0 ? page.getWidth() : host.displayWidth();
        int height = page.getHeight() > 0 ? page.getHeight() : host.displayHeight();
        float margin = host.dp(EfficientLayoutOverlayView.EDITOR_MARGIN_DP);
        float canvasLeft = host.dp(EfficientLayoutOverlayView.CANVAS_LEFT_DP);
        float top = topInsetPx(host.context())
                + host.dp(EfficientLayoutOverlayView.EDITOR_TOP_BAR_DP);
        float availableWidth = Math.max(1f, width - canvasLeft - margin);
        float availableHeight = Math.max(1f, height - top - margin);
        EfficientLayoutGeometry.Fit fit = EfficientLayoutGeometry.fit(
                editingLayout.resolutionWidth, editingLayout.resolutionHeight,
                Math.round(availableWidth), Math.round(availableHeight));
        editorCanvas.set(
                canvasLeft + fit.offsetX,
                top + fit.offsetY,
                canvasLeft + fit.offsetX + fit.canvasWidth,
                top + fit.offsetY + fit.canvasHeight);

        if (rebuildWindows) {
            releaseEditorWindows();
            for (EfficientLayout.AppWindow window : editingLayout.apps) {
                if (window != null && window.isValid()) {
                    openEditorWindow(window);
                }
            }
            applyEditorWindowZOrder();
        }
        page.setEditor(editorTitle(), editingLayout, editorBackground,
                editorCanvas, buildEditorApps(fit), buildEmptySlots(fit),
                buildSidebarItems(), focusedEditorInstance);
        Log.i(TAG, "Editor rendered: canvas=" + editorCanvas.width() + "x"
                + editorCanvas.height() + "@" + editorCanvas.left + "," + editorCanvas.top
                + " windows=" + editorWindows.size());
    }

    private static int topInsetPx(Context context) {
        int resourceId = context.getResources().getIdentifier(
                "status_bar_height", "dimen", "android");
        int statusBar = resourceId > 0
                ? context.getResources().getDimensionPixelSize(resourceId) : 0;
        float density = context.getResources().getDisplayMetrics().density;
        return Math.max(Math.round(10 * density), statusBar + Math.round(8 * density));
    }

    private String editorTitle() {
        if (editingLayout == null) {
            return "新建布局";
        }
        boolean saved = !TextUtils.isEmpty(editingLayout.id)
                && store.loadLayout(editingLayout.id) != null;
        return saved ? "编辑布局" : "新建布局";
    }

    private List<EfficientLayoutOverlayView.EditorApp> buildEditorApps(
            EfficientLayoutGeometry.Fit fit) {
        List<EfficientLayoutOverlayView.EditorApp> apps = new ArrayList<>();
        if (editingLayout == null) {
            return apps;
        }
        for (EfficientLayout.AppWindow window : editingLayout.apps) {
            if (window == null || !window.isValid()) {
                continue;
            }
            // fit.map() is relative to the available area; translate it into page
            // coordinates so the outline lands exactly on the floating app window.
            RectF bounds = mapDesignRect(fit, window.x, window.y,
                    window.x + window.width, window.y + window.height);
            LauncherApp app = host.resolveApp(window);
            apps.add(new EfficientLayoutOverlayView.EditorApp(
                    window.instanceKey,
                    window.label == null ? window.packageName : window.label,
                    app == null ? null : app.icon,
                    bounds));
        }
        return apps;
    }

    private RectF mapDesignRect(EfficientLayoutGeometry.Fit fit, int left, int top,
                                int right, int bottom) {
        EfficientLayoutGeometry.Rect rect = fit.map(left, top, right, bottom);
        return new RectF(
                editorCanvas.left + rect.left - fit.offsetX,
                editorCanvas.top + rect.top - fit.offsetY,
                editorCanvas.left + rect.right - fit.offsetX,
                editorCanvas.top + rect.bottom - fit.offsetY);
    }

    /** Canvas rectangles of preset cells that have no app yet. */
    private List<RectF> buildEmptySlots(EfficientLayoutGeometry.Fit fit) {
        List<RectF> slots = new ArrayList<>();
        if (editingLayout == null) {
            return slots;
        }
        EfficientLayoutPatterns.Pattern pattern =
                EfficientLayoutPatterns.byId(editingLayout.patternId);
        if (pattern == null) {
            for (EfficientLayout.EmptySlot slot : editingLayout.emptySlots) {
                if (slot == null || !slot.isValid()) {
                    continue;
                }
                slots.add(mapDesignRect(fit, slot.x, slot.y,
                        slot.x + slot.width, slot.y + slot.height));
            }
            return slots;
        }
        List<EfficientLayoutGeometry.Rect> cells = EfficientLayoutPatterns.cells(
                pattern, editingLayout.resolutionWidth, editingLayout.resolutionHeight);
        boolean[] used = new boolean[cells.size()];
        for (EfficientLayout.AppWindow window : editingLayout.apps) {
            if (window != null && window.slotIndex >= 0
                    && window.slotIndex < used.length) {
                used[window.slotIndex] = true;
            }
        }
        for (int index = 0; index < cells.size(); index++) {
            if (used[index]) {
                continue;
            }
            EfficientLayoutGeometry.Rect cell = cells.get(index);
            slots.add(mapDesignRect(fit, cell.left, cell.top,
                    cell.right, cell.bottom));
        }
        return slots;
    }

    /** Left sidebar thumbnails: preset slots (with empty placeholders) or free apps. */
    private List<EfficientLayoutOverlayView.SidebarItem> buildSidebarItems() {
        List<EfficientLayoutOverlayView.SidebarItem> items = new ArrayList<>();
        if (editingLayout == null) {
            return items;
        }
        EfficientLayoutPatterns.Pattern pattern =
                EfficientLayoutPatterns.byId(editingLayout.patternId);
        if (pattern != null) {
            for (int slot = 0; slot < pattern.count; slot++) {
                EfficientLayout.AppWindow match = null;
                for (EfficientLayout.AppWindow window : editingLayout.apps) {
                    if (window != null && window.slotIndex == slot) {
                        match = window;
                        break;
                    }
                }
                if (match == null) {
                    items.add(new EfficientLayoutOverlayView.SidebarItem(
                            "slot:" + slot, "空槽", null, true, slot, false));
                } else {
                    LauncherApp app = host.resolveApp(match);
                    items.add(new EfficientLayoutOverlayView.SidebarItem(
                            match.instanceKey,
                            match.label == null ? match.packageName : match.label,
                            app == null ? null : app.icon, false, slot, match.pinned));
                }
            }
            return items;
        }
        for (EfficientLayout.AppWindow window : editingLayout.apps) {
            if (window == null) {
                continue;
            }
            LauncherApp app = host.resolveApp(window);
            items.add(new EfficientLayoutOverlayView.SidebarItem(
                    window.instanceKey,
                    window.label == null ? window.packageName : window.label,
                    app == null ? null : app.icon, false, -1, window.pinned));
        }
        for (int index = 0; index < editingLayout.emptySlots.size(); index++) {
            items.add(new EfficientLayoutOverlayView.SidebarItem(
                    "empty:" + index, "空槽", null, true, -1, false));
        }
        return items;
    }

    private void openEditorWindow(EfficientLayout.AppWindow window) {
        LauncherApp app = host.resolveApp(window);
        if (app == null) {
            host.showToast("应用未安装：" + window.packageName);
            return;
        }
        for (EditorWindow existing : editorWindows) {
            if (existing.window != null
                    && TextUtils.equals(existing.window.instanceKey, window.instanceKey)) {
                return;
            }
        }
        LayoutWindowHost windowHost = new LayoutWindowHost();
        final int designWidth = Math.max(1, window.width);
        final int designHeight = Math.max(1, window.height);
        VirtualWindowController controller = new VirtualWindowController(windowHost,
                (context, target, restartApp) -> {
                    LayoutContentFactory contentFactory = factory;
                    if (contentFactory == null) {
                        return null;
                    }
                    com.sangluo.onestep.ui.virtualwindow.VirtualWindowContent content =
                            contentFactory.create(context, target);
                    if (content != null) {
                        content.setFixedContentSize(designWidth, designHeight);
                    }
                    return content;
                });
        windowHost.controller = controller;
        windowHost.areaWidthValue = Math.max(1, Math.round(editorCanvas.width()));
        windowHost.areaHeightValue = Math.max(1, Math.round(editorCanvas.height()));
        VirtualWindowState state = buildEditorWindowState(window);
        controller.setLayoutDesignArea(
                editingLayout.resolutionWidth, editingLayout.resolutionHeight);
        controller.setLayoutWindowState(state);
        controller.setLayoutMode(true);
        controller.showApp(app, true);
        EditorWindow entry = new EditorWindow();
        entry.window = window;
        entry.app = app;
        entry.controller = controller;
        entry.windowHost = windowHost;
        editorWindows.add(entry);
        editorWindowOrder.add(entry);
        openedPackages.add(app.packageName);
        windowHost.entry = entry;
        controller.setLayoutSaveCallback(() -> onEditorWindowGeometryChanged(entry));
        host.onLayoutLayersChanged();
        Log.i(TAG, "Editor window opened: " + app.packageName);
    }

    private VirtualWindowState buildEditorWindowState(EfficientLayout.AppWindow window) {
        VirtualWindowState state = new VirtualWindowState();
        int width = Math.max(1, editingLayout.resolutionWidth);
        int height = Math.max(1, editingLayout.resolutionHeight);
        state.xRatio = window.x / (float) width;
        state.yRatio = window.y / (float) height;
        state.widthRatio = window.width / (float) width;
        state.heightRatio = window.height / (float) height;
        state.aspectIndex = window.aspectIndex;
        state.landscape = window.landscape;
        state.contentRotation = VirtualWindowState.normalizeRotation(
                window.contentRotation);
        state.densityDpi = window.densityDpi;
        state.maximized = window.maximized;
        state.minimized = false;
        return state;
    }

    /** Reads the live window geometry back into the layout in design pixels. */
    private void captureEditorWindows() {
        if (editingLayout == null) {
            return;
        }
        int width = Math.max(1, editingLayout.resolutionWidth);
        int height = Math.max(1, editingLayout.resolutionHeight);
        for (EditorWindow entry : editorWindows) {
            if (entry.window == null || entry.controller == null) {
                continue;
            }
            VirtualWindowState state = entry.controller.currentState();
            if (state == null) {
                continue;
            }
            EfficientLayout.AppWindow window = entry.window;
            window.x = Math.round(state.xRatio * width);
            window.y = Math.round(state.yRatio * height);
            window.width = Math.max(1, Math.round(state.widthRatio * width));
            window.height = Math.max(1, Math.round(state.heightRatio * height));
            window.aspectIndex = state.aspectIndex;
            window.landscape = state.landscape;
            window.contentRotation = VirtualWindowState.normalizeRotation(
                    state.contentRotation);
            window.densityDpi = state.densityDpi;
            window.maximized = state.maximized;
        }
    }

    private void releaseEditorWindows() {
        List<EditorWindow> closing = new ArrayList<>(editorWindows);
        editorWindows.clear();
        editorWindowOrder.clear();
        for (EditorWindow entry : closing) {
            if (entry.controller != null) {
                entry.controller.setLayoutSaveCallback(null);
                entry.controller.closeWindow(false);
            }
            removeEditorDraft(entry);
        }
        String namespace = editorNamespace;
        editorNamespace = "";
        if (!TextUtils.isEmpty(namespace)) {
            // The draft namespace only exists for one editing session.
            for (EfficientLayout.AppWindow window : editingLayout == null
                    ? new ArrayList<EfficientLayout.AppWindow>() : editingLayout.apps) {
                if (window != null) {
                    store.removeEditorWindowState(draftKey(namespace, window.packageName));
                }
            }
        }
    }

    private void removeEditorDraft(EditorWindow entry) {
        if (entry == null || entry.window == null || TextUtils.isEmpty(editorNamespace)) {
            return;
        }
        store.removeEditorWindowState(draftKey(editorNamespace, entry.window.packageName));
    }

    private String draftKey(String namespace, String packageName) {
        return namespace + "|" + packageName;
    }

    private void onEditorWindowClosed(EditorWindow entry) {
        if (entry == null || editingLayout == null) {
            return;
        }
        editorWindows.remove(entry);
        editorWindowOrder.remove(entry);
        if (entry.window != null) {
            editingLayout.apps.remove(entry.window);
        }
        if (entry.controller != null) {
            entry.controller.setLayoutSaveCallback(null);
        }
        if (pageAttached) {
            renderEditor(false);
        }
    }

    private void onEditorWindowGeometryChanged(EditorWindow entry) {
        if (entry == null || editingLayout == null || entry.controller == null) {
            return;
        }
        VirtualWindowState state = entry.controller.currentState();
        if (state == null || entry.window == null) {
            return;
        }
        int width = Math.max(1, editingLayout.resolutionWidth);
        int height = Math.max(1, editingLayout.resolutionHeight);
        int previousWidth = entry.window.width;
        int previousHeight = entry.window.height;
        entry.window.x = Math.round(state.xRatio * width);
        entry.window.y = Math.round(state.yRatio * height);
        entry.window.width = Math.max(1, Math.round(state.widthRatio * width));
        entry.window.height = Math.max(1, Math.round(state.heightRatio * height));
        entry.window.densityDpi = state.densityDpi;
        entry.window.aspectIndex = state.aspectIndex;
        entry.window.landscape = state.landscape;
        entry.window.contentRotation = VirtualWindowState.normalizeRotation(
                state.contentRotation);
        boolean maximizedChanged = entry.window.maximized != state.maximized;
        entry.window.maximized = state.maximized;
        if (previousWidth != entry.window.width
                || previousHeight != entry.window.height) {
            entry.controller.setLayoutContentSize(entry.window.width, entry.window.height);
        }
        if (maximizedChanged) {
            applyEditorWindowZOrder();
        }
        if (pageAttached) {
            renderEditor(false);
        }
    }

    private final EfficientLayoutOverlayView.Listener pageListener =
            new EfficientLayoutOverlayView.Listener() {
                @Override
                public void onHomeTabSelected(boolean slotLayout) {
                    if (slotLayout) {
                        showSlotHomeTab();
                    } else {
                        showEfficientHomeTab();
                    }
                }

                @Override
                public void onSlotTileTapped(String key) {
                    pickSlotContent(key);
                }

                @Override
                public void onSlotTileCleared(String key) {
                    clearSlotContent(key);
                }

                @Override
                public void onSlotSwapped(String firstKey, String secondKey) {
                    swapSlotContents(firstKey, secondKey);
                }

                @Override
                public void onSlotAddSlot() {
                    addSlotLayoutSideSlot();
                }

                @Override
                public void onSlotAddFloatingWindow() {
                    addSlotFloatingWindow();
                }

                @Override
                public void onCloseHome() {
                    dismissPage();
                }

                @Override
                public void onNewLayout() {
                    if (slotHomeMode) {
                        openSlotEditor(null, background);
                    } else {
                        openEditor(null, background);
                    }
                }

                @Override
                public void onEditLayout(String id) {
                    if (slotHomeMode) {
                        openSlotEditor(id, background);
                    } else {
                        openEditor(id, background);
                    }
                }

                @Override
                public void onOpenLayout(String id) {
                    if (slotHomeMode) {
                        requestOpenSlotLayout(id);
                    } else {
                        host.onOpenLayout(id);
                    }
                }

                @Override
                public void onDeleteLayout(String id) {
                    if (slotHomeMode) {
                        requestDeleteSlotLayout(id);
                    } else {
                        requestDeleteLayout(id);
                    }
                }

                @Override
                public void onRowsReordered(List<String> orderedIds) {
                    if (slotHomeMode) {
                        reorderSlotLayouts(orderedIds);
                    } else {
                        reorderLayouts(orderedIds);
                    }
                }

                @Override
                public void onSaveEditor() {
                    if (editingSlotLayout != null) {
                        saveSlotEditor();
                    } else {
                        saveEditor();
                    }
                }

                @Override
                public void onCloseEditor() {
                    if (editingSlotLayout != null) {
                        closeSlotEditor();
                    } else {
                        closeEditor();
                    }
                }

                @Override
                public void onAddEditorApp() {
                    if (editingSlotLayout != null) {
                        addAppToFirstEmptySlot();
                    } else {
                        addEditorAppFromPicker();
                    }
                }

                @Override
                public void onEditNote() {
                    if (editingSlotLayout != null) {
                        editSlotNote();
                    } else {
                        editNote();
                    }
                }

                @Override
                public void onEditorAppTapped(String instanceKey) {
                    raiseEditorApp(instanceKey);
                }

                @Override
                public void onEditorAppsSwapped(String firstKey, String secondKey) {
                    swapEditorApps(firstKey, secondKey);
                }

                @Override
                public void onEditorAppKilled(String instanceKey) {
                    killEditorApp(instanceKey);
                }

                @Override
                public void onPatternSelected(String patternId) {
                    applyPattern(patternId);
                }

                @Override
                public void onEditorEmptySlotTapped(String itemKey) {
                    addEditorAppFromPicker(itemKey);
                }

                @Override
                public void onAddEditorSlot() {
                    addEditorSlot();
                }

                @Override
                public void onEditorAppPinToggled(String instanceKey) {
                    toggleEditorAppPin(instanceKey);
                }

                @Override
                public void onChooserVisibilityChanged(boolean open) {
                    for (EditorWindow entry : editorWindows) {
                        if (entry.controller == null) {
                            continue;
                        }
                        if (open) {
                            entry.controller.hideForHostedPage();
                        } else {
                            entry.controller.showAfterHostedPage();
                        }
                    }
                }
            };

    /** + 应用 in the slot editor: multi-select apps and fill empty slots in order. */
    private void addAppToFirstEmptySlot() {
        if (editingSlotLayout == null) {
            return;
        }
        List<String> emptyKeys = emptySlotKeys();
        if (emptyKeys.isEmpty()) {
            host.showToast("所有slot都已填满");
            return;
        }
        suspendPageForDialog();
        host.showAppPicker("添加应用到 slot（可多选）", host.pickerApps(),
                emptyKeys.size(), apps -> {
                    resumePageAfterDialog();
                    if (editingSlotLayout == null || apps == null || apps.isEmpty()) {
                        return;
                    }
                    int filled = 0;
                    int skipped = 0;
                    for (LauncherApp app : apps) {
                        if (app == null) {
                            continue;
                        }
                        if (isAppInSlotLayout(app)) {
                            skipped++;
                            continue;
                        }
                        String key = firstEmptySlotKey();
                        if (key.isEmpty()) {
                            break;
                        }
                        SlotLayout.SlotContent target = editingSlotLayout.contentAt(key);
                        if (target == null) {
                            continue;
                        }
                        setSlotAppContent(target, app);
                        filled++;
                    }
                    if (filled > 0) {
                        renderSlotEditor(false);
                    }
                    if (skipped > 0) {
                        host.showToast("已跳过布局中已有的应用");
                    }
                });
    }

    private List<String> emptySlotKeys() {
        List<String> keys = new ArrayList<>();
        if (editingSlotLayout == null) {
            return keys;
        }
        for (int index = 0; index < editingSlotLayout.sideSlotCount(); index++) {
            SlotLayout.SlotContent content = editingSlotLayout.contentAt(index);
            if (content == null || !content.isValid()) {
                keys.add("side:" + index);
            }
        }
        if (editingSlotLayout.mainSlot == null
                || !editingSlotLayout.mainSlot.isValid()) {
            keys.add("main");
        }
        return keys;
    }

    private String firstEmptySlotKey() {
        if (editingSlotLayout == null) {
            return "";
        }
        for (int index = 0; index < editingSlotLayout.sideSlotCount(); index++) {
            SlotLayout.SlotContent content = editingSlotLayout.contentAt(index);
            if (content == null || !content.isValid()) {
                return "side:" + index;
            }
        }
        if (editingSlotLayout.mainSlot == null
                || !editingSlotLayout.mainSlot.isValid()) {
            return "main";
        }
        return "";
    }

    private boolean isAppInSlotLayout(LauncherApp app) {
        if (editingSlotLayout == null || app == null) {
            return false;
        }
        for (SlotLayout.SlotContent content : editingSlotLayout.sideSlots) {
            if (content != null && content.isApp()
                    && app.instanceKey().equals(content.instanceKey)) {
                return true;
            }
        }
        return editingSlotLayout.mainSlot != null
                && editingSlotLayout.mainSlot.isApp()
                && app.instanceKey().equals(editingSlotLayout.mainSlot.instanceKey);
    }

    private void requestDeleteLayout(String layoutId) {
        if (TextUtils.isEmpty(layoutId) || editingLayout != null) {
            return;
        }
        EfficientLayout target = null;
        for (EfficientLayout layout : layouts) {
            if (layout != null && layoutId.equals(layout.id)) {
                target = layout;
                break;
            }
        }
        if (target == null) {
            return;
        }
        final String id = target.id;
        final String label = TextUtils.isEmpty(target.note)
                ? "未命名布局" : target.note;
        suspendPageForDialog();
        host.showDeleteLayoutConfirm(label, () -> {
            deleteLayout(id);
            resumePageAfterDialog();
        }, this::resumePageAfterDialog);
    }

    private void deleteLayout(String layoutId) {
        store.delete(layoutId);
        layouts = store.loadLayouts();
        recycleHomeThumbnails();
        if (pageAttached && page != null) {
            page.setHome(buildHomeRows(), false);
        }
        Log.i(TAG, "Layout deleted: id=" + layoutId + " remaining=" + layouts.size());
    }

    private void reorderLayouts(List<String> orderedIds) {
        if (orderedIds == null || orderedIds.isEmpty()) {
            return;
        }
        Map<String, EfficientLayout> byId = new HashMap<>();
        for (EfficientLayout layout : layouts) {
            byId.put(layout.id, layout);
        }
        List<EfficientLayout> reordered = new ArrayList<>();
        for (String id : orderedIds) {
            EfficientLayout layout = byId.remove(id);
            if (layout != null) {
                reordered.add(layout);
            }
        }
        reordered.addAll(byId.values());
        layouts = reordered;
        store.saveLayouts(layouts);
    }

    // ---------------------------------------------------------- editor host

    /** Per-window host so the editor canvas coordinates become the window area. */
    private final class LayoutWindowHost implements VirtualWindowController.Host {
        EditorWindow entry;
        VirtualWindowController controller;
        int areaWidthValue = 1;
        int areaHeightValue = 1;
        private boolean closeHandled;

        @Override
        public Context context() {
            return host.context();
        }

        @Override
        public WindowManager windowManager() {
            return host.windowManager();
        }

        @Override
        public IBinder windowToken() {
            return host.windowToken();
        }

        @Override
        public int areaWidth() {
            return Math.max(1, areaWidthValue);
        }

        @Override
        public int areaHeight() {
            return Math.max(1, areaHeightValue);
        }

        @Override
        public int areaLeft() {
            return host.displayLeft() + Math.round(editorCanvas.left);
        }

        @Override
        public int areaTop() {
            return host.displayTop() + Math.round(editorCanvas.top);
        }

        @Override
        public String displayKey() {
            return host.displayKey();
        }

        @Override
        public OneStepSettingsStore settingsStore() {
            return host.settingsStore();
        }

        @Override
        public LauncherAppRepository launcherAppRepository() {
            return host.launcherAppRepository();
        }

        @Override
        public int dp(float value) {
            return host.dp(value);
        }

        @Override
        public void onWindowVisibilityChanged(boolean visible) {
            if (visible) {
                return;
            }
            handler.post(() -> {
                if (entry == null || entry.controller == null) {
                    return;
                }
                if (entry.controller.isMinimized()) {
                    entry.controller.restoreFromMinimized();
                } else if (!entry.controller.isShowing() && !closeHandled) {
                    closeHandled = true;
                    onEditorWindowClosed(entry);
                }
            });
        }

        @Override
        public void onWindowFocused() {
            if (entry != null && entry.window != null) {
                noteEditorWindowFocused(entry);
                focusedEditorInstance = entry.window.instanceKey;
                if (page != null && pageAttached) {
                    page.setFocusedInstanceKey(focusedEditorInstance);
                }
                host.onEditorAppFocused(focusedEditorInstance);
            }
        }

        @Override
        public void onWindowRaised() {
            host.onEditorWindowRaised();
        }

        @Override
        public void onWindowStateChanged() {
        }

        @Override
        public boolean isTopFloatingWindow() {
            return false;
        }

        @Override
        public int floatingWindowIndex() {
            return 0;
        }

        @Override
        public void onOpenFailed(String packageName, String reason) {
            if (entry != null) {
                onEditorWindowClosed(entry);
            }
            host.showToast("无法打开 " + packageName
                    + (TextUtils.isEmpty(reason) ? "" : "：" + reason));
        }

        @Override
        public void onMoveToSideSlot(LauncherApp app) {
            host.showToast("高效布局不支持此操作");
        }

        @Override
        public VirtualWindowState loadWindowState(String packageKey) {
            return entry == null || entry.window == null ? null
                    : buildEditorWindowState(entry.window);
        }

        @Override
        public void saveWindowState(String packageKey, VirtualWindowState state) {
            if (TextUtils.isEmpty(editorNamespace) || TextUtils.isEmpty(packageKey)) {
                return;
            }
            store.saveEditorWindowState(draftKey(editorNamespace, packageKey), state);
            if (entry != null) {
                handler.post(() -> onEditorWindowGeometryChanged(entry));
            }
        }
    }

    /** Indirection so the editor creates the same virtual-display backend as MainActivity. */
    public interface LayoutContentFactory {
        com.sangluo.onestep.ui.virtualwindow.VirtualWindowContent create(
                Context context, LauncherApp app);
    }

    private static LayoutContentFactory factory;

    public static void setLayoutContentFactory(LayoutContentFactory value) {
        factory = value;
    }
}
