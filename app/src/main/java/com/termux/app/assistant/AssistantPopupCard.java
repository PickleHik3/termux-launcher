package com.termux.app.assistant;

import android.content.Context;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.ReducedMotion;
import com.termux.app.launcher.popup.ConfirmCard;
import com.termux.app.launcher.popup.LayerPopupWindow;
import com.termux.app.launcher.popup.PopupGlass;
import com.termux.app.launcher.popup.PopupGlassPolicy;
import com.termux.app.window.WindowLayers;

/**
 * A card at what was tapped, on the page or on the Dock: over it in the screen's lower half, else under it. One at a time.
 * On the page it is a piece of the page's own glass that grows out of what opened it, over the page darkened (ADR 0099).
 */
public final class AssistantPopupCard {
    private static final float EDGE_DP = 16f, GAP_DP = 8f, CORNER_DP = 24f, MOST_DP = 424f;
    private static final float PAGE_EDGE_DP = 12f, PAGE_CORNER_DP = 32f;
    /** It grows from this much of its size, and goes back to that much, ms. */
    private static final float SMALL = .9f, LEAVES = .95f;
    private static final long GROW_MS = 280L, LEAVE_MS = 100L;
    /** Less room than this over what was tapped, and the card stands over that too. */
    private static final float LEAST_DP = 180f, LEAST_TYPING_DP = 100f;
    /** So much over and under its point a finger hides, dp. */
    private static final float FINGER_DP = 12f;

    @NonNull private final View owner;
    @Nullable private PopupWindow popup;
    @Nullable private View content;
    @Nullable private Anchor at;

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

    /** The page under its cards. */
    interface Under {
        /** What a card is made of there. */
        @NonNull AssistantGlass.Body body();

        /** A card came, or the last one went. */
        void onCard();

        /** A card lies at {@code at} of the window on this frame, its corners round by {@code cornerPx}; null: none any more. */
        void cardLies(@Nullable RectF at, float cornerPx);
    }

    /**
     * What a card stands on that may open over this one. While this one is up, that is this one's words, which nothing
     * blurs: it is solid, and the page still hears where this one lies.
     */
    @NonNull
    Under over(@NonNull Under page) {
        return new Under() {
            @NonNull @Override public AssistantGlass.Body body() {
                return isShowing() ? AssistantGlass.Body.SOLID : page.body();
            }

            @Override public void onCard() { page.onCard(); }

            @Override public void cardLies(@Nullable RectF at, float cornerPx) {
                if (!isShowing()) page.cardLies(at, cornerPx);
            }
        };
    }

    /** Holds the cards in itself, as the chat open in the Dock does: they are no windows there, and have no ground of their own. */
    interface Shelf {
        /** {@code covers}: also in the place of the line the user types in; {@code most}: as tall as it may be, px. */
        void hold(@NonNull View card, boolean covers, int most);

        void letGo(@NonNull View card);
    }

    /**
     * The shelf of several cards with room for one: the last that came shows, and once it goes the one it came over is
     * there again.
     */
    static final class Pile implements Shelf {
        /** That room; no card: it is empty. */
        interface Room {
            void show(@Nullable View card, boolean covers, int most);
        }

        private static final class Lying {
            final View card;
            final boolean covers;
            final int most;

            Lying(@NonNull View card, boolean covers, int most) {
                this.card = card;
                this.covers = covers;
                this.most = most;
            }
        }

        @NonNull private final Room room;
        private final java.util.ArrayList<Lying> cards = new java.util.ArrayList<>();

        Pile(@NonNull Room room) {
            this.room = room;
        }

        @Override public void hold(@NonNull View card, boolean covers, int most) {
            cards.add(new Lying(card, covers, most));
            room.show(card, covers, most);
        }

        @Override public void letGo(@NonNull View card) {
            cards.removeIf(each -> each.card == card);
            Lying top = cards.isEmpty() ? null : cards.get(cards.size() - 1);
            if (top == null) room.show(null, false, 0);
            else room.show(top.card, top.covers, top.most);
        }
    }

    @Nullable private Shelf shelf;
    /** What stands on {@link #shelf}; null for nothing. */
    @Nullable private View held;

    /** From now on its cards stand on {@code shelf}; null: over the page. The one that is open goes. */
    void setShelf(@Nullable Shelf shelf) {
        if (this.shelf == shelf) return;
        dismiss();
        this.shelf = shelf;
    }

    /** Back, for a card on a shelf: a step of its own, or it closes. False when there is none. */
    boolean back() {
        if (held == null) return false;
        if (shown == null || shown.back == null || !shown.back.getAsBoolean()) dismiss();
        return true;
    }

