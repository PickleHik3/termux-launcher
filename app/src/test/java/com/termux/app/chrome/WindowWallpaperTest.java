package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;

import android.app.Application;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Rect;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.glass.WindowSpot;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/**
 * What the terminals stand on: one colour of the whole wallpaper for all of them, or with Adaptive legibility on
 * what lies behind each window where it rests; and what stands in until the wallpaper can be read.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class WindowWallpaperTest {

    private static final Rect PICTURE = new Rect(0, 0, 1000, 2000);
    private static final int MEAN = 0xFF808080;
    private static final int BRIGHT = 0xFFF0EEE6;
    private static final int DARK = 0xFF14181C;
    private static final int DESCRIBED = 0xFFC8D27A;
    private static final int PALE_INK = 0xFFE6E1E5;
    private static final int DARK_INK = 0xFF1C1B1F;
    /** One window on the bright left half, one on the dark right half, one over both. */
    private static final WindowSpot LEFT = new WindowSpot(new Rect(0, 100, 480, 900), 1, 0);
    private static final WindowSpot RIGHT = new WindowSpot(new Rect(520, 100, 1000, 900), 1, 0);
    private static final WindowSpot BOTH = new WindowSpot(new Rect(0, 1000, 1000, 1900), 1, 0);

    private FakeChromeSurfaces surfaces;
    private ChromeInk ink;
    private boolean readable = true;
    private boolean frozen;
    private boolean shown = true;
    private int reads;
    private int panPx;
    private WindowWallpaper wallpaper;

    @Before
    public void setUp() {
        context().getSharedPreferences("terminal_ground", Context.MODE_PRIVATE).edit().clear().commit();
        surfaces = new FakeChromeSurfaces(context());
        surfaces.wallpaperHint = DESCRIBED;
        restart();
    }

    /** The launcher starts again: nothing is read yet, what was kept is on disk. */
    private void restart() {
        ink = new ChromeInk(surfaces, new WallpaperBlurCache(surfaces), () -> { });
        ink.setWholePictureForTest(PICTURE);
        ink.setMeasureFreeze(() -> frozen);
        ink.backdrops().setSampler(rect -> {
            reads++;
            if (!readable) return GlassBackdropCache.UNREADABLE;
            if (rect.equals(PICTURE)) return MEAN;
            return rect.centerX() < 500 ? BRIGHT : DARK;
        });
        wallpaper = new WindowWallpaper(new WindowWallpaper.Host() {
            @NonNull @Override public Context context() { return WindowWallpaperTest.context(); }
            @Nullable @Override public ChromeInk ink() { return ink; }
            @Override public boolean showsWallpaper() { return shown; }
            @Override public int wallpaperHint() { return surfaces.wallpaperHint; }
            @Override public void toPicture(@NonNull WindowSpot spot, @NonNull Rect out) {
                out.set(spot.onScreen);
                out.offset(panPx * spot.column, 0);
            }
            @Override public int homeTint() { return 0x80000000; }
        });
    }

    private static Context context() {
        return RuntimeEnvironment.getApplication();
    }

    @Test
    public void withTheSwitchOffEveryWindowStandsOnTheOneMeanOfTheWallpaper() {
        surfaces.adaptive = false;
        for (WindowSpot spot : new WindowSpot[] {LEFT, RIGHT, BOTH}) {
            assertEquals(MEAN, wallpaper.behindWindow(spot));
            assertEquals(MEAN, wallpaper.behindText(spot, PALE_INK));
            assertEquals(MEAN, wallpaper.behindText(spot, DARK_INK));
        }
        assertEquals(MEAN, wallpaper.forPalette());
        assertEquals("read once for them all", 1, reads);
    }

    @Test
    public void withTheSwitchOnAWindowStandsOnWhatIsBehindItAndThePaletteStays() {
        surfaces.adaptive = true;
        assertEquals(BRIGHT, wallpaper.behindWindow(LEFT));
        assertEquals(DARK, wallpaper.behindWindow(RIGHT));
        assertEquals("one palette for all: no window moves it", MEAN, wallpaper.forPalette());
    }

    @Test
    public void textOverABrightAndADarkPartIsHeldToTheOneItReadsWorstOn() {
        surfaces.adaptive = true;
        assertEquals(BRIGHT, wallpaper.behindText(BOTH, PALE_INK));
        assertEquals(DARK, wallpaper.behindText(BOTH, DARK_INK));
    }

    /** The wallpaper moves with the places: the second window of a row stands on another part of it. */
    @Test
    public void aWindowIsReadWhereThePictureStandsWithItsPlaceInFront() {
        surfaces.adaptive = true;
        panPx = 520;
        assertEquals(BRIGHT, wallpaper.behindWindow(LEFT));
        assertEquals(DARK, wallpaper.behindWindow(new WindowSpot(LEFT.onScreen, 1, 1)));
    }

    /** A page turn drops the bars' answers and allows no reading: a window keeps the ground it had. */
    @Test
    public void aSlideNeitherReadsAWindowAgainNorMovesItsGround() {
        surfaces.adaptive = true;
        assertEquals(DARK, wallpaper.behindText(RIGHT, PALE_INK));
        int before = reads;
        frozen = true;
        ink.invalidate();
        assertEquals(DARK, wallpaper.behindText(RIGHT, PALE_INK));
        assertEquals(before, reads);
        frozen = false;
        ink.framesCleared();
        assertEquals(DARK, wallpaper.behindText(RIGHT, PALE_INK));
        assertEquals("another picture is read again", true, reads > before);
    }

    @Test
    public void untilTheWallpaperIsReadAStartStandsOnTheColourLastRead() {
        surfaces.adaptive = false;
        wallpaper.forPalette();
        readable = false;
        restart();
        assertEquals(MEAN, wallpaper.forPalette());
        assertEquals(MEAN, wallpaper.behindText(LEFT, PALE_INK));
        surfaces.adaptive = true;
        assertEquals(MEAN, wallpaper.behindText(LEFT, PALE_INK));
    }

    /** What was kept once stood in for every wallpaper after it, as nothing ever measured the one on the screen. */
    @Test
    public void whatWasKeptIsNotUsedForAnotherWallpaper() {
        wallpaper.forPalette();
        readable = false;
        surfaces.wallpaperHint = 0xFF203040;
        restart();
        assertEquals("a live wallpaper is never read", 0xFF203040, wallpaper.forPalette());
        readable = true;
        assertEquals("the reading wins", MEAN, wallpaper.forPalette());
    }

    @Test
    public void whatWasKeptByDayIsNotUsedAtNight() {
        RuntimeEnvironment.setQualifiers("+notnight");
        wallpaper.forPalette();
        readable = false;
        RuntimeEnvironment.setQualifiers("+night");
        restart();
        assertEquals(DESCRIBED, wallpaper.forPalette());
        RuntimeEnvironment.setQualifiers("+notnight");
        assertEquals(MEAN, wallpaper.forPalette());
    }

    /** Home's tint lies under a Float there; the Workspaces' leaves the windows out. */
    @Test
    public void onlyAWindowOnHomeStandsOnATint() {
        surfaces.adaptive = false;
        surfaces.dim = 0xCC000000;
        assertEquals(MEAN, wallpaper.behindWindow(LEFT));
        assertEquals(OnGlass.backdrop(MEAN, 0x80000000, Color.TRANSPARENT),
            wallpaper.behindWindow(new WindowSpot(LEFT.onScreen, 0, 0)));
    }

    @Test
    public void withoutAWallpaperThereIsNothingBehindAWindow() {
        shown = false;
        assertEquals(Color.TRANSPARENT, wallpaper.forPalette());
        assertEquals(Color.TRANSPARENT, wallpaper.behindWindow(LEFT));
        assertEquals(Color.TRANSPARENT, wallpaper.behindText(LEFT, PALE_INK));
    }
}
