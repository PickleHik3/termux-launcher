package com.termux.app.assistant;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.graphics.ColorUtils;

import com.google.android.material.button.MaterialButton;
import com.termux.R;
import com.termux.ai.TaiRemotePresets;
import com.termux.app.assistant.link.CodingAgent;

import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * What a new user is asked in the place of the text field (ADR 0105): who is to answer, and for an online service its key.
 * It scrolls where it is taller than it may be.
 */
final class AssistantFirstCard extends LinearLayout {
    interface Host {
        /** {@code agent} is to answer, {@code here} or still to be installed. */
        void onAgent(@NonNull CodingAgent agent, boolean here);

        void onPhone();

        void onNotNow();

        /** The key of {@code service} is what was copied last. */
        void onPasteKey(@NonNull TaiRemotePresets.Preset service);

        void onKeyPage(@NonNull TaiRemotePresets.Preset service);
    }

    /** Who there is to pick. */
    static final class Offer {
        static final Offer NONE = new Offer(Collections.emptyList(), Collections.emptyList(), null, false);

        /** The coding agents that are installed, and those the store has. */
        @NonNull final List<CodingAgent> here, store;
        /** What is said of the phone's own model; null where the phone runs none. */
        @Nullable final String phone;
        /** It is on the phone already. */
        final boolean phoneHere;