    private void shelve(@NonNull Card next, @NonNull Shelf on) {
        View inside = next.content;
        if (!next.scrolls) {
            ScrollView scroll = new ScrollView(owner.getContext());
            scroll.addView(next.content);
            inside = scroll;
        }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) inside.setAccessibilityPaneTitle(next.title);
        held = inside;
        on.hold(inside, next.covers, AssistantUi.dp(owner.getContext(), next.mostDp));
        if (under != null) under.onCard();
    }

    private void unshelve() {
        View was = held;
        Card of = shown;
        if (was == null || shelf == null) return;
        held = null;
        shelf.letGo(was);
        // Its content may be shown again, on another.
        if (was instanceof ScrollView && of != null && of.content.getParent() == was) ((ScrollView) was).removeAllViews();
        if (under != null) under.onCard();
        if (of != null && of.gone != null) of.gone.run();
    }

    /** What stands on a card, where it opens, and how it stands there. */
    static final class Card {
        private final View content;
        private final Anchor at;
        private final float widthDp;
        private final String title;
        private final AssistantUi.Palette palette;
        private float mostDp = MOST_DP;
        private boolean beside, scrolls, covers;
        @Nullable private LayerPopupWindow.PressTest keyboard;
        @Nullable private java.util.function.BooleanSupplier back;
        @Nullable private Runnable gone;

        Card(@NonNull View content, @NonNull Anchor at, float widthDp, @NonNull String title, @NonNull AssistantUi.Palette palette) {
            this.content = content;
            this.at = at;
            this.widthDp = widthDp;
            this.title = title;
            this.palette = palette;
        }

        /** Runs once it is closed, however. */
        @NonNull Card gone(@Nullable Runnable gone) { this.gone = gone; return this; }

        /** Beside a Dock at the screen's side. */
        @NonNull Card beside(boolean beside) { this.beside = beside; return this; }

        /** It has a text field: a press {@code keyboard} says is on the launcher's keyboard types into it, and the card never stands on what it was opened at. */
        @NonNull Card types(@NonNull LayerPopupWindow.PressTest keyboard) { this.keyboard = keyboard; scrolls = true; return this; }

        /** It takes the place of what it opens at, from that one's foot up. */
        @NonNull Card covers(float mostDp) { covers = true; return most(mostDp); }

        /** As tall as it gets, where there is the room. */
        @NonNull Card most(float mostDp) { this.mostDp = mostDp; return this; }

        /** Asked before Back closes it: true for a step of its own. */
        @NonNull Card back(@NonNull java.util.function.BooleanSupplier back) { this.back = back; return this; }
    }

    /** Where {@link #at} was last. */
    private final Rect from = new Rect(), seen = new Rect();
    /** Where the card is. */
    private final Rect stands = new Rect();

    /** The owner is the Dock, not the page. */
    private final boolean onDock;
    @Nullable private final Under under;
    @Nullable private Card shown;

    /** {@code owner}: a view of the page. */
    AssistantPopupCard(@NonNull View owner, @Nullable Under under) {
        this(owner, under, false);
    }

    /** {@code bar}: the Dock; what is shown at it fits itself to the room it gets. */
    @NonNull
    static AssistantPopupCard onDock(@NonNull View bar) {
        return new AssistantPopupCard(bar, null, true);
    }

    private AssistantPopupCard(@NonNull View owner, @Nullable Under under, boolean onDock) {
        this.owner = owner;
        this.under = under;
        this.onDock = onDock;
    }

    void dismiss() {
        unshelve();
        if (popup != null) popup.dismiss();
        popup = null;
    }

    boolean isShowing() {
        return popup != null || held != null;
    }

    /** {@code gone} runs once it is closed, however. */
    void show(@NonNull View content, @NonNull Anchor at, float widthDp, @NonNull String title, @NonNull AssistantUi.Palette p,
              @Nullable Runnable gone) {
        show(new Card(content, at, widthDp, title, p).gone(gone));
    }

    /** Asked before each frame of the page: a card at what a keyboard moves stands over that, wherever it is now. */
    void follow() {
        if (popup != null && at != null && at.moves() && at.inWindow(seen) && !seen.equals(from)) refit();
    }

    void show(@NonNull Card next) {
        dismiss();
        shown = next;
        content = next.content;
        at = next.at;
        if (shelf != null) {
            shelve(next, shelf);
            return;
        }
        Context context = owner.getContext();
        boolean layered = isLayered();
        FrameLayout slab = slab(context, layered, next.palette);
        View inside = content;
        if (!onDock && !next.scrolls) {
            ScrollView scroll = new ScrollView(context);
            scroll.addView(content);
            inside = scroll;
        }
        slab.addView(inside, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) slab.setAccessibilityPaneTitle(next.title);
        Rect place = place();
        stands.set(place);
        lying = null;
        PopupWindow card = layered ? new LayerPopupWindow(owner, slab, place.width(), place.height())
            : new PopupWindow(slab, place.width(), place.height(), true);
        if (layered) {
            LayerPopupWindow layer = (LayerPopupWindow) card;
            card.setBackgroundDrawable(null);
            if (next.keyboard != null) {
                layer.setBeneath(next.keyboard);
                layer.setOnImeMoved(this::refit);
            }
            if (next.back != null) layer.setOnBack(next.back);
        }
        card.setFocusable(true);
        card.setOutsideTouchable(true);
        boolean grows = !onDock && layered && !ReducedMotion.isEnabled(context);
        card.setOnDismissListener(() -> {
            if (popup == card) popup = null;
            if (under != null && popup == null) under.cardLies(null, 0f);
            if (grows) slab.animate().scaleX(LEAVES).scaleY(LEAVES).setDuration(LEAVE_MS).start();
            if (under != null) under.onCard();
            if (next.gone != null) next.gone.run();
        });
        popup = card;
        card.showAtLocation(owner, Gravity.TOP | Gravity.LEFT, place.left, place.top);
        if (grows) {
            slab.setPivotX(Math.max(0, Math.min(place.width(), from.centerX() - place.left)));
            slab.setPivotY(Math.max(0, Math.min(place.height(), from.centerY() - place.top)));
            slab.setScaleX(SMALL);
            slab.setScaleY(SMALL);
            slab.animate().scaleX(1f).scaleY(1f).setDuration(GROW_MS).setInterpolator(AssistantThreadRide.CURVE)
                .setUpdateListener(a -> {
                    if (popup == card) lies(slab);
                }).start();
        }
        if (layered) lies(slab);
        if (under != null) under.onCard();
    }

    /** What it is made of: the page's glass there, and the glass of the launcher's own popups over the Dock. */
    @NonNull
    private FrameLayout slab(@NonNull Context context, boolean layered, @NonNull AssistantUi.Palette p) {
        if (under != null) {
            FrameLayout slab = new FrameLayout(context);
            slab.setBackground(new AssistantGlass(p, under.body(), PAGE_CORNER_DP, context.getResources().getDisplayMetrics().density));
            slab.setClipToOutline(true);
            return slab;
        }
        PopupGlass.Look trmx = PopupGlass.trmxLook(context, p.surfaceHigh);
        PopupGlass.Look look = trmx != null ? trmx
            : new PopupGlass.Look(100, 0, 0, AssistantUi.dp(context, CORNER_DP), p.surfaceHigh);
        return new PopupGlass(context, owner, look, PopupGlassPolicy.kind(layered, look.blurDp)).root();
    }

    /** Its content has become taller or lower. */
    void refit() {
        if (held != null) held.requestLayout();
        if (popup == null) return;
        Rect place = place();
        stands.set(place);
        popup.update(place.left, place.top, place.width(), place.height());
        if (lying != null) lies(lying);
    }

    /** The card whose place the page knows, and that place without its growing. */
    @Nullable private View lying;
    private final RectF lie = new RectF();

    /** Tells the page where the card is on this frame, for the chat not to be read through it. */
    private void lies(@NonNull View slab) {
        if (under == null) return;
        lying = slab;
        float grown = slab.getScaleX();
        lie.set(stands);
        lie.set(lie.left + slab.getPivotX() * (1f - grown), lie.top + slab.getPivotY() * (1f - grown),
            lie.left + slab.getPivotX() + (lie.width() - slab.getPivotX()) * grown, lie.top + slab.getPivotY() + (lie.height() - slab.getPivotY()) * grown);
        under.cardLies(lie, AssistantUi.dp(owner.getContext(), PAGE_CORNER_DP) * grown);
    }

    private boolean isLayered() {
        return PopupGlassPolicy.hostedInLayer(WindowLayers.layerOf(owner));
    }

    @NonNull
    private Rect place() {
        Context context = owner.getContext();
        ViewGroup host = isLayered() ? WindowLayers.host(owner.getRootView()::findViewById, PopupGlassPolicy.LAYER) : null;
        Card shown = java.util.Objects.requireNonNull(this.shown);
        boolean types = shown.keyboard != null, scrolls = shown.scrolls;
        int edge = AssistantUi.dp(context, onDock ? EDGE_DP : PAGE_EDGE_DP), gap = AssistantUi.dp(context, GAP_DP), most = AssistantUi.dp(context, shown.mostDp);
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
        int width = Math.min(AssistantUi.dp(context, shown.widthDp), room.width() - 2 * edge);
        content.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            // A list asked without a limit makes every row it has.
            scrolls ? View.MeasureSpec.makeMeasureSpec(most, View.MeasureSpec.AT_MOST)
                : View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int wanted = Math.min(content.getMeasuredHeight(), most), top, bottom;
        // Opened from a Dock at the page's side it stands beside the Dock, over the page.
        int[] corner = new int[2];
        if (host == null) owner.getLocationOnScreen(corner);
        else owner.getLocationInWindow(corner);
        int pageLeft = corner[0], pageRight = corner[0] + owner.getWidth();
        if (onDock && shown.beside) {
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
        if (shown.covers) {
            bottom = Math.min(from.bottom, room.bottom);
            top = Math.max(room.top + edge, bottom - wanted);
        } else if (!types && from.centerY() < room.centerY()) {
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
