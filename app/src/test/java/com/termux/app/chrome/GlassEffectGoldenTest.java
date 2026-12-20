package com.termux.app.chrome;

import android.app.Activity;
import android.app.Application;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * What each surface that draws the glass program as an effect over a view's own pixels hands that
 * program: the dock's backdrop (with a held key's lens), a Live picture's slab and the bend over a
 * sheet's Live picture. The program's own golden ({@link GlassProgramGoldenTest}) pins what a look
 * writes; this pins what the surfaces ask of it. On the JVM a recording program has no shader, so
 * the effect itself is never made: what is pinned is every uniform written before it would be.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.TIRAMISU, application = Application.class)
public class GlassEffectGoldenTest {

    /** A coloured look: the colour reaches only content the program treats as a backdrop. */
    private static final GlassRefraction.Look TINTED =
        GlassRefraction.Look.DEFAULT.withColour(140, 0x3366AAFF);

    private final List<RecordingUniforms> mMade = new ArrayList<>();
    private final StringBuilder mOut = new StringBuilder();
    private final List<String> mNoted = new ArrayList<>();

    @Before
    public void recordPrograms() {
        GlassRefraction.Program.setFactoryForTest(density -> program(density));
    }

    @After
    public void compileAgain() {
        GlassRefraction.Program.setFactoryForTest(null);
    }

    @Test
    public void theDocksEffectAsksTheProgramWhatItAlwaysHas() throws IOException {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        View backdrop = new View(activity);
        DockHost host = new DockHost(backdrop);
        GlassEffects effects = new GlassEffects(host);
        effects.buildDockAndRemember(12f, 20f, 1800f, 1060f, 2000f, 48f);
        note("built");
        // A key's lens rebuilds the effect from the params remembered; with no shader to make
        // one, the build is asked again directly.
        host.lens = true;
        effects.buildDock(12f, 20f, 1800f, 1060f, 2000f, 48f);
        note("a key held: its lens");
        host.lens = false;
        effects.buildDock(12f, 20f, 1800f, 1060f, 2000f, 48f);
        note("the key let go");
        GlassProgramGoldenTest.assertGolden("glass-effect-dock.txt", mOut.toString());
    }

    @Test
    public void aLiveSlabsEffectAsksTheProgramWhatItAlwaysHas() throws IOException {
        LiveGlassEffect effect = new LiveGlassEffect(2.75f);
        GlassPose pose = new GlassPose();
        made(() -> effect.effect(300, 120, 16, 24f, TINTED, pose));
        note("at rest");
        pose.tiltX = 0.12f;
        pose.tiltY = -0.05f;
        pose.scale = 1.02f;
        made(() -> effect.effect(300, 120, 16, 24f, TINTED, pose));
        note("turned");
        GlassProgramGoldenTest.assertGolden("glass-effect-live-slab.txt", mOut.toString());
    }

    @Test
    public void aSheetsBendAsksTheProgramWhatItAlwaysHas() throws IOException {
        TrmxGlassWear.RefractedPicture bend = new TrmxGlassWear.RefractedPicture(
            new ColorDrawable(0xFF336699),
            java.util.Objects.requireNonNull(TrmxGlassWear.refraction(2.75f)),
            TINTED, 2.75f, 48f, GlassRefraction.SEAM_BOTTOM);
        made(() -> bend.setBounds(0, 0, 1080, 900));
        note("laid out");
        GlassProgramGoldenTest.assertGolden("glass-effect-sheet-bend.txt", mOut.toString());
    }

    /** A recording program, counted with the rest. */
    @NonNull
    private GlassRefraction.Program program(float density) {
        RecordingUniforms record = new RecordingUniforms();
        mMade.add(record);
        return GlassRefraction.Program.recording(density, record);
    }

    /**
     * Runs a step that ends in making the effect, which a recording program cannot: everything
     * it wrote before is what is noted.
     */
    private static void made(@NonNull Runnable step) {
        try {
            step.run();
        } catch (RuntimeException noShader) {
            // A recording program has no shader to make an effect from.
        }
    }

    /**
     * Every program made so far under {@code step}: all it writes the first time it is seen, and
     * after that only the lines that moved.
     */
    private void note(@NonNull String step) {
        mOut.append("== ").append(step).append('\n');
        for (int i = 0; i < mMade.size(); i++) {
            String now = mMade.get(i).toString();
            String was = i < mNoted.size() ? mNoted.get(i) : null;
            mOut.append("-- program ").append(i).append(was == null ? "" : ", what moved")
                .append('\n');
            java.util.Set<String> before = was == null ? java.util.Collections.emptySet()
                : new java.util.HashSet<>(java.util.Arrays.asList(was.split("\n")));
            for (String line : now.split("\n")) {
                if (!before.contains(line)) mOut.append(line).append('\n');
            }
            if (i < mNoted.size()) mNoted.set(i, now);
            else mNoted.add(now);
        }
    }

    /** The activity's side of the dock's effect, with a key that can be held. */
    private static final class DockHost implements GlassEffects.Host {
        @NonNull private final View mBackdrop;
        boolean lens;

        DockHost(@NonNull View backdrop) {
            mBackdrop = backdrop;
        }

        @Override public float density() {
            return 2.75f;
        }

        @Nullable @Override public View dockBackdrop() {
            return mBackdrop;
        }

        @Nullable @Override public GlassRefraction.Look fancierLook() {
            return TINTED;
        }

        @Override public float dockCover() {
            return 0.4f;
        }

        @Override public void applyDockSurfaceGlass(@NonNull GlassRefraction.Program program) {
            program.setDockSurface(6f, 0.5f);
        }

        @Override public boolean keyLensActive() {
            return lens;
        }

        @Override public float keyLensIntensity() {
            return lens ? 0.9f : 0f;
        }

        @Override public void keyLens(@NonNull float[] out) {
            out[0] = 200f;
            out[1] = 1900f;
            out[2] = 60f;
            out[3] = 50f;
            out[4] = 30f;
        }
    }
}
