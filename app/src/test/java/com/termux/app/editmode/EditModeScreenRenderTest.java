package com.termux.app.editmode;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.os.Build;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.editmode.EditModeController.Card;
import com.termux.app.place.BottomInsetFrameLayout;
import com.termux.app.testing.ReportRenders;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Locale;

/**
 * A picture report of the whole edit-mode screen (bar, miniature, strip, sheet) for a person or a
 * builder to look at without a device: every card on every tab at rest, each card once with the
 * sheet raised, and the same in landscape and in the dark. Run it with
 * {@code gradle-slot :app:testDebugUnitTest --tests '*EditModeScreenRenderTest' -Preports.renders};
 * the PNGs land in {@code app/build/reports/edit-mode/}.
 *
 * <p>The desktop under the miniature is a stand-in (a gradient with a status row and a Dock bar),
 * and glass, blur and motion do not render here: this shows layout, text and what each card
 * holds, not the final look. The Dock's board (Arrange) needs the Dock's own rig and is not here.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class EditModeScreenRenderTest extends SweepBase {

    @Before public void onlyWhenAsked() {
        ReportRenders.assumeRequested();
    }

    /** The sweep's rig with a shell under the editor's layer, so the miniature has a desktop to draw. */
    private final class ShotRig extends Rig implements EditModeController.MiniatureHost {
        final FrameLayout root;
        final BottomInsetFrameLayout shell;
        boolean palette;

        ShotRig(int front) {
            super(front);
            root = new FrameLayout(activity);
            shell = new BottomInsetFrameLayout(activity);
            shell.addView(new Desktop(activity), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            root.addView(shell, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            ((ViewGroup) layer.getParent()).removeView(layer);
            root.addView(layer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            activity.setContentView(root);
        }

        @Nullable @Override public BottomInsetFrameLayout shell() { return shell; }
        @Override public boolean paletteShown() { return palette; }
        @Override public void showPalette(boolean show) { palette = show; }
        @Override public void previewKeyboard(boolean shown) { }
        @Override public void holdDesktop(boolean hold) { }

        /** Lays the whole window out at the configured size, twice around the looper as a device settles. */
        void settle() {
            DisplayMetrics metrics = activity.getResources().getDisplayMetrics();
            for (int i = 0; i < 3; i++) {
                root.measure(View.MeasureSpec.makeMeasureSpec(metrics.widthPixels, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(metrics.heightPixels, View.MeasureSpec.EXACTLY));
                root.layout(0, 0, metrics.widthPixels, metrics.heightPixels);
                Shadows.shadowOf(Looper.getMainLooper()).idle();
            }
        }

        @NonNull Bitmap shot() {
            settle();
            Bitmap out = Bitmap.createBitmap(root.getWidth(), root.getHeight(), Bitmap.Config.ARGB_8888);
            root.draw(new Canvas(out));
            return out;
        }
    }

    /** A wallpaper-like ground with a status row and a Dock bar, so the miniature's scale shows. */
    private static final class Desktop extends View {
        private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        Desktop(@NonNull Context context) {
            super(context);
        }

        @Override protected void onDraw(@NonNull Canvas canvas) {
            float density = getResources().getDisplayMetrics().density;
            int w = getWidth();
            int h = getHeight();
            mPaint.setShader(new LinearGradient(0, 0, w, h, 0xFF1D3B6E, 0xFF8A3E6B, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, w, h, mPaint);
            mPaint.setShader(null);
            mPaint.setColor(0x66FFFFFF);
            canvas.drawRect(0, 0, w, 24 * density, mPaint);
            canvas.drawRoundRect(12 * density, h - 76 * density, w - 12 * density, h - 12 * density,
                26 * density, 26 * density, mPaint);
        }
    }

    private static void write(@NonNull String name, @NonNull Bitmap bitmap) throws IOException {
        File dir = new File("build/reports/edit-mode");
        assertTrue(dir.isDirectory() || dir.mkdirs());
        try (FileOutputStream out = new FileOutputStream(new File(dir, name + ".png"))) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
    }

    /** Every card on every tab at rest, and each card once raised, under {@code prefix}. */
    private void shootAll(@NonNull String prefix) throws IOException {
        for (Card card : Card.values()) {
            // Home's cards on Home, the rest on a Workspace, as a person meets them.
            int front = card == Card.HOME || card == Card.WALLPAPER ? 0 : 1;
            ShotRig rig = new ShotRig(front);
            rig.controller.open(card);
            rig.settle();
            assertNotNull("the miniature stands", rig.controller.pose());
            String name = prefix + "-" + card.name().toLowerCase(Locale.ROOT);
            EditCardTabs tabs = rig.controller.tabsOf(card);
            int count = tabs == null ? 1 : tabs.count();
            for (int tab = 0; tab < count; tab++) {
                if (tabs != null) tabs.select(tab);
                write(name + "-tab" + (tab + 1), rig.shot());
            }
            if (tabs != null) tabs.select(0);
            rig.controller.setSheetRaised(true);
            write(name + "-raised", rig.shot());
            rig.controller.leave();
        }
    }

    @Test public void portrait() throws IOException {
        shootAll("portrait");
    }

    @Config(qualifiers = "w411dp-h891dp-night-xhdpi")
    @Test public void portraitDark() throws IOException {
        shootAll("dark");
    }

    @Config(qualifiers = "w891dp-h411dp-land-xhdpi")
    @Test public void landscape() throws IOException {
        shootAll("landscape");
    }

    @Config(qualifiers = "w411dp-h891dp-xhdpi", fontScale = 1.3f)
    @Test public void largeText() throws IOException {
        shootAll("large-text");
    }
}
