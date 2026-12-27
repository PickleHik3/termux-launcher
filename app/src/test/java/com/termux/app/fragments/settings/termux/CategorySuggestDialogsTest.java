package com.termux.app.fragments.settings.termux;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.termux.R;
import com.termux.app.launcher.data.LauncherCategorySuggestions.Change;
import com.termux.app.launcher.drawer.AppDrawerCategoryList;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;

import java.util.Arrays;
import java.util.Collections;

/** The suggestions under review belong to the flow, not to the page a rotation replaces. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class CategorySuggestDialogsTest {

    @Test public void aRotationKeepsTheReviewAndItsTicks_leavingThePageEndsIt() {
        Activity portrait = page();
        CategorySuggestDialogs.attach(portrait);
        CategorySuggestDialogs.showReview(AppDrawerCategoryList.defaults(), Collections.emptyList(),
            Arrays.asList(Change.add("Audio", null, null), Change.rename("games", "Play")));
        AlertDialog before = shown();
        before.getListView().performItemClick(null, 1, 1);

        CategorySuggestDialogs.detach(portrait, true);
        assertFalse(before.isShowing());
        Activity landscape = page();
        CategorySuggestDialogs.attach(landscape);

        AlertDialog after = shown();
        assertNotSame(before, after);
        assertTrue(after.isShowing());
        assertTrue(after.getListView().isItemChecked(0));
        assertFalse(after.getListView().isItemChecked(1));

        CategorySuggestDialogs.detach(landscape, false);
        Activity later = page();
        CategorySuggestDialogs.attach(later);
        assertFalse(((AlertDialog) ShadowDialog.getLatestDialog()).isShowing());
        CategorySuggestDialogs.detach(later, false);
    }

    /** The dialog in front, its rows bound: a row takes its tick when it is bound. */
    private static AlertDialog shown() {
        AlertDialog dialog = (AlertDialog) ShadowDialog.getLatestDialog();
        for (int i = 0; i < 2; i++) dialog.getListView().getAdapter().getView(i, null, dialog.getListView());
        return dialog;
    }

    private static Activity page() {
        AppCompatActivity activity = Robolectric.buildActivity(AppCompatActivity.class).get();
        activity.setTheme(R.style.Theme_TermuxApp_DayNight_DarkActionBar);
        return activity;
    }
}
