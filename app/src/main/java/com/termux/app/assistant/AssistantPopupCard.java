package com.termux.app.assistant;

import android.content.Context;
import android.graphics.Rect;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.popup.ConfirmCard;
import com.termux.app.launcher.popup.LayerPopupWindow;
import com.termux.app.launcher.popup.PopupGlass;
import com.termux.app.launcher.popup.PopupGlassPolicy;
import com.termux.app.window.WindowLayers;

/** A raised card at what was tapped, on the page or on the Dock: over it in the screen's lower half, else under it. One at a time. */
public final class AssistantPopupCard {
    private static final float EDGE_DP = 16f, GAP_DP = 8f, CORNER_DP = 24f, MOST_DP = 424f;
    /** Less room than this over what was tapped, and the card stands over that too. */
    private static final float LEAST_DP = 180f, LEAST_TYPING_DP = 100f;
    /** So much over and under its point a finger hides, dp. */
    private static final float FINGER_DP = 12f;

    @NonNull private final View owner;
    @Nullable private PopupWindow popup;
    @Nullable private View content;
    @Nullable private Anchor at;
    private float widthDp, mostDp = MOST_DP;

    /** What the card opens at: where it is in the window now; false when it is not there any more. */
    public interface Anchor {
        boolean inWindow(@NonNull Rect out);

        /** A keyboard moves it as it comes and goes, and the card goes with it. */
        default boolean moves() {
            return false;
        }

        @NonNull
        static Anchor of(@NonNull View view) {
            int[] at = new int[2];
            return out -> {
                if (!view.isShown()) return false;
                view.getLocationInWindow(at);
                out.set(at[0], at[1], at[0] + view.getWidth(), at[1] + view.getHeight());
                return true;
            };
        }

        /** At a finger on {@code view}, at a point of that. */
        @NonNull
        static Anchor of(@NonNull View view, float x, float y) {
            Anchor whole = of(view);
            int around = AssistantUi.dp(view, FINGER_DP);
            return out -> {
                if (!whole.inWindow(out)) return false;
                int middle = out.top + Math.round(y), left = out.left + Math.round(x);
                out.set(left, middle - around, left, middle + around);
                return true;
            };
        }
    }

    /** Where {@link #at} was last. */
    private final Rect from = new Rect(), seen = new Rect();

    /** The owner is the Dock, not the page; and it stands down the screen's side, the card beside it. */
    private final boolean onDock;
    private boolean beside;
    /** What is shown scrolls by itself. */
    private boolean scrolls;
    /** It is typed into: it never stands on what it was opened at, or on the keyboard under that. */
    private boolean types;

    /** {@code owner}: a view of the page. */
    AssistantPopupCard(@NonNull View owner) {
        this(owner, false);
    }

    /** {@code onDock}: {@code owner} is the Dock, and what is shown fits itself to the room it gets. */
    AssistantPopupCard(@NonNull View owner, boolean onDock) {
        this.owner = owner;
        this.onDock = onDock;
    }

    void dismiss() {
        if (popup != null) popup.dismiss();
        popup = null;
    }

    /** {@code gone} runs once it is closed, however. */
    void show(@NonNull View content, @NonNull Anchor at, float widthDp, @NonNull String title, @NonNull AssistantUi.Palette p,
              @Nullable Runnable gone) {
        show(content, at, false, widthDp, title, p, gone);
    }

    void show(@NonNull View content, @NonNull Anchor at, boolean beside, float widthDp, @NonNull String title,
              @NonNull AssistantUi.Palette p, @Nullable Runnable gone) {
        show(content, at, beside, false, widthDp, title, p, gone);
    }

    /** {@code content} has a list of its own that scrolls in the room it gets. */
    void showScrolling(@NonNull View content, @NonNull Anchor at, float widthDp, @NonNull String title, @NonNull AssistantUi.Palette p,
                       @Nullable Runnable gone) {
        show(content, at, false, true, widthDp, title, p, gone);
    }

    /**
     * As {@link #showScrolling}, for what has a text field: a press {@code keyboard} says is on the launcher's keyboard
     * types into it, and the card stays over what it was opened at, which a keyboard moves as it comes and goes.
     */
    void showTyping(@NonNull View content, @NonNull Anchor at, float widthDp, @NonNull String title, @NonNull AssistantUi.Palette p,
                    @NonNull LayerPopupWindow.PressTest keyboard, @Nullable Runnable gone) {
        showTyping(content, at, widthDp, MOST_DP, title, p, keyboard, gone);
    }

    /** {@code mostDp}: as tall as it gets, where there is the room. */
    void showTyping(@NonNull View content, @NonNull Anchor at, float widthDp, float mostDp, @NonNull String title, @NonNull AssistantUi.Palette p,
                    @NonNull LayerPopupWindow.PressTest keyboard, @Nullable Runnable gone) {
        dismiss();
        types = true;
        this.mostDp = mostDp;
        show(content, at, false, true, widthDp, title, p, () -> {
            types = false;
            this.mostDp = MOST_DP;
            if (gone != null) gone.run();
        });
        PopupWindow card = popup;
        if (card instanceof LayerPopupWindow) {
            ((LayerPopupWindow) card).setBeneath(keyboard);
            ((LayerPopupWindow) card).setOnImeMoved(this::refit);
        }
    }

    /** Asked before each frame of the page: a card at what a keyboard moves stands over that, wherever it is now. */
    void follow() {
        if (popup != null && at != null && at.moves() && at.inWindow(seen) && !seen.equals(from)) refit();
    }

