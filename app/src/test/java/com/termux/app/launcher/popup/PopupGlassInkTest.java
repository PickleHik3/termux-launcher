package com.termux.app.launcher.popup;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.Context;
import android.view.ContextThemeWrapper;
import android.graphics.Color;
import android.os.Looper;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

import com.termux.app.chrome.GlassInk;
import com.termux.app.chrome.OnGlass;
import com.termux.app.glass.GlassService;
import com.termux.app.material.M3;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * A popup's text reads where it stands: over a bright wallpaper through a clear fill the theme's
 * pale ink turns dark; where its own fill is dense the theme's ink reads and stays.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "w411dp-h891dp")
public class PopupGlassInkTest {

    private static final int TINT = 0x1C1B1F;

    /**
     * A white wallpaper under the popup's own fill, the ink chosen as the Dock's is. Only a face
     * over the launcher's ground is measured: a popup's glass shows what is beneath it.
     */
    private static final class WhiteUnderPopups implements GlassService.InkEngine {
        @Override public int ink(@NonNull android.graphics.Rect rect, float opacity, int tintRgb,
                                 boolean overGround, int themeInk) {
            return !overGround ? themeInk : GlassInk.faceInk(
                ColorUtils.blendARGB(Color.WHITE, tintRgb | 0xFF000000, opacity), themeInk,
                OnGlass.TARGET_BODY_TEXT);
        }

        @Override public int face(@NonNull android.graphics.Rect rect, float opacity, int tintRgb) {
            return Color.TRANSPARENT;
        }
    }

    @Test
    public void aPopupsTextReadsOnTheFaceItsFillShows() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout host = new FrameLayout(activity);
        activity.setContentView(host);
        GlassService service = new GlassService(null);
        service.setInkEngine(new WhiteUnderPopups());
        GlassService.install(activity.getWindow().getDecorView(), service);
        // The dark theme: its ink is pale.
        Context dark = new ContextThemeWrapper(activity,
            com.google.android.material.R.style.Theme_Material3_Dark_NoActionBar);
        int theme = M3.onSurface(dark);
        assertTrue("the theme's ink is pale here", OnGlass.ratio(theme, Color.WHITE) < 2d);

        TextView clear = popupText(dark, host, 0);
        assertTrue("a clear fill over white: a dark ink ("
                + Integer.toHexString(clear.getCurrentTextColor()) + ")",
            OnGlass.ratio(clear.getCurrentTextColor(), Color.WHITE) >= OnGlass.TARGET_BODY_TEXT);

        TextView dense = popupText(dark, host, 85);
        assertEquals("a dense fill: the theme's own ink reads", theme, dense.getCurrentTextColor());
    }

    /** Coloured artwork beside re-inked text keeps its colours; a theme-ink glyph follows the text. */
    @Test
    public void aRowsArtworkKeepsItsColoursWhileItsGlyphFollowsTheText() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout host = new FrameLayout(activity);
        activity.setContentView(host);
        GlassService service = new GlassService(null);
        service.setInkEngine(new WhiteUnderPopups());
        GlassService.install(activity.getWindow().getDecorView(), service);
        Context dark = new ContextThemeWrapper(activity,
            com.google.android.material.R.style.Theme_Material3_Dark_NoActionBar);
        int theme = M3.onSurface(dark);
        android.graphics.drawable.ColorDrawable artwork =
            new android.graphics.drawable.ColorDrawable(Color.RED);
        artwork.setBounds(0, 0, 16, 16);
        android.graphics.drawable.ColorDrawable mono =
            new android.graphics.drawable.ColorDrawable(Color.WHITE);
        ThemeGlyph glyph = new ThemeGlyph(mono, theme);
        glyph.setBounds(0, 0, 16, 16);

        PopupGlass glass = new PopupGlass(dark, host,
            new PopupGlass.Look(0, 0, 0, 8f, TINT), PopupGlassPolicy.Kind.CLEAR);
        TextView row = new TextView(dark);
        row.setText("Shortcut");
        row.setTextColor(theme);
        row.setCompoundDrawablesRelative(artwork, null, glyph, null);
        glass.root().addView(row, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        host.addView(glass.root(), new FrameLayout.LayoutParams(400, 200));
        shadowOf(Looper.getMainLooper()).idle();

        assertTrue("the text re-inks", row.getCurrentTextColor() != theme);
        assertEquals("the artwork keeps its tint", null, row.getCompoundDrawableTintList());
        assertEquals("the artwork keeps its colour", Color.RED, artwork.getColor());
        assertEquals("the glyph follows the text", row.getCurrentTextColor(), glyph.worn());
    }

    private static TextView popupText(Context activity, FrameLayout host, int opacityPercent) {
        PopupGlass glass = new PopupGlass(activity, host,
            new PopupGlass.Look(opacityPercent, 0, 0, 8f, TINT), PopupGlassPolicy.Kind.CLEAR);
        TextView text = new TextView(activity);
        text.setText("Open");
        text.setTextColor(M3.onSurface(activity));
        glass.root().addView(text, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        host.addView(glass.root(), new FrameLayout.LayoutParams(400, 200));
        shadowOf(Looper.getMainLooper()).idle();
        return text;
    }
}
