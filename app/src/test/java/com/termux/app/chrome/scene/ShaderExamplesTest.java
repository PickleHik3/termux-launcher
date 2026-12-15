package com.termux.app.chrome.scene;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

/** The bundled examples: the index, and every shader through the same prelude the app builds. */
public class ShaderExamplesTest {

    private static final File DIR = new File("src/main/assets/" + ShaderExamples.DIR);

    /** The three adapted from Paper Design: longer, and each carries the licence notice. */
    private static final List<String> PAPER = java.util.Arrays.asList("water");

    private static List<String> slugs(List<ShaderExamples.Example> all) {
        List<String> out = new java.util.ArrayList<>();
        for (ShaderExamples.Example e : all) out.add(e.slug);
        return out;
    }

    private static String read(String name) throws Exception {
        return new String(Files.readAllBytes(new File(DIR, name).toPath()), StandardCharsets.UTF_8);
    }

    @Test
    public void theIndexListsFourExamplesStarfieldFirstAtHalf() throws Exception {
        List<ShaderExamples.Example> all = ShaderExamples.parseIndex(read("index.json"));
        assertEquals(4, all.size());
        assertEquals(java.util.Arrays.asList("starfield", "aurora", "caustics", "water"),
            slugs(all));
        for (String slug : PAPER) {
            boolean listed = false;
            for (ShaderExamples.Example e : all) listed |= e.slug.equals(slug);
            assertTrue(slug + " is listed", listed);
            String src = read(slug + ".glsl");
            assertTrue(slug + " credits Paper Design", src.contains("Paper Design"));
            assertTrue(slug + " carries Apache-2.0", src.contains("Apache License, Version 2.0"));
        }
        for (ShaderExamples.Example e : all) {
            assertEquals(ShaderSafety.Quality.HALF, e.quality);
            assertEquals("starfield".equals(e.slug) ? 0 : 30, e.rateHz);
            assertFalse(e.name.isEmpty());
        }
    }

    @Test
    public void everyExampleBuildsAsAnEs3MainImageShaderWithAMain() throws Exception {
        for (ShaderExamples.Example e : ShaderExamples.parseIndex(read("index.json"))) {
            String src = read(e.slug + ".glsl");
            assertTrue(e.slug + " defines mainImage", src.contains("void mainImage("));
            assertFalse(e.slug + " has no #define", src.contains("#define"));
            assertTrue(e.slug + " is short", src.split("\n", -1).length <= (PAPER.contains(e.slug) ? 130 : 61));
            ShaderPrelude.Built b = ShaderPrelude.build(src);
            assertEquals(e.slug, ShaderPrelude.Flavour.ES3_MAIN_IMAGE, b.flavour);
            assertTrue(e.slug + " has a main", b.source.contains("void main"));
        }
    }

    /** Water bends a drawn picture: a frame colour where the bend leaves it showed as grey patches at the screen's edges. */
    @Test
    public void waterDrawsItsPictureToTheEdgesWithNoFrame() throws Exception {
        String src = read("water.glsl");
        assertFalse(src.contains("uvFrame"));
        assertFalse(src.contains("vec3(0.565)"));
    }

    @Test
    public void parseIndexSkipsUnsafeEntriesAndBadJson() {
        assertEquals(0, ShaderExamples.parseIndex(null).size());
        assertEquals(0, ShaderExamples.parseIndex("not json").size());
        List<ShaderExamples.Example> got = ShaderExamples.parseIndex(
            "[{\"slug\":\"../x\",\"name\":\"Bad\"},{\"slug\":\"ok\",\"name\":\"Ok\",\"rate\":60,\"quality\":\"full\"},"
                + "{\"slug\":\"noname\"}]");
        assertEquals(1, got.size());
        assertEquals("Ok", got.get(0).name);
        assertEquals(60, got.get(0).rateHz);
        assertEquals(ShaderSafety.Quality.FULL, got.get(0).quality);
    }
}