        Offer(@NonNull List<CodingAgent> here, @NonNull List<CodingAgent> store, @Nullable String phone, boolean phoneHere) {
            this.here = here;
            this.store = store;
            this.phone = phone;
            this.phoneHere = phoneHere;
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Offer)) return false;
            Offer o = (Offer) other;
            return here.equals(o.here) && store.equals(o.store) && Objects.equals(phone, o.phone) && phoneHere == o.phoneHere;
        }

        @Override
        public int hashCode() {
            return Objects.hash(here, store, phone, phoneHere);
        }
    }

    private static final float SIDE_DP = AssistantCardList.SIDE_DP, BUTTON_DP = 34f;

    private final Host host;
    private final ScrollView scroll;
    private LinearLayout column;
    @Nullable private View foot;
    private int turn;
    private AssistantUi.Palette palette;
    @NonNull private Offer offer = Offer.NONE;
    /** The service whose key is asked for; null while it is asked who answers. */
    @Nullable private TaiRemotePresets.Preset service;
    private boolean titled;
    /** The key is being tried. */
    private boolean checks;
    /** What was wrong with the key; "" for nothing. */
    @NonNull private String wrong = "";
    private int mostPx = Integer.MAX_VALUE;

    AssistantFirstCard(@NonNull Context context, @NonNull AssistantUi.Palette palette, @NonNull Host host) {
        super(context);
        this.palette = palette;
        this.host = host;
        setOrientation(VERTICAL);
        scroll = new ScrollView(context);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(AssistantUi.dp(context, 24));
        scroll.setOverScrollMode(OVER_SCROLL_IF_CONTENT_SCROLLS);
        // What is too much for the screen scrolls, and the button under it stays in sight.
        addView(scroll, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));
        fill();
    }

    void applyPalette(@NonNull AssistantUi.Palette p) {
        palette = p;
        fill();
    }

    /** In the Dock there is no page over it that says what it asks. */
    void setTitled(boolean titled) {
        if (this.titled == titled) return;
        this.titled = titled;
        if (service == null) fill();
    }

    void setOffer(@NonNull Offer offer) {
        if (offer.equals(this.offer)) return;
        this.offer = offer;
        if (service == null) fill();
    }

    /** Counts on whenever it asks for something else: what came of a key that was pasted before says nothing then. */
    int turn() { return turn; }

    /** {@code checks}: the key of the service is being tried. {@code wrong}: what came of that, "" for nothing to say. */
    void setKey(boolean checks, @NonNull String wrong) {
        if (this.checks == checks && this.wrong.equals(wrong)) return;
        this.checks = checks;
        this.wrong = wrong;
        if (service != null) fill();
    }

    /** From the key back to who answers; false when that is what it asks. */
    boolean back() {
        if (service == null) return false;
        ask(null);
        return true;
    }

    private void ask(@Nullable TaiRemotePresets.Preset service) {
        this.service = service;
        turn++;
        checks = false;
        wrong = "";
        fill();
        scroll.scrollTo(0, 0);
    }

    /** No taller than this. */
    void setMost(int px) {
        if (mostPx == px) return;
        mostPx = px;
        requestLayout();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int most = MeasureSpec.getMode(heightSpec) == MeasureSpec.UNSPECIFIED ? mostPx : Math.min(mostPx, MeasureSpec.getSize(heightSpec));
        super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(Math.min(most, (1 << 30) - 1), MeasureSpec.AT_MOST));
    }

    private void fill() {
        scroll.removeAllViews();
        if (foot != null) removeView(foot);
        AssistantCardList list = new AssistantCardList(getContext(), palette);
        column = list.view;
        // The button under it has its own room.
        column.setPadding(column.getPaddingLeft(), column.getPaddingTop(), column.getPaddingRight(), 0);
        scroll.addView(column, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        if (service != null) {
            key(list, service);
            return;
        }
        if (titled) {
            TextView title = AssistantUi.text(getContext());
            title.setText(R.string.assistant_first_who);
            AssistantUi.serif(title, 22f, 28f, palette.onSurface);
            int side = AssistantUi.dp(getContext(), SIDE_DP);
            title.setPadding(side, AssistantUi.dp(getContext(), 8), side, AssistantUi.dp(getContext(), 4));
            column.addView(title, wide());
        }
        list.head(R.string.assistant_first_provider);
        for (CodingAgent each : offer.here) list.pick(each.title, null, AssistantModelMenu.glyph(each), false, () -> host.onAgent(each, true));
        list.pick(getContext().getString(R.string.assistant_first_api), null, R.drawable.ic_ms_key, false, () -> ask(TaiRemotePresets.FIRST_LAUNCH.get(0)));
        for (CodingAgent each : offer.store) list.pick(each.title, null, AssistantModelMenu.glyph(each), true, () -> host.onAgent(each, false));
        if (offer.phone != null) {
            list.rule().head(R.string.assistant_first_answers)
                .pick(getContext().getString(R.string.assistant_first_phone), offer.phone, R.drawable.ic_symbol_phone_portrait, !offer.phoneHere, host::onPhone);
        }
        foot(R.string.assistant_not_now, host::onNotNow);
    }

    private void key(@NonNull AssistantCardList list, @NonNull TaiRemotePresets.Preset its) {
        Context c = getContext();
        list.head(R.string.assistant_first_api);
        LinearLayout services = new LinearLayout(c);
        int side = AssistantUi.dp(c, SIDE_DP);
        services.setPadding(side, 0, side, AssistantUi.dp(c, 4));
        for (TaiRemotePresets.Preset each : TaiRemotePresets.FIRST_LAUNCH) {
            MaterialButton chip = button(c);
            boolean on = each == its;
            chip.setText(each.displayName);
            chip.setTextColor(on ? palette.primary : palette.onSurface);
            chip.setBackgroundTintList(ColorStateList.valueOf(ColorUtils.setAlphaComponent(on ? palette.primary : palette.onSurface, on ? 46 : 20)));
            chip.setSelected(on);
            chip.setOnClickListener(v -> {
                if (!on) ask(each);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(AssistantUi.dp(c, 6));
            services.addView(chip, lp);
        }
        // In large text they are wider than the card.
        HorizontalScrollView row = new HorizontalScrollView(c);
        row.setHorizontalScrollBarEnabled(false);
        row.setHorizontalFadingEdgeEnabled(true);
        row.setFadingEdgeLength(AssistantUi.dp(c, 28));
        row.addView(services);
        column.addView(row, wide());
        list.does(c.getString(checks ? R.string.assistant_first_key_checks : R.string.flow_ai_key_paste), wrong, R.drawable.ic_ms_content_paste,
            checks ? null : () -> host.onPasteKey(its));
        list.does(c.getString(R.string.first_setup_key_page), "", R.drawable.ic_ms_public, () -> host.onKeyPage(its));
        foot(R.string.assistant_back, () -> ask(null));
    }

    private void foot(@StringRes int words, @NonNull Runnable tap) {
        MaterialButton b = button(getContext());
        b.setText(words);
        b.setTextColor(palette.primary);
        b.setBackgroundTintList(ColorStateList.valueOf(android.graphics.Color.TRANSPARENT));
        b.setOnClickListener(v -> tap.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.END;
        // Its word ends where the rows do.
        lp.setMarginEnd(AssistantUi.dp(this, SIDE_DP - 14));
        lp.bottomMargin = AssistantUi.dp(this, 6);
        addView(b, lp);
        foot = b;
    }

    /** 34 dp to see, as tall as a finger to touch. */
    @NonNull
    private static MaterialButton button(@NonNull Context c) {
        MaterialButton b = AssistantUi.pill(c);
        int inset = AssistantUi.dp(c, (44f - BUTTON_DP) / 2f), side = AssistantUi.dp(c, 14);
        b.setInsetTop(inset);
        b.setInsetBottom(inset);
        b.setPadding(side, 0, side, 0);
        b.setRippleColor(ColorStateList.valueOf(ColorUtils.setAlphaComponent(b.getCurrentTextColor(), 40)));
        return b;
    }

    private static LinearLayout.LayoutParams wide() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }
}
