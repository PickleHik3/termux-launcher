package com.termux.app.assistant.phone;

import android.app.KeyguardManager;
import android.content.ComponentName;
import android.content.Context;
import android.os.PowerManager;
import android.provider.Settings;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * The phone in the Assistant's hand: which chat has it, which apps the user opened to that chat, what its screen showed
 * last, and whether the user took it back for a while. One chat at a time. Any thread.
 */
public final class PhoneControl {

    /** The half that reads the screen and acts on it. It blocks. */
    interface Screens {
        final class Answer {
            @NonNull final JSONObject says;
            @NonNull final byte[] picture;

            Answer(@NonNull JSONObject says, @NonNull byte[] picture) {
                this.says = says;
                this.picture = picture;
            }
        }

        @NonNull Answer ask(@NonNull JSONObject request) throws IOException;
    }

    interface Apps {
        @NonNull PhoneRules.App of(@NonNull String name);

        /** What an icon of it opens; null for one without. */
        @Nullable ComponentName opens(@NonNull String name);

        /** The packages of the apps called {@code said}; those called much like it where there is none. */
        @NonNull List<String> named(@NonNull String said);
    }

    /** How it stands, for what the user sees over the apps. */
    public enum State { NONE, WORKS, PAUSED, DONE }

    public interface Listener {
        /** On any thread. */
        void onPhone(@NonNull State state, long chatId);
    }

    /** Nothing was done, and this is why; for the model. */
    static final class Refused extends Exception {
        Refused(@NonNull String why) {
            super(why);
        }
    }

    /** The driver lets go of the screen after 20 s: what is asked later may have to wait until it has it again. */
    private static final long READY_MS = 15_000L;
    private static final long LOOK_MS = 200L, STANDS_MOST_MS = 10_000L, COVERED_MOST_MS = 20_000L, COVERED_LOOK_MS = 700L;

    final Apps apps;
    final PhoneRules rules;
    private final Screens screens;
    /** Why nothing may be done on the phone now, whoever asks; null when it may. */
    private final Supplier<String> blocked;
    private final Supplier<Set<String>> closed;
    private final String own;

    private final Map<Long, Set<String>> opened = new HashMap<>();
    private long chat;
    private State state = State.NONE;
    @Nullable private Listener listener;
    @Nullable private volatile PhoneScreen screen;
    /** How many of the phone's points one of the picture's is; 0 when the last step took none. */
    private volatile double times;
    /** Whether the user touched the screen since it was read last. */
    private boolean theirs;
    private long answeredMs;
    private boolean answered;

    PhoneControl(@NonNull Screens screens, @NonNull Apps apps, @NonNull PhoneRules rules, @NonNull String own,
                 @NonNull Supplier<String> blocked, @NonNull Supplier<Set<String>> closed) {
        this.screens = screens;
        this.apps = apps;
        this.rules = rules;
        this.own = own;
        this.blocked = blocked;
        this.closed = closed;
    }

    /** The phone's own, as Settings › AI › Experimental has it. */
    @NonNull
    public static PhoneControl forApp(@NonNull Context context) {
        Context app = context.getApplicationContext();
        PhoneSettings settings = new PhoneSettings(app);
        PhoneWords words;
        try {
            words = new PhoneWords(new InputStreamReader(app.getAssets().open("assistant/phone-words.txt"), StandardCharsets.UTF_8));
        } catch (IOException e) {
            // Part of the app: without it nothing would be asked about.
            throw new IllegalStateException(e);
        }
        return new PhoneControl(new PhoneLane(app), new PhoneApps(app), new PhoneRules(words, app.getPackageName()), app.getPackageName(), () -> {
            if (!settings.isOn()) return "Phone control is switched off. Only the user can switch it on, in Settings › AI › Experimental.";
            if (!Settings.canDrawOverlays(app)) return "The user has to allow the launcher to display over other apps first, in Settings › AI › Experimental.";
            KeyguardManager lock = app.getSystemService(KeyguardManager.class);
            PowerManager power = app.getSystemService(PowerManager.class);
            return lock != null && lock.isKeyguardLocked() || power != null && !power.isInteractive()
                ? "The phone is locked. Nothing is done on it until the user unlocks it: tell them where you stand." : null;
        }, settings::closed);
    }

