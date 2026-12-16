package com.sangluo.onestep.model;

import android.content.ComponentName;
import android.content.Intent;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Process;
import android.os.UserHandle;
import android.provider.Settings;

import com.sangluo.onestep.hook.OneStepPrimaryHomePolicy;

/** Immutable launcher entry displayed by the desktop and window switcher. */
public final class LauncherApp {
    /** Synthetic class name that keys a picker-only entry without a real launcher activity. */
    private static final String UNLISTED_ENTRY_CLASS = "#unlisted-entry";
    /** Synthetic class-name prefix that keys one app-published launcher shortcut. */
    public static final String SHORTCUT_ENTRY_CLASS_PREFIX = "#shortcut:";

    public final String label;
    public final String packageName;
    public final ComponentName componentName;
    public final Drawable icon;
    public final UserHandle userHandle;
    private final boolean systemHome;
    private final String launchCategory;
    private final Intent unlistedEntryIntent;
    private final String shortcutId;
    private final String shortcutSourceLabel;
    private final Intent shortcutIntent;

    public LauncherApp(String label, ComponentName componentName, Drawable icon) {
        this(label, componentName, icon, Process.myUserHandle());
    }

    public LauncherApp(String label, ComponentName componentName, Drawable icon,
                       UserHandle userHandle) {
        this(label, componentName, icon, Intent.CATEGORY_LAUNCHER, userHandle, false);
    }

    public static LauncherApp createHomeEntry(
            String label, ComponentName componentName, Drawable icon) {
        return createHomeEntry(label, componentName, icon, false);
    }

    public static LauncherApp createHomeEntry(
            String label, ComponentName componentName, Drawable icon, boolean systemHome) {
        return new LauncherApp(label, componentName, icon, Intent.CATEGORY_HOME,
                Process.myUserHandle(), systemHome);
    }

    /**
     * A picker-only entry: an installed app page that publishes no launcher icon. It is keyed
     * by package, so a saved floating-ball slot survives activity renames in later versions.
     */
    public static LauncherApp createUnlistedEntry(
            String label, String packageName, Drawable icon, Intent launchIntent) {
        return new LauncherApp(label, new ComponentName(packageName, UNLISTED_ENTRY_CLASS),
                icon, null, Process.myUserHandle(), false, new Intent(launchIntent));
    }

    /** A shortcut published by an app (dynamic, pinned or manifest shortcut). */
    public static LauncherApp createShortcutEntry(
            String label, String packageName, String shortcutId, String sourceAppLabel,
            Drawable icon, UserHandle userHandle, Intent launchIntent) {
        String safeId = Uri.encode(shortcutId == null ? "" : shortcutId);
        ComponentName componentName = new ComponentName(packageName,
                SHORTCUT_ENTRY_CLASS_PREFIX + safeId);
        return new LauncherApp(label, componentName, icon, null, userHandle, false,
                null, shortcutId, sourceAppLabel,
                launchIntent == null ? null : new Intent(launchIntent));
    }

    /** Fallback target for entries the app guards with a permission OneStep does not hold. */
    public static Intent createAppInfoIntent(String packageName) {
        return new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", packageName, null));
    }

    private LauncherApp(String label, ComponentName componentName, Drawable icon,
                        String launchCategory, UserHandle userHandle, boolean systemHome) {
        this(label, componentName, icon, launchCategory, userHandle, systemHome, null);
    }

    private LauncherApp(String label, ComponentName componentName, Drawable icon,
                        String launchCategory, UserHandle userHandle, boolean systemHome,
                        Intent unlistedEntryIntent) {
        this(label, componentName, icon, launchCategory, userHandle, systemHome,
                unlistedEntryIntent, null, null, null);
    }

    private LauncherApp(String label, ComponentName componentName, Drawable icon,
                        String launchCategory, UserHandle userHandle, boolean systemHome,
                        Intent unlistedEntryIntent, String shortcutId,
                        String shortcutSourceLabel, Intent shortcutIntent) {
        this.label = label;
        this.componentName = componentName;
        this.packageName = componentName.getPackageName();
        this.icon = icon;
        this.userHandle = userHandle == null ? Process.myUserHandle() : userHandle;
        this.systemHome = systemHome;
        this.launchCategory = launchCategory;
        this.unlistedEntryIntent = unlistedEntryIntent;
        this.shortcutId = shortcutId;
        this.shortcutSourceLabel = shortcutSourceLabel;
        this.shortcutIntent = shortcutIntent;
    }

    /** True for picker-only entries that {@code LauncherApps} never reports. */
    public boolean isUnlistedEntry() {
        return unlistedEntryIntent != null;
    }

    /** True for launcher shortcuts published by an app rather than an activity icon. */
    public boolean isShortcutEntry() {
        return shortcutId != null;
    }

    public String shortcutId() {
        return shortcutId;
    }

    /** Label of the app that published this shortcut, used for display/search. */
    public String shortcutSourceLabel() {
        return shortcutSourceLabel;
    }

    public boolean opensAppInfo() {
        return isUnlistedEntry() && Settings.ACTION_APPLICATION_DETAILS_SETTINGS.equals(
                unlistedEntryIntent.getAction());
    }

    public Intent createLaunchIntent() {
        return createLaunchIntent(false);
    }

    public Intent createLaunchIntent(boolean primaryHomeEnhancementActive) {
        if (unlistedEntryIntent != null) {
            return new Intent(unlistedEntryIntent);
        }
        if (shortcutId != null) {
            Intent intent;
            if (shortcutIntent != null) {
                intent = new Intent(shortcutIntent);
            } else {
                intent = new Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_LAUNCHER)
                        .setComponent(componentName);
            }
            return intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        }
        boolean enhancedHomeLaunch = isHomeEntry() && primaryHomeEnhancementActive;
        Intent intent = new Intent(Intent.ACTION_MAIN)
                .addCategory(enhancedHomeLaunch
                        ? Intent.CATEGORY_HOME : Intent.CATEGORY_LAUNCHER)
                .setComponent(componentName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        if (enhancedHomeLaunch) {
            intent.putExtra(OneStepPrimaryHomePolicy.EXTRA_EMBEDDED_PRIMARY_HOME, true);
        }
        return intent;
    }

    public boolean isHomeEntry() {
        return Intent.CATEGORY_HOME.equals(launchCategory);
    }

    public boolean isSystemHome() {
        return systemHome;
    }

    public String componentKey() {
        return componentName.flattenToString();
    }

    /** Identifies one installed instance even when multiple users expose the same component. */
    public String instanceKey() {
        return componentKey() + "@" + userId();
    }

    /** UserHandle.hashCode() is the public SDK representation of its integer handle. */
    public int userId() {
        return userHandle.hashCode();
    }

    public boolean isSameInstance(LauncherApp other) {
        return other != null
                && componentName.equals(other.componentName)
                && userHandle.equals(other.userHandle);
    }

    public boolean isCurrentUser() {
        return Process.myUserHandle().equals(userHandle);
    }
}
