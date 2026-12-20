package com.termux.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ResolveInfo;
import android.graphics.RectF;
import android.os.Build;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.az.AzPinnedRow;
import com.termux.app.launcher.data.LauncherAppDataProvider;
import com.termux.app.launcher.model.LauncherAppEntry;
import com.termux.app.place.PlaceLayout;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowPackageManager;
import org.robolectric.util.ReflectionHelpers;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * The A-Z letters riding the Dock's Pinned apps row (the row's A-Z switch on): a finger on a letter
 * fills the row itself with the letter's apps, as v1 did, and lifting on one of them opens it. No
 * floating strip of its own; that is for letters standing alone.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {Build.VERSION_CODES.P}, application = Application.class,
    qualifiers = "w400dp-h800dp-port-mdpi")
@ConscryptMode(ConscryptMode.Mode.OFF)
@LooperMode(LooperMode.Mode.PAUSED)
public class AzEnginePinnedRowTest {

    private static final int WIDTH = 400;
    private static final int HEIGHT = 800;
    private static final int LETTERS_HEIGHT = 48;
    /** The pinned row stands right over the letters, as the A-Z switch puts it. */
    private static final RectF ROW = new RectF(0, HEIGHT - LETTERS_HEIGHT - 72, WIDTH, HEIGHT - LETTERS_HEIGHT);
    private static final char LETTER = 'B';
    private static final int APPS_PER_LETTER = 3;

    private Context context;
    private Activity activity;
    private FrameLayout window;
    private AzScrubRowView letters;
    private SuggestionBarView bar;
    private LauncherAzGestureFxView labelOverlay;
    private FakeRow row;
    private AzEngine engine;
    /** Where a finger on the letters lands, down the screen. */
    private float lettersY = HEIGHT - LETTERS_HEIGHT / 2f;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication().getApplicationContext();
        LauncherAppDataProvider provider = loadedCatalogue();
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        window = new FrameLayout(activity);
        activity.setContentView(window);

        bar = new SuggestionBarView(activity, null);
        bar.setAppDataProvider(provider);
        bar.reloadAllApps();
        window.addView(bar, new FrameLayout.LayoutParams(1, 1));

        labelOverlay = new LauncherAzGestureFxView(activity);
        window.addView(labelOverlay, new FrameLayout.LayoutParams(WIDTH, HEIGHT));

        letters = new AzScrubRowView(activity);
        FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(WIDTH, LETTERS_HEIGHT);
        at.topMargin = HEIGHT - LETTERS_HEIGHT;
        window.addView(letters, at);
        letters.setVisibleLetters(bar.getAvailableAzLetters());

