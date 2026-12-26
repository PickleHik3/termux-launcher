package com.termux.app.launcher.model;

import android.content.pm.ApplicationInfo;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Locale;

public final class LauncherAppEntry {
    public final AppRef appRef;
    public final String label;
    @Nullable public final Drawable icon;
    /** True when artwork came from an icon pack and should not receive launcher saturation tuning. */
    public final boolean iconPackArtwork;
    /** {@link ApplicationInfo#category}, or {@link ApplicationInfo#CATEGORY_UNDEFINED}. */
    public final int applicationCategory;
    /** Package first-install time, or zero when the profile/provider could not supply it. */
    public final long firstInstallTimeEpochMs;
    /**
     * Which version of the app its artwork comes from: another number once an update may have
     * brought another icon, zero when nothing says. See {@link #artworkId()}.
     */
    public final long artworkVersion;
    @NonNull public final String labelLower;
    @NonNull public final String labelNormalized;
    @NonNull public final String packageLower;
    @NonNull public final String activityLower;
    @NonNull public final String stableIdLower;
    @NonNull public final String[] normalizedWords;

    public LauncherAppEntry(@NonNull AppRef appRef, @NonNull String label, @Nullable Drawable icon) {
        this(appRef, label, icon, false);
    }

    public LauncherAppEntry(
        @NonNull AppRef appRef,
        @NonNull String label,
        @Nullable Drawable icon,
        boolean iconPackArtwork
    ) {
        this(appRef, label, icon, iconPackArtwork, ApplicationInfo.CATEGORY_UNDEFINED, 0L);
    }

    public LauncherAppEntry(
        @NonNull AppRef appRef,
        @NonNull String label,
        @Nullable Drawable icon,
        boolean iconPackArtwork,
        int applicationCategory,
        long firstInstallTimeEpochMs
    ) {
        this(appRef, label, icon, iconPackArtwork, applicationCategory, firstInstallTimeEpochMs, 0L);
    }

    public LauncherAppEntry(
        @NonNull AppRef appRef,
        @NonNull String label,
        @Nullable Drawable icon,
        boolean iconPackArtwork,
        int applicationCategory,
        long firstInstallTimeEpochMs,
        long artworkVersion
    ) {
        this.appRef = appRef;
        this.label = label;
        this.icon = icon;
        this.iconPackArtwork = iconPackArtwork;
        this.applicationCategory = applicationCategory;
        this.firstInstallTimeEpochMs = Math.max(0L, firstInstallTimeEpochMs);
        this.artworkVersion = artworkVersion;
        this.labelLower = label.toLowerCase(Locale.US);
        this.labelNormalized = normalizeLookupValue(label);
        this.packageLower = appRef.packageName.toLowerCase(Locale.US);
        this.activityLower = appRef.activityName.toLowerCase(Locale.US);
        this.stableIdLower = appRef.stableId().toLowerCase(Locale.US);
        this.normalizedWords = labelNormalized.isEmpty() ? new String[0] : labelNormalized.split("\\s+");
    }

    /** This app wearing {@code icon} instead of its own artwork. */
    @NonNull
    public LauncherAppEntry withIcon(@Nullable Drawable icon, boolean iconPackArtwork) {
        return new LauncherAppEntry(appRef, label, icon, iconPackArtwork, applicationCategory,
            firstInstallTimeEpochMs, artworkVersion);
    }

    /**
     * The app and the version of it its artwork comes from: what anything drawn from the artwork is
     * filed under, so an updated app never finds the drawing made of its old icon.
     */
    @NonNull
    public String artworkId() {
        return artworkVersion == 0L ? appRef.stableId() : appRef.stableId() + "#" + artworkVersion;
    }

    @NonNull
    private static String normalizeLookupValue(String value) {
        if (value == null || value.isEmpty()) return "";
        StringBuilder normalized = new StringBuilder(value.length());
        boolean previousWasSpace = true;
        for (int i = 0; i < value.length(); i++) {
            char c = Character.toLowerCase(value.charAt(i));
            if (Character.isLetterOrDigit(c)) {
                normalized.append(c);
                previousWasSpace = false;
            } else if (!previousWasSpace) {
                normalized.append(' ');
                previousWasSpace = true;
            }
        }
        int length = normalized.length();
        if (length > 0 && normalized.charAt(length - 1) == ' ') {
            normalized.setLength(length - 1);
        }
        return normalized.toString();
    }
}
