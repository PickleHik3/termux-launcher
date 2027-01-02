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

import java.util.List;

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

    private static void waitFor(java.util.function.BooleanSupplier done) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 20_000L;
        while (!done.getAsBoolean()) {
            assertTrue("timed out", System.currentTimeMillis() < deadline);
            Thread.sleep(20L);
            ShadowLooper.idleMainLooper();
        }
    }

    /** A link to a model's page that names no model, or one that is not on the phone, is All models. */
    @Test
    public void aModelsPageWithoutItsModelIsAllModels() {
        assertEquals(TaiModelCentreFragment.MODE_ALL, launch(TaiModelCentreFragment.PLACE_MODEL, null).mode());
        TaiModelCentreFragment gone = launch(TaiModelCentreFragment.PLACE_MODEL, "not-installed");
        assertEquals(TaiModelCentreFragment.MODE_ALL, gone.mode());
        assertEquals("All models", String.valueOf(gone.settingsPageTitle()));
    }

    /**
     * A model's page is named after the model and is rows of the settings pages' kind: a line about it,
     * a switch per feature it can run, what it has to set, and Delete last.
     */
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
        // What the model can run is read off the main thread; the rows come once it has been.
        waitFor(() -> adapter.getItemCount() >= 2);
        int count = adapter.getItemCount();
        assertEquals(TaiModelCentreAdapter.TYPE_PAGE_LINE, adapter.getItemViewType(0));
        for (int i = 0; i < count; i++) {
            int type = adapter.getItemViewType(i);
            assertTrue("only the page's own rows: " + type, type == TaiModelCentreAdapter.TYPE_PAGE_LINE
                || type == TaiModelCentreAdapter.TYPE_PAGE_HEADING || type == TaiModelCentreAdapter.TYPE_PAGE_ROW);
        }
        // What a chat model has to set or open, and Delete last. Its "Used for" switches are
        // TaiModelUsesTest's: this phone (no memory to speak of) runs no feature on a model.
        TaiModelCentreAdapter rows = (TaiModelCentreAdapter) adapter;
        List<String> settings = new java.util.ArrayList<>();
        for (int i = 0; i < count; i++) {
            TaiModelCentreAdapter.PageRow row = rows.pageRowAt(i);
            if (row != null && row.checked == null) settings.add(row.title);
        }
        assertEquals(java.util.Arrays.asList("Load model", "Parameters", "Benchmark", "Delete"), settings);
        assertTrue("Delete is in the error colour", rows.pageRowAt(count - 1).danger);
        // The rows of a section share a card, as on every settings page; Delete is a card of its own.
        assertEquals(com.termux.app.fragments.settings.SettingsRowGroups.Shape.FIRST,
            com.termux.app.fragments.settings.SettingsRowGroups.shapeAt(rows, count - 4));
        assertEquals(com.termux.app.fragments.settings.SettingsRowGroups.Shape.LAST,
            com.termux.app.fragments.settings.SettingsRowGroups.shapeAt(rows, count - 2));
        assertEquals(com.termux.app.fragments.settings.SettingsRowGroups.Shape.SOLO,
            com.termux.app.fragments.settings.SettingsRowGroups.shapeAt(rows, count - 1));
    }

    @Test
    public void addAModelLeadsWithWhatIsSuggestedAndEndsWithYourOwnAndHowToDownload() throws Exception {
        TaiModelCentreFragment fragment = launch(TaiModelCentreFragment.SEGMENT_GET);
        RecyclerView list = (RecyclerView) fragment.getView();
        assertNotNull(list);
        RecyclerView.Adapter<?> adapter = list.getAdapter();
        assertNotNull(adapter);
        // Until the models have been read off the main thread, "Your own" and its link stand in these places.
        waitFor(() -> adapter.getItemCount() > 2 && adapter.getItemViewType(2) != TaiModelCentreAdapter.TYPE_LINK);
        int count = adapter.getItemCount();
        assertEquals(TaiModelCentreAdapter.TYPE_HEADER, adapter.getItemViewType(0));
        assertEquals("Suggested for this phone", TaiModelCentreAdapter.TYPE_SECTION, adapter.getItemViewType(1));
        assertEquals("the online model leads it, while none is set up", TaiModelCentreAdapter.TYPE_ACTION, adapter.getItemViewType(2));
        // A list is one card, as a settings page's section is; what stands under "Your own" keeps its own cards.
        com.termux.app.fragments.settings.SettingsRowGroups.Rows rows = (TaiModelCentreAdapter) adapter;
        assertTrue("the online model opens the card", com.termux.app.fragments.settings.SettingsRowGroups.shapeAt(rows, 2).opens());
        assertEquals(com.termux.app.fragments.settings.SettingsRowGroups.Kind.HEADER, rows.kindAt(1));
        assertEquals(com.termux.app.fragments.settings.SettingsRowGroups.Shape.NONE,
            com.termux.app.fragments.settings.SettingsRowGroups.shapeAt(rows, count - 1));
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
