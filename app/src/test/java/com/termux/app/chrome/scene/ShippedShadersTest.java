package com.termux.app.chrome.scene;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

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
}
