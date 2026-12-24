package com.termux.app.surfaces.rows;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.os.Build;
import android.text.Layout;
import android.view.ContextThemeWrapper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.termux.R;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The preview tiles laid out on pong's window: every name whole, the chosen one marked. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, qualifiers = "w411dp-h914dp-420dpi", application = Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class PreviewTilesRowTest {

    private static final float[] SCALES = {1f, 1.3f};

    @After
    public void resetFontScale() {
        RuntimeEnvironment.setFontScale(1f);
    }

    @Test
    public void theTilesKeepTheirNamesWholeAndMarkTheChoice() {
        for (float scale : SCALES) {
            Fixture f = new Fixture(scale);
            List<PreviewTilesRow.Tile> tiles = new ArrayList<>();
            for (String name : new String[] {"Off", "Default", "Motion", "Railgun", "Torpedo",
                "Pixie", "Comet"}) {
                TextView preview = new TextView(f.themed);
                preview.setText("07:48");
                tiles.add(new PreviewTilesRow.Tile(name, preview));
            }
            List<Integer> picks = new ArrayList<>();
            PreviewTilesRow row = PreviewTilesRow.build(f.themed, tiles, 1, picks::add);
            f.layOut(row.root);
            String at = "at " + scale;
            for (int i = 0; i < row.tiles.size(); i++) {
                assertNotCut(row.names.get(i), row.names.get(i).getText() + " " + at);
                assertTrue(at + ": at least 64dp", row.tiles.get(i).getWidth() >= f.dp(64) - 1);
                assertTrue(at + ": a 48dp target", row.tiles.get(i).getHeight() >= f.dp(48) - 1);
            }
            assertTrue(row.tiles.get(1).isSelected());
            row.select(3);
            assertFalse(row.tiles.get(1).isSelected());
            assertTrue(picks.isEmpty());
            row.tiles.get(5).performClick();
            assertEquals(Arrays.asList(5), picks);
            assertEquals(5, row.selected());
            assertEquals("Pixie", String.valueOf(GlyphNames.of(row.tiles.get(5))));
        }
    }

    private static void assertNotCut(@NonNull TextView view, @NonNull String at) {
        Layout layout = view.getLayout();
        assertNotNull(at + ": laid out", layout);
        for (int i = 0; i < layout.getLineCount(); i++)
            assertEquals(at + ": \"" + view.getText() + "\" is cut", 0, layout.getEllipsisCount(i));
    }

    /** Pong's window at a text size: a themed context and a parent to lay a row out in. */
    private static final class Fixture {
        final Context themed;
        final FrameLayout parent;
        final int width;
        final int height;

        Fixture(float fontScale) {
            RuntimeEnvironment.setFontScale(fontScale);
            Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
            themed = new ContextThemeWrapper(activity,
                R.style.Theme_TermuxActivity_DayNight_NoActionBar);
            float density = themed.getResources().getDisplayMetrics().density;
            width = Math.round(411 * density);
            height = Math.round(914 * density);
            parent = new FrameLayout(themed);
            activity.setContentView(parent, new ViewGroup.LayoutParams(width, height));
        }

        int dp(float value) {
            return Math.round(value * themed.getResources().getDisplayMetrics().density);
        }

        void layOut(@NonNull View row) {
            parent.removeAllViews();
            parent.addView(row, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
            parent.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
            parent.layout(0, 0, width, height);
        }
    }
}
