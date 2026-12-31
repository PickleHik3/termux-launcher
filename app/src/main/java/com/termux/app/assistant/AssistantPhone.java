package com.termux.app.assistant;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.graphics.PixelFormat;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.OneShotPreDrawListener;

import com.termux.R;
import com.termux.ai.TaiFeaturePlans;
import com.termux.ai.TaiFunction;
import com.termux.app.assistant.phone.PhoneControl;
import com.termux.app.theme.AppOnlyWallpaperColors;

import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The Assistant at work in the phone's other apps, as the user sees it (ADR 0087): a line over every app with Stop, the
 * question it has, and the way back to the chat at the end. A touch of the user's anywhere else stops it until they
 * let it go on. Main thread, but for what {@link PhoneControl} tells.
 */
final class AssistantPhone implements PhoneControl.Listener, AssistantInbox.Listener, AssistantEngine.Listener {
    /** The way back to the chat goes by itself; the chat is on the phone's notifications as well. */
    private static final long DONE_MS = 15_000L;
    private static final int WIDEST_DP = 480, BESIDE_DP = 8, TITLE_DP = 64, TALL_DP = 600;

    @Nullable private static AssistantPhone sInstance;

    private final Context app;
    /** Where the phone's screen is let go of, which takes a moment. */
    private final Executor away = work -> new Thread(work, "assistant-phone").start();
    final PhoneControl control;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable seen;
    private PhoneControl.State state = PhoneControl.State.NONE;
    private volatile long chat;
    /** How its answer ended. */
    private boolean failed;
    @Nullable private AssistantPhoneView view;
    /**
     * Whether the launcher was left. It is stopped seconds later at times, and Stop has to stand over the next app
     * before anything is done there.
     */
    private boolean left;

    private AssistantPhone(@NonNull Context app) {
        this.app = app;
        control = PhoneControl.forApp(app);
        seen = control::seen;
        control.listen(this);
        if (app instanceof Application) ((Application) app).registerActivityLifecycleCallbacks(fronts);
    }

    /** It watches the engine from then on. */
    @NonNull
    static synchronized AssistantPhone getInstance(@NonNull Context app) {
        if (sInstance == null) {
            AssistantPhone phone = new AssistantPhone(app.getApplicationContext());
            sInstance = phone;
            phone.main.post(() -> {
                AssistantEngine.watch(phone);
                AssistantInbox.shared().addListener(phone);
            });
        }
        return sInstance;
    }

    /** Whether the user sees the questions of that chat over the app they are about. */
    static synchronized boolean shows(long chatId) {
        return sInstance != null && sInstance.control.isSeen(chatId);
    }

    /** What the user opened to that chat goes with it. */
    static synchronized void chatDeleted(long chatId) {
        if (sInstance != null) sInstance.control.forget(chatId);
    }

    @Override
    public void onPhone(@NonNull PhoneControl.State state, long chatId) {
        main.post(() -> {
            this.state = state;
            chat = chatId;
            main.removeCallbacks(seen);
            if (state == PhoneControl.State.DONE) main.postDelayed(seen, DONE_MS);
            show();
        });
    }

    @Override
    public void onInbox() {
        if (state != PhoneControl.State.NONE) show();
    }

    @Override
    public void onMessageChanged(long chatId, long messageId) {
        // Told on another thread, and with every word.
        if (chatId == chat && filling.compareAndSet(false, true)) main.postDelayed(fill, FILL_MS);
    }

    private static final long FILL_MS = 200L;
    private final AtomicBoolean filling = new AtomicBoolean();
    private final Runnable fill = () -> {
        filling.set(false);
        fill();
    };

    private void fill() {
        Conversation.Live live = view == null ? null : AssistantEngine.getInstance(app).live(chat);
        if (live != null) view.fill(done(AssistantStatus.does(chat, live).plan, live.job == null ? 0 : live.job.steps.size()));
    }

    /**
     * How much of the work is done, 0 to 1: by its checklist, on which the step it is at counts half, and with none a
     * part of what is left with every step, as nobody knows then how many there will be.
     */
    static float done(@Nullable String plan, int steps) {
        String[] at = plan == null ? new String[0] : AssistantPlanView.at(plan);
        try {
            if (at.length == 2 && Integer.parseInt(at[1]) > 0) return (Integer.parseInt(at[0]) - .5f) / Integer.parseInt(at[1]);
        } catch (NumberFormatException e) {
            // A list that does not count is none.
        }
        return steps / (steps + 3f);
    }

    @Override
    public void onChatsChanged() {
    }

    @Override
    public void onEnded(long chatId, long messageId, @NonNull String state, @NonNull String said) {
        if (!control.ended(chatId)) return;
        failed = AssistantMessage.STATE_ERROR.equals(state);
        away.execute(control::letGo);
        // Who stopped it knows.
        if (AssistantMessage.STATE_STOPPED.equals(state)) control.seen();
    }

    @Nullable
    private AssistantAskView.Question question() {
        for (AssistantStatus.Asked each : AssistantInbox.shared().asking()) {
            if (each.chatId == chat && state != PhoneControl.State.DONE) {
                return new AssistantAskView.Question(each.messageId, each.step, each.what, AssistantModelPresenter.nameOf(app,
                    TaiFeaturePlans.modelOf(app, TaiFunction.ASSISTANT), false));
            }
        }
        return null;
    }

