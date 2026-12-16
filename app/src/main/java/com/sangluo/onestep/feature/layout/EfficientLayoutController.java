package com.sangluo.onestep.feature.layout;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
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
import com.sangluo.onestep.model.LauncherApp;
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
        void showAppPicker(List<LauncherApp> candidates, int maxCount,
                           AppPickerCallback callback);

        void showNoteDialog(String currentNote, NoteCallback callback);

        /** Asks the user for the design resolution of a new layout before opening it. */
        void showNewLayoutResolutionDialog(int defaultWidth, int defaultHeight,
                                          ResolutionCallback callback);

        /** Asks the user to confirm deleting a saved layout from the home list. */
        void showDeleteLayoutConfirm(String layoutNote, Runnable onConfirm, Runnable onCancel);

        void forceStopPackages(Collection<String> packages, Runnable onFinished);
    }

    public interface AppPickerCallback {
        /** The apps the user selected, in selection order. */
        void onPicked(List<LauncherApp> apps);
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

    public EfficientLayoutController(Host host) {
        this.host = host;
        this.store = new EfficientLayoutStore(host.context());
        this.layouts = store.loadLayouts();
        thumbnailPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        thumbnailPaint.setFilterBitmap(true);
    }

    public boolean isShowing() {
        return pageAttached;
    }

    public boolean isEditing() {
        return pageAttached && page != null
                && page.mode() == EfficientLayoutOverlayView.Mode.EDITOR;
    }

    public boolean isHomeShowing() {
        return pageAttached && page != null
                && page.mode() == EfficientLayoutOverlayView.Mode.HOME;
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
        layouts = store.loadLayouts();
        editingLayout = null;
        focusedEditorInstance = "";
        ensurePageAttached();
        recycleHomeThumbnails();
        page.setHome(buildHomeRows());
        Log.i(TAG, "Layout home shown, layouts=" + layouts.size());
    }

    public void dismissPage() {
        final Set<String> killPackages = new HashSet<>(openedPackages);
        boolean wasEditing = editingLayout != null;
        leaveEditor(false);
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
        host.showAppPicker(host.pickerApps(), remaining, apps -> {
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
        detachPage();
    }

    public void resumePageAfterDialog() {
        if (!editorSuspended) {
            return;
        }
        editorSuspended = false;
        if (editingLayout == null) {
            ensurePageAttached();
            if (page != null) {
                recycleHomeThumbnails();
                page.setHome(buildHomeRows());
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
            page.setHome(buildHomeRows());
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
                page.setHome(buildHomeRows());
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
    }

    public void showAfterHostedPage() {
        if (editingLayout != null) {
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

    private void recycleHomeThumbnails() {
        for (EfficientLayoutOverlayView.HomeRow row : homeRows) {
            if (row != null && row.thumbnail != null && !row.thumbnail.isRecycled()) {
                row.thumbnail.recycle();
            }
        }
        homeRows.clear();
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
                public void onCloseHome() {
                    dismissPage();
                }

                @Override
                public void onNewLayout() {
                    openEditor(null, background);
                }

                @Override
                public void onEditLayout(String id) {
                    openEditor(id, background);
                }

                @Override
                public void onOpenLayout(String id) {
                    host.onOpenLayout(id);
                }

                @Override
                public void onDeleteLayout(String id) {
                    requestDeleteLayout(id);
                }

                @Override
                public void onRowsReordered(List<String> orderedIds) {
                    reorderLayouts(orderedIds);
                }

                @Override
                public void onSaveEditor() {
                    saveEditor();
                }

                @Override
                public void onCloseEditor() {
                    closeEditor();
                }

                @Override
                public void onAddEditorApp() {
                    addEditorAppFromPicker();
                }

                @Override
                public void onEditNote() {
                    editNote();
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
            page.setHome(buildHomeRows());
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