    /** {@code sees}: whether the model takes images. */
    @NonNull
    public PhoneTool tool(@NonNull Context context, @NonNull BooleanSupplier sees) {
        return new PhoneTool(this, new PhoneSaid(context.getApplicationContext()), new PhoneSettings(context)::isOn, sees);
    }

    public void listen(@NonNull Listener listener) {
        this.listener = listener;
    }

    /** Why nothing can be done for that chat now; null when it can. */
    @Nullable
    synchronized String refuses(long chatId) {
        String why = blocked.get();
        if (why != null) return why;
        if (chat != 0L && chat != chatId && (state == State.WORKS || state == State.PAUSED)) return "Another chat works on the phone's screen now. Tell the user.";
        return null;
    }

    /** Why {@code app} is closed to it; null when the user may be asked for it. */
    @Nullable
    String closed(@NonNull PhoneRules.App app) {
        return rules.closed(app, closed.get());
    }

    synchronized boolean isOpened(long chatId, @NonNull String name) {
        return opened.getOrDefault(chatId, Collections.emptySet()).contains(name);
    }

    /** The user said yes to {@code name} for that chat; it holds until the launcher ends. */
    synchronized void opened(long chatId, @NonNull String name) {
        opened.computeIfAbsent(chatId, id -> new HashSet<>()).add(name);
    }

    /** What was in front when the phone was last looked at for that chat; null when it was not. */
    @Nullable
    synchronized PhoneScreen screen(long chatId) {
        return chat == chatId ? screen : null;
    }

    /** What one point of the last picture is on the phone; 0 without one. */
    double times() {
        return times;
    }

    /**
     * Sends {@code request} for that chat, once the user has given the phone back when they took it, and keeps what
     * the screen shows then.
     */
    @NonNull
    Screens.Answer act(long chatId, @NonNull JSONObject request, @NonNull BooleanSupplier cancelled) throws IOException, Refused {
        String refused = refuses(chatId);
        if (refused != null) throw new Refused(refused);
        synchronized (this) {
            // One that was stopped has ended already, and nobody would end it again.
            if (cancelled.getAsBoolean()) throw new Refused("Stopped.");
            if (chat != chatId) {
                screen = null;
                times = 0;
            }
            chat = chatId;
            if (state != State.PAUSED) become(State.WORKS);
        }
        given(chatId, cancelled);
        try {
            if (!answered || System.nanoTime() / 1_000_000L - answeredMs > READY_MS) {
                asked(new JSONObject().put("do", "ready"));
                given(chatId, cancelled);
            }
            synchronized (this) {
                request.put("theirs", theirs);
            }
            boolean stood = stopAt != null;
            Screens.Answer answer;
            acts = true;
            try {
                answer = asked(request);
            } finally {
                acts = false;
            }
            PhoneScreen now = new PhoneScreen(answer.says);
            // A busy phone draws the button late, and a notification lies over it for some seconds: no app hides it then.
            if (hidden(now) && (now.covered || !stood && waited(() -> stopAt == null, STANDS_MOST_MS, cancelled))) {
                String problem = answer.says.optString("problem");
                long until = System.nanoTime() + COVERED_MOST_MS * 1_000_000L;
                do {
                    answer = asked(new JSONObject().put("do", "look").put("settle", true));
                    now = new PhoneScreen(answer.says);
                } while (hidden(now) && now.covered && System.nanoTime() < until && waited(() -> true, COVERED_LOOK_MS, cancelled));
                if (!problem.isEmpty()) answer.says.put("problem", problem);
                else if (!hidden(now) && request.optString("do").equals("picture")) {
                    answer = asked(request);
                    now = new PhoneScreen(answer.says);
                }
            }
            synchronized (this) {
                screen = now;
                times = answer.says.optDouble("times", 0);
                if (state != State.PAUSED) theirs = false;
            }
            return answer;
        } catch (JSONException e) {
            throw new IOException("The phone's screen could not be read.", e);
        }
    }

