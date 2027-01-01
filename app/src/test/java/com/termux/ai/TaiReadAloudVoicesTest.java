package com.termux.ai;

import android.app.Application;
import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowBuild;

import java.io.File;
import java.nio.file.Files;
import java.util.Collections;
import java.util.LinkedHashSet;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/** The voices Read aloud's card lists, and that Phonon can't be fetched where it can't run. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class TaiReadAloudVoicesTest {
    private final Context context = ApplicationProvider.getApplicationContext();
    private final TaiModelStore store = new TaiModelStore(context);

    /** An arm64 phone: Robolectric's own has no 64-bit processor, and no model runs there. */
    @Before
    public void aPhoneThatRunsModels() {
        ShadowBuild.setSupportedAbis(new String[] {"arm64-v8a"});
        ShadowBuild.setSupported64BitAbis(new String[] {"arm64-v8a"});
    }

    @Test
    public void theCardListsTheVoicesOfTheModelPickedAMomentAgo() throws Exception {
        install(TaiModelCatalog.KITTEN_TTS_NANO_ID, "kitten.tflite");
        install(TaiModelCatalog.PHONON_TTS_ID, PhononTtsRuntime.WEIGHTS_FILE);
        TaiReadAloud.invalidateAvailability();
        assertTrue(TaiReadAloud.isAvailable(context));
        assertSame(TaiTtsVoices.KITTEN, TaiReadAloud.voices(context));

        // Nothing tells Read aloud of a pick, and its answer is seconds old: the voices follow all the same.
        TaiFunctionModels.forContext(context).set(TaiFunction.READ_ALOUD, TaiModelCatalog.PHONON_TTS_ID);
        assertSame(TaiTtsVoices.PHONON, TaiReadAloud.voices(context));
        TaiFunctionModels.forContext(context).set(TaiFunction.READ_ALOUD, null);
        assertSame(TaiTtsVoices.KITTEN, TaiReadAloud.voices(context));
    }

    @Test
    public void phononIsNotFetchedWhereItCannotRun() throws Exception {
        // This computer's processor list names no arm core with what the engine needs.
        assertEquals(false, PhononNative.supported());
        JSONObject refused = TaiManager.getInstance(context).modelManagement().downloadCatalogModel(TaiModelCatalog.PHONON_TTS_ID);
        assertEquals("catalog_download_unavailable", refused.getString("error"));
        assertEquals(PhononNative.UNSUPPORTED, refused.getString("message"));
    }

    private void install(String id, String fileName) throws Exception {
        File dir = new File(store.getModelsDirectory(), id);
        Files.createDirectories(dir.toPath());
        File file = new File(dir, fileName);
        Files.write(file.toPath(), new byte[] {1, 2, 3});
        TaiModelCatalog.CatalogEntry entry = TaiModelCatalog.get(id);
        store.upsertUserModel(new TaiModelSpec(id, id, "A voice", "test", file.getAbsolutePath(), "test", 3L,
            new LinkedHashSet<>(Collections.singleton(TaiModelSpec.CAPABILITY_TEXT_TO_SPEECH)), false, null,
            entry.backend, TaiModelSpec.FORMAT_LITERTLM, entry.architecture, "q8", 0, 0, null));
    }
}
