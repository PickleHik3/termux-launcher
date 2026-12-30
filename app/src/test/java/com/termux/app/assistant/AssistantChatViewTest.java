package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.view.ContextThemeWrapper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.test.core.app.ApplicationProvider;

import com.termux.app.assistant.agent.Risk;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.annotation.GraphicsMode;

import java.util.concurrent.TimeUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import android.app.Application;
import org.robolectric.annotation.Config;

/** The chat's views lay out and bind every row type without throwing. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AssistantChatViewTest {

    private static final AssistantThreadAdapter.Actions NO_ACTIONS = new AssistantThreadAdapter.Actions() {
        @Override public void copy(@NonNull String text) { }
        @Override public void share(@NonNull View at, long messageId, @NonNull String text) { }
        @Override public void retry(long messageId) { }
    };

    private static Context themed() {
        return new ContextThemeWrapper(ApplicationProvider.getApplicationContext(),
            com.google.android.material.R.style.Theme_Material3_DayNight_NoActionBar);
    }

    private static AssistantMessage user(long id, String text) {
        return new AssistantMessage(id, 1, AssistantMessage.ROLE_USER, text, AssistantMessage.STATE_COMPLETE, null, id);
    }

    private static AssistantMessage answer(long id, String text, String state, String error) {
        return new AssistantMessage(id, 1, AssistantMessage.ROLE_ASSISTANT, text, state, error, id);
    }

    private static void layout(View view, int widthPx, int heightPx) {
        view.forceLayout();
        view.measure(View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(heightPx, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, widthPx, heightPx);
    }

    @Test
    public void everyRowTypeBindsAndTheMarkdownAnswerBecomesViews() {
        Context context = themed();
        AssistantUi.Palette palette = AssistantUi.Palette.read(new View(context));
        AssistantChatView chat = new AssistantChatView(context, palette, NO_ACTIONS);
        List<AssistantMessage> messages = new ArrayList<>(Arrays.asList(
            user(1, "How do I rename photos?"),
            answer(2, "Use **exiftool**:\n\n1. Install it\n- bullet\n```sh\nexiftool -d '%Y' .\n```\nDone.",
                AssistantMessage.STATE_COMPLETE, null),
            user(3, "And videos?"),
            answer(4, "It stopped half wa", AssistantMessage.STATE_STOPPED, null),
            user(5, "Again"),
            answer(6, "partial", AssistantMessage.STATE_ERROR, AssistantMessage.ERROR_RUNTIME_DIED),
            user(7, "held question"),
            answer(8, "", AssistantMessage.STATE_WAITING, null)));
        AssistantRows.Context rc = new AssistantRows.Context();
        rc.sending = Arrays.asList("just sent");
        List<AssistantRows.Row> rows = AssistantRows.build(messages, 2, rc);
        chat.adapter().submit(rows);
        chat.setRecent(Arrays.asList(new AssistantChatView.Recent(1, "A chat", "Today")));
        layout(chat, 1080, 2000);
        // Every row type is in the list the adapter holds, and the list laid out some of them.
        assertEquals(rows.size(), chat.adapter().getItemCount());
        assertTrue(chat.thread().getChildCount() > 0);
        chat.composer().setListening(true);
        chat.composer().setLevel(0.8f);
        chat.composer().setListening(false);
        chat.composer().insertDictation("hello there");
        assertEquals("hello there", chat.composer().text());
        chat.composer().insertDictation("again");
        assertEquals("hello there again", chat.composer().text());
    }

    @Test
    public void aLineOfCodeIsARowWithWhatCanBeDoneWithIt() {
        Context context = themed();
        AssistantUi.Palette palette = AssistantUi.Palette.read(new View(context));
        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        List<String> did = new ArrayList<>();
        AssistantMarkdownViews.CodeActions actions = new AssistantMarkdownViews.CodeActions() {
            @Override public void copy(@androidx.annotation.NonNull String code) { did.add("copy " + code); }
            @Override public void toTerminal(@androidx.annotation.NonNull String command) { did.add("type " + command); }
        };
        AssistantMarkdownViews.bind(column, AssistantMarkdown.parse("Intro\n\n- one\n- two\n```sh\n$ ls -l\n```"), palette, false, actions);
        assertEquals(4, column.getChildCount());
        View row = column.getChildAt(3);
        AssistantMarkdownViews.terminalButton(row).performClick();
        AssistantMarkdownViews.copyButton(row).performClick();
        assertEquals(Arrays.asList("type ls -l", "copy ls -l"), did);
        assertEquals("says that it did", context.getString(com.termux.R.string.assistant_copied),
            String.valueOf(AssistantMarkdownViews.copyButton(row).getContentDescription()));
        // Streaming more text reuses the same views; a second line of code needs the room of a block.
        View first = column.getChildAt(0);
        AssistantMarkdownViews.bind(column, AssistantMarkdown.parse("Intro more\n\n- one\n- two\n```sh\nls -l\ncd .."), palette, false, actions);
        assertTrue(first == column.getChildAt(0));
        assertEquals(4, column.getChildCount());
        View block = column.getChildAt(3);
        assertTrue(block != row);
        AssistantMarkdownViews.bind(column, AssistantMarkdown.parse("Intro more\n\n- one\n- two\n```sh\nls -l\ncd ..\npwd"), palette, false, actions);
        assertTrue(block == column.getChildAt(3));
        assertEquals("half a command is not typed", View.INVISIBLE, AssistantMarkdownViews.terminalButton(block).getVisibility());
        AssistantMarkdownViews.bind(column, AssistantMarkdown.parse("Intro more\n\n- one\n- two\n```sh\nls -l\ncd ..\npwd\n```"), palette, false, actions);
        assertTrue(block == column.getChildAt(3));
        assertEquals(View.VISIBLE, AssistantMarkdownViews.terminalButton(block).getVisibility());
        AssistantMarkdownViews.terminalButton(block).performClick();
        assertEquals("type ls -l\ncd ..\npwd", did.get(2));
        // What is no shell's goes to no terminal.
        AssistantMarkdownViews.bind(column, AssistantMarkdown.parse("```python\nprint(1)\n```"), palette, false, actions);
        assertTrue(AssistantMarkdownViews.terminalButton(column.getChildAt(0)) == null);
    }

    /** Two columns share the bubble; more than it has room for scroll, none narrower than its longest word. */
    @Test
    public void aTablesColumnsFitOrItScrolls() {
        assertEquals("[100, 230]", Arrays.toString(AssistantTableView.share(new int[]{100, 120}, new int[]{60, 60}, 330, 176)));
        int[] two = AssistantTableView.share(new int[]{100, 900}, new int[]{60, 90}, 330, 176);
        assertEquals(330, two[0] + two[1]);
        assertTrue(two[0] >= 60 && two[1] >= 90);
        assertEquals("[100, 176, 200]", Arrays.toString(AssistantTableView.share(new int[]{100, 400, 400}, new int[]{60, 90, 200}, 330, 176)));
        Context context = themed();
        AssistantUi.Palette palette = AssistantUi.Palette.read(new View(context));
        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        AssistantMarkdownViews.bind(column, AssistantMarkdown.parse("| a | b |\n|---|---|\n| 1 | 2 |"), palette, false, c -> { });
        AssistantTableView table = (AssistantTableView) column.getChildAt(0);
        android.view.ViewGroup grid = (android.view.ViewGroup) table.getChildAt(0);
        assertEquals(4, grid.getChildCount());
        View cell = grid.getChildAt(3);
        AssistantMarkdownViews.bind(column, AssistantMarkdown.parse("| a | b |\n|---|---|\n| 1 | 2 |\n| 3 | **4** |"), palette, false, c -> { });
        assertEquals(6, grid.getChildCount());
        assertTrue("a row that comes leaves those that stand", cell == grid.getChildAt(3));
        assertEquals("4", ((TextView) grid.getChildAt(5)).getText().toString());
    }

    /** Closed in the field, a failure stands in the thread with the way to ask again; an older one is only said. */
    @Test
    public void theNewestFailureInTheThreadCanBeTriedAgain() {
        AssistantChatView chat = newChat();
        AssistantMessage failed = answer(2, "", AssistantMessage.STATE_ERROR, AssistantMessage.ERROR_TIMEOUT);
        chat.adapter().submit(AssistantRows.build(Arrays.asList(user(1, "q"), failed), -1, new AssistantRows.Context()));
        layout(chat, 1080, 2000);
        String again = chat.getContext().getString(com.termux.R.string.assistant_try_again);
        assertEquals(1, described(chat.thread(), again));
        chat = newChat();
        chat.adapter().submit(AssistantRows.build(Arrays.asList(user(1, "q"), failed, user(3, "r"),
            answer(4, "", AssistantMessage.STATE_WAITING, null)), -1, new AssistantRows.Context()));
        layout(chat, 1080, 2000);
        assertEquals(0, described(chat.thread(), again));
    }

    /** Seen on an emulator: a chat shorter than its room stands low in it, and the way to its end stood over that. */
    @Test
    public void theWayBackGoesOnceTheEndIsInView() {
        AssistantChatView chat = attached();
        chat.showEmpty(false);
        String words = String.join("\n\n", java.util.Collections.nCopies(60, "A line of a long answer."));
        String back = chat.getContext().getString(com.termux.R.string.assistant_jump_latest);
        List<AssistantMessage> all = Arrays.asList(user(1, "q"), answer(2, words, AssistantMessage.STATE_COMPLETE, null));
        chat.submit(AssistantRows.build(all, -1, new AssistantRows.Context()));
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS);
        chat.thread().scrollBy(0, -chat.getHeight());
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS);
        assertEquals(1, described(chat, back));
        chat.adapter().submit(AssistantRows.build(Arrays.asList(user(1, "q"), answer(2, "Short.", AssistantMessage.STATE_COMPLETE, null)),
            -1, new AssistantRows.Context()));
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS);
        assertEquals(0, described(chat, back));
    }

    private static int described(View view, String words) {
        if (view.getVisibility() != View.VISIBLE) return 0;
        int n = words.contentEquals(view.getContentDescription() == null ? "" : view.getContentDescription()) ? 1 : 0;
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) n += described(group.getChildAt(i), words);
        }
        return n;
    }

    private static AssistantChatView newChat() {
        Context context = themed();
        AssistantUi.Palette palette = AssistantUi.Palette.read(new View(context));
        return new AssistantChatView(context, palette, NO_ACTIONS);
    }

    /** On a window, so that what the view posts runs. */
    private static AssistantChatView attached() {
        AssistantChatView chat = newChat();
        org.robolectric.Robolectric.buildActivity(android.app.Activity.class).setup().get().setContentView(chat);
        com.termux.app.window.FramePipeline frames = new com.termux.app.window.FramePipeline();
        frames.attach(chat.getRootView());
        chat.setFrames(frames);
        ShadowLooper.idleMainLooper();
        return chat;
    }

    @Test
    public void idleShowsTheEmptyBlockAndComposingStepsItAside() {
        AssistantChatView chat = newChat();
        chat.showEmpty(true);
        chat.setComposing(false);
        assertTrue(chat.isEmptyShown());
        chat.setComposing(true);
        assertFalse(chat.isEmptyShown());
        chat.setComposing(false);
        assertTrue(chat.isEmptyShown());
        // A conversation has no empty block.
        chat.showEmpty(false);
        assertFalse(chat.isEmptyShown());
    }

    @Test
    public void theFaceStandsInTheRoomTheBandKeepsAboveTheThread() {
        AssistantChatView chat = newChat();
        chat.showEmpty(true);
        layout(chat, 1080, 1800);
        View band = chat.getChildAt(0);
        assertEquals("nothing stands over it", chat.getPaddingTop(), band.getTop());
        assertEquals(band.getBottom(), chat.getChildAt(1).getTop());
        assertEquals(chat.bandHeightPx(), band.getHeight());
        assertTrue(chat.bandHeightPx() > 0);
        assertEquals((band.getTop() + band.getBottom()) / 2f, chat.sheet().faceY(), 1f);
    }

    @Test
    public void keyboardUpGivesTheBandBotBandsUpSizeAndDownReversesIt() {
        AssistantChatView chat = attached();
        float d = chat.getResources().getDisplayMetrics().density;
        int w = Math.round(360 * d);
        int h = Math.round(760 * d);
        layout(chat, w, h);
        // The canvas frame's table (10-bot.md): 358 x 760 down gives a 248 band and a 7.75 pitch.
        com.termux.app.assistant.face.BotBand.Result down =
            com.termux.app.assistant.face.BotBand.compute(w / d, h / d, false);
        assertEquals(Math.round(down.bandDp * d), chat.bandHeightPx());
        assertEquals(down.cellDp, chat.botCellDp(), 0f);
        chat.setKeyboardUp(true);
        layout(chat, w, h);
        com.termux.app.assistant.face.BotBand.Result up =
            com.termux.app.assistant.face.BotBand.compute(w / d, h / d, true);
        assertEquals(Math.round(up.bandDp * d), chat.bandHeightPx());
        assertEquals(up.cellDp, chat.botCellDp(), 0f);
        assertTrue(up.cellDp < down.cellDp);
        // At rest with the keyboard up the page is shorter, and the band stays: the down height is remembered.
        layout(chat, w, h - Math.round(300 * d));
        assertEquals(up.cellDp, chat.botCellDp(), 0f);
        chat.setKeyboardUp(false);
        layout(chat, w, h);
        assertEquals(down.cellDp, chat.botCellDp(), 0f);
    }

    /** Android's keyboard going: one layout measured the page in two rooms, and the face jumped to its new size. */
    @Test
    public void aSecondMeasureInAnotherRoomLeavesTheFaceTheSizeItWasDrawn() {
        AssistantChatView chat = attached();
        float d = chat.getResources().getDisplayMetrics().density;
        int w = Math.round(360 * d);
        int h = Math.round(700 * d);
        layout(chat, w, h);
        chat.setKeyboardUp(true);
        layout(chat, w, h);
        chat.setRideCutPx(Math.round(300 * d));
        chat.setRideCutPx(0);
        float drawn = chat.botCellDp();
        assertEquals(drawn * d, chat.sheet().cellPx(), 0.01f);

        chat.setKeyboardUp(false);
        layout(chat, w, h - Math.round(200 * d));
        float first = chat.botCellDp();
        layout(chat, w, h);
        assertTrue("the rooms differ enough to change the face", first != chat.botCellDp());
        assertEquals(drawn * d, chat.sheet().cellPx(), 0.01f);
    }

    @Test
    public void aLandscapeRoomHasNoFace() {
        AssistantChatView chat = newChat();
        float d = chat.getResources().getDisplayMetrics().density;
        // A face would leave the thread three lines.
        layout(chat, Math.round(760 * d), Math.round(330 * d));
        assertEquals(0, chat.bandHeightPx());
        assertEquals(0f, chat.sheet().cellPx(), 0f);
    }

    @Test
    public void aThreadReadToItsEndStaysThereWhenTheKeyboardTakesItsRoom() {
        AssistantChatView chat = newChat();
        float d = chat.getResources().getDisplayMetrics().density;
        int w = Math.round(360 * d);
        chat.adapter().submit(AssistantRows.build(Arrays.asList(user(1, "fix the links"),
            answer(2, "A link in keys.md named a page that does not exist. I corrected it, and the site builds again.",
                AssistantMessage.STATE_COMPLETE, null)), -1, new AssistantRows.Context()));
        layout(chat, w, Math.round(500 * d));
        // A ride starts with a layout at the old height without the face's room, and ends with one over the keyboard.
        chat.setKeyboardUp(true);
        layout(chat, w, Math.round(500 * d));
        layout(chat, w, Math.round(210 * d));
        assertTrue(chat.atBottom());
    }

    @Test
    public void aShorterPhoneHasItsFaceWhileTheKeyboardIsDown() {
        AssistantChatView chat = attached();
        float d = chat.getResources().getDisplayMetrics().density;
        layout(chat, Math.round(360 * d), Math.round(390 * d));
        assertTrue(chat.botCellDp() > 0f);
        assertEquals(chat.botCellDp() * d, chat.sheet().cellPx(), 0.01f);
        // Half that size is too small to read: over the keyboard there is none, and no gap for one.
        chat.setKeyboardUp(true);
        layout(chat, Math.round(360 * d), Math.round(230 * d));
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS);
        assertEquals(0, chat.bandHeightPx());
        assertEquals(0f, chat.sheet().cellPx(), 0f);
        chat.setKeyboardUp(false);
        layout(chat, Math.round(360 * d), Math.round(390 * d));
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS);
        assertEquals(chat.botCellDp() * d, chat.sheet().cellPx(), 0.01f);
    }

    /** The phone was turned with the keyboard up, so no measure at rest has told the page's height yet. */
    @Test
    public void aRideDownTellsThePageItsHeightForTheNextRideUp() {
        AssistantChatView chat = attached();
        float d = chat.getResources().getDisplayMetrics().density;
        int w = Math.round(411 * d), tall = Math.round(700 * d), low = Math.round(400 * d);
        chat.setKeyboardUp(true);
        layout(chat, w, low);
        chat.setRideCutPx(tall - low);
        chat.setKeyboardUp(false);
        layout(chat, w, tall);
        float cell = chat.sheet().cellPx();
        chat.setRideCutPx(0);
        chat.setKeyboardUp(true);
        layout(chat, w, low);
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS);
        assertEquals("half the face of the whole page", chat.botCellDp() * d, chat.sheet().cellPx(), 0.01f);
        assertTrue(cell + " " + chat.sheet().cellPx(), chat.sheet().cellPx() > 0.4f * cell);
    }

    private static void drag(View view, int px) {
        long t = android.os.SystemClock.uptimeMillis();
        float x = view.getWidth() / 2f, y = view.getHeight() * 0.8f;
        int[] actions = {android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_MOVE,
            android.view.MotionEvent.ACTION_MOVE, android.view.MotionEvent.ACTION_CANCEL};
        for (int i = 0; i < actions.length; i++) {
            android.view.MotionEvent e = android.view.MotionEvent.obtain(t, t + 20L * i, actions[i], x, y - px * Math.min(2, i) / 2f, 0);
            view.onTouchEvent(e);
            e.recycle();
        }
    }

    /** A question that is asked each time has no button for the whole chat: the two others share the row, with no hole. */
    @Test
    public void aButtonThatIsNotThereLeavesNoRoomForItself() {
        android.app.Activity activity = org.robolectric.Robolectric.buildActivity(android.app.Activity.class).setup().get();
        AssistantAnswerRow row = new AssistantAnswerRow(activity);
        for (String word : new String[] {"Run", "Always allow", "Don't run"}) {
            android.widget.TextView button = new android.widget.TextView(activity);
            button.setText(word);
            row.addView(button, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, 48));
        }
        row.getChildAt(1).setVisibility(View.GONE);
        for (int width : new int[] {1000, 40}) {
            row.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED);
            row.layout(0, 0, width, row.getMeasuredHeight());
            View run = row.getChildAt(0), dont = row.getChildAt(2);
            assertEquals("they end at the row's end", width, dont.getRight());
            assertEquals("and at its foot", row.getMeasuredHeight(), dont.getBottom());
            int gap = width == 1000 ? dont.getLeft() - run.getRight() : dont.getTop() - run.getBottom();
            assertEquals("one gap apart", AssistantUi.dp(activity, 2), gap);
        }
    }

    /** Seen on an emulator: what a program printed came in before the thread was laid out at its end, and stayed below it. */
    @Test
    public void theEndIsFollowedWhileItsLastRowStillGrows() {
        AssistantChatView chat = attached();
        float d = chat.getResources().getDisplayMetrics().density;
        int w = Math.round(360 * d), h = Math.round(420 * d);
        layout(chat, w, h);
        StringBuilder said = new StringBuilder("Let me see.");
        for (int i = 0; i < 40; i++) said.append("\n\nLine ").append(i);
        AssistantRows.Context context = new AssistantRows.Context();
        context.generatingId = 2;
        AssistantJob runs = AssistantJob.NONE.with("make", AssistantJob.State.RUNNING, null, 0, false, AssistantJob.Kind.PROGRAM, -1, false);
        for (String printed : new String[] {"", "one\ntwo\nthree\nfour"}) {
            context.job = runs.lastBecame(AssistantJob.State.RUNNING, null, printed);
            boolean follow = printed.isEmpty() || chat.followsEnd();
            chat.adapter().submit(AssistantRows.build(Arrays.asList(user(1, "build it"),
                answer(2, said.toString(), AssistantMessage.STATE_STREAMING, null)), -1, context));
            if (follow) chat.followEnd();
        }
        layout(chat, w, h);
        assertTrue(chat.atBottom());
        for (int i = 0; i < 3; i++) drag(chat.thread(), -200);
        assertFalse("the user reads further up", chat.followsEnd());
    }

    private static List<TextView> seen(View view) {
        List<TextView> out = new ArrayList<>();
        if (view.getVisibility() != View.VISIBLE) return out;
        if (view instanceof TextView) out.add((TextView) view);
        else if (view instanceof android.view.ViewGroup) {
            for (int i = 0; i < ((android.view.ViewGroup) view).getChildCount(); i++) out.addAll(seen(((android.view.ViewGroup) view).getChildAt(i)));
        }
        return out;
    }

    /** Taps the line with {@code words}, and gives it; null where a tap there does nothing. */
    private static View tap(AssistantChatView chat, String words) {
        for (TextView view : seen(chat.thread())) {
            if (!view.getText().toString().equals(words)) continue;
            View line = view;
            while (!line.isClickable() && line != chat.thread()) line = (View) line.getParent();
            if (line == chat.thread()) return null;
            line.performClick();
            return line;
        }
        return null;
    }

    /** What the thread shows, in order; the line with {@code tapped} is tapped first, where one is named. */
    private static String said(AssistantChatView chat, String tapped) {
        if (tapped != null) tap(chat, tapped);
        layout(chat, chat.getWidth(), chat.getHeight());
        StringBuilder out = new StringBuilder();
        for (TextView view : seen(chat.thread())) out.append(out.length() == 0 ? "" : " | ").append(view.getText());
        return out.toString();
    }

    private AssistantChatView worked(AssistantJob job) {
        return worked(job, new AssistantRows.Context());
    }

    private AssistantChatView worked(AssistantJob job, AssistantRows.Context context) {
        List<AssistantMessage> messages = Arrays.asList(user(1, "build it"), new AssistantMessage(2, 1, AssistantMessage.ROLE_ASSISTANT,
            "Now.\n\nDone.", AssistantMessage.STATE_COMPLETE, null, 2, null, null, null, null, null, null, null, job.toJson()));
        AssistantChatView[] made = new AssistantChatView[1];
        Context themed = themed();
        context.opened = new java.util.HashMap<>();
        AssistantChatView chat = made[0] = new AssistantChatView(themed, AssistantUi.Palette.read(new View(themed)), new AssistantThreadAdapter.Actions() {
            @Override public void copy(@NonNull String text) { }
            @Override public void share(@NonNull View at, long messageId, @NonNull String text) { }
            @Override public void retry(long messageId) { }
            @Override public void swapEarlier(long messageId, int step) { swapped += messageId + " " + step; }
            @Override public void unfold(@NonNull AssistantRows.Row row, boolean unfold) {
                context.opened.put(row.key, unfold);
                made[0].adapter().submit(AssistantRows.build(messages, -1, context));
            }
        });
        org.robolectric.Robolectric.buildActivity(android.app.Activity.class).setup().get().setContentView(chat);
        chat.adapter().submit(AssistantRows.build(messages, -1, context));
        float d = chat.getResources().getDisplayMetrics().density;
        layout(chat, Math.round(360 * d), Math.round(700 * d));
        return chat;
    }

    /** The newest three are there to follow it by, and a tap on one opens the terminal. */
    @Test
    public void aWorkingAnswersStepsAreLinesThatOpenTheTerminal() {
        int[] opened = {0};
        Context context = themed();
        AssistantChatView chat = new AssistantChatView(context, AssistantUi.Palette.read(new View(context)), new AssistantThreadAdapter.Actions() {
            @Override public void copy(@NonNull String text) { }
            @Override public void share(@NonNull View at, long messageId, @NonNull String text) { }
            @Override public void retry(long messageId) { }
            @Override public void showTerminal() { opened[0]++; }
        });
        org.robolectric.Robolectric.buildActivity(android.app.Activity.class).setup().get().setContentView(chat);
        AssistantJob job = AssistantJob.NONE;
        for (String command : new String[] {"one", "two", "three"}) job = ran(job, AssistantJob.Kind.PROGRAM, command, AssistantJob.State.DONE, "printed");
        job = job.with("four", AssistantJob.State.RUNNING, null, 0, false, AssistantJob.Kind.PROGRAM, 4, false)
            .lastBecame(AssistantJob.State.RUNNING, null, "printing");
        AssistantRows.Context rc = new AssistantRows.Context();
        rc.generatingId = 2;
        rc.job = job;
        rc.terminalTakes = rc.terminalShows = true;
        List<AssistantMessage> messages = Arrays.asList(user(1, "build it"), answer(2, "Now.", AssistantMessage.STATE_STREAMING, null));
        chat.adapter().submit(AssistantRows.build(messages, -1, rc));
        float d = chat.getResources().getDisplayMetrics().density;
        layout(chat, Math.round(360 * d), Math.round(700 * d));
        String titled = "build it | Running 4 commands | two | three | four";
        assertEquals(titled, said(chat, null));
        assertEquals("one that ended opens in its place", "build it | Running 4 commands | two | printed | three | four", said(chat, "two"));
        assertEquals(titled, said(chat, "two"));
        assertEquals(0, opened[0]);
        assertEquals(titled, said(chat, "four"));
        assertEquals(1, opened[0]);
        // No terminal takes it: the chat shows the newest line of what it prints.
        rc.terminalTakes = rc.terminalShows = false;
        chat.adapter().submit(AssistantRows.build(messages, -1, rc));
        layout(chat, Math.round(360 * d), Math.round(700 * d));
        assertEquals(titled + " | printing", said(chat, null));
    }

    private static AssistantJob ran(AssistantJob job, AssistantJob.Kind kind, String command, AssistantJob.State state, String printed) {
        return job.with(command, AssistantJob.State.RUNNING, null, 0, false, kind, 4, false).lastBecame(state, state == AssistantJob.State.DONE ? 0 : null, printed);
    }

    /** One step before a word was said, which is all of its card. */
    private static AssistantJob alone(AssistantJob.Kind kind, String command, AssistantJob.State state, String printed) {
        return AssistantJob.NONE.with(command, AssistantJob.State.RUNNING, null, 0, false, kind, 0, false)
            .lastBecame(state, state == AssistantJob.State.DONE ? 0 : null, printed);
    }

    /** Its remark, its steps and what they printed, each a tap further in. */
    @Test
    public void aFinishedAnswersWorkIsItsTitleThatOpensToEachStep() {
        AssistantJob job = ran(AssistantJob.NONE, AssistantJob.Kind.PROGRAM, "cat <<E\nmore\nE", AssistantJob.State.DONE, "more");
        job = ran(job, AssistantJob.Kind.PROGRAM, "make", AssistantJob.State.REFUSED, "");
        AssistantChatView chat = worked(job);
        assertEquals("build it | Ran cat <<E … | Done.", said(chat, null));
        // One that was refused says so at once: its line would read as if it had run.
        String open = "build it | Ran cat <<E … | Now. | cat <<E … | make | Not run | Done.";
        assertEquals(open, said(chat, "Ran cat <<E …"));
        assertEquals("build it | Ran cat <<E … | Now. | cat <<E\nmore\nE | more | make | Not run | Done.", said(chat, "cat <<E …"));
        assertEquals("nothing more to see", said(chat, null), said(chat, "make"));
        assertEquals(open, said(chat, "cat <<E\nmore\nE"));
        assertEquals("build it | Ran cat <<E … | Done.", said(chat, "Ran cat <<E …"));
    }

    @Test
    public void aStepThatFailedSaysItsCodeAndTheTitleHowManyDid() {
        AssistantJob job = ran(AssistantJob.NONE, AssistantJob.Kind.PROGRAM, "ls", AssistantJob.State.DONE, "");
        job = job.with("make", AssistantJob.State.RUNNING, null, 0, false, AssistantJob.Kind.PROGRAM, 4, false).lastBecame(AssistantJob.State.DONE, 127, "no make");
        AssistantChatView chat = worked(job);
        assertEquals("build it | Ran 2 commands | 1 failed | Done.", said(chat, null));
        assertEquals("build it | Ran 2 commands | 1 failed | Now. | ls | make | code 127 | Done.", said(chat, "Ran 2 commands"));
    }

    /** What a change did is its lines: how many at once, and which once it is opened. */
    @Test
    public void aChangeSaysHowManyLinesItTouchedAndOpensToThem() {
        AssistantJob job = ran(AssistantJob.NONE, AssistantJob.Kind.FILE, "edit site/app.js\n- old\n+ new\n+ more", AssistantJob.State.DONE, "").lastCounts(2, 1);
        AssistantChatView chat = worked(ran(job, AssistantJob.Kind.LOOK, "ls", AssistantJob.State.DONE, ""));
        assertEquals("build it | Changed app.js | Done.", said(chat, null));
        assertEquals("build it | Changed app.js | Now. | edit site/app.js | +2 −1 | ls | Done.", said(chat, "Changed app.js"));
        assertEquals("build it | Changed app.js | Now. | edit site/app.js | +2 −1 | - old\n+ new\n+ more | ls | Done.", said(chat, "edit site/app.js"));
    }

    /** An opened change can be taken back, and brought again; its line says which it is. */
    @Test
    public void aChangeIsTakenBackFromItsStep() {
        for (boolean isBack : new boolean[] {false, true}) {
            AssistantJob job = alone(AssistantJob.Kind.FILE, "edit app.js\n- old\n+ new", AssistantJob.State.DONE, "").lastCounts(1, 1)
                .earlier(0, new AssistantJob.Earlier("/a/app.js", "7", "", isBack));
            AssistantChatView chat = worked(job);
            String line = "build it | edit app.js | " + (isBack ? "Undone" : "+1 −1");
            assertEquals(line + " | Now. | Done.", said(chat, null));
            assertTrue(said(chat, "edit app.js"), said(chat, null).startsWith(line + " | - old\n+ new | " + (isBack ? "Apply" : "Put back")));
            tap(chat, isBack ? "Apply" : "Put back");
            assertEquals("2 0", swapped);
            swapped = "";
        }
    }

    private String swapped = "";

    /** Seen on a phone: over a bright wallpaper a card that is an edge alone cannot be read. */
    @Test
    public void whatIsAnEdgeStandsOnSolidGroundToo() {
        AssistantRows.Context context = new AssistantRows.Context();
        AssistantChatView chat = worked(ran(AssistantJob.NONE, AssistantJob.Kind.PROGRAM, "rm -r x", AssistantJob.State.REFUSED, ""), context);
        said(chat, chat.getContext().getString(com.termux.R.string.assistant_job_refused));
        ArrayList<View> found = new ArrayList<>();
        chat.thread().findViewsWithText(found, "rm -r x", View.FIND_VIEWS_WITH_TEXT);
        View card = found.get(0);
        while (!(card.getBackground() instanceof AssistantGround)) card = (View) card.getParent();
        assertEquals(255, android.graphics.Color.alpha(((AssistantGround) card.getBackground()).fill()));

        Work work = new Work(2);
        work.context.queued = java.util.Collections.singletonList(new AssistantEngine.Sent("and this?", java.util.Collections.emptyList()));
        work.shows("Now.", false);
        found.clear();
        work.chat.thread().findViewsWithText(found, "and this?", View.FIND_VIEWS_WITH_TEXT);
        android.graphics.drawable.GradientDrawable bubble = (android.graphics.drawable.GradientDrawable) found.get(0).getBackground();
        assertEquals(255, android.graphics.Color.alpha(bubble.getColor().getDefaultColor()));
    }

    /** Seen in a review: only a step that printed something could be opened, and the way to the terminal is under it. */
    @Test
    public void theNewestStepLeadsToTheTerminalWhateverItWas() {
        AssistantRows.Context context = new AssistantRows.Context();
        context.terminalOpens = true;
        for (AssistantJob.State state : new AssistantJob.State[] {AssistantJob.State.DONE, AssistantJob.State.REFUSED}) {
            for (AssistantJob.Kind kind : new AssistantJob.Kind[] {AssistantJob.Kind.PROGRAM, AssistantJob.Kind.LOOK}) {
                AssistantChatView chat = worked(alone(kind, "mkdir x", state, ""), context);
                assertFalse(said(chat, null).contains("Open in Workspace"));
                assertTrue(state + " " + kind, said(chat, "mkdir x").contains("Open in Workspace"));
                // With a remark over it, it has a title, and that opens to it.
                chat = worked(ran(AssistantJob.NONE, kind, "mkdir x", state, ""), context);
                assertFalse(said(chat, null).contains("Open in Workspace"));
                assertTrue(state + " " + kind, said(chat, seen(chat.thread()).get(1).getText().toString()).contains("Open in Workspace"));
            }
        }
    }

    @Test
    public void aTappedLineKeepsTheFocusAndTheThreadStaysThoughMoreIsWritten() {
        AssistantChatView chat = longChat(new AssistantMessage(2, 1, AssistantMessage.ROLE_ASSISTANT, "Now.\n\nDone.",
            AssistantMessage.STATE_COMPLETE, null, 2, null, null, null, null, null, null, null,
            alone(AssistantJob.Kind.PROGRAM, "make", AssistantJob.State.DONE, "one\ntwo\nthree\nfour\nfive").toJson()));
        int top = topOf(chat, "make");
        chat.followEnd();
        View line = tap(chat, "make");
        assertTrue("a new view would have lost it", line.isAttachedToWindow());
        // What is written before the next layout finds the thread at its end still.
        assertFalse(chat.followsEnd());
        ShadowLooper.idleMainLooper();
        layout(chat, chat.getWidth(), chat.getHeight());
        assertEquals(top, topOf(chat, "make"));
    }

    /** Seen on a phone: who read further up while the answer was still written had the words go up under their eyes. */
    @Test
    public void whatIsReadFurtherUpStaysWhileTheAnswerGrows() {
        AssistantChatView chat = longChat(writing("one"));
        List<AssistantMessage> messages = new ArrayList<>();
        for (int i = 0; i < 20; i++) messages.add(user(10 + i, "and " + i));
        StringBuilder said = new StringBuilder("one");
        for (int i = 0; i < 40; i++) said.append("\nline ").append(i);
        List<AssistantMessage> now = new ArrayList<>(messages);
        now.add(writing(said.toString()));
        chat.submit(AssistantRows.build(now, -1, new AssistantRows.Context()));
        chat.followEnd();
        layout(chat, chat.getWidth(), chat.getHeight());
        assertTrue(chat.atBottom());
        // Inside the answer, whose own top is out of view.
        drag(chat.thread(), -120);
        layout(chat, chat.getWidth(), chat.getHeight());
        assertFalse(chat.followsEnd());
        View answer = chat.thread().getLayoutManager().findViewByPosition(chat.adapter().getItemCount() - 1);
        int top = answer.getTop();
        for (int i = 0; i < 10; i++) {
            said.append("\nmore ").append(i);
            now.set(20, writing(said.toString()));
            chat.submit(AssistantRows.build(now, -1, new AssistantRows.Context()));
            layout(chat, chat.getWidth(), chat.getHeight());
            assertEquals("after " + i, top, chat.thread().getLayoutManager().findViewByPosition(chat.adapter().getItemCount() - 1).getTop());
        }
        // The end is followed again by who goes back to it.
        chat.scrollToEnd();
        layout(chat, chat.getWidth(), chat.getHeight());
        assertTrue(chat.followsEnd());
    }

    private static AssistantMessage writing(String said) {
        return new AssistantMessage(2, 1, AssistantMessage.ROLE_ASSISTANT, said, AssistantMessage.STATE_STREAMING, null, 2, null, null, null, null, null);
    }

    @Test
    public void whatAStepOpensComesUnderItAtTheEndOfTheThread() {
        AssistantJob job = alone(AssistantJob.Kind.PROGRAM, "make", AssistantJob.State.DONE, "one\ntwo\nthree\nfour\nfive");
        opensUnderItself("make", new AssistantMessage(2, 1, AssistantMessage.ROLE_ASSISTANT, "Now.\n\nDone.", AssistantMessage.STATE_COMPLETE,
            null, 2, null, null, null, null, null, null, null, job.toJson()));
    }

    @Test
    public void whatThinkingOpensComesUnderItAtTheEndOfTheThread() {
        opensUnderItself("Thought", new AssistantMessage(2, 1, AssistantMessage.ROLE_ASSISTANT, "Done.", AssistantMessage.STATE_COMPLETE,
            null, 2, null, null, null, "one\ntwo\nthree\nfour\nfive", null));
    }

    /** The thread is laid out from its end: what a line of {@code last} opens there would push the line itself up. */
    private static void opensUnderItself(String line, AssistantMessage last) {
        AssistantChatView chat = longChat(last);
        int[] tops = new int[3];
        for (int i = 0; i < 3; i++) {
            String thread = said(chat, i == 0 ? null : line);
            assertEquals(i == 1, thread.contains("five"));
            tops[i] = topOf(chat, line);
        }
        assertEquals("opened", tops[0], tops[1]);
        assertEquals("closed", tops[0], tops[2]);
    }

    private static int topOf(AssistantChatView chat, String line) {
        android.graphics.Rect at = new android.graphics.Rect();
        for (TextView view : seen(chat.thread())) {
            if (view.getText().toString().equals(line)) chat.thread().offsetDescendantRectToMyCoords(view, at);
        }
        return at.top;
    }

    /** A chat that ends with {@code last}, longer than the room it has. */
    private static AssistantChatView longChat(AssistantMessage last) {
        AssistantChatView chat = attached();
        List<AssistantMessage> messages = new ArrayList<>();
        for (int i = 0; i < 20; i++) messages.add(user(10 + i, "and " + i));
        messages.add(last);
        chat.adapter().submit(AssistantRows.build(messages, -1, new AssistantRows.Context()));
        float d = chat.getResources().getDisplayMetrics().density;
        // The window lays it out as large as the test does.
        chat.setLayoutParams(new android.widget.FrameLayout.LayoutParams(Math.round(360 * d), Math.round(500 * d)));
        layout(chat, Math.round(360 * d), Math.round(500 * d));
        return chat;
    }

    /** What a title opens comes under it, which is what the user looks at. */
    @Test
    public void whatATitleOpensComesUnderIt() {
        AssistantChatView chat = attached();
        float d = chat.getResources().getDisplayMetrics().density;
        int w = Math.round(360 * d), h = Math.round(420 * d);
        AssistantJob job = AssistantJob.NONE;
        StringBuilder said = new StringBuilder();
        for (int i = 0; i < 12; i++) {
            said.append(i == 0 ? "" : "\n\n").append("Now part ").append(i);
            job = job.with("make", AssistantJob.State.DONE, null, 0, false, AssistantJob.Kind.PROGRAM, said.length(), false);
        }
        List<AssistantMessage> messages = Arrays.asList(user(1, "build it"), new AssistantMessage(2, 1, AssistantMessage.ROLE_ASSISTANT,
            said + "\n\nDone.", AssistantMessage.STATE_COMPLETE, null, 2, null, null, null, null, null, null, null, job.toJson()));
        AssistantRows.Context context = new AssistantRows.Context();
        chat.adapter().submit(AssistantRows.build(messages, -1, context));
        layout(chat, w, h);
        View line = chat.thread().getLayoutManager().findViewByPosition(1);
        int top = line.getTop();
        for (boolean open : new boolean[] {true, false}) {
            context.opened = java.util.Collections.singletonMap("j2", open);
            chat.keepInPlace("j2", () -> chat.adapter().submit(AssistantRows.build(messages, -1, context)));
            layout(chat, w, h);
            View card = chat.thread().getLayoutManager().findViewByPosition(1);
            assertEquals(open, card.getHeight() > 300 * d);
            assertEquals(top, card.getTop());
        }
    }

    /** A title's colour tells of it: that is said too. */
    @Test
    public void aTitleSaysThatTheWorkTouchedSomethingOfTheUsers() {
        for (Risk risk : new Risk[] {Risk.OVERWRITE, Risk.CHANGE}) {
            AssistantChatView chat = attached();
            float d = chat.getResources().getDisplayMetrics().density;
            AssistantJob job = AssistantJob.NONE;
            for (int i = 0; i < 5; i++) {
                job = job.with("edit", AssistantJob.State.DONE, null, 0, false, AssistantJob.Kind.PROGRAM, i == 2 ? risk : Risk.CHANGE, 4, false);
            }
            chat.adapter().submit(AssistantRows.build(Arrays.asList(user(1, "tidy"), new AssistantMessage(2, 1, AssistantMessage.ROLE_ASSISTANT,
                "So.\n\nDone.", AssistantMessage.STATE_COMPLETE, null, 2, null, null, null, null, null, null, null, job.toJson())), -1, new AssistantRows.Context()));
            layout(chat, Math.round(360 * d), Math.round(700 * d));
            String steps = chat.getResources().getQuantityString(com.termux.R.plurals.assistant_work_commands, 5, 5);
            ArrayList<View> found = new ArrayList<>();
            chat.thread().findViewsWithText(found, steps, View.FIND_VIEWS_WITH_TEXT);
            assertEquals(1, found.size());
            CharSequence said = found.get(0).getContentDescription();
            assertEquals(risk == Risk.CHANGE ? null : steps + ". " + chat.getContext().getString(com.termux.R.string.assistant_step_own), said == null ? null : said.toString());
        }
    }

    /** Seen with eight apps: the card's end stood in view, and the line on who waits was scrolled away. */
    @Test
    public void aSummaryTallerThanTheRoomIsReadFromItsSentence() {
        AssistantChatView chat = attached();
        float d = chat.getResources().getDisplayMetrics().density;
        int w = Math.round(360 * d), h = Math.round(420 * d);
        layout(chat, w, h);
        List<AssistantMissed.App> apps = new ArrayList<>();
        for (int i = 0; i < AssistantMissed.MAX_APPS; i++) apps.add(new AssistantMissed.App("p" + i, "App " + i, "k", "Says something", ""));
        AssistantMessage summed = new AssistantMessage(2, 1, AssistantMessage.ROLE_ASSISTANT, "Sara waits for an answer",
            AssistantMessage.STATE_COMPLETE, null, 2, null, null, null, null, null,
            new AssistantMissed(AssistantMissed.Kind.SUMMARY, apps, Arrays.asList("Clock")).toJson());
        chat.adapter().submit(AssistantRows.build(Arrays.asList(user(1, "What did I miss?"), summed), -1, new AssistantRows.Context()));
        layout(chat, w, h);
        chat.followEnd();
        layout(chat, w, h);
        View sentence = chat.thread().getLayoutManager().findViewByPosition(chat.adapter().readFrom());
        assertTrue(sentence != null && sentence.getTop() >= 0);
        assertFalse(chat.atBottom());
        for (int i = 0; i < 40 && !chat.atBottom(); i++) drag(chat.thread(), 200);
        layout(chat, w, h);
        assertTrue("Scrolled by the user, it stays there", chat.atBottom());
    }

    /** Seen with thirty steps: the list opened on its last ones, with the one at hand far above. */
    @Test
    public void anOpenChecklistIsSeenFromItsTopAndStaysThereWhileTheWorkGoesOn() {
        for (int steps : new int[] {3, 40}) {
            Work work = new Work(steps);
            work.shows("Now.", false);
            assertTrue(work.chat.atBottom());
            tap(work.chat, work.line);
            work.lay();
            int top = work.listTop();
            assertTrue(steps + " steps, at " + top, top >= AssistantChatView.readTopPx(work.chat.thread()) && top < work.h / 2);
            assertEquals("a short one is seen whole", steps == 3, work.chat.atBottom());
            if (steps == 3) continue;
            // A program prints, the model says something, takes the next step, and says its last.
            work.job = work.job.lastBecame(AssistantJob.State.RUNNING, null, "one\ntwo");
            work.shows("Now.", false);
            assertEquals(top, work.listTop());
            work.shows("Now.\n\nThen the tests.", false);
            assertEquals(top, work.listTop());
            work.job = work.job.with("test", AssistantJob.State.RUNNING, null, 0, false, AssistantJob.Kind.PROGRAM, 22, false);
            // Two renders can come before one is laid out.
            work.submit("Now.\n\nThen the tests.", false);
            work.shows("Now.\n\nThen the tests.\n\nAll of it", false);
            assertEquals(top, work.listTop());
            work.shows("Now.\n\nThen the tests.\n\nAll of it is done.", true);
            assertTrue("with the list gone, its last words are what there is to read", work.chat.atBottom());
        }
    }

    /** The user's place in the list, or over it, is theirs. */
    @Test
    public void whatIsReadBesideAnOpenChecklistStaysWhereItIs() {
        for (int scroll : new int[] {300, -300}) {
            Work work = new Work(40);
            work.shows("Now.", false);
            tap(work.chat, work.line);
            work.lay();
            drag(work.chat.thread(), scroll);
            work.lay();
            View first = work.chat.thread().getChildAt(0);
            int before = scroll > 0 ? work.listTop() : topOf(work.chat, first);
            work.shows("Now.\n\nThen the tests.", false);
            work.job = work.job.with("test", AssistantJob.State.RUNNING, null, 0, false, AssistantJob.Kind.PROGRAM, 22, false);
            work.shows("Now.\n\nThen the tests.", false);
            assertEquals(before, scroll > 0 ? work.listTop() : topOf(work.chat, first));
        }
    }

    /** A question that waits stands under the steps: the list is no last row then, and opens the same. */
    @Test
    public void aLongChecklistOverAQueuedQuestionOpensAtItsTop() {
        Work work = new Work(40);
        work.context.queued = java.util.Collections.singletonList(new AssistantEngine.Sent("and this?", java.util.Collections.emptyList()));
        work.shows("Now.", false);
        work.chat.followEnd();
        work.lay();
        tap(work.chat, work.line);
        work.lay();
        assertTrue(work.listTop() >= AssistantChatView.readTopPx(work.chat.thread()) && work.listTop() < work.h / 2);
    }

    /** Over a bright wallpaper the face and the words beside it were lost: they stand on a bubble, wherever the face is. */
    @Test
    public void theFaceStandsOnABubbleWithTheWordsBesideIt() {
        Work work = new Work(4);
        float d = work.chat.getResources().getDisplayMetrics().density;
        android.graphics.RectF bubble = work.chat.face().bubble();
        assertTrue("the empty page has none", bubble.isEmpty());
        work.chat.showEmpty(false);
        work.shows("Now.", false);
        work.chat.followEnd();
        work.lay();
        View words = null;
        for (TextView view : seen(work.chat.thread())) if (view.getText().toString().equals(work.line)) words = view;
        assertEquals("it holds the step it is at", words.getWidth() + AssistantThreadAdapter.FACE_ROOM_WIDE_DP * d, bubble.width(), 1f);
        assertEquals((AssistantThreadAdapter.FACE_ROOM_HIGH_DP - 2 * AssistantThreadAdapter.FACE_GROUND_IN_DP) * d, bubble.height(), 1f);
        assertEquals(topOf(work.chat, words) + AssistantThreadAdapter.FACE_GROUND_IN_DP * d, bubble.top, 1f);
        float middle = work.chat.face().view().getTranslationX() + work.chat.face().view().getWidth() / 2f, foot = bubble.bottom;
        tap(work.chat, work.line);
        work.lay();
        assertTrue("and every step once they are open", bubble.height() > 3 * AssistantThreadAdapter.FACE_ROOM_HIGH_DP * d / 2f);
        for (TextView view : seen(work.chat.thread())) if (view.getText().toString().startsWith("1/4\n")) ((View) view.getParent()).performClick();
        work.lay();
        work.shows("Now. Done.", true);
        work.chat.followEnd();
        work.lay();
        assertEquals("the face alone, once the answer is there", AssistantThreadAdapter.FACE_ROOM_WIDE_DP * d, bubble.width(), 1f);
        View row = work.chat.thread().getLayoutManager().findViewByPosition(work.chat.adapter().facePosition());
        String copies = work.chat.getResources().getString(com.termux.R.string.assistant_copy);
        View copy = null;
        for (View button : row.getTouchables()) if (copies.contentEquals(String.valueOf(button.getContentDescription()))) copy = button;
        assertEquals("what is beside a face that stays stands there", 0f, copy.getTranslationX(), 0f);
        assertEquals("where it stood", middle, work.chat.face().view().getTranslationX() + work.chat.face().view().getWidth() / 2f, 1f);
        assertEquals(foot, bubble.bottom, 1f);
        for (int i = 0; i < 6; i++) drag(work.chat.thread(), -200);
        work.chat.face().frame(android.view.animation.AnimationUtils.currentAnimationTimeMillis());
        assertTrue("out of view with its row: " + bubble + " of " + work.chat.thread().getHeight(), bubble.isEmpty() || bubble.top >= work.chat.thread().getHeight());
    }

    /** The words beside the face change at once; its bubble goes to their end, and from there on with the next ones. */
    @Test
    public void theBubbleGoesToTheEndOfItsWords() {
        Work work = new Work(4);
        AssistantChatFace face = work.chat.face();
        work.chat.showEmpty(false);
        work.shows("Now.", false);
        work.chat.followEnd();
        work.lay();
        org.robolectric.util.ReflectionHelpers.callStaticMethod(android.animation.ValueAnimator.class, "setDurationScale",
            org.robolectric.util.ReflectionHelpers.ClassParameter.from(float.class, 1f));
        try {
            long at = android.view.animation.AnimationUtils.currentAnimationTimeMillis() + 10_000L;
            face.frame(at);
            float was = face.bubble().right, foot = face.bubble().bottom;
            work.job = ran(work.job, AssistantJob.Kind.PLAN, "2/4 Part 2, which has a good deal more to say for itself\n●\tPart 1", AssistantJob.State.DONE, "");
            work.submit("Now.", false);
            layout(work.chat, work.w, work.h);
            face.frame(at + 100L);
            assertEquals("it sets out from where it ended", was, face.bubble().right, 1f);
            face.frame(at + 180L);
            float half = face.bubble().right;
            assertEquals(foot, face.bubble().bottom, 1f);
            face.frame(at + 100L + AssistantChatFace.STEP_MS);
            float end = face.bubble().right;
            assertTrue("on its way: " + was + " " + half + " " + end, half > was + 5f && half < end - 5f);
            face.frame(at + 1000L);
            assertEquals(end, face.bubble().right, .01f);
            // A new chat: the face goes back to the page, and the bubble with it, as large as the face and fading.
            work.chat.showEmpty(true);
            face.frame(at + 2000L);
            face.frame(at + 2030L);
            assertTrue("round the face: " + face.bubble(), face.bubble().width() >= AssistantThreadAdapter.FACE_ROOM_WIDE_DP);
            face.frame(at + 2000L + AssistantChatFace.LARGE_MS);
            assertTrue("gone with the last of the way", face.bubble().isEmpty());
        } finally {
            org.robolectric.shadows.ShadowValueAnimator.reset();
        }
    }

    /** An answer at work with a checklist, in a chat longer than its page. */
    private static final class Work {
        final AssistantChatView chat = attached();
        final AssistantRows.Context context = new AssistantRows.Context();
        final String line;
        final int w, h;
        AssistantJob job;

        Work(int steps) {
            float d = chat.getResources().getDisplayMetrics().density;
            w = Math.round(360 * d);
            h = Math.round(640 * d);
            chat.setLayoutParams(new android.widget.FrameLayout.LayoutParams(w, h));
            line = "1/" + steps + " Part 1";
            StringBuilder list = new StringBuilder(line);
            for (int i = 1; i <= steps; i++) list.append(i == 1 ? "\n●\tPart " : "\n○\tPart ").append(i);
            job = ran(AssistantJob.NONE, AssistantJob.Kind.PLAN, list.toString(), AssistantJob.State.DONE, "")
                .with("make", AssistantJob.State.RUNNING, null, 0, false, AssistantJob.Kind.PROGRAM, 4, false);
        }

        /** As the page does with each word and step. */
        void submit(String text, boolean done) {
            context.generatingId = done ? 0 : 2;
            context.job = done ? AssistantJob.NONE : job;
            List<AssistantMessage> messages = new ArrayList<>();
            for (int i = 0; i < 20; i++) messages.add(user(10 + i, "and " + i));
            messages.add(done ? new AssistantMessage(2, 1, AssistantMessage.ROLE_ASSISTANT, text, AssistantMessage.STATE_COMPLETE, null, 2,
                null, null, null, null, null, null, null, job.toJson()) : answer(2, text, AssistantMessage.STATE_STREAMING, null));
            boolean follow = chat.followsEnd();
            chat.submit(AssistantRows.build(messages, -1, context));
            if (follow) chat.followEnd();
        }

        void shows(String text, boolean done) {
            submit(text, done);
            lay();
        }

        void lay() {
            for (int i = 0; i < 2; i++) {
                layout(chat, w, h);
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            }
        }

        /** Where the checklist's own line is, its steps under it. */
        int listTop() {
            for (TextView view : seen(chat.thread())) {
                if (view.getText().toString().startsWith("1/")) return topOf(chat, view);
            }
            throw new AssertionError("no checklist in view");
        }
    }

    private static int topOf(AssistantChatView chat, View line) {
        android.graphics.Rect at = new android.graphics.Rect();
        chat.thread().offsetDescendantRectToMyCoords(line, at);
        return at.top;
    }

    @Test
    public void aKeyboardThatDoesNotRideMovesTheFaceThoughTheAnswerKeepsGrowing() {
        AssistantChatView chat = attached();
        float d = chat.getResources().getDisplayMetrics().density;
        int w = Math.round(411 * d), h = Math.round(700 * d);
        layout(chat, w, h);
        chat.setKeyboardUp(true);
        for (int i = 0; i < 12; i++) {
            layout(chat, w, h);
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS);
        }
        layout(chat, w, h);
        assertTrue(chat.botCellDp() > 0f);
        assertEquals(chat.botCellDp() * d, chat.sheet().cellPx(), 0.01f);
    }

    @Test
    public void recentChatsShowAtMostThreeRowsAndNoneWithoutChats() {
        AssistantChatView chat = newChat();
        chat.setRecent(Arrays.asList(
            new AssistantChatView.Recent(1, "A", "Today"), new AssistantChatView.Recent(2, "B", "Today"),
            new AssistantChatView.Recent(3, "C", "Today"), new AssistantChatView.Recent(4, "D", "Today")));
        assertEquals(3, chat.recentRowCount());
        chat.setRecent(new ArrayList<>());
        assertEquals(0, chat.recentRowCount());
    }

    @Test
    public void theLineAboutThisPhoneShowsOnlyForAModelOnIt() {
        AssistantChatView chat = newChat();
        chat.showEmpty(true);
        assertFalse(chat.isSublineShown());
        chat.setOnDevice(true);
        assertTrue(chat.isSublineShown());
    }

    private static String visibleText(View root, String wanted) {
        if (root.getVisibility() != View.VISIBLE) return null;
        if (root instanceof TextView && wanted.contentEquals(((TextView) root).getText())) return wanted;
        if (root instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) root;
            for (int i = 0; i < g.getChildCount(); i++) {
                String r = visibleText(g.getChildAt(i), wanted);
                if (r != null) return r;
            }
        }
        return null;
    }
}
