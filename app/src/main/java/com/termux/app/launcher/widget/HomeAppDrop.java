package com.termux.app.launcher.widget;

import android.graphics.Canvas;
import android.graphics.Point;
import android.graphics.PorterDuff;
import android.graphics.drawable.Drawable;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.model.AppRef;

/**
 * An app icon on its way to Home from the drawer: the local state of the platform drag that
 * carries it. The drawer starts the drag as its own and hands it over only when the finger leaves
 * the drawer through its top edge ({@code DrawerHandOverPolicy}); from then Home's pane follows it,
 * draws it, turns pages under it and puts it down, through the same drag layer, edge bands and snap
 * ghost a widget carried out of the picker uses. Nothing about the app travels in the public clip
 * data.
 *
 * <p>An icon lifted out of the dock is handed over the same way, by its touch stream rather than
 * a platform drag ({@link IconCarry}): the carrier calls the {@link Follower} itself, and draws
 * the icon above the window while Home outlines the cell ({@link #carriedOutside}).
 */
public final class HomeAppDrop {

    /** The two ends of the hand-over: the drawer asks, Home takes it from there. */
    public interface Target {
        /** Whether Home can take an app dragged in from outside the page right now. */
        boolean canTakeAppDrop();

        /**
         * The drag carrying {@code drop} is Home's from now, the finger at ({@code rawX},
         * {@code rawY}) on screen: the drawer goes, Home comes under the finger and picks the icon
         * up.
         */
        void onAppDropStarted(@NonNull HomeAppDrop drop, float rawX, float rawY);
    }

    /**
     * Home following a drag it has taken over, for drag events that still land on the drawer's
     * views while the drawer is on its way out: the drawer passes them on rather than eat them.
     */
    public interface Follower {
        /** The finger moved to ({@code rawX}, {@code rawY}) on screen. */
        void moveTo(float rawX, float rawY);

        /** The finger let go there. Whether the icon was put down. */
        boolean releaseAt(float rawX, float rawY);

        /**
         * The finger went somewhere Home does not take the icon from (the dock, a drop target):
         * the page stops offering a cell until the finger comes back.
         */
        default void leave() { }

        /** The drag ended elsewhere, or was given up: nothing is put down. */
        default void cancel() { }
    }

    /**
     * An app shortcut, instead of the app itself: what Home stores as a pinned shortcut
     * ({@link LauncherWidgetRecord.Kind#SHORTCUT}) and keeps pinned for this launcher.
     */
    public static final class Shortcut {
        @NonNull public final String packageName;
        @NonNull public final String id;
        /** The profile's serial number, as Home stores it. */
        public final long profileSerial;

        public Shortcut(@NonNull String packageName, @NonNull String id, long profileSerial) {
            this.packageName = packageName;
            this.id = id;
            this.profileSerial = profileSerial;
        }
    }

    @NonNull public final AppRef app;
    @NonNull public final String label;
    /** The icon as the drawer shows it; drawn, never kept past the drag. */
    @NonNull public final Drawable icon;
    /**
     * The size the drawer was carrying the icon at when Home took it, so the icon under the finger
     * does not jump at the hand-over; 0 to carry it at Home's own icon size from the start.
     */
    public final int liftPx;
    @Nullable private Follower follower;
    @Nullable private Runnable carrierCancel;
    /** Whoever carries the icon draws it too; Home only outlines the cell it would take. */
    private boolean carriedOutside;
    @Nullable private Shortcut shortcut;
    @Nullable private java.util.List<LauncherWidgetRecord.FolderApp> folder;
    @Nullable private android.os.Bundle folderOptions;
    @Nullable private com.termux.app.launcher.items.FolderTransfer.PutBack folderUndone;
    @Nullable private com.termux.app.launcher.items.ItemUndo.PutBack appUndone;

    public HomeAppDrop(@NonNull AppRef app, @NonNull String label, @NonNull Drawable icon,
                       int liftPx) {
        this.app = app;
        this.label = label;
        this.icon = icon;
        this.liftPx = Math.max(0, liftPx);
    }

    /**
     * Marks an icon whose picture its carrier draws above the window (a dock icon or an App menu
     * shortcut, carried by {@link IconCarry}), so Home's drag layer, which the page clips, draws
     * only the cell it would land in.
     */
    @NonNull
    public HomeAppDrop carriedOutside() {
        carriedOutside = true;
        return this;
    }

