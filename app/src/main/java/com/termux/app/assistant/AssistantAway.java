package com.termux.app.assistant;

import android.content.Context;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.ReducedMotion;
import com.termux.app.assistant.face.BotDirector;
import com.termux.app.assistant.face.FaceClock;
import com.termux.app.assistant.mood.MoodEngine;
import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalSession;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The Assistant in the Workspace it works in, while the AI page is away: a small card at the upper right of
 * that Workspace, with the face that watches, what it runs and Stop. It is there only while the user
 * looks at that Workspace, and leaves a moment after the answer. Chats work side by side: the card is the
 * one's whose Workspace is looked at. Main thread.
 */
final class AssistantAway {

    /** The panes the chats work in, as the card needs them. */
    interface Shells {
        /** The shell of a chat's pane, the one opened last for 0; null when it is gone. */
        @Nullable TerminalSession paneShell(long chatId, int pane);

        /** Where it stands, and the upper right terminal beside it; false while its Workspace is not looked at. */
        boolean onScreen(@NonNull TerminalSession shell, @NonNull Rect text, @NonNull Rect corner);
    }

    interface Host {
        /** The window's layer the card stands in; null when there is none. */
        @Nullable ViewGroup layer();

        void stop(long chatId);

        /** Goes to the AI page and to this chat. */
        void open(long chatId);
    }

    static final long LOOK_MS = 300L;
    /** "See the answer" stays this long. */
    static final long DONE_MS = 6_000L;
    private static final long STOPPED_MS = 2_000L;
    private static final long FADE_MS = 180L;
    private static final float INSET_DP = 8f;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Context context;
    private final Conversation.Runner runner;
    private final Shells shells;
    private final FaceClock clock;
    private final Host host;
    private final Runnable look = this::look;
    private final AssistantWatch watch;
    private final Rect text = new Rect(), corner = new Rect(), stood = new Rect();

    /** A chat that works in a Workspace, or did until a moment ago. */
    private static final class Worker {
        final long chatId;
        AssistantJob.Step step;
        boolean works, stopped;
        /** When it ended; 0 while it works. */
        long doneAt;

        Worker(long chatId) {
            this.chatId = chatId;
        }

        boolean asks() {
            return works && step.state == AssistantJob.State.ASKING;
        }
    }

    private boolean away, shown;
    private final Map<Long, Worker> workers = new LinkedHashMap<>();
    /** Whose Workspace is looked at, and whose the card is. */
    @Nullable private Worker seen;
    @Nullable private AssistantAwayCard card;
    @Nullable private BotDirector bot;
    @Nullable private TerminalEmulator screen;

    AssistantAway(@NonNull Context context, @NonNull Conversation.Runner runner, @NonNull Shells shells,
                  @NonNull FaceClock clock, @NonNull Host host) {
        this.context = context;
        this.runner = runner;
        this.shells = shells;
        this.clock = clock;
        this.host = host;
        watch = new AssistantWatch(new AssistantWatch.Face() {
            @Override public void lookAt(float col, float row) {
                if (bot == null || card == null || screen == null) return;
                float density = context.getResources().getDisplayMetrics().density;
                float x = text.left + col * screen.getCellWidthPixels(), y = text.top + row * screen.getCellHeightPixels();
                bot.lookAt(within((x - card.faceX()) / density / 82f), within((y - card.faceY()) / density / 90f));
            }

            @Override public void lookUp() {
                if (bot != null) bot.lookUp();
            }

            @Override public void show(@NonNull BotDirector.Bearing bearing) {
                if (bot != null) bot.setBearing(bearing);
            }
        });
    }

    private static float within(float cells) {
        return Math.max(-2.7f, Math.min(2.7f, cells));
    }

    /** The page is out of view, an answer still being written. */
    void start() {
        if (away) return;
        away = true;
        look();
    }

    /** The page is back, or gone for good. */
    void end() {
        away = false;
        main.removeCallbacks(look);
        workers.clear();
        seen = null;
        screen = null;
        shown = false;
        stood.setEmpty();
        watch.forget();
        if (bot != null) bot.release();
        bot = null;
        if (card != null && card.getParent() instanceof ViewGroup) ((ViewGroup) card.getParent()).removeView(card);
        card = null;
    }

    private void stop() {
        if (seen == null) return;
        seen.stopped = true;
        host.stop(seen.chatId);
    }

