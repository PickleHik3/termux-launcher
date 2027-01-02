package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.github.takahirom.roborazzi.RoborazziKt;
import com.github.takahirom.roborazzi.RoborazziOptions;
import com.termux.R;
import com.termux.app.assistant.agent.Risk;
import com.termux.app.testing.ReportRenders;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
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
import java.util.concurrent.TimeUnit;

/** Pictures in an answer and over a question's answers; also as pictures of both (-Preports.renders). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.TIRAMISU, application = Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AssistantPicturesTest {
    private static final String PORTRAIT = "w411dp-h891dp-%s-xxhdpi";
    private static final String THREE = "Three ways Home could look:\n\n![Calm: one row, no labels](calm.png)\n![Everything on two rows](rows.png)\n\n"
        + "![The Dock at the left edge, for your thumb](left.png)\n\nWhich of them is closest?";

    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    private Activity activity;
    private AssistantChatView chat;
    private final List<File> opened = new ArrayList<>();
    @Nullable private String chosen;

    @Before
    public void draw() throws IOException {
        home("calm.png", 1080, 2340, 0xFF1B2A41, 0xFF7A9CC6, 1);
        home("rows.png", 1080, 2340, 0xFF3B1F2B, 0xFFE58E73, 2);
        home("left.png", 1080, 2340, 0xFF12372A, 0xFFADBC9F, 0);
        home("wide.png", 2340, 1080, 0xFF1B2A41, 0xFFE58E73, 1);
    }

    /** About a Home: a wallpaper, and a Dock of so many rows, 0 for one at the left edge. */
    private void home(String name, int width, int height, int from, int to, int rows) throws IOException {
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setShader(new LinearGradient(0, 0, width, height, from, to, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, width, height, paint);
        paint.setShader(null);
        paint.setColor(0x66FFFFFF);
        if (rows == 0) canvas.drawRoundRect(30, height / 2f, 210, height - 60, 60, 60, paint);
        else canvas.drawRoundRect(40, height - 60 - 190 * rows, width - 40, height - 60, 70, 70, paint);
        try (FileOutputStream out = new FileOutputStream(file(name))) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
    }

    private File file(String name) {
        return new File(folder.getRoot(), name);
    }

    private void open(String mode, float fontScale) {
        RuntimeEnvironment.setQualifiers(mode);
        RuntimeEnvironment.setFontScale(fontScale);
        org.robolectric.android.controller.ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class);
        activity = controller.get();
        activity.setTheme(R.style.Theme_TermuxActivity_DayNight_NoActionBar);
        controller.create().start().resume().visible();
        AssistantUi.Palette palette = AssistantUi.Palette.read(new View(activity));
        AssistantPictures reads = new AssistantPictures(Runnable::run);
        chat = new AssistantChatView(activity, palette, new AssistantThreadAdapter.Actions() {
            @Override public void copy(@NonNull String text) { }
            @Override public void retry(long messageId) { }
            @Override public void openFile(@NonNull File file) { opened.add(file); }
            @Override public void showPicture(@NonNull ImageView view, @NonNull String path, int highPx) { reads.show(view, path, highPx, true); }
            @Nullable @Override public File pictureNamed(@NonNull String said, @NonNull java.util.Collection<String> made) {
                return file(said).isFile() ? file(said) : null;
            }
        });
        chat.setBackgroundColor(palette.surface);
        activity.setContentView(chat);
    }

    private void answer(String text, boolean writing) {
        AssistantRows.Context context = new AssistantRows.Context();
        if (writing) context.generatingId = 2;
        chat.adapter().submit(AssistantRows.build(Arrays.asList(
            new AssistantMessage(1, 1, AssistantMessage.ROLE_USER, "I am not happy with my Home", AssistantMessage.STATE_COMPLETE, null, 1),
            new AssistantMessage(2, 1, AssistantMessage.ROLE_ASSISTANT, text, writing ? AssistantMessage.STATE_STREAMING : AssistantMessage.STATE_COMPLETE, null, 2)), -1, context));
        settle();
    }

    private void ask(String... choices) {
        AssistantJob job = AssistantJob.NONE.with("Which of them is closest?\n" + String.join("\n", choices), AssistantJob.State.ASKING, null, 0, false,
            AssistantJob.Kind.CHOICE, Risk.READ, -1, false).lastAsks(AssistantJob.Yes.ONCE, null);
        chat.composer().setGenerating(true);
        // As on its page, where the field has no button of the Dock under it.
        chat.composer().setAlone(true);
        chat.composer().setQuestion(new AssistantAskView.Question(2, 1, job.last(), "Gemma"));
        settle();
        // It reads on a thread of its own.
        for (int i = 0; i < 100 && pictures(chat.composer()).stream().anyMatch(each -> each.getDrawable().getIntrinsicWidth() <= 0); i++) {
            try {
                Thread.sleep(20);
            } catch (InterruptedException e) {
                throw new AssertionError(e);
            }
            settle();
        }
    }

    private void settle() {
        for (int i = 0; i < 4; i++) ShadowLooper.idleMainLooper(400, TimeUnit.MILLISECONDS);
    }

    private String shown(String choice, String means, String name) {
        return choice + "\t" + means + "\t" + file(name);
    }

    private static <T extends View> List<T> all(View in, Class<T> kind) {
        List<T> found = new ArrayList<>();
        if (in.getVisibility() != View.VISIBLE) return found;
        if (kind.isInstance(in)) found.add(kind.cast(in));
        if (in instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) in).getChildCount(); i++) found.addAll(all(((ViewGroup) in).getChildAt(i), kind));
        return found;
    }

    private static List<AssistantPictureView> pictures(View in) {
        return all(in, AssistantPictureView.class);
    }

    private static boolean says(View in, String words) {
        return all(in, TextView.class).stream().anyMatch(each -> each.getText().toString().contains(words));
    }

    @Test
    public void allOfThemStandInOneRowAtTheirFullSize() {
        open(String.format(PORTRAIT, "night"), 1f);
        answer(THREE, false);
        List<AssistantPictureView> shown = pictures(chat);
        assertEquals(3, shown.size());
        assertEquals("one row", 1, all(chat, AssistantPicturesView.class).size());
        for (AssistantPictureView each : shown) {
            assertEquals("its full height", AssistantUi.dp(each, AssistantPictureView.HIGH_DP), each.getHeight());
            assertEquals("as the file is", 1080f / 2340, each.getWidth() / (float) each.getHeight(), 0.01f);
            assertTrue("it was read", each.getDrawable().getIntrinsicWidth() > 0);
        }
        assertTrue("the rest is scrolled to", all(chat, AssistantPicturesView.class).get(0).canScrollHorizontally(1));
        assertEquals("Everything on two rows", String.valueOf(shown.get(1).getContentDescription()));
        shown.get(2).performClick();
        assertEquals(Arrays.asList(file("left.png")), opened);
    }

    @Test
    public void oneWiderThanTheAnswerIsAsWideAsThat() {
        open(String.format(PORTRAIT, "night"), 1f);
        answer("![On its side](wide.png)", false);
        HorizontalScrollView row = all(chat, AssistantPicturesView.class).get(0);
        assertFalse(row.canScrollHorizontally(1));
        AssistantPictureView one = pictures(chat).get(0);
        assertEquals(2340f / 1080, one.getWidth() / (float) one.getHeight(), 0.02f);
    }

    @Test
    public void oneThatIsNotThereIsSaidOnceTheAnswerIsWhole() throws IOException {
        open(String.format(PORTRAIT, "night"), 1f);
        answer("![Later](later.png)", true);
        assertTrue(says(chat, "Later"));
        assertFalse("it may still come", says(chat, "later.png"));
        answer("![Later](later.png)", false);
        assertTrue(says(chat, activity.getString(R.string.assistant_file_gone, "later.png")));
        home("later.png", 1080, 2340, 0xFF000000, 0xFFFFFFFF, 1);
        answer("![Later](later.png)\n\nThere.", false);
        assertEquals(1, pictures(chat).size());
        assertFalse(says(chat, "later.png"));
    }

    @Test
    public void aFileThatIsMadeAnewIsShownAnew() throws IOException {
        open(String.format(PORTRAIT, "night"), 1f);
        answer("![Now](calm.png)", false);
        assertEquals(1080f / 2340, across(pictures(chat).get(0)), 0.01f);
        home("calm.png", 2340, 1080, 0xFF000000, 0xFFFFFFFF, 1);
        assertTrue(file("calm.png").setLastModified(System.currentTimeMillis() + 5000));
        answer("![Now](calm.png)\n\nWider.", false);
        assertEquals(2340f / 1080, across(pictures(chat).get(0)), 0.02f);
    }

    private static float across(ImageView picture) {
        return picture.getDrawable().getIntrinsicWidth() / (float) picture.getDrawable().getIntrinsicHeight();
    }

    @Test
    public void anAnswerToChooseStandsUnderItsPicture() {
        open(String.format(PORTRAIT, "night"), 1f);
        chat.composer().setListener(new AssistantComposer.Listener() {
            @Override public void onSend(@NonNull String text) { }
            @Override public void onStop() { }
            @Override public void onMic() { }
            @Override public void onCancelDictation() { }
            @Override public void onDoneDictation() { }
            @Override public void onFieldFocused(boolean focused) { }
            @Override public void onChoice(long messageId, int step, @NonNull String choice) { chosen = choice; }
        });
        ask(shown("Calm", "One row, no labels", "calm.png"), shown("Two rows", "", "rows.png"), "Neither");
        assertEquals(2, pictures(chat.composer()).size());
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS);
        View row = all(chat.composer(), AssistantPicturesView.class).get(0);
        View card = (View) pictures(chat.composer()).get(1).getParent();
        assertEquals("Two rows", String.valueOf(card.getContentDescription()));
        assertEquals("all as tall", card.getHeight(), ((ViewGroup) ((ViewGroup) row).getChildAt(0)).getChildAt(2).getHeight());
        card.performClick();
        assertEquals("Two rows", chosen);
        assertFalse("no file's name is read there", says(chat.composer(), ".png"));
        chat.composer().setQuestion(null);
        assertNull(all(chat.composer(), AssistantPicturesView.class).stream().findFirst().orElse(null));
    }

    /** As large as it is shown and no larger, so that a row of them is held at once. */
    @Test
    public void aPictureIsReadAsLargeAsItIsShown() throws IOException {
        open(String.format(PORTRAIT, "night"), 1f);
        answer(THREE + "\n\n![Wide](wide.png)", false);
        int high = AssistantUi.dp(chat, AssistantPictureView.HIGH_DP);
        for (AssistantPictureView each : pictures(chat)) {
            android.graphics.Bitmap read = ((android.graphics.drawable.BitmapDrawable) each.getDrawable()).getBitmap();
            assertEquals(String.valueOf(each.getContentDescription()), high, read.getHeight(), 2);
            assertEquals("no density is made of it", read.getWidth(), each.getDrawable().getIntrinsicWidth());
        }
    }

    /** Where there is little room the pictures are lower, and not what an answer says out of view. */
    @Test
    public void whatAnAnswerSaysIsInViewUnderItsPicture() {
        int atRest = askedFor(String.format(PORTRAIT, "night"), 1f, false);
        assertEquals("at their full size", Math.round(280 * 3f), atRest, 1);
        int typing = askedFor(String.format(PORTRAIT, "night"), 1f, true);
        assertTrue(typing + " while they write", typing < atRest);
        askedFor("w360dp-h640dp-night-xxhdpi", 1f, false);
        askedFor("w360dp-h640dp-night-xxhdpi", 1.3f, false);
        int low = askedFor("w891dp-h411dp-land-night-xxhdpi", 1f, false);
        assertTrue(low + " with the words beside it", low >= 120 * 3);
    }

    /** What models say of a layout: it takes lines under the picture, and the picture stays one that shows something. */
    private String[] sentences() {
        return new String[] {shown("Just apps", "Your five apps across the full width, no Search button, no reflections", "calm.png"),
            shown("Status row above", "Clock, battery, weather and notifications over the apps and Search; the widgets get slightly shorter", "rows.png"),
            shown("Buttons below", "Apps on top, then Search, Assistant, Keyboard and New terminal; the widgets get slightly shorter", "left.png")};
    }

    @Test
    public void aSentenceLeavesItsPictureTheRoom() {
        open(String.format(PORTRAIT, "night"), 1f);
        ask(sentences());
        List<AssistantPictureView> shown = pictures(chat.composer());
        assertTrue(shown.get(0).getHeight() / 3f + " dp high", shown.get(0).getHeight() >= AssistantUi.dp(chat, 220));
        View card = (View) shown.get(0).getParent();
        assertEquals("in the middle of its card", card.getWidth(), shown.get(0).getLeft() + shown.get(0).getRight(), 2);
        for (TextView each : all(chat.composer(), TextView.class)) {
            if (String.valueOf(each.getText()).startsWith("Clock, battery")) assertTrue(each.getLineCount() + " lines", each.getLineCount() <= 6);
        }
    }

    /** How high the pictures of a question's answers are. */
    private int askedFor(String mode, float fontScale, boolean typing) {
        open(mode, fontScale);
        ask(shown("Calm", "One row, no labels", "calm.png"), shown("Two rows", "", "rows.png"));
        if (typing) {
            all(chat.composer(), android.widget.EditText.class).get(0).requestFocus();
            settle();
        }
        TextView says = all(chat.composer(), TextView.class).stream().filter(each -> each.getText().toString().equals("Calm")).findFirst().orElse(null);
        assertNotNull(says);
        android.graphics.Rect seen = new android.graphics.Rect();
        assertTrue(mode, says.getGlobalVisibleRect(seen));
        assertEquals(mode + " at " + fontScale + (typing ? ", typing" : ""), says.getHeight(), seen.height());
        return pictures(chat.composer()).get(0).getHeight();
    }

    private void shoot(String name) {
        RoborazziKt.captureRoboImage(activity.getWindow().getDecorView(), "build/reports/assistant-pictures/" + name + ".png", new RoborazziOptions());
    }

    private void answers(String mode, float fontScale, String name) {
        open(mode, fontScale);
        answer(THREE, false);
        shoot("answer-" + name);
    }

    private void asks(String mode, float fontScale, String name) {
        open(mode, fontScale);
        answer("Three ways Home could look.", false);
        ask(shown("Calm", "One row, no labels", "calm.png"), shown("Two rows", "All your apps in reach", "rows.png"), shown("At the left edge", "", "left.png"),
            "None of these");
        shoot("ask-" + name);
    }

    @Test
    public void drawn() {
        ReportRenders.assumeRequested();
        answers(String.format(PORTRAIT, "night"), 1f, "dark");
        answers(String.format(PORTRAIT, "notnight"), 1f, "light");
        answers("w360dp-h800dp-night-xxhdpi", 1.3f, "font130");
        answers("ar-ldrtl-w411dp-h891dp-night-xxhdpi", 1f, "rtl");
        asks(String.format(PORTRAIT, "night"), 1f, "dark");
        asks(String.format(PORTRAIT, "notnight"), 1f, "light");
        asks("w360dp-h800dp-night-xxhdpi", 1.3f, "font130");
        asks("ar-ldrtl-w411dp-h891dp-night-xxhdpi", 1f, "rtl");
        asks("w891dp-h411dp-land-night-xxhdpi", 1f, "landscape");
        for (String mode : new String[] {"night", "notnight"}) {
            open(String.format(PORTRAIT, mode), 1f);
            answer("Three ways the Dock could look.", false);
            ask(sentences());
            shoot("ask-sentences-" + mode);
        }
        open("w360dp-h800dp-night-xxhdpi", 1.3f);
        ask(sentences());
        shoot("ask-sentences-font130");
        open(String.format(PORTRAIT, "night"), 1f);
        answer("![On its side](wide.png)\n\nThat is one, and this is not there:\n\n![Gone](gone.png)\n![Calm](calm.png)", false);
        shoot("answer-wide-and-gone");
    }
}
