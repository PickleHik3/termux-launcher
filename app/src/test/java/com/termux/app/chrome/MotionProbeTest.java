package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.LinkedHashMap;
import java.util.Map;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 33)
public class MotionProbeTest {

    private final Map<String, Long> mWritten = new LinkedHashMap<>();
    private final MotionProbe mProbe = new MotionProbe(mWritten::put);
    private FrameLayout mRoot;
    private FrameLayout mCard;
    private View mIcon;

    @Before public void aCardWithAnIconInIt() {
        mRoot = new FrameLayout(RuntimeEnvironment.getApplication());
        mCard = new FrameLayout(mRoot.getContext());
        mIcon = new View(mRoot.getContext());
        mRoot.addView(mCard);
        mCard.addView(mIcon);
        mRoot.layout(0, 0, 1000, 2000);
        mCard.layout(100, 200, 500, 600);
        mIcon.layout(10, 20, 110, 120);
        mProbe.read(mRoot);
    }

    @Test public void theFirstFrameSaysWhereEverythingStands() {
        assertEquals(1000, written(mCard, "x"));
        assertEquals(2000, written(mCard, "y"));
        assertEquals(4000, written(mCard, "w"));
        assertEquals(1100, written(mIcon, "x"));
        assertEquals(2200, written(mIcon, "y"));
        assertEquals(1, written(mIcon, "v"));
    }

    @Test public void aStillFrameWritesNothing() {
        mWritten.clear();
        mProbe.read(mRoot);
        assertTrue(mWritten.toString(), mWritten.isEmpty());
    }

    @Test public void startedAfreshItSaysAllOfItAgain() {
        mWritten.clear();
        mProbe.forget();
        mProbe.read(mRoot);
        assertEquals(4000, written(mCard, "w"));
        assertEquals(1, written(mIcon, "v"));
    }

    @Test public void whatIsInAMovedViewMovedWithIt() {
        mWritten.clear();
        mCard.setTranslationX(30.5f);
        mProbe.read(mRoot);
        assertEquals(1305, written(mCard, "x"));
        assertEquals(1405, written(mIcon, "x"));
        assertEquals(mWritten.toString(), 2, mWritten.size());
    }

    @Test public void aShrunkViewStandsRoundItsPivot() {
        mCard.setPivotX(200f);
        mCard.setPivotY(200f);
        mCard.setScaleX(0.5f);
        mCard.setScaleY(0.5f);
        mProbe.read(mRoot);
        // 400 wide from 100, half of it round its middle at 300.
        assertEquals(2000, written(mCard, "x"));
        assertEquals(2000, written(mCard, "w"));
        assertEquals(2050, written(mIcon, "x"));
        assertEquals(500, written(mIcon, "w"));
    }

    @Test public void scrollingMovesWhatIsInside() {
        mCard.scrollTo(0, 40);
        mProbe.read(mRoot);
        assertEquals(1800, written(mIcon, "y"));
        assertEquals(2000, written(mCard, "y"));
    }

    @Test public void aViewThatGoesIsSaidOnceAndComesBackWhole() {
        mWritten.clear();
        mCard.setAlpha(0f);
        mProbe.read(mRoot);
        assertEquals(0, written(mCard, "v"));
        assertEquals(0, written(mIcon, "v"));
        assertEquals(mWritten.toString(), 2, mWritten.size());

        mWritten.clear();
        mProbe.read(mRoot);
        assertTrue(mWritten.isEmpty());

        mCard.setAlpha(1f);
        mProbe.read(mRoot);
        assertEquals(1, written(mCard, "v"));
        assertEquals(1000, written(mCard, "x"));
    }

    @Test public void aTinyViewIsLeftOut() {
        View dot = new View(mRoot.getContext());
        mRoot.addView(dot);
        dot.layout(0, 0, 4, 4);
        mProbe.read(mRoot);
        for (String counter : mWritten.keySet())
            assertFalse(counter, counter.startsWith("M:" + MotionLog.surfaceName(dot) + "^"));
    }

    @Test public void theWallpaperGoesAgainstItsOffset() {
        WallpaperParallax parallax = new WallpaperParallax();
        MotionProbe.watch(parallax);
        parallax.setOffsetPx(120f);
        parallax.setOffsetYPx(-7.5f);
        mProbe.read(mRoot);
        assertEquals(-1200L, (long) mWritten.get("M:wallpaper@0^-@0:x"));
        assertEquals(75L, (long) mWritten.get("M:wallpaper@0^-@0:y"));
    }

    private long written(@NonNull View view, @NonNull String what) {
        String start = "M:" + MotionLog.surfaceName(view) + "^";
        for (Map.Entry<String, Long> e : mWritten.entrySet()) {
            if (e.getKey().startsWith(start) && e.getKey().endsWith(":" + what)) return e.getValue();
        }
        throw new AssertionError("no " + what + " of " + start + " in " + mWritten);
    }
}
