package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.Build;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;

import com.termux.R;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** Which place brings the case in: a Workspace always, the Assistant's page only while its switch is on. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.TIRAMISU, application = Application.class)
public class RetroStageTest {

    private float workspace, assistant;
    private int turned, wears;
    private RetroStage stage;
    private TermuxAppSharedPreferences settings;

    @Before public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout root = new FrameLayout(activity);
        activity.setContentView(root);
        for (int id : new int[] {R.id.retro_ground, R.id.retro_veil}) {
            RetroVeilView lines = new RetroVeilView(activity);
            lines.setId(id);
            root.addView(lines, new FrameLayout.LayoutParams(1080, 2400));
        }
        settings = TermuxAppSharedPreferences.build(activity, false);
        assertNotNull(settings);
        settings.setTerminalRetroEffect("crt_green");
        settings.setTerminalRetroOnAssistant(true);
        stage = new RetroStage(activity, new StillWindow() {
            @Override public float workspaceShare() { return workspace; }
            @Override public float assistantShare() { return assistant; }
            @Override public void onAssistantWears() { wears++; }
            @Override public void onCaseTurned() { turned++; }
        });
        stage.wear(settings);
    }

    /** A window with Home in front, where nothing moves. */
    static class StillWindow implements RetroStage.Host {
        @Override public Bitmap frame() { return null; }
        @NonNull @Override public Rect frameRect() { return new Rect(0, 0, 1080, 2400); }
        @NonNull @Override public WallpaperParallax parallax() { return new WallpaperParallax(); }
        @Override public int surfaces(@NonNull float[] into) { return 0; }
        @Override public float workspaceShare() { return 0f; }
        @Override public float assistantShare() { return 0f; }
        @Override public float bareAmount() { return 0f; }
        @Override public void onWorn(boolean changed) { }
        @Override public void onAssistantWears() { }
        @Override public void onCaseTurned() { }
        @Override public void onLinesMoved() { }
    }

    private void stand(float onWorkspace, float onAssistant) {
        workspace = onWorkspace;
        assistant = onAssistant;
        stage.sync();
    }

    @Test public void theCaseComesInWithTheAssistantsPage() {
        assertEquals("Home is in front", 0f, stage.skin().share(), 0f);
        stand(0f, .25f);
        assertEquals(.25f, stage.skin().share(), 0f);
        assertFalse(stage.isAssistantInFront());
        stand(0f, 1f);
        assertEquals(1f, stage.skin().share(), 0f);
        assertTrue(stage.isAssistantInFront());
        assertEquals("what is not drawn per frame changed its ink once", 1, turned);
        stand(1f, 0f);
        assertEquals("a Workspace has it all the same", 1f, stage.skin().share(), 0f);
        assertFalse(stage.isAssistantInFront());
    }

    /** As for everyone who updates: the page, its Dock and its keyboard stay glass, a Workspace does not. */
    @Test public void withItsSwitchOffThePageBringsNothingIn() {
        stand(0f, 1f);
        int before = turned, worn = wears;
        settings.setTerminalRetroOnAssistant(false);
        stage.wear(settings);
        assertTrue(stage.assistant().isNone());
        assertEquals("the page is dressed again", worn + 1, wears);
        assertEquals(before + 1, turned);
        assertEquals(0f, stage.skin().share(), 0f);
        assertFalse(stage.isAssistantInFront());
        stand(1f, 0f);
        assertEquals(1f, stage.skin().share(), 0f);
    }

    @Test public void withNoEffectNothingIsWorn() {
        settings.setTerminalRetroEffect("none");
        stage.wear(settings);
        stand(0f, 1f);
        assertTrue(stage.assistant().isNone());
        assertFalse(stage.isAssistantInFront());
    }
}
