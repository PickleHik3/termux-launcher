package com.termux.app.launcher.drawer;

import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Build;
import android.view.View;

import com.termux.app.launcher.data.LauncherUsageStatsStore;
import com.termux.app.launcher.model.AppRef;
import com.termux.app.launcher.model.LauncherAppEntry;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Pictures of the drawer's content for every view type with the search bar at the bottom and on
 * top, written to {@code build/reports/drawer-types/} when asked for with
 * {@code -Preports.renders}. No glass, no wallpaper and a plain catalogue: the chrome and the
 * layout are the point, not the look.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w360dp-h640dp-xhdpi")
@ConscryptMode(ConscryptMode.Mode.OFF)
public class AppDrawerTypesRenderTest {

    private static final int WIDTH = 720;
    private static final int HEIGHT = 1280;
    private static final AppDrawerViewType[] TYPES = {AppDrawerViewType.DEFAULT,
        AppDrawerViewType.VERTICAL, AppDrawerViewType.HORIZONTAL, AppDrawerViewType.CATEGORIES};

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test public void picturesOfEveryTypeWithTheSearchOnTopAndAtTheBottom() throws IOException {
        com.termux.app.testing.ReportRenders.assumeRequested();
        LauncherUsageStatsStore.getInstance(RuntimeEnvironment.getApplication()).clear();
        int gap = 24;
        Bitmap sheet = Bitmap.createBitmap(TYPES.length * (WIDTH + gap) + gap,
            2 * (HEIGHT + 2 * gap) + gap, Bitmap.Config.ARGB_8888);
        Canvas out = new Canvas(sheet);
        out.drawColor(0xFF101418);
        Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
        label.setColor(0xFFB0B8C0);
        label.setTextSize(26);
        for (int row = 0; row < 2; row++) {
            boolean searchAtBottom = row == 1;
            for (int column = 0; column < TYPES.length; column++) {
                Bitmap shot = render(TYPES[column], searchAtBottom);
                int x = gap + column * (WIDTH + gap);
                int y = gap + row * (HEIGHT + 2 * gap);
                out.drawText(TYPES[column] + (searchAtBottom ? ", search at the bottom"
                    : ", search on top"), x, y + 4, label);
                out.drawBitmap(shot, x, y + gap, null);
            }
        }
        File dir = new File("build/reports/drawer-types");
        assertTrue(dir.isDirectory() || dir.mkdirs());
        try (FileOutputStream stream = new FileOutputStream(new File(dir, "types.png"))) {
            sheet.compress(Bitmap.CompressFormat.PNG, 100, stream);
        }
    }

    private Bitmap render(AppDrawerViewType type, boolean searchAtBottom) {
        float density = RuntimeEnvironment.getApplication().getResources().getDisplayMetrics().density;
        AppDrawerSearchController search = new AppDrawerSearchController();
        search.setHost(new AppDrawerSearchController.Host() {
            @Override public boolean isSearchActive() { return true; }
            @Override public void onSearchCommitRequested() {}
            @Override public void onSearchDismissRequested() {}
        });
        AppDrawerContentView content = new AppDrawerContentView(RuntimeEnvironment.getApplication());
        content.setAzSide(AppDrawerArrangement.azSide(type, AppDrawerAzSide.RIGHT));
        content.setSwitchAtBottom(AppDrawerArrangement.switchAtBottom(searchAtBottom));
        content.setSearchAtBottom(searchAtBottom);
        content.setViewType(type);
        content.setBottomInsetPx(Math.round(12 * density));
        float labelHeight = 14 * density;
        content.setVerticalMetrics(AppDrawerGridMetrics.resolve(
            WIDTH - AppDrawerRopeMetrics.resolveColumnWidthPx(density), density, labelHeight));
        content.setHorizontalMetrics(AppDrawerHorizontalGridMetrics.resolve(WIDTH,
            content.horizontalPagerUsableHeight(HEIGHT), density, labelHeight, 4, 0));
        content.setCategoryMetrics(AppDrawerCategoryGridMetrics.resolve(WIDTH,
            content.horizontalPagerUsableHeight(HEIGHT), density, 16 * density, labelHeight,
            24 * density, 8 * 1024 * 1024));
        content.setInteractive(true);
        content.bind(null, search);
        search.setCatalogue(apps(60));
        content.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(HEIGHT, View.MeasureSpec.EXACTLY));
        content.layout(0, 0, WIDTH, HEIGHT);
        // The layout the type asked for lands after the first pass (posted chrome); lay out again.
        content.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(HEIGHT, View.MeasureSpec.EXACTLY));
        content.layout(0, 0, WIDTH, HEIGHT);
        Bitmap shot = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(shot);
        canvas.drawColor(0xFF20242C);
        content.draw(canvas);
        return shot;
    }

    private static List<LauncherAppEntry> apps(int count) {
        List<LauncherAppEntry> result = new ArrayList<>();
        for (int i = 0; i < count; i++) result.add(new LauncherAppEntry(
            new AppRef(String.format("pkg.%03d", i), "Main"),
            String.format("%c app %02d", (char) ('A' + i % 26), i), null));
        return result;
    }
}
