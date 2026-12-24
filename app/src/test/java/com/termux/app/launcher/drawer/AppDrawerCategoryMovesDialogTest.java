package com.termux.app.launcher.drawer;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.widget.ListView;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.termux.R;
import com.termux.app.launcher.data.LauncherCategoryListStore;
import com.termux.app.launcher.data.LauncherCategoryMoves.Move;
import com.termux.app.launcher.data.LauncherCategoryMoves.Reason;
import com.termux.app.launcher.data.LauncherCategoryMoves.Review;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class AppDrawerCategoryMovesDialogTest {

    private static final Move ZAIN = new Move("zain", "Zain", "productivity", "utilities");
    private static final Move PHONE = new Move("phone", "Phone", "social", "productivity", true);

    @Test public void doubtfulMovesComeFirstAndWaitForATick() {
        List<Move> moves = Arrays.asList(new Move("a", "Arc", "other", "utilities"), PHONE, ZAIN);
        boolean[] ticked = AppDrawerCategoryMovesDialog.firstTicks(moves);
        ListView list = show(moves, ticked).getListView();

        assertEquals(Arrays.asList("Check these", "Phone: Communication & Social → Work & School", "The rest",
            "Arc: Other → Utilities", "Zain: Work & School → Utilities"), texts(list));
        assertFalse(list.isItemChecked(1));
        assertTrue(list.isItemChecked(3));

        list.performItemClick(null, 1, 1);
        list.performItemClick(null, 4, 4);
        assertArrayEquals(new boolean[]{true, true, false}, ticked);
    }

    @Test public void moveWaitsForATickWhenEveryMoveIsDoubtful() {
        List<Move> moves = Collections.singletonList(PHONE);
        AlertDialog dialog = show(moves, AppDrawerCategoryMovesDialog.firstTicks(moves));
        assertFalse(dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled());

        dialog.getListView().performItemClick(null, 1, 1);

        assertTrue(dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled());
    }

    private static AlertDialog show(List<Move> moves, boolean[] ticked) {
        AppCompatActivity activity = Robolectric.buildActivity(AppCompatActivity.class).get();
        activity.setTheme(R.style.Theme_TermuxApp_DayNight_DarkActionBar);
        // The list is held for the process: another test may have left its own.
        new LauncherCategoryListStore(activity).write(AppDrawerCategoryList.defaults());
        return AppDrawerCategoryMovesDialog.show(activity, new Review(Reason.LIST, null, moves), ticked, null, () -> {});
    }

    private static List<String> texts(ListView list) {
        List<String> texts = new ArrayList<>();
        for (int i = 0; i < list.getAdapter().getCount(); i++)
            texts.add(((TextView) list.getAdapter().getView(i, null, list)).getText().toString());
        return texts;
    }
}
