package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The Starfield wallpaper (GLSL asset) and the Starfield pane look (AGSL) are two texts of one
 * function (spec "The layer table"): this fails when their layer tables, hash, star shape or sky
 * colours differ.
 */
public class StarfieldShaderParityTest {

    private static final Pattern NUMBER = Pattern.compile("(?<![\\w.])\\d+\\.\\d+|(?<![\\w.])\\d+(?![\\w.])");

    private static String asset() throws IOException {
        String path = "src/main/assets/" + StarSkyFeed.STARFIELD_ASSET;
        File file = new File(path);
        if (!file.isFile()) file = new File("app/" + path);
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    /** The body of the function whose signature starts with {@code head}, braces balanced. */
    private static String body(String text, String head) {
        int at = text.indexOf(head);
        assertTrue("no " + head, at >= 0);
        int open = text.indexOf('{', at);
        int depth = 0;
        for (int i = open; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '{') depth++;
            else if (c == '}' && --depth == 0) return text.substring(open, i + 1);
        }
        throw new AssertionError("unbalanced " + head);
    }

    /** Every numeric literal, in order, without comments. */
    private static List<Float> numbers(String code) {
        String plain = code.replaceAll("//[^\n]*", "");
        List<Float> out = new ArrayList<>();
        Matcher m = NUMBER.matcher(plain);
        while (m.find()) out.add(Float.parseFloat(m.group()));
        return out;
    }

    /** The wallpaper's layer calls: {pan, seed, cells, density, size, bright, glint}. */
    private static List<float[]> glslRows(String glsl) {
        Pattern call = Pattern.compile("layer\\(q \\+ view \\* ([\\d.]+)(?: \\+ ([\\d.]+))?, "
            + "([\\d.]+), ([\\d.]+), ([\\d.]+), ([\\d.]+), ([\\d.]+)\\)");
        List<float[]> rows = new ArrayList<>();
        Matcher m = call.matcher(body(glsl, "void mainImage"));
        while (m.find()) {
            rows.add(new float[] {f(m.group(1)), m.group(2) == null ? 0f : f(m.group(2)),
                f(m.group(3)), f(m.group(4)), f(m.group(5)), f(m.group(6)), f(m.group(7))});
        }
        return rows;
    }

    /** The pane look's layer calls: {pan, seed, cells, density, size, bright, glint, ride}. */
    private static List<float[]> agslRows(String agsl) {
        Pattern call = Pattern.compile("layer\\(at\\(q, anchor, view, ([\\d.]+), ([\\d.]+), \\w+(?:\\.\\d+)?\\)"
            + " \\+ ([\\d.]+), ([\\d.]+), ([\\d.]+), ([\\d.]+), ([\\d.]+), ([\\d.]+)\\)");
        List<float[]> rows = new ArrayList<>();
        Matcher m = call.matcher(body(agsl, "half4 main"));
        while (m.find()) {
            rows.add(new float[] {f(m.group(1)), f(m.group(3)), f(m.group(4)), f(m.group(5)),
                f(m.group(6)), f(m.group(7)), f(m.group(8)), f(m.group(2))});
        }
        return rows;
    }

    private static float f(String s) {
        return Float.parseFloat(s);
    }

    /** The two colours of the sky's {@code mix(.., .., <y>)}, six numbers. */
    private static List<Float> sky(String code, String head) {
        Matcher m = Pattern.compile("mix\\((?:vec3|float3)\\(([^)]*)\\), (?:vec3|float3)\\(([^)]*)\\), (?:uv|q)\\.y\\)")
            .matcher(body(code, head));
        assertTrue("no sky in " + head, m.find());
        return numbers(m.group(1) + " " + m.group(2));
    }

    @Test
    public void theLayerTablesMatch() throws IOException {
        List<float[]> wall = glslRows(asset());
        List<float[]> pane = agslRows(StarfieldEffect.AGSL);
        assertEquals("three layers in the wallpaper", 3, wall.size());
        assertEquals("three layers in the pane", 3, pane.size());
        String[] cols = {"pan", "seed", "cells", "density", "size", "bright", "glint"};
        for (int i = 0; i < 3; i++) {
            StarfieldSky.Layer layer = StarfieldSky.LAYERS[i];
            float[] java = {layer.pan, layer.seed, layer.cells, layer.density, layer.size,
                layer.bright, layer.glint};
            for (int c = 0; c < cols.length; c++) {
                assertEquals("layer " + i + " " + cols[c] + " wallpaper", wall.get(i)[c], java[c], 0f);
                assertEquals("layer " + i + " " + cols[c] + " pane", wall.get(i)[c], pane.get(i)[c], 0f);
            }
            assertEquals("layer " + i + " ride", layer.ride, pane.get(i)[7], 0f);
        }
    }

    @Test
    public void theHashAndTheStarShapeMatch() throws IOException {
        String glsl = asset();
        String agsl = StarfieldEffect.AGSL;
        List<Float> hash = numbers(body(glsl, "float hash21"));
        assertTrue(hash.contains(0.1031f));
        assertTrue(hash.contains(33.33f));
        assertEquals("hash constants", hash, numbers(body(agsl, "float hash21")));
        assertEquals("star shape constants", numbers(body(glsl, "vec3 layer(")),
            numbers(body(agsl, "float3 layer(")));
    }

    @Test
    public void theSkyColoursMatch() throws IOException {
        List<Float> wall = sky(asset(), "void mainImage");
        assertEquals(6, wall.size());
        assertEquals(wall, sky(StarfieldEffect.AGSL, "half4 main"));
        for (int i = 0; i < 3; i++) {
            assertEquals(wall.get(i), StarfieldSky.SKY_BOTTOM[i], 0f);
            assertEquals(wall.get(i + 3), StarfieldSky.SKY_TOP[i], 0f);
        }
    }

    @Test
    public void theWallpaperHasNoClockAndAnUneditedCopyCountsAsOneSky() throws IOException {
        String glsl = asset();
        assertFalse("still at rest: no iTime", glsl.replaceAll("//[^\n]*", "").contains("iTime"));
        assertTrue(StarSkyFeed.sameSource(glsl, glsl.replace("\n", "\r\n") + "\n\n"));
        assertFalse(StarSkyFeed.sameSource(glsl, glsl.replace("0.35", "0.36")));
        assertFalse(StarSkyFeed.sameSource(null, glsl));
    }
}
