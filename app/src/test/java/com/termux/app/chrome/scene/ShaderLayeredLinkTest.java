package com.termux.app.chrome.scene;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import com.termux.ai.LayeredStore;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

/** A shader's photo taken from a Layered photo: when it has a subject mask, and what the layer is told. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class ShaderLayeredLinkTest {

    private final Context mContext = ApplicationProvider.getApplicationContext();

    private void makeLayered(String id) throws IOException {
        File dir = LayeredStore.dir(mContext, id);
        assertTrue(dir.isDirectory() || dir.mkdirs());
        for (String name : new String[] {LayeredStore.DEPTH_FILE, LayeredStore.SUBJECT_FILE,
            LayeredStore.BACKGROUND_FILE}) {
            Files.write(new File(dir, name).toPath(), new byte[] {1});
        }
        LayeredStore.writeChoices(dir, new LayeredStore.Choices(LayeredStore.Front.SUBJECT, "ormbg",
            Float.NaN, false, true, 1L));
    }

    private void link(String shader, String photo, String layered) throws IOException {
        File dir = ShaderStore.shaderDir(mContext, shader);
        assertTrue(dir.isDirectory() || dir.mkdirs());
        ShaderLayeredLink.write(mContext, shader, new ShaderLayeredLink(photo, layered));
    }

    private SceneSource resolve(String shader, String texture) {
        ShaderStore.Meta meta = new ShaderStore.Meta("S", ShaderSafety.Quality.HALF, 30, texture, "d.png");
        return SceneSource.resolve(mContext, WallpaperMotion.shader(shader), 30, meta);
    }

    @Test
    public void jsonRoundTripsAndRefusesUnsafeNames() {
        ShaderLayeredLink link = ShaderLayeredLink.parse(new ShaderLayeredLink("p.jpg", "l1").toJson());
        assertNotNull(link);
        assertEquals("p.jpg", link.photo);
        assertEquals("l1", link.layeredId);
        assertNull(ShaderLayeredLink.parse("{\"photo\":\"../x\",\"layered\":\"l1\"}"));
        assertNull(ShaderLayeredLink.parse("{\"photo\":\"p.jpg\"}"));
        assertNull(ShaderLayeredLink.parse("not json"));
        assertNull(ShaderLayeredLink.parse(null));
    }

    @Test
    public void theLinkHoldsOnlyForItsOwnPhoto() {
        ShaderLayeredLink link = new ShaderLayeredLink("p.jpg", "l1");
        assertTrue(link.holdsFor("p.jpg"));
        assertFalse(link.holdsFor("other.jpg"));
        assertFalse(link.holdsFor(null));
    }

    @Test
    public void aPhotoFromALayeredPhotoGetsItsMaskAsTheThirdInput() throws IOException {
        makeLayered("l1");
        link("s1", "p.jpg", "l1");
        SceneSource source = resolve("s1", "p.jpg");
        SceneLayerView.Spec spec = source.spec();
        // Made before the matte: its front stands in.
        File front = new File(LayeredStore.dir(mContext, "l1"), LayeredStore.SUBJECT_FILE);
        assertEquals(front, spec.channel2);
        assertEquals("l1", spec.layeredId);
        assertEquals("shader:s1@l1+" + LayeredStore.SUBJECT_FILE + ":" + front.lastModified(), source.key());
    }

    @Test
    public void theMaskIsTheMatteTheLayeredPhotoDraws() throws IOException {
        makeLayered("l5");
        link("s5", "p.jpg", "l5");
        File matte = new File(LayeredStore.dir(mContext, "l5"), LayeredStore.MATTE_FILE);
        Files.write(matte.toPath(), new byte[] {1});
        assertTrue(matte.setLastModified(1_000_000L));
        SceneSource source = resolve("s5", "p.jpg");
        assertEquals(matte, source.spec().channel2);
        assertEquals("shader:s5@l5+" + LayeredStore.MATTE_FILE + ":1000000", source.key());
        // The matte made again (a front changed in edit mode) is a new layer.
        assertTrue(matte.setLastModified(2_000_000L));
        assertNotEquals(source.key(), resolve("s5", "p.jpg").key());
        // An empty matte file is not a mask: the front stands in.
        Files.write(matte.toPath(), new byte[0]);
        assertEquals(new File(LayeredStore.dir(mContext, "l5"), LayeredStore.SUBJECT_FILE),
            resolve("s5", "p.jpg").spec().channel2);
    }

    @Test
    public void aGalleryPhotoHasNoMaskAndNoOverlay() throws IOException {
        makeLayered("l1");
        link("s2", "p.jpg", "l1");
        // The shader's photo is another one now: the link no longer holds.
        SceneSource source = resolve("s2", "gallery.jpg");
        assertNull(source.spec().channel2);
        assertNull(source.spec().layeredId);
        assertEquals("shader:s2", source.key());
        // And a shader that never had a link at all.
        assertNull(resolve("s3", "p.jpg").spec().channel2);
    }

    @Test
    public void aLayeredPhotoThatIsGoneLeavesAPlainPhotoShader() throws IOException {
        link("s4", "p.jpg", "missing");
        SceneLayerView.Spec spec = resolve("s4", "p.jpg").spec();
        assertNull(spec.channel2);
        assertNull(spec.layeredId);
    }

    @Test
    public void theLinkFileIsNeverAStoredPhotoName() {
        assertEquals("texture", ShaderStore.textureName(ShaderLayeredLink.FILE));
    }
}
