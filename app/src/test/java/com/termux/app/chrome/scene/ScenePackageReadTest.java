package com.termux.app.chrome.scene;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** A .tlscene file: what is refused before anything is saved, and what comes back out (spec §5a). */
public class ScenePackageReadTest {

    private static final String SCENE = "{\"format\":1,\"name\":\"Rain\",\"tagline\":\"Drops.\",\"rate\":30}";
    private static final String SOURCE = "void mainImage(out vec4 c, in vec2 f) { c = vec4(1.0); }\n";

    private static byte[] zip(Object... nameThenBytes) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(out)) {
            for (int i = 0; i < nameThenBytes.length; i += 2) {
                z.putNextEntry(new ZipEntry((String) nameThenBytes[i]));
                Object v = nameThenBytes[i + 1];
                z.write(v instanceof String ? ((String) v).getBytes(StandardCharsets.UTF_8) : (byte[]) v);
                z.closeEntry();
            }
        }
        return out.toByteArray();
    }

    private static ScenePackage.Contents read(byte[] bytes) throws Exception {
        return ScenePackage.read(new ByteArrayInputStream(bytes), "2.0.0");
    }

    private static void refused(ScenePackage.Reason reason, byte[] bytes) throws Exception {
        try {
            read(bytes);
            fail("expected " + reason);
        } catch (ScenePackage.Refused e) {
            assertEquals(reason, e.reason);
        }
    }

    @Test
    public void aGoodPackageGivesItsSceneSourceAndPoster() throws Exception {
        byte[] poster = {1, 2, 3};
        ScenePackage.Contents c = read(zip("scene.json", SCENE, "image.glsl", SOURCE, "poster.jpg", poster));
        assertEquals("Rain", c.scene.name);
        assertEquals(SOURCE, c.source);
        assertArrayEquals(poster, c.poster);
        assertNull(read(zip("scene.json", SCENE, "image.glsl", SOURCE)).poster);
    }

    @Test
    public void eachRefusal() throws Exception {
        refused(ScenePackage.Reason.NOT_A_PACKAGE, "not a zip at all".getBytes(StandardCharsets.UTF_8));
        refused(ScenePackage.Reason.NOT_A_PACKAGE, zip("scene.json", SCENE));
        refused(ScenePackage.Reason.UNKNOWN_ENTRY, zip("scene.json", SCENE, "image.glsl", SOURCE, "run.sh", "x"));
        refused(ScenePackage.Reason.UNKNOWN_ENTRY, zip("scene.json", SCENE, "image.glsl", SOURCE, "../image.glsl", "x"));
        refused(ScenePackage.Reason.UNKNOWN_ENTRY, zip("scene.json", SCENE, "a/image.glsl", SOURCE));
        refused(ScenePackage.Reason.TOO_LARGE,
            zip("scene.json", SCENE, "image.glsl", new byte[(int) ShaderStore.MAX_TEXT_BYTES + 1]));
        refused(ScenePackage.Reason.TOO_LARGE, zip("scene.json", SCENE, "image.glsl", SOURCE,
            "poster.jpg", new byte[ScenePackage.MAX_POSTER_BYTES + 1]));
        refused(ScenePackage.Reason.BAD_SCENE, zip("scene.json", "{\"format\":2,\"name\":\"X\"}", "image.glsl", SOURCE));
        refused(ScenePackage.Reason.BAD_SCENE, zip("scene.json", "nope", "image.glsl", SOURCE));
        refused(ScenePackage.Reason.NEEDS_NEWER, zip("scene.json",
            "{\"name\":\"Later\",\"minLauncher\":\"2.1.0\"}", "image.glsl", SOURCE));
    }

    @Test
    public void aNameThatIsNotTextOrADeepSceneIsRefusedNotThrown() throws Exception {
        byte[] bytes = zip("scene.json", SCENE, "image.glsl", SOURCE);
        // The first entry's name in its local header: one byte that is not UTF-8.
        bytes[30 + 3] = (byte) 0xFF;
        refused(ScenePackage.Reason.NOT_A_PACKAGE, bytes);

        StringBuilder deep = new StringBuilder("{\"format\":1,\"name\":\"Deep\",\"x\":");
        for (int i = 0; i < 5000; i++) deep.append('[');
        for (int i = 0; i < 5000; i++) deep.append(']');
        refused(ScenePackage.Reason.BAD_SCENE, zip("scene.json", deep.append('}').toString(), "image.glsl", SOURCE));
        // Brackets inside a string are text, not nesting.
        assertEquals(1, ScenePackage.depth("{\"name\":\"[[[[[[[[[[\\\"{{{{\"}"));
        assertEquals("a single-quoted string is a string too", 3, ScenePackage.depth("{'a':\"[[\",'x':[[1]]}"));
    }

    @Test
    public void anExportReadsBackAsTheSameShader() throws Exception {
        ShaderKnobs knobs = ShaderKnobs.DEFAULT.withSpeed(1.5f).withParam("uRain", 1.2f);
        ShaderStore.Meta meta = new ShaderStore.Meta("Mine", ShaderSafety.Quality.FULL, 60, "photo-a.jpg", null,
            true, knobs);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ScenePackage.write(out, meta, SOURCE, new byte[] {9});
        ScenePackage.Contents c = read(out.toByteArray());
        assertEquals(SOURCE, c.source);
        assertEquals("Mine", c.scene.name);
        assertTrue("a shader with a photo is drawn over the importer's own", c.scene.overPhoto);
        ShaderStore.Meta back = c.scene.meta();
        assertEquals(ShaderSafety.Quality.FULL, back.quality);
        assertEquals(60, back.rateHz);
        assertTrue(back.keepMoving);
        assertEquals(knobs, back.knobs);
        assertNull("the photo itself never leaves the phone", back.texture);
    }

    @Test
    public void releasesComparePreReleasesBelowTheirRelease() {
        assertTrue(ScenePackage.launcherAtLeast("2.0.0", ""));
        assertTrue(ScenePackage.launcherAtLeast("2.0.0", "2.0.0"));
        assertTrue(ScenePackage.launcherAtLeast("2.0.0", "2.0.0-pre.12"));
        assertFalse(ScenePackage.launcherAtLeast("2.0.0-pre.11", "2.0.0-pre.12"));
        assertTrue(ScenePackage.launcherAtLeast("2.0.0-pre.12", "2.0.0-pre.12"));
        assertFalse(ScenePackage.launcherAtLeast("2.0.0-pre.12", "2.0.0"));
        assertTrue(ScenePackage.launcherAtLeast("v2.1.0", "2.0.10"));
        assertFalse(ScenePackage.launcherAtLeast("2.0.9", "2.0.10"));
        assertFalse("a minimum it cannot read is not met", ScenePackage.launcherAtLeast("2.0.0", "two"));
    }

    @Test
    public void sha256IsHex() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            ScenePackage.sha256("abc".getBytes(StandardCharsets.UTF_8)));
    }
}
