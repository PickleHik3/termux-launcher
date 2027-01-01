package com.termux.app.launcher.drawer;

import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.os.Build;
import android.view.ContextThemeWrapper;
import android.view.View;

import androidx.test.core.app.ApplicationProvider;

import com.termux.R;
import com.termux.app.chrome.OnGlass;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/** The two pages' names while a finger slides from one page to the other. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = Build.VERSION_CODES.TIRAMISU, application = Application.class, qualifiers = "xxhdpi")
public class AppDrawerSectionSwitchSlideTest {

    /** The dark theme over a pale wallpaper: the lit segment wants dark text, the bar beside it pale text. */
    private static final int GROUND = 0xFF505451;
    private static final int INK = 0xFFBEC9C5;
    private static final int ACCENT = 0xFF80D5C5;

    @Test
    public void everyPartOfAWordIsInTheInkThatReadsUnderIt() {
        AppDrawerSectionSwitchView pages = new AppDrawerSectionSwitchView(
            new ContextThemeWrapper(ApplicationProvider.getApplicationContext(), R.style.Theme_TermuxActivity_DayNight_NoActionBar));
        pages.setCapsuleStyle(true);
        pages.setInkSource(() -> INK);
        pages.setAccentSource(() -> ACCENT);
        pages.setGround(new AppDrawerSectionSwitchView.Ground() {
            @Override public int color() {
                return GROUND;
            }

            @Override public double target() {
                return OnGlass.TARGET_BODY_TEXT;
            }
        });
        pages.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        pages.layout(0, 0, pages.getMeasuredWidth(), pages.getMeasuredHeight());
        int chosen = pages.chosenInk();
        int other = pages.otherInk();
        assertTrue("the two stand on opposite sides", OnGlass.ratio(Color.BLACK, OnGlass.opaque(chosen))
            < OnGlass.ratio(Color.BLACK, GROUND) && OnGlass.ratio(Color.WHITE, OnGlass.opaque(other))
            < OnGlass.ratio(Color.WHITE, GROUND));
        for (int step = 0; step <= 8; step++) {
            pages.onPositionChanged(step / 8f);
            Bitmap drawn = Bitmap.createBitmap(pages.getWidth(), pages.getHeight(), Bitmap.Config.ARGB_8888);
            drawn.eraseColor(GROUND);
            pages.draw(new Canvas(drawn));
            int dark = 0;
            int pale = 0;
            for (int y = 0; y < drawn.getHeight(); y++) {
                for (int x = 0; x < drawn.getWidth(); x++) {
                    int pixel = drawn.getPixel(x, y);
                    if (near(pixel, chosen)) dark++;
                    if (near(pixel, OnGlass.composite(other, GROUND))) pale++;
                }
            }
            assertTrue("at " + step + "/8 of the way: " + dark + " dark and " + pale + " pale pixels",
                dark > 100 && pale > 100);
        }
    }

    private static boolean near(int a, int b) {
        return Math.abs(Color.red(a) - Color.red(b)) <= 8 && Math.abs(Color.green(a) - Color.green(b)) <= 8
            && Math.abs(Color.blue(a) - Color.blue(b)) <= 8;
    }
}
