package com.termux.app.launcher.drawer;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.checkbox.MaterialCheckBox;
import com.termux.R;
import com.termux.app.launcher.data.LauncherCategoryMoves.Move;
import com.termux.app.launcher.data.LauncherCategoryMoves.Reason;
import com.termux.app.launcher.data.LauncherCategoryMoves.Review;
import com.termux.app.launcher.data.LauncherCategoryProposal;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** The card of proposed moves: how it groups them, and what a tick does. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class AppDrawerCategoryMovesViewTest {

    private static final Move ARC = new Move("arc", "Arc", "other", "utilities");
    private static final Move PHONE = new Move("phone", "Phone", "social", "productivity", true);
    private static final Move CHESS = new Move("chess", "Chess", "other", "games");
    private static final Move ZAIN = new Move("zain", "Zain", "productivity", "utilities");

    private final List<String> answers = new ArrayList<>();
    private AppCompatActivity activity;

    @Before public void setUp() {
        activity = Robolectric.buildActivity(AppCompatActivity.class).get();
        activity.setTheme(R.style.Theme_TermuxApp_DayNight_DarkActionBar);
    }

    @Test public void appsStandUnderTheirNewCategoryWithTheDoubtfulFirst() {
        AppDrawerCategoryMovesView view = view(moves(), new boolean[4], 420);

        assertEquals(Arrays.asList("Check these", "Phone", "Communication & Social → Work & School",
            "Utilities", "Arc", "From Other", "Zain", "From Work & School", "Games", "Chess", "From Other"), texts(view));
    }

    @Test public void categoriesThePhoneWouldGetComeBeforeTheOnesItHas() {
        AppDrawerCategoryList list = AppDrawerCategoryList.defaults();
        List<Move> moves = Arrays.asList(ARC, new Move("gpt", "GPT", "productivity", "personalisation"));
        List<String> headings = new ArrayList<>();
        for (AppDrawerCategoryMovesView.Row row : AppDrawerCategoryMovesView.rows(list,
            Collections.singletonList(AppDrawerCategory.PERSONALISATION), moves))
            if (row.isHeading()) headings.add(row.category.slug);

        assertEquals(Arrays.asList("personalisation", "utilities"), headings);
    }

    @Test public void aTapTicksAnAppAndACategorysTapAllOfItsApps() {
        // Arc, Chess, Phone, Zain: the doubtful one waits.
        boolean[] ticked = AppDrawerCategoryMovesDialog.firstTicks(proposal(moves()).moves);
        assertArrayEquals(new boolean[]{true, true, false, true}, ticked);
        AppDrawerCategoryMovesView view = view(moves(), ticked, 420);
        assertEquals("Move 3", view.moveButton.getText().toString());

        row(view, 4).performClick();
        assertArrayEquals(new boolean[]{true, true, false, false}, ticked);
        layout(view, 420);
        assertEquals(MaterialCheckBox.STATE_INDETERMINATE, check(row(view, 2)).getCheckedState());

        row(view, 2).performClick();
        assertArrayEquals(new boolean[]{true, true, false, true}, ticked);
        row(view, 2).performClick();
        assertArrayEquals(new boolean[]{false, true, false, false}, ticked);
        assertEquals("Move 1", view.moveButton.getText().toString());
    }

    @Test public void theDoubtfulAreDecidedAppByApp() {
        AppDrawerCategoryMovesView view = view(Arrays.asList(PHONE,
            new Move("mail", "Mail", "social", "productivity", true)), new boolean[2], 420);

        assertFalse(row(view, 0).isClickable());
        assertEquals(View.GONE, check(row(view, 0)).getVisibility());
    }

    @Test public void moveWaitsForATickWhenEveryMoveIsDoubtful() {
        AppDrawerCategoryMovesView view = view(Collections.singletonList(PHONE), new boolean[1], 420);
        assertFalse(view.moveButton.isEnabled());

        row(view, 1).performClick();

        assertTrue(view.moveButton.isEnabled());
        view.moveButton.performClick();
        view.discardButton.performClick();
        assertEquals(Arrays.asList("move", "discard"), answers);
    }

    /** Long words or large text: the answers stand one over the other, and the list gives way to them. */
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test public void theAnswersAreWholeHoweverLittleRoomThereIs() {
        AppDrawerCategoryMovesView view = view(moves(), new boolean[4], 420);
        LinearLayout bar = (LinearLayout) view.moveButton.getParent();
        assertEquals(LinearLayout.HORIZONTAL, bar.getOrientation());

        view.discardButton.setText("Nicht in andere Kategorien verschieben");
        layout(view, 300);

        assertEquals(LinearLayout.VERTICAL, bar.getOrientation());
        assertEquals(0, bar.indexOfChild(view.moveButton));
        assertTrue(view.rowsView.getHeight() > 0);
        assertEquals(view.getHeight(), bar.getBottom());
    }

    private static List<Move> moves() {
        return Arrays.asList(ARC, PHONE, CHESS, ZAIN);
    }

    private static LauncherCategoryProposal proposal(List<Move> moves) {
        return LauncherCategoryProposal.of(new Review(Reason.LIST, null, moves), null, AppDrawerCategoryList.defaults());
    }

    private AppDrawerCategoryMovesView view(List<Move> moves, boolean[] ticked, int heightDp) {
        AppDrawerCategoryMovesView view = new AppDrawerCategoryMovesView(activity, AppDrawerCategoryList.defaults(),
            proposal(moves), ticked, 24f, new AppDrawerCategoryMovesView.Answers() {
                @Override public void move() {
                    answers.add("move");
                }

                @Override public void discard() {
                    answers.add("discard");
                }

                @Override public void later() {
                    answers.add("later");
                }
            });
        layout(view, heightDp * 2);
        return view;
    }

    private static void layout(View view, int height) {
        view.measure(View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.AT_MOST));
        view.layout(0, 0, view.getMeasuredWidth(), view.getMeasuredHeight());
    }

    private static View row(AppDrawerCategoryMovesView view, int position) {
        return view.rowsView.findViewHolderForAdapterPosition(position).itemView;
    }

    private static MaterialCheckBox check(View row) {
        return (MaterialCheckBox) ((ViewGroup) row).getChildAt(((ViewGroup) row).getChildCount() - 1);
    }

    /** What the rows say, top to bottom, hidden texts left out. */
    private static List<String> texts(AppDrawerCategoryMovesView view) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < view.rowsView.getAdapter().getItemCount(); i++) collect(row(view, i), out);
        return out;
    }

    private static void collect(View view, List<String> out) {
        if (view.getVisibility() != View.VISIBLE) return;
        if (view instanceof TextView && !(view instanceof MaterialCheckBox)) out.add(((TextView) view).getText().toString());
        if (view instanceof ViewGroup)
            for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) collect(((ViewGroup) view).getChildAt(i), out);
    }
}
