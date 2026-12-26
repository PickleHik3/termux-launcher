package com.termux.app.setup;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.termux.R;
import com.termux.app.setup.film.Film;
import com.termux.app.setup.film.FilmView;
import com.termux.app.wall.UseAs;

import java.util.EnumMap;
import java.util.Map;

/**
 * Use as: what the phone's Home button opens. A film shows a finger pressing it for the choice
 * picked, which is the draft's; the launcher takes it when the flow ends.
 */
final class UseAsSection implements SetupSection {

    @Nullable private FilmView mFilm;

    @Override
    public int nameRes() {
        return R.string.use_as_title;
    }

    @NonNull
    @Override
    public View createView(@NonNull Context context, @NonNull SetupState state) {
        boolean up = WelcomeSection.swipesUp(context);
        FilmView film = new FilmView(context, film(state.useAs()), up);
        mFilm = film;
        FlowPicturePage page = new FlowPicturePage(context, film);
        SetupUi.headline(page.head, R.string.flow_use_as_title, 36f);
        Map<UseAs, View> cards = new EnumMap<>(UseAs.class);
        for (UseAs useAs : new UseAs[] {UseAs.HOME, UseAs.TERMINAL_HOME, UseAs.TERMINAL}) {
            View card = card(context, page.foot, context.getString(nameOf(useAs)), context.getString(lineOf(useAs, up)));
            card.setOnClickListener(view -> {
                if (state.useAs() == useAs) return;
                state.setUseAs(useAs);
                for (Map.Entry<UseAs, View> entry : cards.entrySet()) dress(entry.getValue(), entry.getKey() == useAs);
                film.show(film(useAs));
            });
            dress(card, state.useAs() == useAs);
            cards.put(useAs, card);
            page.foot.addView(card, SetupUi.matchWrap(SetupUi.dp(context, cards.size() == 1 ? 0 : 8)));
        }
        return page;
    }

    @Override
    public void onShown() {
        if (mFilm != null) mFilm.play();
    }

    @Override
    public void onHidden() {
        if (mFilm != null) mFilm.stop();
        mFilm = null;
    }

    /** A choice with its name over a sentence. */
    @NonNull
    static LinearLayout card(@NonNull Context context, @NonNull View ink, @NonNull CharSequence name,
                             @NonNull CharSequence line) {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(SetupUi.dp(context, 16), SetupUi.dp(context, 10), SetupUi.dp(context, 16), SetupUi.dp(context, 11));
        TextView title = SetupUi.text(context, 16f, true, SetupUi.onSurface(ink));
        title.setText(name);
        card.addView(title, SetupUi.matchWrap(0));
        TextView words = SetupUi.text(context, 13.5f, false, SetupUi.onSurfaceVariant(ink));
        words.setText(line);
        card.addView(words, SetupUi.matchWrap(SetupUi.dp(context, 1)));
        card.setFocusable(true);
        return card;
    }

    static void dress(@NonNull View card, boolean chosen) {
        SetupUi.dressChoice(card, chosen);
        SetupUi.asRadio(card, chosen);
    }

    @NonNull
    private static Film film(@NonNull UseAs useAs) {
        return useAs == UseAs.HOME ? Film.USE_HOME
            : useAs == UseAs.TERMINAL_HOME ? Film.USE_TERMINAL_HOME : Film.USE_TERMINAL;
    }

    @StringRes
    private static int lineOf(@NonNull UseAs useAs, boolean up) {
        if (useAs == UseAs.TERMINAL) return R.string.flow_use_as_terminal_line;
        // The way to the terminals and the way back are each other's opposite.
        if (useAs == UseAs.HOME) return up ? R.string.flow_use_as_home_line_up : R.string.flow_use_as_home_line_down;
        return up ? R.string.flow_use_as_terminal_home_line_down : R.string.flow_use_as_terminal_home_line_up;
    }

    @StringRes
    static int nameOf(@NonNull UseAs useAs) {
        return useAs == UseAs.HOME ? R.string.use_as_home
            : useAs == UseAs.TERMINAL_HOME ? R.string.use_as_terminal_home : R.string.use_as_terminal;
    }
}