    public boolean isCarriedOutside() {
        return carriedOutside;
    }

    /** Makes this the drop of {@code shortcut} of {@link #app}: Home pins the shortcut, not the app. */
    @NonNull
    public HomeAppDrop asShortcut(@NonNull Shortcut shortcut) {
        this.shortcut = shortcut;
        return this;
    }

    @Nullable public Shortcut shortcut() {
        return shortcut;
    }

    /**
     * Makes this the drop of a dock folder ({@code com.termux.app.launcher.items.FolderTransfer}):
     * Home puts down a folder of {@code apps} named {@link #label}, with {@code options} (its look,
     * drawer anchor and dock id), not the app. {@code undone}, if any, is what the dock does when
     * the move is undone: it pins the folder back as Home holds it then.
     */
    @NonNull
    public HomeAppDrop asFolder(@NonNull java.util.List<LauncherWidgetRecord.FolderApp> apps,
                                @Nullable android.os.Bundle options, @Nullable com.termux.app.launcher.items.FolderTransfer.PutBack undone) {
        this.folder = new java.util.ArrayList<>(apps);
        this.folderOptions = options == null ? null : new android.os.Bundle(options);
        this.folderUndone = undone;
        return this;
    }

    /** The apps of the dock folder this drop carries, or null for an app or a shortcut. */
    @Nullable public java.util.List<LauncherWidgetRecord.FolderApp> folder() {
        return folder;
    }

    /** The dock folder's options for its Home record, or null. */
    @Nullable public android.os.Bundle folderOptions() {
        return folderOptions == null ? null : new android.os.Bundle(folderOptions);
    }

    /** What the dock does when the folder's move to Home is undone, or null. */
    @Nullable public com.termux.app.launcher.items.FolderTransfer.PutBack folderUndone() {
        return folderUndone;
    }

    /**
     * Makes this the drop of an app pin carried off the dock: when Home's placing it is undone,
     * {@code undone} pins it back first, and only then does Home take its icon off.
     */
    @NonNull
    public HomeAppDrop fromDock(@NonNull com.termux.app.launcher.items.ItemUndo.PutBack undone) {
        this.appUndone = undone;
        return this;
    }

    /** What the dock does when the app's move to Home is undone, or null. */
    @Nullable public com.termux.app.launcher.items.ItemUndo.PutBack appUndone() {
        return appUndone;
    }

    /**
     * How whoever carries this icon ends the carry as a cancel (an {@link IconCarry} ends itself,
     * a drawer drag cancels its platform drag), so Back can give it up from Home. Null when the
     * carrier has none or has finished.
     */
    public void setCarrierCancel(@Nullable Runnable cancel) {
        this.carrierCancel = cancel;
    }

    /**
     * Asks the carrier to cancel the carry: its end follows from the carrier, which also ends
     * Home's side of it, so a later move of the finger cannot start it again. False when there is
     * no carrier to ask.
     */
    public boolean requestCancel() {
        Runnable cancel = carrierCancel;
        if (cancel == null) return false;
        cancel.run();
        return true;
    }

    /** Home took the drag over and follows it through {@code follower}; null once it ended. */
    public void follow(@Nullable Follower follower) {
        this.follower = follower;
    }

    @Nullable public Follower follower() {
        return follower;
    }

    /**
     * The platform's own shadow, which is nothing: a single clear pixel, because the platform
     * insists on one. What the finger carries is drawn by Home's drag layer, so it can cross the
     * drawer's close and Home's page turns as one picture with the snap ghost under it.
     */
    @NonNull
    public static View.DragShadowBuilder invisibleShadow() {
        return new View.DragShadowBuilder() {
            @Override public void onProvideShadowMetrics(@NonNull Point outSize,
                                                         @NonNull Point outTouch) {
                outSize.set(1, 1);
                outTouch.set(0, 0);
            }

            // Cleared, not left alone: a shadow swapped in mid-drag lands on the surface the
            // drawer's icon was drawn on, which is bigger than this one pixel.
            @Override public void onDrawShadow(@NonNull Canvas canvas) {
                canvas.drawColor(0, PorterDuff.Mode.CLEAR);
            }
        };
    }
}