    private void show(@NonNull View content, @NonNull Anchor at, boolean beside, boolean scrolls, float widthDp, @NonNull String title,
                      @NonNull AssistantUi.Palette p, @Nullable Runnable gone) {
        dismiss();
        this.beside = beside;
        this.scrolls = scrolls;
        this.content = content;
        this.at = at;
        this.widthDp = widthDp;
        Context context = owner.getContext();
        boolean layered = isLayered();
        PopupGlass.Look trmx = PopupGlass.trmxLook(context, p.surfaceHigh);
        PopupGlass.Look look = trmx != null ? trmx
            : new PopupGlass.Look(100, 0, 0, AssistantUi.dp(context, CORNER_DP), p.surfaceHigh);
        FrameLayout slab = new PopupGlass(context, owner, look, PopupGlassPolicy.kind(layered, look.blurDp)).root();
        View inside = content;
        if (!onDock && !scrolls) {
            ScrollView scroll = new ScrollView(context);
            scroll.addView(content);
            inside = scroll;
        }
        slab.addView(inside, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) slab.setAccessibilityPaneTitle(title);
        Rect place = place();
        PopupWindow card = layered ? new LayerPopupWindow(owner, slab, place.width(), place.height())
            : new PopupWindow(slab, place.width(), place.height(), true);
        if (layered) card.setBackgroundDrawable(null);
        card.setFocusable(true);
        card.setOutsideTouchable(true);
        card.setOnDismissListener(() -> {
            if (popup == card) popup = null;
            if (gone != null) gone.run();
        });
        popup = card;
        card.showAtLocation(owner, Gravity.TOP | Gravity.LEFT, place.left, place.top);
    }

    /** Its content has become taller or lower. */
    void refit() {
        if (popup == null) return;
        Rect place = place();
        popup.update(place.left, place.top, place.width(), place.height());
    }

    private boolean isLayered() {
        return PopupGlassPolicy.hostedInLayer(WindowLayers.layerOf(owner));
    }

    @NonNull
    private Rect place() {
        Context context = owner.getContext();
        ViewGroup host = isLayered() ? WindowLayers.host(owner.getRootView()::findViewById, PopupGlassPolicy.LAYER) : null;
        int edge = AssistantUi.dp(context, EDGE_DP), gap = AssistantUi.dp(context, GAP_DP);
        Rect room = ConfirmCard.viewport(owner, host);
        Rect now = new Rect();
        // Gone meanwhile (the Dock turned to another page of its own): the card stays where it opened.
        if (at != null && at.inWindow(now)) from.set(now);
        Rect from = new Rect(this.from);
        if (host == null) {
            int[] window = new int[2], screen = new int[2];
            owner.getLocationInWindow(window);
            owner.getLocationOnScreen(screen);
            from.offset(screen[0] - window[0], screen[1] - window[1]);
        }
        int width = Math.min(AssistantUi.dp(context, widthDp), room.width() - 2 * edge);
        content.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            // A list asked without a limit makes every row it has.
            scrolls ? View.MeasureSpec.makeMeasureSpec(AssistantUi.dp(context, mostDp), View.MeasureSpec.AT_MOST)
                : View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int wanted = Math.min(content.getMeasuredHeight(), AssistantUi.dp(context, mostDp)), top, bottom;
        // Opened from a Dock at the page's side it stands beside the Dock, over the page.
        int[] corner = new int[2];
        if (host == null) owner.getLocationOnScreen(corner);
        else owner.getLocationInWindow(corner);
        int pageLeft = corner[0], pageRight = corner[0] + owner.getWidth();
        if (onDock && beside) {
            int foot = room.bottom - edge, tall = Math.min(wanted, foot - room.top - edge);
            top = Math.max(room.top + edge, Math.min(from.centerY() - tall / 2, foot - tall));
            int start = from.centerX() > room.centerX() ? pageLeft - gap - width : pageRight + gap;
            start = Math.max(room.left + edge, Math.min(start, room.right - edge - width));
            return new Rect(start, top, start + width, top + tall);
        }
        if (owner.getWidth() > 0 && (from.left >= pageRight || from.right <= pageLeft)) {
            int foot = Math.min(room.bottom, corner[1] + owner.getHeight()) - gap;
            top = Math.max(room.top + edge, Math.min(from.centerY() - wanted / 2, foot - wanted));
            int beside = from.left >= pageRight ? pageRight - gap - width : pageLeft + gap;
            return new Rect(beside, top, beside + width, Math.min(top + wanted, foot));
        }
        if (!types && from.centerY() < room.centerY()) {
            top = from.bottom + gap;
            bottom = Math.min(top + wanted, room.bottom - gap);
        } else {
            bottom = from.top - gap;
            // On its side with the keyboard up there is no room above: down over the composer and the launcher's keyboard then.
            if (bottom - room.top - edge < Math.min(wanted, AssistantUi.dp(context, types ? LEAST_TYPING_DP : LEAST_DP))) {
                bottom = Math.min(room.bottom - gap, room.top + edge + wanted);
            }
            top = Math.max(room.top + edge, bottom - wanted);
        }
        boolean rtl = owner.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        int left = rtl ? from.right - width : from.left;
        left = Math.max(room.left + edge, Math.min(left, room.right - edge - width));
        return new Rect(left, top, left + width, bottom);
    }
}
