package com.termux.app.launcher.drawer;

import android.content.Context;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.SuggestionBarView;
import com.termux.app.dock.DockLayout;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

/**
 * An {@link AppDrawerController.Host} with no activity behind it: a context, the preferences a
 * test hands it, no views and no dock. What the controller asked of it is counted in fields.
 */
final class FakeAppDrawerHost implements AppDrawerController.Host {

    @NonNull private final Context context;
    @Nullable final TermuxAppSharedPreferences preferences;
    /** The inflated tree {@link #findView} looks ids up in; null keeps the view-less host. */
    @Nullable View viewRoot;
    /** Handed out by {@link #dockLayout()}; null keeps the "no plane, no dock" assertion. */
    @Nullable DockLayout dockLayout;
    @Nullable SuggestionBarView suggestionBar;
    @Nullable Boolean interceptorActive;
    int flushes;

    FakeAppDrawerHost(@NonNull Context context, @Nullable TermuxAppSharedPreferences preferences) {
        this.context = context;
        this.preferences = preferences;
    }

    @NonNull @Override public Context context() {
        return context;
    }

    @SuppressWarnings("unchecked")
    @Nullable @Override public <T extends View> T findView(int viewId) {
        return viewRoot == null ? null : (T) viewRoot.findViewById(viewId);
    }

    /** The band the host reaches through under the pill; tests set it. */
    int sheetsBandPx;

    @Override public int sheetsBandPx() {
        return sheetsBandPx;
    }

    @Override public int restingPage() {
        return TermuxAppSharedPreferences.terminalPageId();
    }

    @Nullable @Override public TermuxAppSharedPreferences preferences() {
        return preferences;
    }

    @NonNull @Override public DockLayout dockLayout() {
        if (dockLayout != null) return dockLayout;
        throw new AssertionError("no plane, no dock geometry to capture");
    }

    @Nullable @Override public SuggestionBarView suggestionBar() {
        return suggestionBar;
    }

    @Override public boolean applyWallpaperFrost(@NonNull ImageView frost) {
        return false;
    }

    /** Whether the built-in keyboard is up (a laid-out one that is down is not). */
    boolean inAppKeyboardShown = true;

    @Override public boolean inAppKeyboardShown() {
        return inAppKeyboardShown;
    }

    /** Whether the close puts down a keyboard the drawer's search raised. */
    /** Under the control bar: a scroll puts down a keyboard that was up at the pull. */
    boolean scrollPutsKeyboardDown;
    int keyboardScrolledAwayCalls;

    @Override public boolean scrollPutsKeyboardDown() {
        return scrollPutsKeyboardDown;
    }

    @Override public void keyboardScrolledAway() {
        keyboardScrolledAwayCalls++;
        if (onScrolledAway != null) onScrolledAway.run();
    }

    int keyboardPutDownByHandCalls;

    @Override public void keyboardPutDownByHand() {
        keyboardPutDownByHandCalls++;
    }

    /** Runs when the scroll sends the keyboard down for real (the bar's layout follows). */
    @Nullable Runnable onScrolledAway;

    /**
     * A control bar riding the keyboard the drawer slides, as the launcher's: its drawn top
     * {@code barUpBandPx} above the bottom with the keyboard up, lowered by the band's slide down to
     * its keyboard-down rest {@code keysPx} lower; -1 for no bar (v1).
     */
    int barUpBandPx = -1;
    int keysPx;
    /** The slide the drawer last told, -1 for none. */
    float slidPx = -1f;
    final java.util.List<Float> slides = new java.util.ArrayList<>();

    @Override public int liveSheetsBandPx() {
        if (barUpBandPx < 0) return -1;
        if (slidPx < 0f) return keyboardScrolledAwayCalls > 0 ? barUpBandPx - keysPx : barUpBandPx;
        // The launcher's: the bar rides the band's slide down to its keyboard-down rest.
        return Math.round(barUpBandPx - Math.min(slidPx, keysPx));
    }

    @Override public void keyboardBandSlid(float slidePx) {
        slidPx = slidePx;
        slides.add(slidePx);
    }

    boolean closeLowersKeyboard;

    @Override public boolean drawerCloseLowersKeyboard() {
        return closeLowersKeyboard;
    }

    /** The terminal pane's gap, corner radius and Margin; negative means the host gives none. */
    float paneGapPx = -1f;
    float paneCornerRadiusPx = -1f;
    float marginPx = -1f;
    float keyboardCardRadiusPx;

    @Override public float searchKeyboardMarginPx() {
        return marginPx;
    }

    @Override public float inAppKeyboardCardRadiusPx() {
        return keyboardCardRadiusPx;
    }

    @Override public float searchKeyboardGapPx() {
        return paneGapPx;
    }

    @Override public float searchKeyboardCornerRadiusPx() {
        return paneCornerRadiusPx;
    }

    @Override public void flushPendingAccessoryGeometry() {
        flushes++;
    }

    /** What the activity's one stack pass does to the test's tree; null leaves the tree alone. */
    @Nullable Runnable stackLayoutForRaisedKeyboard;
    int stackLayoutsForRaisedKeyboard;

    @Override public void layOutAccessoryStackForRaisedKeyboard() {
        stackLayoutsForRaisedKeyboard++;
        if (stackLayoutForRaisedKeyboard != null) stackLayoutForRaisedKeyboard.run();
    }

    @Override public void setInterceptorActive(boolean active) {
        interceptorActive = active;
    }

    public int hideSystemKeyboardCalls;
    public int dismissSearchSystemKeyboardCalls;

    @Override public void dismissSearchSystemKeyboard() {
        dismissSearchSystemKeyboardCalls++;
    }
    public int restoreSystemKeyboardCalls;

    @Override public void restoreSystemKeyboard() {
        restoreSystemKeyboardCalls++;
    }

    @Override public void hideSystemKeyboard() {
        hideSystemKeyboardCalls++;
    }

    public int searchKeyboardRequests;

    @Override public void requestSearchKeyboard() {
        searchKeyboardRequests++;
    }

    public int textFieldSearchBegins;
    public int textFieldSearchEnds;
    @Nullable public EditText textFieldSearchField;
    public int appDrawerSettingsOpens;

    @Override public void beginTextFieldSearch(@NonNull EditText field) {
        textFieldSearchBegins++;
        textFieldSearchField = field;
    }

    @Override public void endTextFieldSearch(@NonNull EditText field) {
        textFieldSearchEnds++;
    }

    @Override public void openAppDrawerSettings() {
        appDrawerSettingsOpens++;
    }

    /** Keyboard moves the drawer asked to land before it measured; what landing them does. */
    int keyboardSettles;
    @Nullable Runnable onSettleKeyboard;

    @Override public void settleKeyboardMotion() {
        keyboardSettles++;
        if (onSettleKeyboard != null) onSettleKeyboard.run();
    }
}
