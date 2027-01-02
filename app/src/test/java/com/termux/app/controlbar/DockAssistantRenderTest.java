package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.ContextThemeWrapper;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;

import com.termux.R;
import com.termux.app.assistant.cursor.BubbleSign;
import com.termux.app.controlbar.DockAssistant.State;
import com.termux.app.controlbar.dock.model.ControlBarTool;
import com.termux.app.controlbar.dock.model.DockBlock;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;

/** Pictures of the Assistant's widget at every size, doing each thing (-Preports.renders). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.TIRAMISU, application = Application.class, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class DockAssistantRenderTest {
    private static final String DIR = "build/reports/dock-assistant/";
    private static final float D = 3f;
    /** Wide by lines: one cell, a line, narrow, half, whole, and whole at three lines. */
    private static final float[][] SIZES = {{44f, 1}, {190f, 1}, {390f, 1}, {96f, 2}, {190f, 2}, {390f, 2}, {390f, 3}};

    private static Map<String, DockAssistant> states() {
        long since = System.currentTimeMillis() - 125_000L;
        String asked = "Fix the failing tests in the site and tell me what was wrong";
        DockAssistant rest = new DockAssistant(State.REST, false).next("~/projects/site", "Qwen3 4B");
        DockAssistant works = new DockAssistant(State.WORKS, false).next("~/projects/site", "Qwen3 4B").of(asked,
            "Two of the tests expect the old address. I change them and run everything again, so that nothing else breaks.", since);
        DockAssistant asks = new DockAssistant(State.ASKS, false).next("~", "Qwen3 4B").of(asked, "", since);
        DockAssistant done = new DockAssistant(State.DONE, false).next("~", "Qwen3 4B").of(asked, "", 0L);
        Map<String, DockAssistant> all = new LinkedHashMap<>();
        all.put("rest", rest);
        all.put("put off", new DockAssistant(State.REST, true).next("~", "Qwen3 4B"));
        all.put("works", works.at("Running the tests", false, "npm test", "4 of 5"));
        all.put("works typed", works.at("grep -rn \"old.example\" src/pages --include=*.html", true, "", ""));
        all.put("asks", asks.asking(new DockAssistant.Ask(1L, 1, "npm run deploy", true, "", false, "Don’t run", "Run", "Always allow", false, true)));
        all.put("asks loses", asks.asking(new DockAssistant.Ask(1L, 1, "rm -rf build/cache", true, "12 files, 3 MB", true, "Don’t run", "Run", "", false, true)));
        all.put("asks long", asks.asking(new DockAssistant.Ask(1L, 1, "find . -name '*.tmp' -mtime +30 -exec rm {} + && git add -A && git commit -m 'Clean up the old files' && git push origin main",
            true, "", false, "Don’t run", "Run", "Always allow", false, true)));
        all.put("done", done.at("All 48 tests pass now. Two of them expected the old address of the site, which I changed in both.", false, "", ""));
        all.put("failed", new DockAssistant(State.FAILED, false).next("~", "Qwen3 4B").of(asked, "", 0L));
        return all;
    }

    private static Drawable icon(@NonNull Context context, @DrawableRes int id) {
        return context.getDrawable(id).mutate();
    }

    private void sheet(@NonNull String name, int ground, int ink, int accent, float type, @NonNull String locale) throws Exception {
        com.termux.app.testing.ReportRenders.assumeRequested();
        RuntimeEnvironment.setQualifiers(locale + "w411dp-h891dp-xxhdpi");
        Context context = new ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_TermuxActivity_DayNight_NoActionBar);
        BarDrawKit kit = new BarDrawKit(D);
        kit.ink = ink;
        kit.accent = accent;
        kit.fontScale = type;
        ToolDrawer tools = new ToolDrawer(kit, new EnumMap<>(ControlBarTool.class), Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        DockModelDrawer model = new DockModelDrawer(kit, tools, icon(context, R.drawable.ic_assistant_chevron));
        model.set(new DockModel("Qwen3 4B", "", com.termux.app.page.PageDock.Model.READY, com.termux.app.page.ModelMark.NO_RING), "No model");
        float gap = 14f, wide = 2f * 390f + 3f * gap;
        Map<String, DockAssistant> states = states();
        float each = 41f + 41f + 85f + 85f + 129f + 5f * gap + 20f;
        Bitmap sheet = Bitmap.createBitmap(Math.round(wide * D), Math.round(D * each * ((states.size() + 1) / 2)), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(sheet);
        canvas.drawColor(ground);
        Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
        label.setColor(ink);
        label.setAlpha(120);
        label.setTextSize(11f * D);
        int n = 0;
        for (Map.Entry<String, DockAssistant> state : states.entrySet()) {
            DockAssistantDrawer drawer = new DockAssistantDrawer(kit, new android.view.View(context), tools, new DockAssistantDrawer.Art(icon(context, R.drawable.ic_assistant_mic),
                icon(context, R.drawable.ic_assistant_stop), icon(context, R.drawable.ic_assistant_up), icon(context, R.drawable.ic_assistant_chats),
                icon(context, R.drawable.ic_symbol_folder)), model, () -> android.graphics.Typeface.SERIF, BubbleSign::new);
            drawer.set(state.getValue(), 0L);
            float x0 = gap + (n % 2) * (390f + gap), y = (n / 2) * each + 14f, x = x0;
            canvas.drawText(state.getKey(), x0 * D, y * D, label);
            y += 6f;
            for (float[] size : SIZES) {
                float high = size[1] * 44f - 3f;
                if (x > x0 && x + size[0] > x0 + 390f + .1f) {
                    x = x0;
                    y += (size[1] == 1 || size[1] == 2 && size[0] < 100f ? 41f : 85f) + gap;
                }
                RectF cell = new RectF(x * D, y * D, (x + size[0]) * D, (y + high) * D);
                drawer.draw(canvas, cell, DockItemForm.of(DockBlock.ASSISTANT, size[0], (int) size[1]), false, false, 5_000L);
                x += size[0] + gap;
            }
            n++;
        }
        File out = new File(DIR + name + ".png");
        out.getParentFile().mkdirs();
        try (FileOutputStream to = new FileOutputStream(out)) {
            sheet.compress(Bitmap.CompressFormat.PNG, 100, to);
        }
    }

    /** With a question put off the widget keeps its field: its words lead there, the marked cursor to the question. */
    @Test
    public void aQuestionPutOffMarksTheCursorAndKeepsTheField() {
        RuntimeEnvironment.setQualifiers("en-w411dp-h891dp-xxhdpi");
        Context context = new ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_TermuxActivity_DayNight_NoActionBar);
        BarDrawKit kit = new BarDrawKit(D);
        ToolDrawer tools = new ToolDrawer(kit, new EnumMap<>(ControlBarTool.class), Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        DockAssistantDrawer drawer = new DockAssistantDrawer(kit, new android.view.View(context), tools, new DockAssistantDrawer.Art(icon(context, R.drawable.ic_assistant_mic),
            icon(context, R.drawable.ic_assistant_stop), icon(context, R.drawable.ic_assistant_up), icon(context, R.drawable.ic_assistant_chats),
            icon(context, R.drawable.ic_symbol_folder)), new DockModelDrawer(kit, tools, icon(context, R.drawable.ic_assistant_chevron)),
            () -> android.graphics.Typeface.SERIF, BubbleSign::new);
        DockAssistant off = new DockAssistant(State.REST, true).next("~", "Qwen3 4B");
        drawer.set(off, 0L);
        assertEquals(context.getString(R.string.assistant_composer_hint), off.line(context));
        for (float[] size : SIZES) {
            RectF cell = new RectF(0f, 0f, size[0] * D, (size[1] * 44f - 3f) * D);
            int lines = (int) size[1];
            drawer.draw(new Canvas(Bitmap.createBitmap(Math.round(cell.width()), Math.round(cell.height()), Bitmap.Config.ARGB_8888)), cell,
                DockItemForm.of(DockBlock.ASSISTANT, size[0], lines), false, false, 5_000L);
            String where = size[0] + " by " + lines;
            boolean field = size[0] > 100f;
            java.util.Set<DockAssistant.Tap> all = new java.util.HashSet<>();
            for (float x = 1f; x < cell.right; x += 6f) for (float y = 1f; y < cell.bottom; y += 6f) all.add(drawer.tapAt(cell, size[0], lines, x, y));
            assertTrue(where + " leads to the question", all.contains(DockAssistant.Tap.ELSEWHERE));
            assertEquals(where + " has its field", field, all.contains(DockAssistant.Tap.FIELD));
            assertEquals(where + " can be talked to", field, all.contains(DockAssistant.Tap.TALK));
        }
    }

    @Test
    public void aScreenReaderSaysOnceThatItWorks() {
        RuntimeEnvironment.setQualifiers("en-");
        Context context = RuntimeEnvironment.getApplication();
        DockAssistant works = new DockAssistant(State.WORKS, false);
        assertEquals("Assistant Working", works.at("Working", false, "", "").spoken(context));
        assertEquals("Assistant Working. npm test", works.at("npm test", true, "", "").spoken(context));
    }

    @Test
    public void dark() throws Exception {
        sheet("dark", 0xFF1B2126, 0xFFE6EAEE, 0xFF8CD0C4, 1f, "en-");
    }

    @Test
    public void light() throws Exception {
        sheet("light", 0xFFDDE6E6, 0xFF1A2224, 0xFF1F6A60, 1f, "en-");
    }

    @Test
    public void largeType() throws Exception {
        sheet("large", 0xFF1B2126, 0xFFE6EAEE, 0xFF8CD0C4, 1.5f, "en-");
    }

    @Test
    public void german() throws Exception {
        sheet("de", 0xFF1B2126, 0xFFE6EAEE, 0xFF8CD0C4, 1f, "de-");
    }
}
