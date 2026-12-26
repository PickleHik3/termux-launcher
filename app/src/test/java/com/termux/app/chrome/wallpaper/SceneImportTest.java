package com.termux.app.chrome.wallpaper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import android.app.Application;
import android.content.Context;
import android.net.Uri;

import androidx.test.core.app.ApplicationProvider;

import com.termux.R;
import com.termux.app.chrome.scene.ScenePackage;
import com.termux.app.chrome.scene.ShaderKnobs;
import com.termux.app.chrome.scene.ShaderSafety;
import com.termux.app.chrome.scene.ShaderStore;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;

/** Opening a received shader wallpaper file, and adding it (spec §5b). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {android.os.Build.VERSION_CODES.TIRAMISU}, application = Application.class)
public class SceneImportTest {

    private static final String SOURCE = "void mainImage(out vec4 c, in vec2 f) { c = vec4(1.0); }\n";

    private final Context app = ApplicationProvider.getApplicationContext();

    private Uri file(byte[] bytes) throws Exception {
        File f = new File(app.getCacheDir(), "in" + ScenePackage.EXTENSION);
        try (FileOutputStream out = new FileOutputStream(f)) {
            out.write(bytes);
        }
        return Uri.fromFile(f);
    }

    private static byte[] scene(String name, ShaderKnobs knobs) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ScenePackage.write(out, new ShaderStore.Meta(name, ShaderSafety.Quality.HALF, 30, null, null, false, knobs),
            SOURCE, null);
        return out.toByteArray();
    }

    @Test
    public void aGalleryDownloadMustMatchItsListedSha() throws Exception {
        byte[] bytes = scene("Rain", ShaderKnobs.DEFAULT);
        Uri uri = file(bytes);
        assertNotNull(SceneImportActivity.read(app, uri, ScenePackage.sha256(bytes)).contents);
        SceneImportActivity.Read wrong = SceneImportActivity.read(app, uri, ScenePackage.sha256(new byte[] {1}));
        assertNull(wrong.contents);
        assertEquals(R.string.scene_import_mismatch, wrong.message);
        assertNotNull("a file from elsewhere has no sha to match", SceneImportActivity.read(app, uri, null).contents);
    }

    @Test
    @Config(sdk = android.os.Build.VERSION_CODES.S)
    public void aPhoneThatPlaysNoShaderWallpapersSaysSoInsteadOfOfferingOne() throws Exception {
        SceneImportActivity.Read read = SceneImportActivity.read(app, file(scene("Rain", ShaderKnobs.DEFAULT)), null);
        assertNull(read.contents);
        assertEquals(com.termux.R.string.scene_import_needs_android_13, read.message);
    }

    @Test
    public void aFilePastTheWholePackageCapIsNotRead() throws Exception {
        SceneImportActivity.Read read = SceneImportActivity.read(app,
            file(new byte[SceneImportActivity.MAX_PACKAGE_BYTES + 1]), null);
        assertNull(read.contents);
        assertEquals(R.string.scene_import_too_large, read.message);
    }

    @Test
    public void addingSavesItUnderAFreshNameWithItsKnobs() throws Exception {
        ShaderKnobs knobs = ShaderKnobs.DEFAULT.withIntensity(0.9f);
        ScenePackage.Contents c = SceneImportActivity.read(app, file(scene("Rain", knobs)), null).contents;
        String first = SceneImportActivity.store(app, c);
        String second = SceneImportActivity.store(app, c);
        assertEquals(SOURCE, ShaderStore.readText(ShaderStore.sourceFile(app, first)));
        assertEquals("Rain", ShaderStore.readMeta(app, first).name);
        assertEquals("Rain 2", ShaderStore.readMeta(app, second).name);
        assertEquals(knobs, ShaderStore.readMeta(app, second).knobs);
        assertNull("nothing over the photo without one", ShaderStore.readMeta(app, first).texture);
    }

    @Test
    public void sharingAnAddedShaderOnStillNamesItsAuthorAndLicence() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ShaderStore.About about = new ShaderStore.About("Rain on glass", "Ada", "MIT", "After Bob", "https://example.org");
        ScenePackage.write(out, new ShaderStore.Meta("Rain", ShaderSafety.Quality.HALF, 30, null, null, false,
            ShaderKnobs.DEFAULT, about), SOURCE, null);
        String id = SceneImportActivity.store(app, SceneImportActivity.read(app, file(out.toByteArray()), null).contents);

        ByteArrayOutputStream again = new ByteArrayOutputStream();
        ScenePackage.write(again, ShaderStore.readMeta(app, id), SOURCE, null);
        ScenePackage.Scene scene = SceneImportActivity.read(app, file(again.toByteArray()), null).contents.scene;
        assertEquals("Ada", scene.author);
        assertEquals("MIT", scene.licence);
        assertEquals("After Bob", scene.credit);
    }
}
