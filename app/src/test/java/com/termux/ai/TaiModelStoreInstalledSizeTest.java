package com.termux.ai;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.io.File;
import java.io.FileOutputStream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import android.app.Application;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class TaiModelStoreInstalledSizeTest {

    private static void write(File file, int bytes) throws Exception {
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(new byte[bytes]);
        }
    }

    @Test
    public void declaredSidecarsCountAndRuntimeCachesDoNot() throws Exception {
        TaiModelStore store = new TaiModelStore(ApplicationProvider.<Context>getApplicationContext());
        File dir = new File(store.getModelsDirectory(), TaiModelCatalog.KITTEN_TTS_NANO_ID);
        dir.mkdirs();
        File main = new File(dir, KittenTtsRuntime.PREDICTOR_FILE);
        write(main, 100);
        write(new File(dir, KittenTtsRuntime.VOICES_FILE), 40);
        write(new File(dir, "x.litertlm_123_456.xnnpack_cache"), 999);

        assertEquals(140L, store.installedSize(TaiModelCatalog.KITTEN_TTS_NANO_ID, main));
    }

    /** Its weights are a GGUF file, which no other model here may be. */
    @Test
    public void phononOnTheStorageIsAnInstalledModel() throws Exception {
        TaiModelStore store = new TaiModelStore(ApplicationProvider.<Context>getApplicationContext());
        File dir = new File(store.getModelsDirectory(), TaiModelCatalog.PHONON_TTS_ID);
        dir.mkdirs();
        write(new File(dir, PhononTtsRuntime.CONFIG_FILE), 4);
        assertNull(store.onDiskModelSpec(TaiModelCatalog.PHONON_TTS_ID));
        File main = new File(dir, PhononTtsRuntime.WEIGHTS_FILE);
        write(main, 100);

        TaiModelSpec found = store.onDiskModelSpec(TaiModelCatalog.PHONON_TTS_ID);
        assertEquals(main.getAbsolutePath(), found.localPath);
        assertTrue(MultiBackendTaiRuntime.isTextToSpeechModel(found));
        assertFalse(TaiModelSpec.isModelFile("some-chat-model.gguf", ""));
        assertFalse(TaiModelSpec.isModelFile("some-chat-model.gguf", null));
    }

    @Test
    public void singleFileModelCountsItselfNotItsCache() throws Exception {
        TaiModelStore store = new TaiModelStore(ApplicationProvider.<Context>getApplicationContext());
        File dir = new File(store.getModelsDirectory(), TaiModelCatalog.EMBEDDING_GEMMA_2_TEXT_VISION_440M_ID);
        dir.mkdirs();
        File main = new File(dir, "embeddinggemma-2-text-vision-440m.litertlm");
        write(main, 100);
        write(new File(dir, "embeddinggemma.xnnpack_cache"), 999);

        assertEquals(100L, store.installedSize(TaiModelCatalog.EMBEDDING_GEMMA_2_TEXT_VISION_440M_ID, main));
    }
}
