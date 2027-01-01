package com.termux.app.chrome.scene;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Set;
import java.util.TreeSet;

/** Which saved shaders are the app's own, untouched, and what a clean-up takes. */
@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 34)
public class ShippedShadersTest {

    private final Context mContext = ApplicationProvider.getApplicationContext();
    private String mRetired;
    private ShaderExamples.Example mBundled;

    @Before
    public void setUp() throws Exception {
        mRetired = text("src/test/resources/shaders/retired-caustics.glsl");
        String dir = "src/main/assets/" + ShaderExamples.DIR + "/slow-burn/";
        mBundled = ShaderExamples.example("slow-burn", text(dir + ScenePackage.SCENE_JSON), text(dir + ScenePackage.IMAGE));
    }

    private static String text(String path) throws Exception {
        return new String(Files.readAllBytes(new File(path).toPath()), StandardCharsets.UTF_8);
    }

    private static ShaderStore.Meta meta(String name) {
        return new ShaderStore.Meta(name, ShaderSafety.Quality.HALF, 30, null, null);
    }

    private void save(String id, String source, ShaderStore.Meta meta) throws Exception {
        ShaderStore.writeSource(mContext, id, source);
        ShaderStore.writeMeta(mContext, id, meta);
    }

    private Set<String> saved() {
        Set<String> ids = new TreeSet<>();
        for (ShaderStore.Entry e : ShaderStore.list(mContext)) ids.add(e.id);
        return ids;
    }

    @Test
    public void aSweepTakesTheUntouchedCopiesAndLeavesWhatIsPlayingOrTheUsers() throws Exception {
        save("old", mRetired, meta("Caustics"));
        save("old2", mRetired, meta("Caustics 2"));
        save("oldPlaying", mRetired, meta("Caustics 3"));
        save("oldRenamed", mRetired, meta("Pool"));
        save("oldFaster", mRetired, new ShaderStore.Meta("Caustics", ShaderSafety.Quality.HALF, 30, null, null,
            false, ShaderKnobs.DEFAULT.withSpeed(2f)));
        save("oldRewritten", mRetired + "\n// mine", meta("Caustics"));
        save("burn", mBundled.source, meta("Slow Burn"));
        save("burn2", mBundled.source, meta("Slow Burn 2"));
        save("oldWithTheirPhoto", mRetired, new ShaderStore.Meta("Caustics 4", ShaderSafety.Quality.HALF, 30,
            "home-garden.jpg", null));
        save("oldWithDepth", mRetired, new ShaderStore.Meta("Caustics 5", ShaderSafety.Quality.HALF, 30,
            null, "depth.png"));
        save("oldOverHome", mRetired, new ShaderStore.Meta("Caustics 6", ShaderSafety.Quality.HALF, 30,
            "home-system-wallpaper-exact.png", null));
        save("own", "void mainImage(out vec4 c, in vec2 p) { c = vec4(1.0); }", meta("Shader"));

        assertEquals(4, ShippedShaders.sweep(mContext, "oldPlaying"));

        Set<String> left = saved();
        // One copy of a bundled shader stays: the next tap plays it again.
        left.remove("burn");
        assertEquals(new TreeSet<>(java.util.Arrays.asList("oldFaster", "oldPlaying", "oldRenamed", "oldRewritten",
            "oldWithDepth", "oldWithTheirPhoto", "own")),
            left);
    }

    @Test
    public void aTapOnABundledShaderFindsTheCopyThatPlaysIt() throws Exception {
        assertNull(ShippedShaders.copyOf(mContext, mBundled, null));
        save("a", mBundled.source, meta("Slow Burn"));
        save("b", mBundled.source, meta("Slow Burn 2"));
        assertEquals("b", ShippedShaders.copyOf(mContext, mBundled, "b"));
        assertEquals("a", ShippedShaders.copyOf(mContext, mBundled, null));
    }

    /** A bundled scene from before it showed which Workspace is in front, saved by an earlier version. */
    private String before() throws Exception {
        return text("src/test/resources/shaders/slow-burn-before-workspaces.glsl");
    }

    private String sourceOf(String id) {
        return ShaderStore.readText(ShaderStore.sourceFile(mContext, id));
    }

