package com.termux.app.launcher.items;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.PinnedIconOverride;

import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.SortedMap;
import java.util.TreeMap;

/**
 * One placed thing on Home, the dock, in a folder or among the drawer's own folders: what it is,
 * where it is, and what it carries. Immutable; change it through {@link #toBuilder()}.
 *
 * <p>A folder holds no member list: its members are the items whose place is
 * {@link Place.Folder} with the folder's id, and their ranks are the order.</p>
 *
 * <p>{@link #extras} keeps every stored field the model does not name, verbatim, so a mirror to the
 * old stores writes it back. Keys are namespaced by where they came from: {@code home.} (a Home
 * record's own key), {@code pin.} (a pin-store key) and {@code mig.} (what the migration noted for
 * the mirror, such as a pin-store folder's old string id). Values are canonical JSON text.</p>
 */
public final class LauncherItem {

    /** An app's pinned shortcut: the package it belongs to and the platform's shortcut id. */
    public static final class Shortcut {
        @NonNull public final String packageName;
        @NonNull public final String shortcutId;

        public Shortcut(@NonNull String packageName, @NonNull String shortcutId) {
            this.packageName = packageName;
            this.shortcutId = shortcutId;
        }

        @Override public boolean equals(@Nullable Object o) {
            return o instanceof Shortcut && ((Shortcut) o).packageName.equals(packageName)
                && ((Shortcut) o).shortcutId.equals(shortcutId);
        }

        @Override public int hashCode() { return packageName.hashCode() * 31 + shortcutId.hashCode(); }
    }

    /** A widget: an app widget bound to a provider, or one of the launcher's built-ins. */
    public static final class Widget {
        /** The platform id for an app widget; the item's own negative id for a built-in. */
        public final int appWidgetId;
        /** The provider as stored (flattened component name; synthetic for a built-in). */
        @NonNull public final String provider;
        /** The built-in this is, or null for an app widget. */
        @Nullable public final String builtinKind;
        /** {@code ACTIVE}, {@code PROVIDER_MISSING} or {@code DELETING}, as Home stores it. */
        @NonNull public final String state;

        public Widget(int appWidgetId, @NonNull String provider, @Nullable String builtinKind,
                      @NonNull String state) {
            this.appWidgetId = appWidgetId;
            this.provider = provider;
            this.builtinKind = builtinKind;
            this.state = state;
        }

        @Override public boolean equals(@Nullable Object o) {
            if (!(o instanceof Widget)) return false;
            Widget w = (Widget) o;
            return appWidgetId == w.appWidgetId && provider.equals(w.provider)
                && Objects.equals(builtinKind, w.builtinKind) && state.equals(w.state);
        }

        @Override public int hashCode() { return Objects.hash(appWidgetId, provider, builtinKind, state); }
    }

    /**
     * Per-item looks that exist today, carried as stored: a pin's icon override, and a pin-store
     * folder's grid and tint. Null fields were not stored (a Home folder has no grid of its own).
     */
    public static final class Look {
        public static final Look NONE = new Look(null, null, null, null, null);

        @Nullable public final PinnedIconOverride iconOverride;
        @Nullable public final Integer rows;
        @Nullable public final Integer cols;
        @Nullable public final Boolean tintOverrideEnabled;
        @Nullable public final Integer tintColor;

        public Look(@Nullable PinnedIconOverride iconOverride, @Nullable Integer rows,
                    @Nullable Integer cols, @Nullable Boolean tintOverrideEnabled,
                    @Nullable Integer tintColor) {
            this.iconOverride = iconOverride;
            this.rows = rows;
            this.cols = cols;
            this.tintOverrideEnabled = tintOverrideEnabled;
            this.tintColor = tintColor;
        }

        @Override public boolean equals(@Nullable Object o) {
            if (!(o instanceof Look)) return false;
            Look l = (Look) o;
            return sameOverride(iconOverride, l.iconOverride) && Objects.equals(rows, l.rows)
                && Objects.equals(cols, l.cols)
                && Objects.equals(tintOverrideEnabled, l.tintOverrideEnabled)
                && Objects.equals(tintColor, l.tintColor);
        }

        @Override public int hashCode() { return Objects.hash(rows, cols, tintOverrideEnabled, tintColor); }

        private static boolean sameOverride(@Nullable PinnedIconOverride a,
                                            @Nullable PinnedIconOverride b) {
            if (a == null || b == null) return a == b;
            return a.sourceType.equals(b.sourceType) && a.iconPackPackage.equals(b.iconPackPackage)
                && a.drawableName.equals(b.drawableName) && a.displayLabel.equals(b.displayLabel);
        }
    }

    public final int id;
    @NonNull public final ItemKind kind;
    @NonNull public final Place place;
    /** The app an {@link ItemKind#APP} opens; null for every other kind. */
    @Nullable private final AppRef app;
    /** The profile serial Home records with the item (0 where it records none). */
    public final long profileSerial;
    @Nullable public final Shortcut shortcut;
    @Nullable public final Widget widget;
    /** A folder's name, or the label an app or shortcut was added under; null when none. */
    @Nullable public final String title;
    /** Home's options bundle as stored (canonical JSON object text), or null when none. */
    @Nullable public final String options;
    @NonNull public final Look look;
    /**
     * A drawer folder's place in the drawer: the stable id of the app it stands before, the empty
     * string for the end, or null for automatic. Only {@link Place.DrawerOnly} folders use it.
     */
    @Nullable public final String drawerAnchor;
    @NonNull public final SortedMap<String, String> extras;
    /** Raised on every write to this item; Undo checks it. */
    public final int version;