    private void show() {
        WindowManager windows = app.getSystemService(WindowManager.class);
        if (windows == null) return;
        AssistantAskView.Question question = question();
        boolean told = isTold(state, question != null, !left && AssistantInbox.shared().isInFront(), AssistantInbox.shared().isSeen(chat));
        if (state == PhoneControl.State.NONE || told || !Settings.canDrawOverlays(app)) {
            hide(windows);
            // The way to the chat was found.
            if (told && state == PhoneControl.State.DONE) control.seen();
            return;
        }
        boolean first = view == null;
        if (view == null) {
            // The launcher's own colours, as its page has them.
            view = new AssistantPhoneView(AppOnlyWallpaperColors.wrap(new ContextThemeWrapper(app, R.style.Theme_TermuxActivity_DayNight_NoActionBar)), actions);
        }
        view.show(state, failed, question);
        fill();
        WindowManager.LayoutParams params = params(question != null);
        try {
            AssistantPhoneView shown = view;
            if (first) windows.addView(shown, params);
            else windows.updateViewLayout(shown, params);
            OneShotPreDrawListener.add(shown, () -> shown.post(() -> {
                if (view != shown) return;
                int[] at = new int[2];
                shown.getLocationOnScreen(at);
                control.stands(new int[] {at[0], at[1], at[0] + shown.getWidth(), at[1] + shown.getHeight()});
            }));
        } catch (RuntimeException e) {
            // The permission was taken back: the tool refuses its next step for it.
            view = null;
        }
    }

    /**
     * Whether the launcher, when it is {@code inFront}, says all of this itself: it has a place for its questions and for
     * what is finished, and the chat's own page has Stop. None has the way out of a pause.
     */
    static boolean isTold(@NonNull PhoneControl.State state, boolean asks, boolean inFront, boolean chatSeen) {
        return inFront && (asks || state == PhoneControl.State.DONE || state != PhoneControl.State.PAUSED && chatSeen);
    }

    private void hide(@NonNull WindowManager windows) {
        if (view == null) return;
        control.stands(null);
        try {
            windows.removeView(view);
        } catch (RuntimeException ignored) {
            // It was never there.
        }
        view = null;
    }

    /** Where it begins. A question leaves the app's title in sight: it says who a message goes to. */
    static int top(@NonNull Context context, boolean asks) {
        return AssistantUi.dp(context, asks && context.getResources().getConfiguration().screenHeightDp >= TALL_DP ? TITLE_DP + BESIDE_DP : BESIDE_DP);
    }

    @NonNull
    private WindowManager.LayoutParams params(boolean asks) {
        android.util.DisplayMetrics screen = app.getResources().getDisplayMetrics();
        int most = Math.min(screen.widthPixels - 2 * AssistantUi.dp(app, BESIDE_DP), AssistantUi.dp(app, WIDEST_DP));
        int flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
            | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED;
        // A phone that locks itself would end the work half way.
        if (state == PhoneControl.State.WORKS) flags |= WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(asks ? most : WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, flags, PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        params.y = top(app, asks);
        params.setTitle(app.getString(R.string.assistant_title));
        return params;
    }

    private final Application.ActivityLifecycleCallbacks fronts = new Application.ActivityLifecycleCallbacks() {
        @Override
        public void onActivityResumed(@NonNull Activity activity) {
            // Beside another app it is no longer all there is to see.
            left = activity.isInMultiWindowMode();
            if (state != PhoneControl.State.NONE) show();
        }

        @Override
        public void onActivityPaused(@NonNull Activity activity) {
            left = true;
            if (state != PhoneControl.State.NONE) show();
        }

        @Override public void onActivityCreated(@NonNull Activity activity, @Nullable Bundle saved) { }
        @Override public void onActivityStarted(@NonNull Activity activity) { }
        @Override public void onActivityStopped(@NonNull Activity activity) { }
        @Override public void onActivitySaveInstanceState(@NonNull Activity activity, @NonNull Bundle out) { }
        @Override public void onActivityDestroyed(@NonNull Activity activity) { }
    };

    private final AssistantPhoneView.Actions actions = new AssistantPhoneView.Actions() {
        @Override
        public void stop() {
            AssistantEngine.getInstance(app).stop(chat);
        }

        @Override
        public void goOn() {
            control.goOn();
        }

        @Override
        public void openChat() {
            app.startActivity(AssistantEntry.chat(app, chat));
            control.seen();
        }

        @Override
        public void touchedElsewhere(boolean finger) {
            control.touched(finger, question() != null);
        }

        @Override
        public void redress() {
            WindowManager windows = app.getSystemService(WindowManager.class);
            if (windows == null || view == null) return;
            hide(windows);
            show();
        }

        @Override
        public void answer(long messageId, int step, @NonNull AssistantApprovals.Answer answer) {
            AssistantApprovals.shared().answer(messageId, step, answer);
        }

        @Override
        public void choose(long messageId, int step, @NonNull String choice) {
            AssistantApprovals.shared().choose(messageId, step, choice);
        }
    };
}
