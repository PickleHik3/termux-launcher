package com.termux.app.fragments.settings.termux;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.termux.R;
import com.termux.ai.TaiDeviceTier;
import com.termux.ai.TaiEvidence;
import com.termux.ai.TaiFeaturePlan;
import com.termux.ai.TaiFunction;
import com.termux.ai.TaiFunctionModels;
import com.termux.ai.TaiPlatformCaps;
import com.termux.ai.TaiTierPolicy;
import com.termux.app.launcher.data.LauncherCategorySortPlan;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;

import java.util.Collections;

/** What the sort chooser tells the user before their app list goes anywhere. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class CategorySortDialogsTest {

    @Test public void aSortThatRunsOnlineIsNotOfferedAsOnThisDevice() {
        Activity page = Robolectric.buildActivity(AppCompatActivity.class).get();
        page.setTheme(R.style.Theme_TermuxApp_DayNight_DarkActionBar);
        LauncherCategorySortPlan online = onlinePlan();
        assertTrue(online.remote);

        CategorySortDialogs.showChooser(page, new CategorySortDialogs.Preview(Collections.emptyList(), 120,
            online, null, null, online, false, null), () -> {}, null, null);

        View shown = ((AlertDialog) ShadowDialog.getLatestDialog()).getWindow().getDecorView();
        assertFalse(says(shown, page.getString(R.string.settings_app_drawer_category_sort_on_device)));
        assertTrue(says(shown, page.getString(R.string.tai_remote_screen_title)));
        assertTrue(says(shown, page.getString(R.string.settings_app_drawer_category_sort_paste_warning)));
        assertFalse(says(shown, page.getResources().getQuantityString(
            R.plurals.settings_app_drawer_category_sort_on_device_warning, 2, 2)));
    }

    private static boolean says(View view, String text) {
        if (view instanceof TextView && ((TextView) view).getText().toString().contains(text)) return true;
        if (!(view instanceof ViewGroup)) return false;
        for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++)
            if (says(((ViewGroup) view).getChildAt(i), text)) return true;
        return false;
    }

    private static LauncherCategorySortPlan onlinePlan() {
        long ram = 12L * 1024 * 1024 * 1024;
        TaiFunctionModels.Store none = new TaiFunctionModels.Store() {
            @Override public String get(String key) { return ""; }
            @Override public void put(String key, String value) {}
        };
        TaiFunctionModels.Remote remote = new TaiFunctionModels.Remote() {
            @Override public boolean configured() { return true; }
            @Override public String modelId() { return "big"; }
            @Override public boolean understandsImages() { return false; }
            @Override public boolean prefersRemote() { return true; }
        };
        return LauncherCategorySortPlan.of(TaiFeaturePlan.of(TaiFunction.APP_CATEGORIES,
            new TaiFunctionModels(new TaiTierPolicy.Env(TaiDeviceTier.from(ram), ram, 34, true, true,
                TaiPlatformCaps.GpuPath.YES, false), none, Collections::emptyMap, remote),
            TaiEvidence.NONE, Collections.emptyList(), 0L, false));
    }
}