    private LauncherItem(@NonNull Builder b) {
        if (b.kind == null || b.place == null) throw new IllegalArgumentException("kind and place");
        if (b.kind == ItemKind.APP && b.app == null) throw new IllegalArgumentException("an app needs its app");
        if (b.kind != ItemKind.APP && b.app != null) throw new IllegalArgumentException("only an app names an app");
        if (b.kind == ItemKind.SHORTCUT && b.shortcut == null) throw new IllegalArgumentException("shortcut");
        if (b.kind == ItemKind.WIDGET && b.widget == null) throw new IllegalArgumentException("widget");
        if (b.drawerAnchor != null && !(b.place instanceof Place.DrawerOnly)) {
            throw new IllegalArgumentException("only a drawer folder has a drawer anchor");
        }
        this.id = b.id;
        this.kind = b.kind;
        this.place = b.place;
        this.app = b.app == null ? null : b.app.copy();
        this.profileSerial = b.profileSerial;
        this.shortcut = b.shortcut;
        this.widget = b.widget;
        this.title = b.title;
        this.options = b.options;
        this.look = b.look == null ? Look.NONE : b.look;
        this.drawerAnchor = b.drawerAnchor;
        this.extras = Collections.unmodifiableSortedMap(new TreeMap<>(b.extras));
        this.version = b.version;
    }

    @Nullable public AppRef app() { return app == null ? null : app.copy(); }

    /** The app's identity ({@link AppRef#stableId()}), or null for anything but an app. */
    @Nullable public String appKey() { return app == null ? null : app.stableId(); }

    @NonNull public Container container() { return place.container(); }

    @NonNull public Builder toBuilder() { return new Builder(this); }

    @NonNull public static Builder builder(int id, @NonNull ItemKind kind, @NonNull Place place) {
        return new Builder(id, kind, place);
    }

    @Override
    public boolean equals(@Nullable Object o) {
        if (this == o) return true;
        if (!(o instanceof LauncherItem)) return false;
        LauncherItem i = (LauncherItem) o;
        return id == i.id && kind == i.kind && place.equals(i.place) && sameApp(app, i.app)
            && profileSerial == i.profileSerial && Objects.equals(shortcut, i.shortcut)
            && Objects.equals(widget, i.widget) && Objects.equals(title, i.title)
            && Objects.equals(options, i.options) && look.equals(i.look)
            && Objects.equals(drawerAnchor, i.drawerAnchor) && extras.equals(i.extras)
            && version == i.version;
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, kind, place, appKey(), title);
    }

    @NonNull
    @Override
    public String toString() {
        return kind + "#" + id + "@" + place + (app != null ? " " + app.stableId() : "")
            + (title != null ? " '" + title + "'" : "");
    }

    /** Whether two app references name the same app with the same profile fields. */
    static boolean sameApp(@Nullable AppRef a, @Nullable AppRef b) {
        if (a == null || b == null) return a == b;
        return a.packageName.equals(b.packageName) && a.activityName.equals(b.activityName)
            && a.userId == b.userId && a.userSerialNumber == b.userSerialNumber
            && a.clonedProfile == b.clonedProfile
            && Objects.equals(a.profileLabel, b.profileLabel);
    }

    /** Builds an item; every field but id, kind and place is optional. */
    public static final class Builder {
        private int id;
        private ItemKind kind;
        private Place place;
        private AppRef app;
        private long profileSerial;
        private Shortcut shortcut;
        private Widget widget;
        private String title;
        private String options;
        private Look look;
        private String drawerAnchor;
        private final TreeMap<String, String> extras = new TreeMap<>();
        private int version;

        private Builder(int id, @NonNull ItemKind kind, @NonNull Place place) {
            this.id = id;
            this.kind = kind;
            this.place = place;
        }

        private Builder(@NonNull LauncherItem item) {
            this(item.id, item.kind, item.place);
            app = item.app;
            profileSerial = item.profileSerial;
            shortcut = item.shortcut;
            widget = item.widget;
            title = item.title;
            options = item.options;
            look = item.look;
            drawerAnchor = item.drawerAnchor;
            extras.putAll(item.extras);
            version = item.version;
        }

        @NonNull public Builder id(int value) { id = value; return this; }
        @NonNull public Builder place(@NonNull Place value) { place = value; return this; }
        @NonNull public Builder app(@Nullable AppRef value) { app = value; return this; }
        @NonNull public Builder profileSerial(long value) { profileSerial = value; return this; }
        @NonNull public Builder shortcut(@Nullable Shortcut value) { shortcut = value; return this; }
        @NonNull public Builder widget(@Nullable Widget value) { widget = value; return this; }
        @NonNull public Builder title(@Nullable String value) { title = value; return this; }
        @NonNull public Builder options(@Nullable String value) { options = value; return this; }
        @NonNull public Builder look(@Nullable Look value) { look = value; return this; }
        @NonNull public Builder drawerAnchor(@Nullable String value) { drawerAnchor = value; return this; }
        @NonNull public Builder version(int value) { version = value; return this; }

        @NonNull public Builder extra(@NonNull String key, @Nullable String canonicalValue) {
            if (canonicalValue == null) extras.remove(key);
            else extras.put(key, canonicalValue);
            return this;
        }

        @NonNull public Builder extras(@NonNull Map<String, String> values) {
            extras.putAll(values);
            return this;
        }

        @NonNull public LauncherItem build() { return new LauncherItem(this); }
    }
}
