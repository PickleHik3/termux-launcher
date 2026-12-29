package com.termux.app.fragments.settings.termux;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.RecyclerView;

import com.termux.R;
import com.termux.ai.TaiSettings;
import com.termux.app.activities.SettingsActivity;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.shadows.ShadowLooper;

/**
 * The Model centre opens on Functions, or on the segment a deep link names (the notification, the
 * speech model picker's "Get more", the cleanup screen), and lays out its list: the device line,
 * segments, the segment's rows (the import bar leads Get models) and the simultaneous-downloads setting.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class TaiModelCentreFragmentTest {
    private Context context;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication();
        // The hub and the engine are process singletons: a download another test left in them would
        // show up here as a Downloads section and throw every row count off.
        com.termux.ai.TaiDownloadEngine.resetForTesting();
        com.termux.ai.TaiDownloadHub.resetForTesting();
        context.getSharedPreferences(TaiSettings.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit();
        context.getSharedPreferences("termux_ai_model_store", Context.MODE_PRIVATE).edit().clear().commit();
    }

    private TaiModelCentreFragment launch(String segment) {
        return launch(segment, null);
    }

    private TaiModelCentreFragment launch(String segment, String key) {
        Intent intent = SettingsActivity.createFragmentIntent(context, TaiModelCentreFragment.class,
            R.string.tai_add_model_title, segment, key);
        ActivityController<SettingsActivity> controller =
            Robolectric.buildActivity(SettingsActivity.class, intent).create().start().resume();
        SettingsActivity activity = controller.get();
        activity.getSupportFragmentManager().executePendingTransactions();
        ShadowLooper.idleMainLooper();
        Fragment fragment = activity.getSupportFragmentManager().findFragmentById(R.id.settings);
        assertTrue(fragment instanceof TaiModelCentreFragment);
        return (TaiModelCentreFragment) fragment;
    }

    /** A link to a model's page that names no model, or one that is not on the phone, is All models. */
    @Test
    public void aModelsPageWithoutItsModelIsAllModels() {
        assertEquals(TaiModelCentreFragment.MODE_ALL, launch(TaiModelCentreFragment.PLACE_MODEL, null).mode());
        TaiModelCentreFragment gone = launch(TaiModelCentreFragment.PLACE_MODEL, "not-installed");
        assertEquals(TaiModelCentreFragment.MODE_ALL, gone.mode());
        assertEquals("All models", String.valueOf(gone.settingsPageTitle()));
    }

    /** A model's page is that model alone, named after it. */
    @Test
    public void aModelsPageShowsItsModelAndIsNamedAfterIt() throws Exception {
        java.io.File file = new java.io.File(context.getFilesDir(), "tai/models/page-chat/model.litertlm");
        assertTrue(file.getParentFile().isDirectory() || file.getParentFile().mkdirs());
        java.nio.file.Files.write(file.toPath(), new byte[] {1, 2, 3});
        new com.termux.ai.TaiModelStore(context).upsertUserModel(new com.termux.ai.TaiModelSpec("page-chat", "page-chat",
            "Page Chat", "test", file.getAbsolutePath(), "test", 3L << 20,
            new java.util.LinkedHashSet<>(java.util.Collections.singleton(com.termux.ai.TaiModelSpec.CAPABILITY_TEXT_CHAT)),
            false, null, com.termux.ai.TaiModelSpec.BACKEND_LITERT_LM, com.termux.ai.TaiModelSpec.FORMAT_LITERTLM,
            null, null, 4096, 0, null));
        TaiModelCentreFragment fragment = launch(TaiModelCentreFragment.PLACE_MODEL, "page-chat");
        assertEquals(TaiModelCentreFragment.MODE_MODEL, fragment.mode());
        assertEquals("Page Chat", String.valueOf(fragment.settingsPageTitle()));
        RecyclerView.Adapter<?> adapter = ((RecyclerView) fragment.getView()).getAdapter();
        assertNotNull(adapter);
        int models = 0;
        for (int i = 0; i < adapter.getItemCount(); i++) {
            assertFalse("no header, no catalogue", adapter.getItemViewType(i) == TaiModelCentreAdapter.TYPE_HEADER
                || adapter.getItemViewType(i) == TaiModelCentreAdapter.TYPE_LINK);
            if (adapter.getItemViewType(i) == TaiModelCentreAdapter.TYPE_MODEL) models++;
        }
        assertEquals(1, models);
    }

    @Test
    public void addAModelLeadsWithTheOnlineModelAndEndsWithYourOwnAndHowToDownload() {
        TaiModelCentreFragment fragment = launch(TaiModelCentreFragment.SEGMENT_GET);
        RecyclerView list = (RecyclerView) fragment.getView();
        assertNotNull(list);
        RecyclerView.Adapter<?> adapter = list.getAdapter();
        assertNotNull(adapter);
        int count = adapter.getItemCount();
        assertEquals(TaiModelCentreAdapter.TYPE_HEADER, adapter.getItemViewType(0));
        assertEquals("the online model, while none is set up", TaiModelCentreAdapter.TYPE_ACTION, adapter.getItemViewType(1));
        assertEquals("Your own", TaiModelCentreAdapter.TYPE_SECTION, adapter.getItemViewType(count - 4));
        assertEquals(TaiModelCentreAdapter.TYPE_LINK, adapter.getItemViewType(count - 3));
        assertEquals(TaiModelCentreAdapter.TYPE_SETTING, adapter.getItemViewType(count - 2));
        assertEquals("the token", TaiModelCentreAdapter.TYPE_ACTION, adapter.getItemViewType(count - 1));
    }

    @Test
    public void withNothingInstalledAllModelsSaysWhereToGetOne() {
        TaiModelCentreFragment fragment = launch(TaiModelCentreFragment.SEGMENT_INSTALLED);
        RecyclerView list = (RecyclerView) fragment.getView();
        assertNotNull(list);
        RecyclerView.Adapter<?> adapter = list.getAdapter();
        assertNotNull(adapter);
        assertEquals(TaiModelCentreAdapter.TYPE_HEADER, adapter.getItemViewType(0));
        assertEquals(TaiModelCentreAdapter.TYPE_EMPTY, adapter.getItemViewType(1));
        assertEquals("nothing to get on this page", 2, adapter.getItemCount());
    }

    private static com.termux.ai.TaiTierPolicy.Env env(com.termux.ai.TaiPlatformCaps.GpuPath path) {
        return new com.termux.ai.TaiTierPolicy.Env(com.termux.ai.TaiDeviceTier.TIER_2, 12L << 30,
            Build.VERSION_CODES.VANILLA_ICE_CREAM, true, true, path, true);
    }

    @Test
    public void theGpuCheckIsNotOfferedBeforeTheProbeHasRun() {
        // An unprobed phone reads UNKNOWN too; that is not a GPU waiting for a check.
        assertFalse(TaiModelCentreFragment.offersGpuCheck(false, env(com.termux.ai.TaiPlatformCaps.GpuPath.UNKNOWN)));
    }

    @Test
    public void theGpuCheckIsOfferedForAProbedUnknownGpuOnly() {
        assertTrue(TaiModelCentreFragment.offersGpuCheck(true, env(com.termux.ai.TaiPlatformCaps.GpuPath.UNKNOWN)));
        assertFalse(TaiModelCentreFragment.offersGpuCheck(true, env(com.termux.ai.TaiPlatformCaps.GpuPath.YES)));
        assertFalse(TaiModelCentreFragment.offersGpuCheck(true, env(com.termux.ai.TaiPlatformCaps.GpuPath.CPU_FIRST)));
        assertFalse(TaiModelCentreFragment.offersGpuCheck(true, env(com.termux.ai.TaiPlatformCaps.GpuPath.NO)));
    }
}