    /** Waits until the user gives the phone back, when they took it. */
    private void given(long chatId, @NonNull BooleanSupplier cancelled) throws Refused {
        synchronized (this) {
            while (state == State.PAUSED && !cancelled.getAsBoolean()) {
                try {
                    wait(LOOK_MS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new Refused("Stopped.");
                }
            }
            if (cancelled.getAsBoolean()) throw new Refused("Stopped.");
        }
        // The user may have locked it, or used another app, meanwhile.
        String refused = refuses(chatId);
        if (refused != null) throw new Refused(refused);
    }

    @NonNull
    private Screens.Answer asked(@NonNull JSONObject request) throws IOException, JSONException {
        int[] at = stopAt;
        request.put("own", own).put("stopAt", at == null ? null : new JSONArray(at));
        Screens.Answer answer = screens.ask(request);
        answeredMs = System.nanoTime() / 1_000_000L;
        answered = !answer.says.optBoolean("broken");
        if (answer.says.optBoolean("broken")) throw new IOException("The phone's screen could not be read: " + answer.says.optString("problem"));
        return answer;
    }

    /** Whether the user is in an app and does not see Stop. */
    private boolean hidden(@NonNull PhoneScreen now) {
        return !now.stop && !now.app.isEmpty() && !now.app.equals(own);
    }

    /** Where Stop was drawn over the apps, its four sides; null while it is not. An app can still have Android hide it. */
    @Nullable private volatile int[] stopAt;

    public synchronized void stands(@Nullable int[] at) {
        stopAt = at;
        notifyAll();
    }

    /** Waits as long as {@code still} holds, {@code mostMs} at most; false when the user stopped or took the phone meanwhile. */
    private synchronized boolean waited(@NonNull BooleanSupplier still, long mostMs, @NonNull BooleanSupplier cancelled) {
        long until = System.nanoTime() + mostMs * 1_000_000L;
        while (still.getAsBoolean() && System.nanoTime() < until) {
            if (state != State.WORKS || cancelled.getAsBoolean()) return false;
            try {
                wait(LOOK_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return state == State.WORKS && !cancelled.getAsBoolean();
    }

    /** A touch may be its own just now. */
    private volatile boolean acts;

    /**
     * The screen was touched. By the user, it is theirs until they give it back; not while a question waits for them
     * ({@code asks}), which they may have to look something up for. {@code finger}: it surely was one.
     */
    public synchronized void touched(boolean finger, boolean asks) {
        if (state != State.WORKS || !finger && acts) return;
        theirs = true;
        if (!asks) become(State.PAUSED);
    }

    public synchronized void goOn() {
        if (state == State.PAUSED) become(State.WORKS);
        notifyAll();
    }

    /** That chat's answer ended. True when it had the phone. */
    public synchronized boolean ended(long chatId) {
        if (chat != chatId || state != State.WORKS && state != State.PAUSED) return false;
        screen = null;
        become(State.DONE);
        notifyAll();
        return true;
    }

    /** What it said at the end was seen. */
    public synchronized void seen() {
        if (state == State.DONE) become(State.NONE);
    }

    public synchronized boolean works(long chatId) {
        return chat == chatId && (state == State.WORKS || state == State.PAUSED);
    }

    /** Whether what stands over the apps for that chat was on the screen when it was read last, and the user has not gone on since. */
    public synchronized boolean isSeen(long chatId) {
        PhoneScreen last = screen;
        return works(chatId) && !theirs && last != null && last.stop && blocked.get() == null;
    }

    /** Lets go of the screen; blocks a moment. */
    public void letGo() {
        try {
            screens.ask(new JSONObject().put("do", "end").put("own", own));
        } catch (IOException | JSONException e) {
            // It lets go by itself when it is asked nothing for a while.
        }
    }

    private void become(@NonNull State next) {
        if (state == next) return;
        state = next;
        Listener told = listener;
        if (told != null) told.onPhone(next, chat);
    }
}