    private void look() {
        main.removeCallbacks(look);
        if (!away) return;
        long now = SystemClock.uptimeMillis();
        List<Long> answered = runner.generatingChats();
        for (Worker each : workers.values()) each.works = false;
        for (long chat : answered) {
            AssistantJob job = runner.liveJob(runner.generatingMessageId(chat));
            if (job == null || job.away() == null) continue;
            Worker worker = workers.get(chat);
            if (worker == null) workers.put(chat, worker = new Worker(chat));
            if (worker.doneAt != 0L) worker.stopped = false;
            worker.doneAt = 0L;
            worker.works = true;
            worker.step = job.last();
        }
        for (Iterator<Worker> i = workers.values().iterator(); i.hasNext(); ) {
            Worker each = i.next();
            if (each.works) continue;
            if (each.doneAt == 0L) each.doneAt = now;
            // Nobody sees it: there is nothing to say goodbye to.
            if (each != seen || !shown || now - each.doneAt >= (each.stopped ? STOPPED_MS : DONE_MS)) i.remove();
        }
        if (workers.isEmpty() && answered.isEmpty()) {
            leave();
            return;
        }
        place();
        Worker worker = seen;
        if (shown && card != null && worker != null) {
            // Of the Workspace it sets up, the name: the panes are seen.
            String runs = worker.step.builds() && worker.step.workspace != null ? worker.step.workspace : TerminalStep.command(worker.step.command);
            card.runs(runs.trim().split("\n", 2)[0]);
            card.say(worker.works ? worker.asks() ? AssistantAwayCard.Says.ASKS : AssistantAwayCard.Says.WORKS
                : worker.stopped ? AssistantAwayCard.Says.STOPPED : AssistantAwayCard.Says.DONE);
            if (!worker.works) {
                if (worker.doneAt == now) watch.onEnd();
            } else {
                watch.onStep(worker.step, screen, now);
                if (!worker.asks() && screen != null) watch.look(screen, now);
            }
        }
        main.postDelayed(look, LOOK_MS);
    }

    /** Puts the card where the Workspace has its upper right corner, or away while none of theirs is looked at. */
    private void place() {
        ViewGroup layer = host.layer();
        Worker here = null;
        if (layer != null && layer.getWindowVisibility() == View.VISIBLE) {
            // Two in one Workspace, through terminals the user shares: the one that waits for them first.
            for (Worker each : workers.values()) {
                if (shellOnScreen(each) != null && (here == null || each.asks() && !here.asks() || each == seen && !here.asks())) here = each;
            }
        }
        if (here != seen) {
            stood.setEmpty();
            watch.forget();
        }
        if (here == null) {
            screen = null;
            stood.setEmpty();
            hide();
            // What it said last fades with it.
            if (seen != null && !workers.containsKey(seen.chatId)) seen = null;
            return;
        }
        seen = here;
        TerminalSession shell = shellOnScreen(here);
        screen = shell == null ? null : shell.getEmulator();
        // A Workspace on its way in is waited for.
        boolean stands = corner.right == stood.right && corner.top == stood.top;
        stood.set(corner);
        if (stands) show(layer);
    }

    /** The shell it works in, with {@link #text} and {@link #corner} set to where that stands; null while it is not looked at. */
    @Nullable
    private TerminalSession shellOnScreen(@NonNull Worker worker) {
        TerminalSession shell = shells.paneShell(worker.chatId, worker.step.workspace == null ? 0 : worker.step.pane);
        return shell != null && shells.onScreen(shell, text, corner) ? shell : null;
    }

    private void show(@NonNull ViewGroup layer) {
        AssistantAwayCard now = card;
        if (now == null) {
            card = now = new AssistantAwayCard(context, this::stop, () -> {
                if (seen != null) host.open(seen.chatId);
            });
            bot = new BotDirector(clock, new java.util.Random(), new MoodEngine(MoodEngine.PAGE_HALF_LIFE_SCALE));
            bot.setReducedMotion(ReducedMotion.isEnabled(context));
            bot.setSink(now.face());
            now.setAlpha(0f);
            layer.addView(now, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        int[] at = new int[2];
        layer.getLocationOnScreen(at);
        int inset = AssistantUi.dp(context, INSET_DP);
        now.standAt(corner.right - at[0] - inset, corner.top - at[1] + inset);
        if (shown) return;
        shown = true;
        if (bot != null) bot.setActive(true);
        fade(now, 1f, null);
    }

    private void hide() {
        if (!shown || card == null) return;
        shown = false;
        watch.forget();
        if (bot != null) bot.setActive(false);
        fade(card, 0f, null);
    }

    /** It is over: the card goes, and with it all that was kept for it. */
    private void leave() {
        away = false;
        if (shown && card != null) fade(card, 0f, this::end);
        else end();
    }

    private void fade(@NonNull AssistantAwayCard what, float to, @Nullable Runnable then) {
        what.animate().cancel();
        what.setClickable(to > 0f);
        what.setVisibility(View.VISIBLE);
        Runnable done = () -> {
            if (to == 0f) what.setVisibility(View.GONE);
            if (then != null) then.run();
        };
        if (ReducedMotion.isEnabled(context)) {
            what.setAlpha(to);
            done.run();
        } else {
            what.animate().alpha(to).setDuration(FADE_MS).withEndAction(done).start();
        }
    }
}
