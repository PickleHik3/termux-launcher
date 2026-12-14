package com.termux.app.launcher.widget.builtin;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Build;
import android.util.DisplayMetrics;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.testing.ReportRenders;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Pictures of the Notifications widget, design N1, for a person to look at (run with
 * {@code -Preports.renders}; they land in {@code build/reports/notifications-list}): the 2x3
 * card with four rows, one with a count badge, one right-to-left message and one long sender; a
 * row part-way through a swipe each way; 2x2, 4x2 and 2x1; in dark and light, and at font
 * scale 1.3.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class NotificationsListReportTest {
    private static final float DENSITY = 2.625f;
    private static final float MARGIN_DP = 12f;

    private static final BuiltinWidgetServices.Host HOST = new BuiltinWidgetServices.Host() {
        @Override public void requestCalendarPermission() { }
        @Override public boolean openCommandWindow(@NonNull List<String> command, String title) {
            return false;
        }
        @Override public android.graphics.Typeface monoTypeface() { return null; }
    };

    private Context context;

    @Before public void setUp() {
        context = RuntimeEnvironment.getApplication();
        applyDensity();
    }

    /** The density of every picture; setting the font scale resets it, so it is set again after. */
    private void applyDensity() {
        DisplayMetrics metrics = context.getResources().getDisplayMetrics();
        metrics.density = DENSITY;
        metrics.scaledDensity = DENSITY;
        metrics.densityDpi = 420;
    }

    @After public void resetFontScale() { RuntimeEnvironment.setFontScale(1f); }

    private static NotificationsWidgetData.Item item(String key, String pkg, String app, String who,
                                                     String text, int minutesAgo, int tile,
                                                     boolean reply) {
        return new NotificationsWidgetData.Item(key, pkg, app, who, text,
            System.currentTimeMillis() - minutesAgo * 60_000L, WidgetIcons.MESSAGE, tile, true, reply);
    }

    /** The design's list: Ahmed with four unread, an Arabic message, Yunus, and a long mail sender. */
    private static NotificationsWidgetData.Snapshot design() {
        List<NotificationsWidgetData.Item> items = new ArrayList<>(Arrays.asList(
            item("1", "wa", "WhatsApp", "Ahmed", "Perfect", 2, 0xFF1F9D55, true),
            item("2", "wa", "WhatsApp", "Ahmed", "See you there", 3, 0xFF1F9D55, true),
            item("3", "wa", "WhatsApp", "Ahmed", "Call me", 4, 0xFF1F9D55, true),
            item("4", "wa", "WhatsApp", "Ahmed", "Hello", 5, 0xFF1F9D55, true),
            item("5", "wa", "WhatsApp", "Abdulrahman", "بإذن الله · الحين راح نبل…", 9, 0xFF1F9D55, true),
            item("6", "wa", "WhatsApp", "Yunus", "Points to discuss with the team before the meeting",
                24, 0xFF1F9D55, true)));
        // The mail is not a person's message, so it comes after the people.
        items.add(new NotificationsWidgetData.Item("7", "mail", "Gmail", "Request for Quotations",
            "Re: E-Resources · [first line of the email]",
            System.currentTimeMillis() - 60 * 60_000L, WidgetIcons.MESSAGE, 0xFF1C64C8, false, false));
        return new NotificationsWidgetData.Snapshot(items, 2);
    }

    @NonNull private BuiltinWidgetView card(int columns, int rows, int widthDp, int heightDp,
                                            boolean dark, @Nullable float[] swipe) {
        BuiltinWidgetServices services = new BuiltinWidgetServices(context, HOST);
        BuiltinWidgetStyle light = BuiltinWidgetStyle.resolve(context,
            BuiltinWidgetStyle.Numerals.values()[0], false, null);
        BuiltinWidgetStyle style = dark ? light.onInk(true) : light;
        BuiltinWidgetView view = BuiltinWidgetFactory.create(context,
            BuiltinWidgetKind.NOTIFICATIONS, services, style);
        view.setPreview(true);
        view.setCells(columns, rows);
        view.bind(null);
        int w = Math.round(widthDp * DENSITY), h = Math.round(heightDp * DENSITY);
        // Attached, so the card's posted overlay pass (the rows, the pill) runs.
        android.app.Activity activity = org.robolectric.Robolectric.buildActivity(
            android.app.Activity.class).setup().get();
        activity.addContentView(view, new ViewGroup.LayoutParams(w, h));
        layOut(view, w, h);
        ((NotificationsWidgetView) view).showForReport(design());
        layOut(view, w, h);
        ShadowLooper.idleMainLooper();
        layOut(view, w, h);
        ShadowLooper.idleMainLooper();
        layOut(view, w, h);
        if (swipe != null) {
            List<View> found = new ArrayList<>();
            collect(view, "RowLayer", found);
            assertTrue("rows are drawn", found.size() > (int) swipe[0]);
            ((NotificationsWidgetView.RowLayer) found.get((int) swipe[0])).previewDrag(swipe[1]);
        }
        services.destroy();
        return view;
    }

    private static int rowCount(@NonNull View card) {
        List<View> found = new ArrayList<>();
        collect(card, "RowLayer", found);
        return found.size();
    }

    private static void layOut(@NonNull View view, int w, int h) {
        view.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, w, h);
    }

    private static void collect(@NonNull ViewGroup parent, @NonNull String simpleName,
                                @NonNull List<View> out) {
        for (int i = 0; i < parent.getChildCount(); i++) {
            View child = parent.getChildAt(i);
            if (child.getClass().getSimpleName().equals(simpleName)) out.add(child);
            if (child instanceof ViewGroup) collect((ViewGroup) child, simpleName, out);
        }
    }

    private static void collect(@NonNull View root, @NonNull String simpleName, @NonNull List<View> out) {
        if (root instanceof ViewGroup) collect((ViewGroup) root, simpleName, out);
    }

    private void render(@NonNull String name, @NonNull BuiltinWidgetView view, boolean dark)
            throws IOException {
        int margin = Math.round(MARGIN_DP * DENSITY);
        Bitmap bitmap = Bitmap.createBitmap(view.getWidth() + 2 * margin,
            view.getHeight() + 2 * margin, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.drawColor(dark ? 0xFF1A0F0B : 0xFFEFE6E1);
        canvas.translate(margin, margin);
        view.draw(canvas);
        // The pictures are for a person to look at: written only with -Preports.renders.
        if (!Boolean.getBoolean("reports.renders")) return;
        File dir = new File("build/reports/notifications-list");
        assertTrue(dir.isDirectory() || dir.mkdirs());
        File png = new File(dir, name + (dark ? "-dark" : "-light") + ".png");
        try (FileOutputStream out = new FileOutputStream(png)) {
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out));
        }
        assertNotNull(png);
        System.out.println("notifications-list render: " + png.getAbsolutePath());
    }

    @Test public void picturesOfTheIconLedList() throws IOException {
        ReportRenders.assumeRequested();
        for (boolean dark : new boolean[] { true, false }) {
            render("1-card-2x3", card(2, 3, 178, 314, dark, null), dark);
            render("2-swipe-to-reply", card(2, 3, 178, 314, dark, new float[] { 1f, 50f }), dark);
            render("3-swipe-to-dismiss", card(2, 3, 178, 314, dark, new float[] { 1f, -50f }), dark);
            render("4-card-2x2", card(2, 2, 184, 192, dark, null), dark);
            render("5-card-4x2", card(4, 2, 376, 192, dark, null), dark);
            render("6-card-2x1", card(2, 1, 184, 92, dark, null), dark);
        }
        int normal = rowCount(card(2, 3, 178, 314, true, null));
        RuntimeEnvironment.setFontScale(1.3f);
        applyDensity();
        for (boolean dark : new boolean[] { true, false }) {
            BuiltinWidgetView large = card(2, 3, 178, 314, dark, null);
            render("7-card-2x3-font-1.3", large, dark);
            assertTrue("fewer rows at 1.3: " + rowCount(large) + " against " + normal,
                rowCount(large) < normal);
        }
    }
}
