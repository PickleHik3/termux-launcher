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
    public void aLiveSlabsEffectAsksTheProgramWhatItAlwaysHas() throws IOException {
        LiveGlassEffect effect = new LiveGlassEffect(2.75f);
        GlassPose pose = new GlassPose();
        effect.effect(300, 120, 16, 24f, TINTED, pose);
        note("at rest");
        pose.tiltX = 0.12f;
        pose.tiltY = -0.05f;
        pose.scale = 1.02f;
        effect.effect(300, 120, 16, 24f, TINTED, pose);
        note("turned");
        GlassProgramGoldenTest.assertGolden("glass-effect-live-slab.txt", mOut.toString());
    }

    @Test
    public void aSheetsBendAsksTheProgramWhatItAlwaysHas() throws IOException {
        TrmxGlassWear.RefractedPicture bend = new TrmxGlassWear.RefractedPicture(
            new ColorDrawable(0xFF336699),
            java.util.Objects.requireNonNull(TrmxGlassWear.refraction(2.75f)),
            TINTED, 2.75f, 48f, GlassRefraction.SEAM_BOTTOM);
        bend.setBounds(0, 0, 1080, 900);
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
}
