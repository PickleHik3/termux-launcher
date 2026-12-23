package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Build;
import android.view.View;

import androidx.annotation.NonNull;

import com.termux.app.controlbar.dock.DockBlock;
import com.termux.app.controlbar.dock.DockItem;
import com.termux.app.controlbar.dock.DockLayout;
import com.termux.app.controlbar.dock.DockTestHomes;
import com.termux.app.controlbar.dock.DockRow;
import com.termux.app.statusbar.SystemStatsController;
import com.termux.app.statusbar.WeatherController;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;

/**
 * The sized Dock items at each step of the size table (spec dock-items-by-size-2026-12-09): each
 * stands in its own cells and lines, and a contact sheet of them is written for a look
 * (build/reports/dock-sized-items, with -Dreports.renders=true).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w411dp-h891dp-xhdpi")
public class DockSizedItemsRenderTest {

    private static final int WIDTH = 822;
    private static final int[][] SIZES = {{1, 1}, {2, 1}, {4, 1}, {5, 1}, {6, 1}, {1, 2}, {2, 2}, {4, 2}, {5, 2}, {5, 3}};
    private static final DockBlock[] BLOCKS = {DockBlock.WEATHER, DockBlock.CPU, DockBlock.MEMORY, DockBlock.BATTERY};

    private Activity activity;
    private ControlBarView view;

    @Before public void setUp() {
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        view = new ControlBarView(activity, new ControlBarView.Listener() {
            @Override public void onMark(int index) {}
            @Override public void onTool(@NonNull ControlBarTool tool) {}
            @Override public void onPinnedApp(int index) {}
            @Override public void onPinnedAppHeld(int index, @NonNull android.graphics.Rect cell) {}
            @Override public void onDockAct(@NonNull com.termux.app.controlbar.dock.DockAct act, boolean hold) {}
            @Override public boolean onAzRaise(float downRawX) { return true; }
            @Override public void onAzTrack(float rawX, float rawY) {}
            @Override public void onAzRelease(float rawX, float rawY) {}
            @Override public int placeFirst() { return 0; }
            @Override public int placeLast() { return 4; }
            @Override public boolean onPlaceLevel(int level) { return true; }
            @Override public boolean onQuickReplyClaims(java.util.Set<String> dotted, String start) { return false; }
            @Override public boolean onQuickReplyOpen(java.util.Set<String> dotted, String start) { return false; }
        });
    }

    /** {@code block} alone in a row {@code lines} tall, {@code cells} wide from the first cell, laid out. */
    private StatusItemCells.Cell show(@NonNull DockBlock block, int cells, int lines) {
        List<DockRow> rows = new ArrayList<>();
        rows.add(new DockRow(Collections.singletonList(Collections.singletonList(
            DockItem.block(block, 0, cells * (DockLayout.UNITS / 10)).withHeight(lines))), DockRow.Show.KEYBOARD_DOWN, true, lines));
        rows.add(DockTestHomes.home(true, false, false).rows().get(1));
        ControlBarRows bar = ControlBarRows.of(ControlBarFront.home(3, 0));
        view.setButtonRows(DockButtonRows.of(DockLayout.of(rows),
            ControlBarPlacement.Place.of(bar.home)));
        view.setRows(bar);
        float dp = view.layoutDp(false);
        int height = Float.isNaN(dp) ? Math.round(ControlBarPlacement.HOME_HEIGHT_DP * 2) : Math.round(dp * 2);
        view.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, WIDTH, height);
        for (int i = 0; i < view.mStatusItems.count(); i++) {
            if (view.mStatusItems.get(i).block == block) return view.mStatusItems.get(i);
        }
        return null;
    }

    private void feed() {
        ReadingGlyphs glyphs = new ReadingGlyphs();
        glyphs.update(38, 61, 87, false, "24°");
        glyphs.updateExtras(33, new com.termux.app.statusbar.TopPaneMediaState("pkg", "A song", "An artist", "Player", null, 0L, 0L, true));
        glyphs.setSky(com.termux.app.statusbar.WeatherIcons.forCode(0, true));
        view.setReadingGlyphs(glyphs);
        ReadingDetails details = new ReadingDetails();
        SystemStatsController.Stats stats = new SystemStatsController.Stats();
        stats.memTotalKb = 8L * 1024 * 1024;
        stats.memUsedKb = 5L * 1024 * 1024;
        long now = 0;
        int[] load = {20, 35, 30, 52, 44, 38, 60, 41, 33, 38, 47, 55, 39, 28, 38};
        for (int value : load) {
            stats.cpuPercent = value;
            details.onStats(stats, now += 1500);
        }
        details.onBattery(87, 312, false, false);
        view.setReadingDetails(details);
        WeatherController.Weather weather = new WeatherController.Weather();
        weather.valid = true;
        weather.currentC = 24;
        // Partly cloudy: a condition long enough to show the words shrinking to their room.
        weather.currentCode = 2;
        weather.daily.add(new WeatherController.Daily("2026-12-09", 27, 18, 0));
        int[] codes = {0, 1, 2, 3, 61, 0};
        for (int h = 14; h < 20; h++) {
            weather.hourly.add(new WeatherController.Hourly(String.format("2026-12-09T%02d:00", h), 24 - (h - 14),
                codes[h - 14], true, 0));
        }
        Calendar at = Calendar.getInstance();
        at.clear();
        at.set(2026, Calendar.DECEMBER, 9, 13, 40);
        view.setDockWeather(DockWeather.of(view.getContext(), weather, false, at));
    }

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test public void picturesOfTheSizes() throws java.io.IOException {
        com.termux.app.testing.ReportRenders.assumeRequested();
        feed();
        int pad = 16;
        int columnWidth = WIDTH / 2 + pad;
        int rowHeight = 3 * 2 * 48 + 40;
        Bitmap sheet = Bitmap.createBitmap(columnWidth * SIZES.length / 2 + pad, rowHeight * BLOCKS.length * 2 + pad,
            Bitmap.Config.ARGB_8888);
        Canvas out = new Canvas(sheet);
        out.drawColor(0xFF101418);
        Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
        label.setColor(0xFFB0B8C0);
        label.setTextSize(22);
        for (int b = 0; b < BLOCKS.length; b++) {
            for (int s = 0; s < SIZES.length; s++) {
                StatusItemCells.Cell cell = show(BLOCKS[b], SIZES[s][0], SIZES[s][1]);
                if (cell == null) continue;
                Bitmap shot = Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888);
                Canvas canvas = new Canvas(shot);
                canvas.drawColor(0xFF20242C);
                view.draw(canvas);
                RectF r = cell.rect;
                int x = pad + (s % (SIZES.length / 2)) * columnWidth;
                int y = pad + (b * 2 + s / (SIZES.length / 2)) * rowHeight;
                out.drawText(BLOCKS[b].id() + " " + SIZES[s][0] + "×" + SIZES[s][1], x, y + 22, label);
                android.graphics.Rect from = new android.graphics.Rect(Math.round(r.left), Math.round(r.top),
                    Math.round(r.right), Math.round(r.bottom));
                out.drawBitmap(shot, from, new RectF(x, y + 32, x + from.width(), y + 32 + from.height()), null);
                Paint frame = new Paint();
                frame.setStyle(Paint.Style.STROKE);
                frame.setColor(0x40FFFFFF);
                out.drawRect(x, y + 32, x + from.width(), y + 32 + from.height(), frame);
            }
        }
        File dir = new File("build/reports/dock-sized-items");
        assertTrue(dir.isDirectory() || dir.mkdirs());
        try (FileOutputStream stream = new FileOutputStream(new File(dir, "sizes.png"))) {
            sheet.compress(Bitmap.CompressFormat.PNG, 100, stream);
        }
    }

    /** What plays in the pictures and the taps: a cover, a title and an artist, a quarter through. */
    private com.termux.app.statusbar.TopPaneMediaState playing(boolean playing) {
        Bitmap cover = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(cover);
        Paint p = new Paint();
        p.setShader(new android.graphics.LinearGradient(0, 0, 64, 64, 0xFFE0703A, 0xFF5A2A8A,
            android.graphics.Shader.TileMode.CLAMP));
        c.drawRect(0, 0, 64, 64, p);
        return new com.termux.app.statusbar.TopPaneMediaState("pkg", "Teardrop", "Massive Attack", "Player", cover,
            60_000L, 240_000L, playing, android.os.SystemClock.elapsedRealtime(), 1, "id", true);
    }

    private void feedMedia(boolean playing) {
        feed();
        com.termux.app.statusbar.TopPaneMediaState state = playing(playing);
        // The cover comes from the feed, as it does on a phone.
        com.termux.app.statusbar.TopPaneFeed.setListenerConnected(true);
        com.termux.app.statusbar.TopPaneFeed.setMedia(state);
        ReadingGlyphs glyphs = new ReadingGlyphs();
        glyphs.update(38, 61, 87, false, "24°");
        glyphs.updateExtras(33, state);
        view.setReadingGlyphs(glyphs);
    }

    @org.junit.After public void dropTheFeed() {
        com.termux.app.statusbar.TopPaneFeed.setMedia(null);
        com.termux.app.statusbar.TopPaneFeed.setListenerConnected(false);
    }

    /**
     * The weather's words stand whole from four cells: the line and the taller forms shrink them to
     * their room instead of cutting them ("Partly clou…" at 40% wide, 2026-12-12).
     */
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test public void theWeathersWordsShrinkToTheirRoomWhole() {
        int[][] sizes = {{4, 1}, {5, 1}, {6, 1}, {4, 2}, {5, 2}, {5, 3}};
        for (int[] size : sizes) {
            feed();
            show(DockBlock.WEATHER, size[0], size[1]);
            Words canvas = new Words(Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888));
            view.draw(canvas);
            String drawn = String.join(" | ", canvas.texts);
            assertTrue(size[0] + "x" + size[1] + ": " + drawn, drawn.contains("Partly cloudy"));
            assertTrue("the high and low with it, " + size[0] + "x" + size[1] + ": " + drawn,
                drawn.contains("27\u00b0 / 18\u00b0"));
            for (String text : canvas.texts) {
                org.junit.Assert.assertFalse(size[0] + "x" + size[1] + " cut: " + drawn, text.endsWith("\u2026"));
            }
        }
    }

    /** A narrow clock stood with both ends cut off (":40 P" down the side Dock): it drops the AM or PM instead. */
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test public void aNarrowClockKeepsItsFigures() {
        org.robolectric.shadows.ShadowSettings.set24HourTimeFormat(false);
        String written = new StatusClock(view).text();
        StatusItemCells.Cell cell = show(DockBlock.CLOCK, 1, 1);
        Words canvas = new Words(Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888));
        view.draw(canvas);
        String figures = StatusClock.figures(written);
        assertTrue(cell.drawn.width() + " px: " + canvas.texts, canvas.texts.contains(figures));
        org.junit.Assert.assertNotEquals("the phone writes a half of the day", written, figures);
    }

    /** A canvas that keeps the words drawn on it. */
    private static final class Words extends Canvas {
        final List<String> texts = new ArrayList<>();

        Words(@NonNull Bitmap bitmap) {
            super(bitmap);
        }

        @Override public void drawText(@NonNull String text, float x, float y, @NonNull Paint paint) {
            texts.add(text);
            super.drawText(text, x, y, paint);
        }

        @Override public void drawText(@NonNull char[] text, int index, int count, float x, float y, @NonNull Paint paint) {
            texts.add(new String(text, index, count));
            super.drawText(text, index, count, x, y, paint);
        }

        @Override public void drawText(@NonNull String text, int start, int end, float x, float y, @NonNull Paint paint) {
            texts.add(text.substring(start, end));
            super.drawText(text, start, end, x, y, paint);
        }
    }

    /** The cover is a tile-sized copy, let go when nothing plays and when the bar leaves the pane. */
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test public void theCoverIsLetGo() {
        feedMedia(true);
        show(DockBlock.MEDIA, 2, 2);
        Canvas canvas = new Canvas(Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888));
        view.draw(canvas);
        assertTrue("drawn from a copy", view.readingDrawerForTest().holdsCover());
        ReadingGlyphs none = new ReadingGlyphs();
        none.update(38, 61, 87, false, "24°");
        view.setReadingGlyphs(none);
        view.draw(canvas);
        org.junit.Assert.assertFalse("nothing plays", view.readingDrawerForTest().holdsCover());
        feedMedia(true);
        show(DockBlock.MEDIA, 2, 2);
        view.draw(canvas);
        assertTrue(view.readingDrawerForTest().holdsCover());
        view.readingDrawerForTest().releaseCover();
        org.junit.Assert.assertFalse(view.readingDrawerForTest().holdsCover());
    }

    /** The glyphs keep what plays without its cover: the feed holds the picture. */
    @Test public void theGlyphsHoldNoCover() {
        ReadingGlyphs glyphs = new ReadingGlyphs();
        com.termux.app.statusbar.TopPaneMediaState a = playing(true);
        glyphs.updateExtras(33, a);
        org.junit.Assert.assertNotNull(glyphs.mediaState());
        org.junit.Assert.assertNull(glyphs.mediaState().art);
        com.termux.app.statusbar.TopPaneMediaState restamped = new com.termux.app.statusbar.TopPaneMediaState(
            a.packageName, a.title, a.artist, a.appLabel, a.art, a.positionMs, a.durationMs, a.playing,
            a.positionUpdatedAtElapsedMs + 5L, a.sessionKey, a.mediaId, a.canSeek);
        org.junit.Assert.assertFalse("a report that only restamps its time draws nothing new",
            glyphs.updateExtras(33, restamped));
        org.junit.Assert.assertTrue("a pause draws anew", glyphs.updateExtras(33, a.withPlaying(false)));
    }

    /** A tap on a Now playing button runs it; anywhere else in the item plays or pauses. */
    @Test public void nowPlayingsButtonsAct() {
        java.util.List<String> acts = new java.util.ArrayList<>();
        com.termux.app.statusbar.TopPaneFeed.setControls(new com.termux.app.statusbar.TopPaneFeed.Controls() {
            @Override public boolean skipPrevious() { acts.add("previous"); return true; }
            @Override public boolean togglePlayPause(boolean play) { acts.add(play ? "play" : "pause"); return true; }
            @Override public boolean skipNext() { acts.add("next"); return true; }
            @Override public boolean dismissPinned(@NonNull String key, boolean clear) { return false; }
            @Override public boolean openPinned(@NonNull String key) { return false; }
            @Override public void refreshPinned() {}
            @Override public void resyncMedia() {}
        });
        try {
            feedMedia(true);
            StatusItemCells.Cell cell = show(DockBlock.MEDIA, 5, 1);
            org.junit.Assert.assertNotNull(cell);
            float density = activity.getResources().getDisplayMetrics().density;
            // Where the drawer puts the buttons: its own answer, read through the tap.
            float y = cell.rect.centerY();
            tap(cell.rect.right - 3f * density - 4f, y);
            tap(cell.rect.left + 10f, y);
            assertEquals(java.util.Arrays.asList("next", "pause"), acts);
        } finally {
            com.termux.app.statusbar.TopPaneFeed.setControls(null);
        }
    }

    private void tap(float x, float y) {
        long now = android.os.SystemClock.uptimeMillis();
        view.dispatchTouchEvent(android.view.MotionEvent.obtain(now, now, android.view.MotionEvent.ACTION_DOWN, x, y, 0));
        view.dispatchTouchEvent(android.view.MotionEvent.obtain(now, now + 40, android.view.MotionEvent.ACTION_UP, x, y, 0));
    }

    /** Now playing at each of its sizes, playing and paused: a sheet for a look. */
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test public void picturesOfNowPlaying() throws java.io.IOException {
        com.termux.app.testing.ReportRenders.assumeRequested();
        int pad = 16;
        int columnWidth = WIDTH * 6 / 8 + pad;
        int rowHeight = 3 * 48 * 2 + 40;
        Bitmap sheet = Bitmap.createBitmap(columnWidth * 4 + pad, rowHeight * 3 + pad, Bitmap.Config.ARGB_8888);
        Canvas out = new Canvas(sheet);
        out.drawColor(0xFF101418);
        Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
        label.setColor(0xFFB0B8C0);
        label.setTextSize(22);
        // Playing at every size, then paused and nothing playing where they look different.
        int[][] shots = {{0, 2, 1}, {0, 3, 1}, {0, 5, 1}, {0, 2, 2}, {0, 3, 2}, {0, 5, 2}, {0, 6, 3},
            {1, 5, 1}, {1, 2, 2}, {1, 6, 3}, {2, 5, 1}, {2, 5, 2}};
        for (int n = 0; n < shots.length; n++) {
            int state = shots[n][0];
            if (state == 2) {
                feed();
                ReadingGlyphs none = new ReadingGlyphs();
                none.update(38, 61, 87, false, "24°");
                view.setReadingGlyphs(none);
            } else {
                feedMedia(state == 0);
            }
            StatusItemCells.Cell cell = show(DockBlock.MEDIA, shots[n][1], shots[n][2]);
            if (cell == null) continue;
            Bitmap shot = Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(shot);
            canvas.drawColor(0xFF20242C);
            view.draw(canvas);
            RectF r = cell.rect;
            int x = pad + (n % 4) * columnWidth;
            int y = pad + (n / 4) * rowHeight;
            out.drawText((state == 0 ? "playing " : state == 1 ? "paused " : "nothing ") + shots[n][1] + "×"
                + shots[n][2], x, y + 22, label);
            android.graphics.Rect from = new android.graphics.Rect(Math.round(r.left), Math.round(r.top),
                Math.round(r.right), Math.round(r.bottom));
            out.drawBitmap(shot, from, new RectF(x, y + 32, x + from.width(), y + 32 + from.height()), null);
        }
        File dir = new File("build/reports/dock-sized-items");
        assertTrue(dir.isDirectory() || dir.mkdirs());
        try (FileOutputStream stream = new FileOutputStream(new File(dir, "now-playing.png"))) {
            sheet.compress(Bitmap.CompressFormat.PNG, 100, stream);
        }
    }

    /** Five notifications from three apps, newest first, each app's icon a coloured square. */
    private DockNotes notes() {
        java.util.List<com.termux.app.launcher.widget.builtin.NotificationsWidgetData.Item> items = new java.util.ArrayList<>();
        String[][] rows = {{"k1", "chat", "Chat", "Sara", "on my way"}, {"k2", "mail", "Mail", "Billing", "Invoice 4471"},
            {"k3", "team", "Team", "#general", "build passed"}, {"k4", "chat", "Chat", "Omar", "see you at 6"},
            {"k5", "news", "News", "", "Morning brief"}};
        for (int i = 0; i < rows.length; i++) {
            items.add(new com.termux.app.launcher.widget.builtin.NotificationsWidgetData.Item(rows[i][0], rows[i][1],
                rows[i][2], rows[i][3], rows[i][4], 1000L - i, null, 0));
        }
        java.util.Map<String, android.graphics.drawable.Drawable> icons = new java.util.HashMap<>();
        int[] colours = {0xFF25D366, 0xFFEA4335, 0xFF5865F2, 0xFFF4B400};
        String[] apps = {"chat", "mail", "team", "news"};
        for (int i = 0; i < apps.length; i++) {
            android.graphics.drawable.GradientDrawable icon = new android.graphics.drawable.GradientDrawable();
            icon.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            icon.setColor(colours[i]);
            icons.put(apps[i], icon);
        }
        return new DockNotes(items, icons);
    }

    /** A line of a sized Notifications item opens its notification; anywhere else opens the notifications. */
    @Test public void aNotificationsLineOpensItsNotification() {
        java.util.List<String> opened = new java.util.ArrayList<>();
        view = new ControlBarView(activity, new ControlBarView.Listener() {
            @Override public void onMark(int index) {}
            @Override public void onTool(@NonNull ControlBarTool tool) {}
            @Override public void onPinnedApp(int index) {}
            @Override public void onNotifications(String key) { opened.add(String.valueOf(key)); }
        });
        feed();
        view.setDockNotes(notes());
        StatusItemCells.Cell cell = show(DockBlock.NOTIFICATIONS, 5, 3);
        org.junit.Assert.assertNotNull(cell);
        // The list's rows are tight and start at the top: the first and the third by their own height.
        float row = DockNotesLayout.ROW_DP * activity.getResources().getDisplayMetrics().density;
        float rows = (float) Math.floor((cell.rect.height() - 2f * DockNotesLayout.PAD_DP
            * activity.getResources().getDisplayMetrics().density) / row);
        float top = cell.rect.top + (cell.rect.height() - rows * row) / 2f;
        tap(cell.rect.left + cell.rect.width() / 2f, top + row * 0.5f);
        tap(cell.rect.left + cell.rect.width() / 2f, top + row * 2.5f);
        view.setDockNotes(DockNotes.EMPTY);
        tap(cell.rect.left + cell.rect.width() / 2f, top + row * 0.5f);
        assertEquals(java.util.Arrays.asList("k1", "k3", "null"), opened);
    }

    /** The Notifications item at its sizes, and the place chip as a row and a column: a sheet for a look. */
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test public void picturesOfNotificationsAndPlaces() throws java.io.IOException {
        com.termux.app.testing.ReportRenders.assumeRequested();
        int pad = 16;
        int columnWidth = WIDTH * 6 / 8 + pad;
        int rowHeight = 4 * 48 * 2 + 40;
        Object[][] shots = {{DockBlock.NOTIFICATIONS, 1, 1}, {DockBlock.NOTIFICATIONS, 2, 1}, {DockBlock.NOTIFICATIONS, 4, 1},
            {DockBlock.NOTIFICATIONS, 4, 2}, {DockBlock.NOTIFICATIONS, 5, 3}, {DockBlock.PLACE, 1, 1},
            {DockBlock.PLACE, 2, 1}, {DockBlock.PLACE, 5, 1}, {DockBlock.PLACE, 1, 2}, {DockBlock.PLACE, 1, 3}};
        Bitmap sheet = Bitmap.createBitmap(columnWidth * 4 + pad, rowHeight * 3 + pad, Bitmap.Config.ARGB_8888);
        Canvas out = new Canvas(sheet);
        out.drawColor(0xFF101418);
        Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
        label.setColor(0xFFB0B8C0);
        label.setTextSize(22);
        for (int n = 0; n < shots.length; n++) {
            DockBlock block = (DockBlock) shots[n][0];
            int cells = (Integer) shots[n][1];
            int lines = (Integer) shots[n][2];
            feed();
            view.setDockNotes(notes());
            android.graphics.RectF r = block == DockBlock.PLACE ? placeRect(cells, lines) : show(block, cells, lines).rect;
            if (r == null) continue;
            Bitmap shot = Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(shot);
            canvas.drawColor(0xFF20242C);
            view.draw(canvas);
            int x = pad + (n % 4) * columnWidth;
            int y = pad + (n / 4) * rowHeight;
            out.drawText((block == DockBlock.PLACE ? "places " : "notifications ") + cells + "×" + lines, x, y + 22, label);
            android.graphics.Rect from = new android.graphics.Rect(Math.round(r.left), Math.round(r.top),
                Math.round(r.right), Math.round(r.bottom));
            out.drawBitmap(shot, from, new RectF(x, y + 32, x + from.width(), y + 32 + from.height()), null);
        }
        File dir = new File("build/reports/dock-sized-items");
        assertTrue(dir.isDirectory() || dir.mkdirs());
        try (FileOutputStream stream = new FileOutputStream(new File(dir, "notifications-places.png"))) {
            sheet.compress(Bitmap.CompressFormat.PNG, 100, stream);
        }
    }

    /** The place chip alone in a row {@code lines} tall and {@code cells} wide, laid out: the rectangle it is drawn in. */
    private RectF placeRect(int cells, int lines) {
        List<DockRow> rows = new ArrayList<>();
        rows.add(new DockRow(Collections.singletonList(Collections.singletonList(
            DockItem.block(DockBlock.PLACE, 0, cells * (DockLayout.UNITS / 10)).withHeight(lines))), DockRow.Show.KEYBOARD_DOWN, true, lines));
        rows.add(DockTestHomes.home(true, false, false).rows().get(1));
        ControlBarRows bar = ControlBarRows.of(ControlBarFront.home(3, 0));
        view.setButtonRows(DockButtonRows.of(DockLayout.of(rows),
            ControlBarPlacement.Place.of(bar.home)));
        view.setRows(bar);
        float dp = view.layoutDp(false);
        int height = Float.isNaN(dp) ? Math.round(ControlBarPlacement.HOME_HEIGHT_DP * 2) : Math.round(dp * 2);
        view.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, WIDTH, height);
        return view.reelRectForTest();
    }

    private static final int[][] FIT_SIZES = {{1, 1}, {2, 1}, {4, 1}, {2, 2}, {4, 2}, {6, 3}};

    /**
     * A redraw for a new ink (a page crossing's step, a glide, a press) measures no word again:
     * every status item keeps its fit with what it was fitted from (spec redraw-work, 2026-12-12).
     */
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test public void aRedrawForANewInkMeasuresNoWordAgain() {
        feedMedia(true);
        view.setInks(0xFFFFFFFF, 0xFF4488FF);
        StringBuilder measured = new StringBuilder();
        for (DockBlock block : DockBlock.values()) {
            if (!StatusItemCells.holds(block)) continue;
            for (int[] size : FIT_SIZES) {
                if (show(block, size[0], size[1]) == null) continue;
                Canvas canvas = new Canvas(Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888));
                view.draw(canvas);
                int before = view.readingDrawerForTest().measuresForTest();
                view.setInk(0xFF101010);
                view.draw(canvas);
                view.setInk(0xFFFFFFFF);
                int again = view.readingDrawerForTest().measuresForTest() - before;
                if (again > 0) measured.append(block).append(' ').append(size[0]).append('x').append(size[1])
                    .append(": ").append(again).append('\n');
            }
        }
        assertEquals("measured again on a new ink:\n" + measured, "", measured.toString());
    }

    /** A page crossing blends the bar's ink every frame: the clock's face keeps its drawer, and one landing remakes it once. */
    @Test public void aCrossingKeepsTheClockFacesDrawer() {
        view.setInks(0xFFFFFFFF, 0xFF4488FF);
        view.setClockFace("slab");
        show(DockBlock.CLOCK, 4, 2);
        Canvas canvas = new Canvas(Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888));
        view.draw(canvas);
        DockClockArt art = view.clockArtForTest();
        org.junit.Assert.assertNotNull(art);
        Object drawer = art.drawerForTest();
        org.junit.Assert.assertNotNull("the face was drawn", drawer);
        for (int i = 1; i <= 20; i++) {
            view.setInk(androidx.core.graphics.ColorUtils.blendARGB(0xFFFFFFFF, 0xFF101010, i / 20f));
            view.draw(canvas);
            org.junit.Assert.assertSame("frame " + i + " kept the drawer", drawer, art.drawerForTest());
        }
        view.setInks(0xFF101010, 0xFF4488FF);
        view.draw(canvas);
        org.junit.Assert.assertNotSame("the landing's ink remakes it", drawer, art.drawerForTest());
    }

    private static final int[][] CLOCK_SIZES = {{2, 1}, {4, 1}, {2, 2}, {4, 2}, {5, 3}};

    /** The clock at each of its sizes in every face, Classic: a sheet for a look. */
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test public void picturesOfTheClock() throws java.io.IOException {
        com.termux.app.testing.ReportRenders.assumeRequested();
        java.util.List<String> faces = com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants
            .TERMUX_APP.TRMX_DOCK_CLOCK_FACES;
        int pad = 16;
        int columnWidth = WIDTH * 5 / 8 + pad;
        int rowHeight = 3 * 48 * 2 + 40;
        Bitmap sheet = Bitmap.createBitmap(columnWidth * CLOCK_SIZES.length + pad, rowHeight * faces.size() + pad,
            Bitmap.Config.ARGB_8888);
        Canvas out = new Canvas(sheet);
        out.drawColor(0xFF101418);
        Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
        label.setColor(0xFFB0B8C0);
        label.setTextSize(22);
        for (int f = 0; f < faces.size(); f++) {
            view.setClockFace(faces.get(f));
            for (int s = 0; s < CLOCK_SIZES.length; s++) {
                StatusItemCells.Cell cell = show(DockBlock.CLOCK, CLOCK_SIZES[s][0], CLOCK_SIZES[s][1]);
                if (cell == null) continue;
                Bitmap shot = Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888);
                Canvas canvas = new Canvas(shot);
                canvas.drawColor(0xFF20242C);
                view.draw(canvas);
                RectF r = cell.rect;
                int x = pad + s * columnWidth;
                int y = pad + f * rowHeight;
                out.drawText(faces.get(f) + " " + CLOCK_SIZES[s][0] + "×" + CLOCK_SIZES[s][1], x, y + 22, label);
                android.graphics.Rect from = new android.graphics.Rect(Math.round(r.left), Math.round(r.top),
                    Math.round(r.right), Math.round(r.bottom));
                out.drawBitmap(shot, from, new RectF(x, y + 32, x + from.width(), y + 32 + from.height()), null);
            }
        }
        File dir = new File("build/reports/dock-sized-items");
        assertTrue(dir.isDirectory() || dir.mkdirs());
        try (FileOutputStream stream = new FileOutputStream(new File(dir, "clock.png"))) {
            sheet.compress(Bitmap.CompressFormat.PNG, 100, stream);
        }
    }

    /** While nothing plays Now playing draws nothing in the Dock; the Layout board keeps its note, so the item can be found. */
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test public void anIdleNowPlayingShowsItsNoteOnlyOnTheBoard() {
        view.setInks(0xFFFFFFFF, 0xFF4488FF);
        view.setReadingGlyphs(new ReadingGlyphs());
        for (int[] size : new int[][] {{2, 1}, {5, 1}, {4, 2}}) {
            view.setStaged(false, null);
            assertEquals(size[0] + "x" + size[1] + " in the Dock", 0, inked(show(DockBlock.MEDIA, size[0], size[1])));
            view.setStaged(true, ControlBarRows.of(ControlBarFront.home(3, 0)));
            assertTrue(size[0] + "x" + size[1] + " on the board", inked(show(DockBlock.MEDIA, size[0], size[1])) > 0);
        }
        view.setStaged(false, null);
    }

    /** How many pixels the view draws inside {@code cell} on a clear ground. */
    private int inked(StatusItemCells.Cell cell) {
        org.junit.Assert.assertNotNull(cell);
        Bitmap shot = Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888);
        view.draw(new Canvas(shot));
        int count = 0;
        // Inside the cell's edges: the row's own plate is not the item's drawing.
        for (int y = Math.round(cell.rect.top) + 6; y < Math.round(cell.rect.bottom) - 6; y++) {
            for (int x = Math.round(cell.rect.left) + 6; x < Math.round(cell.rect.right) - 6; x++) {
                if ((shot.getPixel(x, y) & 0xFFFFFF) > 0xD0D0D0 && android.graphics.Color.alpha(shot.getPixel(x, y)) > 40) count++;
            }
        }
        return count;
    }
}