    @Test
    public void aCopyWithAnEarlierTextOfTheSamePictureTakesTheNewOneAndKeepsItsSettings() throws Exception {
        ShaderStore.Meta theirs = new ShaderStore.Meta("Lava", ShaderSafety.Quality.HALF, 30, null, null,
            false, ShaderKnobs.DEFAULT.withSpeed(2f));
        save("a", before(), theirs);
        save("looksAnotherWay", mRetired, meta("Caustics"));
        save("rewritten", before() + "\n// mine", meta("Slow Burn"));

        assertTrue(ShippedShaders.bringUpToDate(mContext, "a"));
        assertEquals(mBundled.source, sourceOf("a"));
        assertEquals(theirs.toJson(), ShaderStore.readMeta(mContext, "a").toJson());
        assertFalse("once", ShippedShaders.bringUpToDate(mContext, "a"));
        assertFalse(ShippedShaders.bringUpToDate(mContext, "looksAnotherWay"));
        assertFalse(ShippedShaders.bringUpToDate(mContext, "rewritten"));
        assertFalse(ShippedShaders.bringUpToDate(mContext, "gone"));
    }

    @Test
    public void aSweepBringsTheOthersUpToDateAndLeavesTheTextThatPlays() throws Exception {
        ShaderStore.Meta theirs = new ShaderStore.Meta("Slow Burn", ShaderSafety.Quality.HALF, 30, null, null,
            false, ShaderKnobs.DEFAULT.withSpeed(2f));
        save("plays", before(), theirs);
        save("theirs", before(), theirs);
        save("spare", before(), meta("Slow Burn 2"));
        save("spare2", before(), meta("Slow Burn 3"));
        // One of the two spare ones stays for the next tap, as a copy of what the tile plays.
        assertEquals(1, ShippedShaders.sweep(mContext, "plays"));
        assertEquals(before(), sourceOf("plays"));
        assertEquals(mBundled.source, sourceOf("theirs"));
    }

    /** The launcher starts with an earlier text in use: that one is brought up to date before it plays, once. */
    @Test
    public void theTextInUseIsBroughtUpToDateAsTheLauncherStarts() throws Exception {
        save("a", before(), meta("Slow Burn"));
        android.app.Activity activity = org.robolectric.Robolectric.buildActivity(android.app.Activity.class).setup().get();
        com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences prefs =
            com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences.build(activity);
        ShaderStore.apply(activity, prefs.getSharedPreferences(), WallpaperMotion.shader("a"));
        org.robolectric.util.ReflectionHelpers.setStaticField(SceneController.class, "sBroughtUpToDate", false);
        SceneController scene = new SceneController(activity, new android.widget.FrameLayout(activity), null,
            new SceneController.Host() {
                @Override public boolean lazyMode() { return false; }
                @Override public com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences preferences() {
                    return prefs;
                }
                @Override public com.termux.app.chrome.wallpaper.BehindLayer behindStage() { return null; }
            });
        scene.attach();
        assertEquals(mBundled.source, sourceOf("a"));
        assertEquals("the same wallpaper", "a", ShaderStore.readMotion(prefs.getSharedPreferences()).id);
    }

    /**
     * Each bundled text as it is now. A changed one fails here: whoever plays it has a saved copy with the text before,
     * so that text's hash, the one below, goes into {@link ShippedShaders} (goesOn where the picture is the same one,
     * retired where it is not), and the new hash here.
     */
    @Test
    public void aBundledTextThatChangesIsRemembered() throws Exception {
        java.util.Map<String, String> now = new java.util.TreeMap<>();
        for (ShaderExamples.Example e : ShaderExamples.load(mContext)) now.put(e.slug, ShippedShaders.hash(e.source));
        java.util.Map<String, String> known = new java.util.TreeMap<>();
        known.put("sea-lanterns", "e6a992ebbc8c9548148468d3178cc113cdbb1e899d7c60213adc9c6aba24d774");
        known.put("slow-burn", "8e1d62b47d7ed786c08440e34b3b3aedf81a965556b9bbf9fbde66ca8654cc6d");
        known.put("starfield", "abd9f9243eea0f6c76b9cd8e889f2d73bc7d25b9e1bd2b26c603365a5551dfdb");
        known.put("storm-district", "ed024d2e8e444f35ada782dc0e899c6e789adbe5633ce4620fe724e219ff2c27");
        assertEquals(known, now);
    }
}
