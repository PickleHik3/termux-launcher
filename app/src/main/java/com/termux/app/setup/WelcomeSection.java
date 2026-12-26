package com.termux.app.setup;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.core.graphics.ColorUtils;

import com.termux.R;
import com.termux.app.setup.film.Film;
import com.termux.app.setup.film.FilmReel;
import com.termux.app.setup.film.FilmView;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import java.util.ArrayList;
import java.util.List;

/**
 * The flow's first page: what the app does, in films, each with a sentence. Only what this phone can
 * do is shown, and nothing has to be watched to go on.
 */
final class WelcomeSection implements SetupSection {

    /** Kept across a rebuild of the page. */
    @NonNull private Film mShown = Film.OPENING;
    @Nullable private FilmReel mReel;

    @Override
    public int nameRes() {
        return R.string.first_launch_showcase_name;
    }

    /** The films for this phone and edition, in the order they run. */
    @VisibleForTesting
    @NonNull
    static List<Film> films(@NonNull FirstTimeSetupPlan.Facts facts) {
        List<Film> films = new ArrayList<>();
        films.add(Film.OPENING);
        films.add(Film.TILING);
        films.add(Film.FLOATING);
        films.add(Film.SCREENS);
        films.add(Film.PICTURES);
        if (FirstTimeSetupPlan.linuxApps(facts)) films.add(Film.LINUX_APPS);
        if (facts.modelsSupported) {
            films.add(Film.VOICE);
            films.add(Film.SORTING);
        }
        return films;
    }

    /** Whether a finger goes up the Dock to reach the terminals. */
    static boolean swipesUp(@NonNull Context context) {
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context);
        return prefs == null || prefs.isTrmxDockSwipeFollows();
    }

    @NonNull
    @Override
    public View createView(@NonNull Context context, @NonNull SetupState state) {
        List<Film> films = films(FirstTimeSetupFacts.read(context, state.updater()));
        int start = Math.max(0, films.indexOf(mShown));
        // Every film's words have their place at once, so the films keep one size.
        FrameLayout stack = new FrameLayout(context);
        List<Words> words = new ArrayList<>();
        for (Film film : films) {
            Words of = new Words(context, film);
            words.add(of);
            stack.addView(of.root, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        LinearLayout dots = dots(context, films.size());
        FilmReel reel = new FilmReel(context, films, swipesUp(context), (at, line) -> {
            mShown = films.get(at);
            say(words, dots, at, line);
        });
        mReel = reel;
        // The films have no words of their own; these are read out as they change.
        stack.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        FlowPicturePage page = new FlowPicturePage(context, reel);
        page.foot.addView(stack, SetupUi.matchWrap(0));
        page.foot.addView(dots, SetupUi.matchWrap(SetupUi.dp(context, 14)));
        reel.show(start, false);
        say(words, dots, start, 0);
        return page;
    }

    /** One film's words: its name over its sentences, which stand one on another. */
    private static final class Words {
        @NonNull final LinearLayout root;
        @NonNull final List<View> lines = new ArrayList<>();

        Words(@NonNull Context context, @NonNull Film film) {
            root = FlowRows.page(context);
            if (film == Film.OPENING) {
                SetupUi.headline(root, R.string.flow_welcome_title, 34f);
                return;
            }
            TextView name = SetupUi.text(context, 14f, false, SetupUi.accent(root));
            name.setText(film.title);
            root.addView(name, SetupUi.matchWrap(0));
            FrameLayout stack = new FrameLayout(context);
            root.addView(stack, SetupUi.matchWrap(SetupUi.dp(context, 4)));
            StringBuilder all = new StringBuilder();
            for (int i = 0; i < film.lineCount(); i++) {
                String line = context.getString(film.line(i));
                all.append(i == 0 ? "" : " ").append(line);
                lines.add(sentence(context, line));
            }
            // On a page that keeps still nothing would ever turn to the later ones.
            if (FilmView.isStill(context)) {
                lines.clear();
                lines.add(sentence(context, all));
            }
            for (View line : lines) stack.addView(line);
        }

        void show(boolean on, int line) {
            WelcomeSection.show(root, on);
            for (int i = 0; i < lines.size(); i++)
                WelcomeSection.show(lines.get(i), i == Math.min(line, lines.size() - 1));
        }
    }

    @NonNull
    private static TextView sentence(@NonNull Context context, @NonNull CharSequence words) {
        TextView line = SetupUi.text(context, 21f, false, SetupUi.onSurface(new View(context)));
        line.setText(words);
        line.setLineSpacing(0f, 1.05f);
        return line;
    }

    @NonNull
    private static LinearLayout dots(@NonNull Context context, int count) {
        LinearLayout dots = new LinearLayout(context);
        dots.setGravity(Gravity.CENTER);
        dots.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        for (int i = 0; i < count; i++) {
            LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(SetupUi.dp(context, 7), SetupUi.dp(context, 7));
            if (i > 0) at.setMarginStart(SetupUi.dp(context, 8));
            View dot = new View(context);
            GradientDrawable shape = new GradientDrawable();
            shape.setShape(GradientDrawable.OVAL);
            dot.setBackground(shape);
            dots.addView(dot, at);
        }
        return dots;
    }

    /** Puts film {@code at}'s words up, the sentence {@code line} of them. */
    private static void say(@NonNull List<Words> words, @NonNull LinearLayout dots, int at, int line) {
        for (int i = 0; i < words.size(); i++) {
            words.get(i).show(i == at, i == at ? line : 0);
            ((GradientDrawable) dots.getChildAt(i).getBackground()).setColor(i == at ? SetupUi.accent(dots)
                : ColorUtils.setAlphaComponent(SetupUi.onSurface(dots), 70));
        }
    }

    private static final long FADE_MS = 180L;

    private static void show(@NonNull View view, boolean on) {
        boolean was = view.getVisibility() == View.VISIBLE;
        if (was == on) return;
        view.animate().cancel();
        view.setVisibility(on ? View.VISIBLE : View.INVISIBLE);
        if (!on || !view.isAttachedToWindow() || FilmView.isStill(view.getContext())) {
            view.setAlpha(1f);
            return;
        }
        view.setAlpha(0f);
        view.animate().alpha(1f).setDuration(FADE_MS);
    }

    @Override
    public void onShown() {
        if (mReel != null) mReel.play();
    }

    @Override
    public void onHidden() {
        if (mReel != null) mReel.stop();
        mReel = null;
    }

    /** The arrows turn the films, where a finger would swipe. */
    @Override
    public boolean onKey(@NonNull KeyEvent event) {
        FilmReel reel = mReel;
        int step = event.getKeyCode() == KeyEvent.KEYCODE_DPAD_RIGHT ? 1
            : event.getKeyCode() == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 0;
        if (reel == null || step == 0) return false;
        boolean mirrored = reel.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        if (event.getAction() == KeyEvent.ACTION_DOWN) reel.show(reel.current() + (mirrored ? -step : step), true);
        return true;
    }

    @Nullable
    @Override
    public CharSequence primary(@NonNull Context context, @NonNull SetupState state) {
        return context.getString(R.string.first_launch_showcase_continue);
    }
}
