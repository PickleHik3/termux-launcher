package com.termux.app.wall;

import static org.junit.Assert.assertEquals;

import androidx.annotation.Nullable;

import com.termux.app.terminal.PaneSurfaceStyle;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/** The wall's fan-out reaches each distinct dressed frame once and skips what is not one. */
public class DressedPagesTest {

    private static final class Fake implements DressedPage {
        final String name;
        final List<String> log;

        Fake(String name, List<String> log) {
            this.name = name;
            this.log = log;
        }

        @Override public void applyStyle(@Nullable PaneSurfaceStyle style) { log.add(name + ":dress"); }

        @Override public void setOutlineTravelAlpha(float alpha) { log.add(name + ":" + alpha); }
    }

    @Test
    public void dressesEachDistinctFrameOnceInOrder() {
        List<String> log = new ArrayList<>();
        Fake home = new Fake("home", log);
        Fake ai = new Fake("ai", log);
        // The Home pages share one frame: it stands twice and is reached once.
        Object[] frames = {home, null, ai, home, "not a page"};
        DressedPages.applyStyle(frames, null);
        assertEquals(List.of("home:dress", "ai:dress"), log);
    }

    @Test
    public void fadesEachDistinctFrameOnce() {
        List<String> log = new ArrayList<>();
        Fake a = new Fake("a", log);
        Fake b = new Fake("b", log);
        DressedPages.setOutlineTravelAlpha(new Object[] {a, b, b, a}, 0.5f);
        assertEquals(List.of("a:0.5", "b:0.5"), log);
    }

    @Test
    public void defaultsKeepTheBodyAndTheReleaseQuiet() {
        DressedPage page = new Fake("x", new ArrayList<>());
        assertEquals(false, page.bodySwipePagesWall(1f, 2f));
        page.release();
    }
}
