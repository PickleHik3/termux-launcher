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
import com.termux.app.notice.TerminalDress;
import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalSession;

/**
 * The Assistant in the Workspace it works in, while the AI page is away: a small card at the upper right of
 * that Workspace, with the face that watches and Stop, and words once it needs the user. It is there only while the user
 * looks at that Workspace, and leaves a moment after the answer. Main thread.
 */
final class AssistantAway {

    /** The panes the chats work in, as the card needs them. */
    interface Shells {
        /** The shell of a chat's pane, the one opened last for 0; null when it is gone. */
        @Nullable TerminalSession paneShell(long chatId, int pane);

        /** Where it stands, and the upper right terminal beside it; false while its Workspace is not looked at. */
        boolean onScreen(@NonNull TerminalSession shell, @NonNull Rect text, @NonNull Rect corner);

        /** What a note over a terminal wears. */
        @Nullable TerminalDress.Source dress();
    }

    interface Host {
        /** The window's layer the card stands in; null when there is none. */
        @Nullable ViewGroup layer();

        void stop();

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

    private boolean away, shown, stopped;
    private long chatId, doneAt;
    @Nullable private AssistantJob.Step step;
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
        step = null;
        doneAt = 0L;
        stopped = false;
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
        stopped = true;
        host.stop();
    }

    private void look() {
        main.removeCallbacks(look);
        if (!away) return;
        long answer = runner.generatingMessageId(), now = SystemClock.uptimeMillis();
        AssistantJob job = answer <= 0L ? null : runner.liveJob(answer);
        boolean works = job != null && job.workspace() != null;
        if (works) {
            chatId = runner.generatingChatId();
            step = job.last();
            if (doneAt != 0L) stopped = false;
            doneAt = 0L;
        } else if (step == null) {
            // Nothing in a Workspace so far.
            if (runner.isGenerating()) main.postDelayed(look, LOOK_MS);
            else end();
            return;
        } else if (doneAt == 0L) {
            doneAt = now;
        }
        boolean over = doneAt != 0L && now - doneAt >= (stopped ? STOPPED_MS : DONE_MS);
        // Nobody sees it: there is nothing to say goodbye to.
        if (over || doneAt != 0L && !shown) {
            leave();
            return;
        }
        place();
        if (shown && card != null) {
            boolean asks = works && step.state == AssistantJob.State.ASKING;
            card.say(works ? asks ? AssistantAwayCard.Says.ASKS : AssistantAwayCard.Says.WORKS
                : stopped ? AssistantAwayCard.Says.STOPPED : AssistantAwayCard.Says.DONE);
            if (!works) {
                if (doneAt == now) watch.onEnd();
            } else {
                watch.onStep(step, screen, now);
                if (!asks && screen != null) watch.look(screen, now);
            }
        }
        main.postDelayed(look, LOOK_MS);
    }

    /** Puts the card where the Workspace has its upper right corner, or away while it is not looked at. */
    private void place() {
        TerminalSession shell = shells.paneShell(chatId, step == null || step.workspace == null ? 0 : step.pane);
        ViewGroup layer = host.layer();
        boolean here = shell != null && layer != null && layer.getWindowVisibility() == View.VISIBLE
            && shells.onScreen(shell, text, corner);
        screen = here ? shell.getEmulator() : null;
        // A Workspace on its way in is waited for.
        boolean stands = here && corner.right == stood.right && corner.top == stood.top;
        if (here) stood.set(corner);
        else stood.setEmpty();
        if (!here) hide();
        else if (stands) show(layer);
    }

    private void show(@NonNull ViewGroup layer) {
        AssistantAwayCard now = card;
        if (now == null) {
            card = now = new AssistantAwayCard(context, shells.dress(), this::stop, () -> host.open(chatId));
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