        row = new FakeRow();
        engine = new AzEngine(activity, new FakeHost());
        letters.setScrubCallback(engine.scrubCallback());
        layout();
    }

    @Test
    public void aFingerOnALetterFillsThePinnedRowWithItsApps() {
        down(LETTER);

        assertEquals("the row holds the letter's apps", APPS_PER_LETTER, row.shown.size());
        for (LauncherAppEntry entry : row.shown)
            assertEquals("an app that is not the letter's: " + entry.label,
                LETTER, Character.toUpperCase(entry.label.charAt(0)));
        assertNull("a floating strip was fanned beside a row the letters ride",
            ReflectionHelpers.getField(engine, "mAzStrip"));
    }

    @Test
    public void slidingUpOntoAnAppInTheRowAndLettingGoOpensIt() {
        down(LETTER);
        float x = letterX(LETTER);
        float y = HEIGHT - LETTERS_HEIGHT / 2f;
        RectF slot = row.slotRect(1);
        // Up off the letter and across onto the row's second app, a sample per step.
        for (int i = 1; i <= 12; i++) {
            float t = i / 12f;
            touch(MotionEvent.ACTION_MOVE, x + (slot.centerX() - x) * t, y + (slot.centerY() - y) * t);
        }
        LauncherAppEntry picked = row.shown.get(1);

        touch(MotionEvent.ACTION_UP, slot.centerX(), slot.centerY());

        Intent opened = Shadows.shadowOf(activity).getNextStartedActivity();
        assertNotNull("letting go on the row's app opened nothing", opened);
        assertEquals(picked.appRef.packageName, opened.getComponent().getPackageName());
    }

    @Test
    public void theLettersAppsStayInTheRowAfterTheLiftThenThePinsComeBack() {
        down(LETTER);
        touch(MotionEvent.ACTION_UP, letterX(LETTER), HEIGHT - LETTERS_HEIGHT / 2f);
        assertFalse("the matches left the row the moment the finger lifted", row.shown.isEmpty());

        Shadows.shadowOf(Looper.getMainLooper()).idleFor(6, TimeUnit.SECONDS);

        assertTrue("the pins never came back", row.shown.isEmpty());
    }

    @Test
    public void aRowThatGaveItsPinsBackIsFilledAgainByTheSameLetter() {
        down(LETTER);
        touch(MotionEvent.ACTION_UP, letterX(LETTER), HEIGHT - LETTERS_HEIGHT / 2f);
        // A tap on one of the kept apps: the row puts its pins back by itself.
        row.shown.clear();
        // Back a second later, past a double tap's window.
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS);

        down(LETTER);

        assertEquals("the same letter left the row on its pins", APPS_PER_LETTER, row.shown.size());
    }

    // ------------------------------------------------------------------------------ fixture

    private void down(char letter) {
        touch(MotionEvent.ACTION_DOWN, letterX(letter), lettersY);
    }

    private float letterX(char letter) {
        char[] shown = ReflectionHelpers.getField(letters, "visibleLetters");
        int index = -1;
        for (int i = 0; i < shown.length; i++) if (shown[i] == letter) index = i;
        assertTrue("the letter must be on the bar", index >= 0);
        return WIDTH * (index + 0.5f) / shown.length;
    }

    private void touch(int action, float x, float y) {
        long now = android.os.SystemClock.uptimeMillis();
        MotionEvent event = MotionEvent.obtain(now, now, action, x, y, 0);
        window.dispatchTouchEvent(event);
        event.recycle();
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(16, TimeUnit.MILLISECONDS);
    }

    private void layout() {
        window.measure(
            View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(HEIGHT, View.MeasureSpec.EXACTLY));
        window.layout(0, 0, WIDTH, HEIGHT);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    /** A row of {@link #capacity()} even slots across {@link #ROW}. */
    private static final class FakeRow implements AzPinnedRow {
        final List<LauncherAppEntry> shown = new ArrayList<>();
        final RectF rect = new RectF(ROW);

        @Override public boolean boundsOnScreen(@NonNull RectF out) {
            out.set(rect);
            return true;
        }

        @Override public int capacity() {
            return 5;
        }

        @Override public void show(@NonNull List<LauncherAppEntry> apps) {
            shown.clear();
            shown.addAll(apps);
        }

        @Override public boolean holdsApps() {
            return !shown.isEmpty();
        }

        @Override public int slotAt(float x, float y, @NonNull RectF iconOut) {
            if (!rect.contains(x, y)) return -1;
            int slot = (int) ((x - rect.left) / (rect.width() / capacity()));
            if (slot >= shown.size()) return -1;
            iconOut.set(slotRect(slot));
            return slot;
        }

        RectF slotRect(int slot) {
            float w = rect.width() / capacity();
            return new RectF(rect.left + slot * w, rect.top, rect.left + (slot + 1) * w, rect.bottom);
        }
    }

    private final class FakeHost implements AzEngine.Host {
        @Override public boolean indexEnabled() { return true; }
        @Override public boolean catalogEnabled() { return true; }
        @Nullable @Override public AzScrubRowView row() { return letters; }
        @Override public float rowSlideX() { return 0f; }
        @Override public float rowSlideY() { return 0f; }
        @NonNull @Override public PlaceLayout.Edge barEdge() { return PlaceLayout.Edge.BOTTOM; }
        @Nullable @Override public SuggestionBarView suggestionBar() { return bar; }
        @Nullable @Override public LauncherAzGestureFxView underlay() { return null; }
        @Nullable @Override public LauncherAzGestureFxView overlay() { return null; }
        @Nullable @Override public LauncherAzGestureFxView labelOverlay() { return labelOverlay; }
        @Override public void suggestionBarInteractionEnded() {}
        @Override public void lockScreenFromAzDoubleTap() {}
        @Nullable @Override public AzPinnedRow pinnedRow() { return row; }
    }

    /** A catalogue with apps under {@link #LETTER} and under C. */
    private LauncherAppDataProvider loadedCatalogue() {
        ShadowPackageManager packageManager = Shadows.shadowOf(context.getPackageManager());
        Intent launcherIntent = new Intent(Intent.ACTION_MAIN, null);
        launcherIntent.addCategory(Intent.CATEGORY_LAUNCHER);
        for (char letter : new char[] {LETTER, 'C'}) {
            for (int i = 0; i < APPS_PER_LETTER; i++) {
                ResolveInfo resolveInfo = new ResolveInfo();
                resolveInfo.activityInfo = new ActivityInfo();
                resolveInfo.activityInfo.packageName = "com.example." + letter + i;
                resolveInfo.activityInfo.name = "Main" + letter + i;
                resolveInfo.activityInfo.applicationInfo = context.getApplicationInfo();
                resolveInfo.activityInfo.nonLocalizedLabel = letter + "ravo " + i;
                packageManager.addResolveInfoForIntent(launcherIntent, resolveInfo);
            }
        }
        LauncherAppDataProvider provider = LauncherAppDataProvider.getInstance(context);
        provider.invalidate();
        provider.getAllAppsBlocking();
        assertTrue("the catalogue must be loaded", provider.hasLoadedApps());
        return provider;
    }
}
