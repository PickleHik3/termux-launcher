package com.termux.app.chrome.scene;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

/** The bundled scenes (ADR 0066): their order, what each says of itself, and that each builds. */
public class ShaderExamplesTest {

    private static final File DIR = new File("src/main/assets/" + ShaderExamples.DIR);

    /**
     * Helper names a GPU's compiler may already know. The office emulator's GL refused a scene's own
     * {@code float hash(vec2)}; and noise1..noise4 are desktop GLSL built-ins, so a
     * scene's own {@code float noise2(vec2)} fails to build where ES is translated to desktop GL (the
     * emulator), as "overloaded functions must have the same return type".
     */
    private static final Pattern BARE_HELPER = Pattern.compile("\\b(hash|noise[1-4]?)\\s*\\(");

    private static String read(String path) throws Exception {
        File f = new File(DIR, path);
        return f.isFile() ? new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8) : null;
    }

    private static ShaderExamples.Example scene(String slug) throws Exception {
        return ShaderExamples.example(slug, read(slug + "/" + ScenePackage.SCENE_JSON),
            read(slug + "/" + ScenePackage.IMAGE));
    }

    @Test
    public void theFourScenesInTheirOrderWithWhatEachSaysOfItself() throws Exception {
        List<String> order = ShaderExamples.parseOrder(read("index.json"));
        assertEquals(Arrays.asList("sea-lanterns", "slow-burn", "starfield", "storm-district"), order);
        for (String slug : order) {
            ShaderExamples.Example e = scene(slug);
            assertNotNull(slug + " reads", e);
            assertEquals(ShaderSafety.Quality.HALF, e.quality);
            assertEquals(slug, "starfield".equals(slug) ? 0 : 30, e.rateHz);
            assertFalse(slug + " rests between wakes", e.meta().keepMoving);
            assertFalse(slug + " has a tagline", e.scene.tagline.isEmpty());
            assertFalse(slug + " draws its own world", e.overPhoto());
        }
    }

    @Test
    public void everySceneBuildsAsAnEs3MainImageShaderWithNoBareHelperNames() throws Exception {
        for (String slug : ShaderExamples.parseOrder(read("index.json"))) {
            String src = read(slug + "/" + ScenePackage.IMAGE);
            assertFalse(slug + " names no bare hash or noise", BARE_HELPER.matcher(src).find());
            ShaderPrelude.Built b = ShaderPrelude.build(src);
            assertEquals(slug, ShaderPrelude.Flavour.ES3_MAIN_IMAGE, b.flavour);
            assertTrue(slug + " has a main", b.source.contains("void main"));
        }
        assertEquals(2, ShaderParams.parse(read("sea-lanterns/" + ScenePackage.IMAGE)).size());
        assertEquals(2, ShaderParams.parse(read("storm-district/" + ScenePackage.IMAGE)).size());
        assertEquals(2, ShaderParams.parse(read("slow-burn/" + ScenePackage.IMAGE)).size());
    }

    @Test
    public void theOrderSkipsUnsafeAndRepeatedSlugsAndBadJson() {
        assertEquals(0, ShaderExamples.parseOrder(null).size());
        assertEquals(0, ShaderExamples.parseOrder("not json").size());
        assertEquals(Arrays.asList("ok"), ShaderExamples.parseOrder("[\"../x\", \"ok\", \"ok\", 3]"));
        assertNull("a folder missing its source is left out", ShaderExamples.example("x", "{\"name\":\"X\"}", null));
    }
}
