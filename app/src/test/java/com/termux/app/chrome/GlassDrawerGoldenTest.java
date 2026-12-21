package com.termux.app.chrome;

import android.app.Activity;
import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.os.Build;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;

import com.termux.app.terminal.PaneGlassBackdropView;
import com.termux.app.wall.PaneControlsView;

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
 * What each surface that draws a blurred picture through the glass program hands that program, on
 * its dress and on its draws: a new frame, a clearer frame, a touch, a light beneath, a crossfade
 * between two frames. The program's own golden ({@link GlassProgramGoldenTest}) pins what a look
 * writes; this pins what the surfaces ask of it, so moving them onto one paint module leaves it as
 * it was.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.TIRAMISU, application = Application.class)
public class GlassDrawerGoldenTest {

    private final List<RecordingUniforms> mMade = new ArrayList<>();
    private final StringBuilder mOut = new StringBuilder();

    @Before
    public void recordPrograms() {
        GlassRefraction.Program.setFactoryForTest(density -> {
            RecordingUniforms record = new RecordingUniforms();
            mMade.add(record);
            return GlassRefraction.Program.recording(density, record);
        });
    }

    @After
    public void compileAgain() {
        GlassRefraction.Program.setFactoryForTest(null);
    }

    @Test
    public void aSharedFrameAsksTheProgramWhatItAlwaysHas() throws IOException {
        SharedFrameDrawable glass = new SharedFrameDrawable(frame(270, 600, 0xFF336699),
            new Rect(0, 0, 1080, 2400), null, out -> {
                out[0] = 100;
                out[1] = 300;
            });
        glass.setRefraction(GlassRefraction.Look.DEFAULT, 2.75f, 24f, GlassRefraction.SEAM_TOP);
        glass.setBounds(0, 0, 300, 120);
        glass.draw(gpu());
        note("dressed and drawn");
        glass.setClearFrame(frame(540, 1200, 0xFF6699CC));
        glass.setTouch(40f, 50f, 30f, 0.8f);
        glass.setUnderLight(0xFF3366AA, 0.5f);
        glass.draw(gpu());
        note("a clearer frame, a touch and a light beneath");
        glass.clearTouch();
        glass.setFrame(frame(270, 600, 0xFF993366), new Rect(0, 0, 1080, 2400), true);
        glass.draw(gpu());
        note("crossfading to a new frame");
        afterTheFade();
        glass.draw(gpu());
        glass.setFrame(frame(270, 600, 0xFF669933), new Rect(0, 0, 1080, 2400), true);
        glass.draw(gpu());
        note("the next crossfade, on the program the last one kept");
        GlassProgramGoldenTest.assertGolden("glass-drawer-shared-frame.txt", mOut.toString());
    }

    @Test
    public void aPaneSlabAsksTheProgramWhatItAlwaysHas() throws IOException {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout root = new FrameLayout(activity);
        FrameLayout paneFrame = new FrameLayout(activity);
        PaneGlassBackdropView slab = new PaneGlassBackdropView(activity);
        paneFrame.addView(slab);
        root.addView(paneFrame);
        activity.setContentView(root);
        root.measure(0, 0);
        root.layout(0, 0, 1080, 2000);
        paneFrame.layout(40, 100, 1040, 1900);
        slab.layout(0, 0, 1000, 1800);
        slab.setRefraction(GlassRefraction.Look.DEFAULT);
        slab.setGlass(frame(270, 600, 0xFF336699), new Rect(0, 0, 1080, 2400), 0x40000000,
            null, 0, 36f, null, false);
        slab.draw(gpu());
        note("dressed and drawn");
        slab.setClearFrame(frame(540, 1200, 0xFF6699CC));
        slab.draw(gpu());
        note("a clearer frame");
        slab.setGlass(frame(270, 600, 0xFF993366), new Rect(0, 0, 1080, 2400), 0x40000000,
            null, 0, 36f, null, true);
        slab.draw(gpu());
        note("crossfading to a new frame");
        afterTheFade();
        slab.draw(gpu());
        slab.setGlass(frame(270, 600, 0xFF669933), new Rect(0, 0, 1080, 2400), 0x40000000,
            null, 0, 36f, null, true);
        slab.draw(gpu());
        note("the next crossfade, on the program the last one kept");
        GlassProgramGoldenTest.assertGolden("glass-drawer-pane-slab.txt", mOut.toString());
    }

    @Test
    public void aPaneTabAsksTheProgramWhatItAlwaysHas() throws IOException {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        PaneControlsView tab = new PaneControlsView(activity);
        tab.setActions(
            PaneControlsView.Action.drawn(0, (canvas, button, paint, density) -> { }),
            PaneControlsView.Action.drawn(1, (canvas, button, paint, density) -> { }));
        tab.setFrameSource(frame -> {
            frame.bounds.set(60f, 200f, 1020f, 1800f);
            frame.radiusPx = 36f;
            frame.borderPx = 3f;
            return true;
        });
        tab.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.EXACTLY));
        tab.layout(0, 0, 1080, 2000);
        tab.showNow(CornerZones.BOTTOM_LEFT);
        tab.setPaneGlass(frame(270, 600, 0xFF336699), new Rect(0, 0, 1080, 2400), null, null,
            GlassRefraction.Look.DEFAULT);
        tab.draw(gpu());
        note("dressed and drawn");
        GlassProgramGoldenTest.assertGolden("glass-drawer-pane-tab.txt", mOut.toString());
    }

    /** Lets the clock run past any crossfade. */
    private static void afterTheFade() {
        org.robolectric.shadows.ShadowSystemClock.advanceBy(
            java.time.Duration.ofMillis(FrameCrossfade.DURATION_MS + 100));
    }

    /** What each program last stood at, as noted. */
    private final List<String> mNoted = new ArrayList<>();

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

    @NonNull
    private static Bitmap frame(int width, int height, int colour) {
        Bitmap frame = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        frame.eraseColor(colour);
        return frame;
    }

    /** A canvas that says it is the GPU's, which is the only one the program is drawn on. */
    @NonNull
    private static Canvas gpu() {
        return new Canvas(Bitmap.createBitmap(1080, 2000, Bitmap.Config.ARGB_8888)) {
            @Override public boolean isHardwareAccelerated() {
                return true;
            }
        };
    }
}
