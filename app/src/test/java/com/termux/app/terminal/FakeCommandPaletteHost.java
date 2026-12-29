package com.termux.app.terminal;

import android.content.Context;
import android.content.Intent;
import android.graphics.Rect;
import android.view.View;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.terminal.inappkeyboard.TermuxInAppKeyboard;
import com.termux.terminal.TerminalSession;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A {@link TerminalCommandPaletteController.Host} with no activity behind it: a context, the views
 * a test hands it, no keyboard, no sessions and no sheets. What the controller asked of it is
 * counted in fields.
 */
final class FakeCommandPaletteHost implements TerminalCommandPaletteController.Host {

    @NonNull private final Context context;
    /** The tree {@link #findView} looks ids up in; null keeps the view-less host. */
    @Nullable View viewRoot;
    @NonNull private final View decor;

    /** Every interceptor switch, in order. */
    final List<Boolean> interceptorCalls = new ArrayList<>();
    int cornersDp = -1;
    boolean floatingStyle;
    int cornersReads;
    int floatingStyleReads;
    int drawerCloses;
    int sheetDismissals;
    /** The shell behind asked for, as running a line there does before it writes. */
    int sessionAsks;
    int contactsRequests;
    /** Titles of the confirm cards asked for; none is ever confirmed. */
    final List<String> confirmsAsked = new ArrayList<>();
    /** Whether a wallpaper frost is there to lay (the stored frame). */
    boolean frostLays;
    /** v1's frost asked for, at its own radius. */
    int v1FrostCalls;
    /** The stored frame asked for at a given blur (Trmx's), in order. */
    final List<Integer> frostBlursDp = new ArrayList<>();
    final List<Intent> startedActivities = new ArrayList<>();

    FakeCommandPaletteHost(@NonNull Context context) {
        this.context = context;
        this.decor = new View(context);
    }

    @NonNull @Override public Context context() {
        return context;
    }

    @SuppressWarnings("unchecked")
    @Nullable @Override public <T extends View> T findView(int viewId) {
        return viewRoot == null ? null : (T) viewRoot.findViewById(viewId);
    }

    @Nullable @Override public TermuxInAppKeyboard inAppKeyboard() {
        return null;
    }

    /** The in-app keyboard's space bar on screen; null while no keyboard is up. */
    @Nullable Rect spaceBar;

    @Override public boolean inAppKeyboardSpaceBarRect(@NonNull Rect out) {
        if (spaceBar == null) return false;
        out.set(spaceBar);
        return true;
    }

    @Override public boolean isInAppKeyboardEnabled() {
        return false;
    }

    @NonNull @Override public List<String> inAppKeyboardLayoutRing() {
        return Collections.emptyList();
    }

    @NonNull @Override public String activeInAppKeyboardLayoutId() {
        return com.termux.app.terminal.inappkeyboard.LauncherKeyboardLayouts.LAYOUT_MAIN;
    }

    @Override public void setCommandPaletteInterceptorActive(boolean active) {
        interceptorCalls.add(active);
    }

    @Override public void closeAppDrawerImmediate() {
        drawerCloses++;
    }

    @Override public void dismissTerminalSheets() {
        sheetDismissals++;
    }

    @Override public void confirm(@NonNull String title, @NonNull String message,
                                  @NonNull String confirmLabel, @NonNull Runnable onConfirm) {
        confirmsAsked.add(title);
    }

    /** The shell in front; null for none. */
    @Nullable TerminalSession session;

    @Nullable @Override public TerminalSession currentSession() {
        sessionAsks++;
        return session;
    }

    @Override public boolean applyCommandPaletteWallpaperFrost(@NonNull ImageView frost) {
        v1FrostCalls++;
        return frostLays;
    }

    @Override public boolean applyCommandPaletteWallpaperFrost(@NonNull ImageView frost, int blurDp) {
        frostBlursDp.add(blurDp);
        return frostLays;
    }

    @Override public int commandPaletteCornersDp() {
        cornersReads++;
        return cornersDp;
    }

    @Override public boolean isFloatingStyle() {
        floatingStyleReads++;
        return floatingStyle;
    }

    @Override public boolean isRowHapticsEnabled() {
        return false;
    }

    @Override public void startActivity(@NonNull Intent intent) {
        startedActivities.add(intent);
    }

    @Override public void requestContactsPermission() {
        contactsRequests++;
    }

    /** The Glance reading the palette is handed; null for a host with no widgets. */
    @Nullable com.termux.app.launcher.widget.builtin.GlanceReading glance;

    @Nullable @Override
    public com.termux.app.launcher.widget.builtin.GlanceReading glanceReading() {
        return glance;
    }
}
