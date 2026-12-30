package com.termux.privileged.phone;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.UiAutomation;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.Binder;
import android.os.Build;
import android.os.Bundle;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.util.Log;
import android.view.InputDevice;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeoutException;

/**
 * Reads the screen and acts on it with the shell's rights: the half of the Assistant's phone control that runs in
 * Shizuku's or root's process. It goes through Android's own test connection, as {@code uiautomator} does, but stays
 * connected between steps, so a look costs milliseconds and no program is started for it.
 *
 * <p>It decides nothing: which app may be used and what is asked about is the launcher's. It only makes sure that an
 * element is still what it was when it was last read, so a yes to one button never presses another.
 */
public final class ScreenDriver {
    /** Not to switch off what helps the user use the phone, as the connection does by itself. */
    private static final int KEEP_SERVICES = UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES;
    /** The connection makes every app report its screen; it is let go when nothing was asked for this long. */
    private static final long IDLE_MS = 20_000L;
    private static final long OTHERS_MOST_MS = 3_000L;
    private static final String TAKEN = "another program on this phone reads the screen now, and Android lets one at a time. Tell the user.";
    private static final long STARTS_MOST_MS = 4_000L, STOP_MOST_MS = 3_000L;
    private static final long AGAIN_MS = 100L, ANSWERS_MOST_MS = 1_500L;
    private static final long QUIET_MS = 250L, SETTLED_MOST_MS = 2_500L;
    private static final int NODES_MOST = 3_000, DEPTH_MOST = 60, TEXT_MOST = 300;
    private static final int PICTURE_SIDE = 1280, PICTURE_QUALITY = 70;
    /** The screen's edges belong to Android's own gestures. */
    private static final float EDGE = 0.12f;

    /** Said when it is no longer there or something else; the caller looks again. */
    static final String CHANGED = "changed";
    private static final String NO_STOP = "the Stop button was not on the screen just then";

    private final android.os.Handler idle;
    private final Runnable letGo = this::disconnect;
    @Nullable private UiAutomation automation;
    /** Android's own end of it, which keeps the rotation. */
    @Nullable private Object connection;
    /** The elements of the last look, by their number in it, in the order they stand: each before what is inside it. */
    private final List<AccessibilityNodeInfo> nodes = new ArrayList<>();
    /** What each of them said then, and the number of the first after it that is not inside it. */
    private final List<String> words = new ArrayList<>();
    private final List<Integer> ends = new ArrayList<>();
    private int look;
    /** All that the last look showed. */
    private String shows = "";
    private boolean silent = true;

    public ScreenDriver() {
        HandlerThread thread = new HandlerThread("phone-idle");
        thread.start();
        idle = new android.os.Handler(thread.getLooper());
    }

    /**
     * Does what {@code request} says and answers with the screen as it is then: a line of JSON, and after it the bytes
     * of a picture when one was asked for. {@code own}: the launcher's package, whose windows are never read or touched.
     * {@code app}: the one the caller knows to be in front; nothing is done to another.
     */
    @NonNull
    public byte[] ask(@NonNull String request) {
        // Android lets only the one who connected disconnect, and a launcher's call would do it in the launcher's name.
        long caller = Binder.clearCallingIdentity();
        try {
            return answer(request);
        } finally {
            Binder.restoreCallingIdentity(caller);
        }
    }

    @NonNull
    private synchronized byte[] answer(@NonNull String request) {
        idle.removeCallbacks(letGo);
        JSONObject answer = new JSONObject();
        byte[] picture = new byte[0];
        try {
            JSONObject asked = new JSONObject(request);
            String own = asked.optString("own");
            if (asked.optString("do").equals("end")) {
                disconnect();
                return bytes(answer.put("ok", true), picture);
            }
            UiAutomation ua = connect();
            Rect stopAt = rect(asked.optJSONArray("stopAt"));
            // To leave is always possible; anything else only with Stop in the user's reach.
            String problem = asked.optString("do").matches("tap|hold|type|enter|scroll") && !stopShows(ua, own) ? NO_STOP : null;
            if (problem == null) switch (asked.getString("do")) {
                case "look":
                    break;
                case "picture":
                    // Not of a screen where another app stands beside the one that may be seen.
                    problem = alone(ua, asked, own) ? null : CHANGED;
                    if (problem == null) picture = picture(ua, answer, own);
                    break;
                case "tap":
                    problem = tap(ua, asked, own, false);
                    break;
                case "hold":
                    problem = tap(ua, asked, own, true);
                    break;
                case "type":
                    problem = type(ua, asked, own);
                    break;
                case "enter":
                    problem = enter(ua, asked);
                    break;
                case "scroll":
                    problem = scroll(ua, asked, own);
                    break;
                case "key":
                    if (!ua.performGlobalAction(asked.getInt("key"))) problem = "Android refused it";
                    break;
                case "open":
                    problem = open(asked.getString("component"));
                    break;
                default:
                    problem = "unknown request";
            }
            if (problem != null) answer.put("problem", problem);
            if (!asked.optString("do").equals("look") || asked.optBoolean("settle")) settle(ua);
            // One that starts has nothing to read yet, and until then the launcher is still the one in front.
            boolean opens = problem == null && asked.optString("do").equals("open");
            long until = SystemClock.uptimeMillis() + STARTS_MOST_MS;
            // A step that shows no effect yet may have been met by an app that is slow to answer.
            boolean acted = problem == null && asked.optString("do").matches("tap|hold|enter|scroll|key");
            String before = shows;
            long answered = SystemClock.uptimeMillis() + ANSWERS_MOST_MS;
            long shown = 0L;
            read(ua, own, stopAt, answer);
            while (true) {
                String app = answer.optString("app");
                boolean starts = app.isEmpty() || opens && app.equals(own);
                // Stop comes up a moment after the launcher is left. What covers it stays longer: the launcher waits for that.
                boolean waits = !starts && !app.equals(own) && !answer.optBoolean("stop") && !answer.optBoolean("covered");
                if (waits && shown == 0L) shown = SystemClock.uptimeMillis() + STOP_MOST_MS;
                shows = app + answer.optJSONArray("nodes");
                // Nor has it answered with a page that is still empty; an app that never says anything is not waited for.
                boolean answers = acted && (shows.equals(before) || !silent && saysNothing());
                if (SystemClock.uptimeMillis() > (starts ? until : waits ? shown : answers ? answered : 0L)) break;
                SystemClock.sleep(AGAIN_MS);
                settle(ua);
                read(ua, own, stopAt, answer);
            }
            silent = saysNothing();
        } catch (Throwable e) {
            // The other side has a user waiting: it is told, whatever it was.
            answer = new JSONObject();
            try {
                Throwable cause = e instanceof java.lang.reflect.InvocationTargetException && e.getCause() != null ? e.getCause() : e;
                answer.put("problem", TAKEN.equals(cause.getMessage()) ? TAKEN : cause.getClass().getSimpleName() + ": " + cause.getMessage());
                answer.put("broken", true);
            } catch (JSONException never) {
                throw new IllegalStateException(never);
            }
            disconnect();
        }
        idle.postDelayed(letGo, IDLE_MS);
        return bytes(answer, picture);
    }

    /** {@code answer} to be read by another process, which may be slower than a pipe is long. */
    @NonNull
    public static ParcelFileDescriptor piped(@NonNull byte[] answer) {
        try {
            ParcelFileDescriptor[] pipe = ParcelFileDescriptor.createPipe();
            Thread writes = new Thread(() -> {
                try (ParcelFileDescriptor.AutoCloseOutputStream out = new ParcelFileDescriptor.AutoCloseOutputStream(pipe[1])) {
                    out.write(answer);
                } catch (IOException e) {
                    // Nobody reads it any more.
                }
            }, "phone-answer");
            writes.setDaemon(true);
            writes.start();
            return pipe[0];
        } catch (IOException e) {
            throw new IllegalStateException("no pipe: " + e.getMessage(), e);
        }
    }

    @NonNull
    private static byte[] bytes(@NonNull JSONObject answer, @NonNull byte[] picture) {
        byte[] line = (answer + "\n").getBytes(java.nio.charset.StandardCharsets.UTF_8);
        byte[] all = java.util.Arrays.copyOf(line, line.length + picture.length);
        System.arraycopy(picture, 0, all, line.length, picture.length);
        return all;
    }

    /** Connects. Android has one such connection for the whole phone: another program's is waited for a moment. */
    @NonNull
    private UiAutomation connect() throws ReflectiveOperationException {
        if (automation != null) return automation;
        long until = SystemClock.uptimeMillis() + OTHERS_MOST_MS;
        while (true) {
            try {
                UiAutomation ua = connectNow();
                if (ua != null) return ua;
                if (SystemClock.uptimeMillis() > until) throw new IllegalStateException(TAKEN);
                SystemClock.sleep(QUIET_MS);
            } catch (java.lang.reflect.InvocationTargetException e) {
                String why = String.valueOf(e.getCause() == null ? null : e.getCause().getMessage());
                if (!why.contains("already registered")) throw e;
                if (SystemClock.uptimeMillis() > until) throw new IllegalStateException(TAKEN);
                SystemClock.sleep(QUIET_MS);
            }
        }
    }

    /** Hidden from apps, but not from a program started by the shell. Null when Android took it back at once. */
    @Nullable
    private UiAutomation connectNow() throws ReflectiveOperationException {
        HandlerThread thread = new HandlerThread("phone-screen");
        thread.start();
        Class<?> type = Class.forName("android.app.IUiAutomationConnection");
        Object connection = Class.forName("android.app.UiAutomationConnection").getDeclaredConstructor().newInstance();
        java.lang.reflect.Constructor<UiAutomation> made = UiAutomation.class.getDeclaredConstructor(Looper.class, type);
        made.setAccessible(true);
        UiAutomation ua = made.newInstance(thread.getLooper(), connection);
        java.lang.reflect.Method connect = UiAutomation.class.getDeclaredMethod("connect", int.class);
        connect.setAccessible(true);
        try {
            connect.invoke(ua, KEEP_SERVICES);
        } catch (ReflectiveOperationException e) {
            thread.quitSafely();
            throw e;
        }
        automation = ua;
        this.connection = connection;
        AccessibilityServiceInfo info = ua.getServiceInfo();
        if (info == null) {
            disconnect();
            return null;
        }
        info.flags |= AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS | AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS;
        ua.setServiceInfo(info);
        return ua;
    }

    private synchronized void disconnect() {
        forget();
        UiAutomation ua = automation;
        automation = null;
        if (ua == null) return;
        keepRotation();
        try {
            java.lang.reflect.Method disconnect = UiAutomation.class.getDeclaredMethod("disconnect");
            disconnect.setAccessible(true);
            disconnect.invoke(ua);
        } catch (ReflectiveOperationException | RuntimeException e) {
            // Its process ends it at the latest.
            Log.w("ScreenDriver", "The screen was not let go of", e);
        }
    }

    /**
     * Android puts the rotation back to how it found it, for its tests' sake: the user would lose what they chose
     * meanwhile, and a phone locked upright would be locked on its side when a film was on. It is told to put back
     * what is chosen now.
     */
    private void keepRotation() {
        Object to = connection;
        connection = null;
        if (to == null) return;
        try {
            int chosen = setting("accelerometer_rotation") == 0 ? setting("user_rotation") : -1;
            java.lang.reflect.Field was = to.getClass().getDeclaredField("mInitialFrozenRotation");
            was.setAccessible(true);
            was.setInt(to, chosen);
        } catch (IOException | ReflectiveOperationException | RuntimeException e) {
            Log.w("ScreenDriver", "Android restores the rotation it found", e);
        }
    }

    /** One of the system's settings, asked as its own program does: this process is no app and has no way of its own. */
    private static int setting(@NonNull String name) throws IOException {
        Process asked = new ProcessBuilder("settings", "get", "system", name).redirectErrorStream(true).start();
        try (java.io.BufferedReader out = new java.io.BufferedReader(new java.io.InputStreamReader(asked.getInputStream()))) {
            return Integer.parseInt(String.valueOf(out.readLine()).trim());
        } finally {
            asked.destroy();
        }
    }

    private static void settle(@NonNull UiAutomation ua) {
        try {
            ua.waitForIdle(QUIET_MS, SETTLED_MOST_MS);
        } catch (TimeoutException e) {
            // A screen that never rests, as with a video, is read as it is.
        }
    }

    private void forget() {
        nodes.clear();
        words.clear();
        ends.clear();
    }

    @Nullable
    private static Rect rect(@Nullable JSONArray sides) {
        return sides == null ? null : new Rect(sides.optInt(0), sides.optInt(1), sides.optInt(2), sides.optInt(3));
    }

    /** Whether {@code window} is the launcher's one window that is no page of it: the Stop button. An app can have Android hide it. */
    private static boolean isStop(@NonNull AccessibilityWindowInfo window, @NonNull String own) {
        if (window.getType() != AccessibilityWindowInfo.TYPE_SYSTEM) return false;
        AccessibilityNodeInfo root = window.getRoot();
        return root != null && own.contentEquals(String.valueOf(root.getPackageName()));
    }

    private static boolean stopShows(@NonNull UiAutomation ua, @NonNull String own) {
        for (AccessibilityWindowInfo window : ua.getWindows()) if (isStop(window, own)) return true;
        return false;
    }

    /** The app's windows, topmost first, and which app that is. {@code stopAt}: where the launcher drew Stop. */
    private void read(@NonNull UiAutomation ua, @NonNull String own, @Nullable Rect stopAt, @NonNull JSONObject into) throws JSONException {
        forget();
        JSONArray list = new JSONArray();
        String app = null;
        boolean stop = false, covered = false;
        for (AccessibilityWindowInfo window : ua.getWindows()) {
            if (window.getType() != AccessibilityWindowInfo.TYPE_APPLICATION && window.getType() != AccessibilityWindowInfo.TYPE_SYSTEM) continue;
            AccessibilityNodeInfo root = window.getRoot();
            if (root == null || root.getPackageName() == null) continue;
            String owner = root.getPackageName().toString();
            if (isStop(window, own)) stop = true;
            else if (stopAt != null && window.getType() == AccessibilityWindowInfo.TYPE_SYSTEM) {
                Rect at = new Rect();
                window.getBoundsInScreen(at);
                covered |= at.contains(stopAt);
            }
            // Android's bars are no part of an app; a dialog of Android's own is one of the windows with the focus.
            if (window.getType() == AccessibilityWindowInfo.TYPE_SYSTEM && !window.isActive()) continue;
            if (app == null && (window.isActive() || window.isFocused())) {
                app = owner;
                into.put("title", window.getTitle() == null ? "" : window.getTitle().toString());
            }
            if (owner.equals(own)) continue;
            if (app != null && !owner.equals(app)) continue;
            walk(root, -1, 0, list);
        }
        into.put("look", ++look).put("app", app == null ? "" : app).put("nodes", list).put("stop", stop).put("covered", covered && !stop);
    }

    private boolean saysNothing() {
        for (AccessibilityNodeInfo node : nodes) if (node.getText() != null && node.getText().length() > 0 || node.getContentDescription() != null) return false;
        return true;
    }

    /** {@code under}: the number of the element it is part of that can be pressed, or -1. */
    private void walk(@NonNull AccessibilityNodeInfo node, int under, int depth, @NonNull JSONArray into) throws JSONException {
        if (nodes.size() >= NODES_MOST || depth > DEPTH_MOST) return;
        int number = -1;
        if (node.isVisibleToUser()) {
            number = nodes.size();
            nodes.add(node);
            words.add(own(node));
            ends.add(0);
            into.put(written(node, under));
        }
        int inside = number >= 0 && (node.isClickable() || node.isCheckable()) ? number : under;
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child != null) walk(child, inside, depth + 1, into);
        }
        if (number >= 0) ends.set(number, nodes.size());
    }

    @NonNull
    private static JSONObject written(@NonNull AccessibilityNodeInfo node, int under) throws JSONException {
        JSONObject out = new JSONObject();
        Rect at = new Rect();
        node.getBoundsInScreen(at);
        String type = node.getClassName() == null ? "" : node.getClassName().toString();
        out.put("type", type.substring(type.lastIndexOf('.') + 1));
        String id = node.getViewIdResourceName();
        if (id != null) out.put("id", id.substring(id.lastIndexOf('/') + 1));
        out.put("text", text(node));
        if (node.getContentDescription() != null) out.put("says", cut(node.getContentDescription()));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && node.getHintText() != null) out.put("hint", cut(node.getHintText()));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && node.getStateDescription() != null) out.put("state", cut(node.getStateDescription()));
        StringBuilder is = new StringBuilder();
        if (node.isClickable()) is.append('c');
        if (node.isEditable()) is.append('e');
        if (node.isPassword()) is.append('p');
        if (node.isScrollable()) is.append('s');
        if (node.isCheckable()) is.append(checked(node) ? 'X' : 'x');
        if (node.isSelected()) is.append('S');
        if (node.isFocused()) is.append('f');
        if (!node.isEnabled()) is.append('d');
        out.put("is", is.toString());
        out.put("at", new JSONArray().put(at.left).put(at.top).put(at.right).put(at.bottom));
        if (under >= 0) out.put("in", under);
        return out;
    }

    @SuppressWarnings("deprecation")
    private static boolean checked(@NonNull AccessibilityNodeInfo node) {
        return node.isChecked();
    }

    /** What it shows; nothing of a password, not even how long it is. */
    @NonNull
    private static String text(@NonNull AccessibilityNodeInfo node) {
        return node.isPassword() || node.getText() == null || Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && node.isShowingHintText()
            ? "" : cut(node.getText());
    }

    @NonNull
    private static String cut(@NonNull CharSequence text) {
        return text.length() <= TEXT_MOST ? text.toString() : text.subSequence(0, TEXT_MOST) + "…";
    }

    /**
     * The element of the last look, when it is still there and says the same; null when not. {@code exact}: the user
     * was asked about it, so every figure counts; else one that only counts, as a clock does, is the same.
     */
    @Nullable
    private AccessibilityNodeInfo same(@NonNull JSONObject asked) {
        int number = asked.optInt("node", -1);
        if (asked.optInt("look") != look || number < 0 || number >= nodes.size()) return null;
        AccessibilityNodeInfo node = nodes.get(number);
        if (!node.refresh() || !node.isVisibleToUser()) return null;
        String was = String.join("", words.subList(number, ends.get(number)));
        StringBuilder is = new StringBuilder();
        said(node, is, 0);
        boolean same = asked.optBoolean("exact") ? was.contentEquals(is) : counted(was).equals(counted(is.toString()));
        return same ? node : null;
    }

    @NonNull
    private static String counted(@NonNull String words) {
        return words.replaceAll("\\d+", "0");
    }

    @NonNull
    private static String own(@NonNull AccessibilityNodeInfo node) {
        return node.getViewIdResourceName() + "|" + node.getText() + "|" + node.getContentDescription() + "\n";
    }

    /** All that an element says, with what is inside it: a row that was filled anew says something else. */
    private static void said(@NonNull AccessibilityNodeInfo node, @NonNull StringBuilder into, int depth) {
        if (depth > DEPTH_MOST) return;
        if (node.isVisibleToUser()) into.append(own(node));
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child != null) said(child, into, depth + 1);
        }
    }

    /** Whether no other app shows a window of its own beside {@code asked}'s. */
    private static boolean alone(@NonNull UiAutomation ua, @NonNull JSONObject asked, @NonNull String own) {
        boolean there = false;
        for (AccessibilityWindowInfo window : ua.getWindows()) {
            if (window.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
            AccessibilityNodeInfo root = window.getRoot();
            String owner = root == null ? "" : String.valueOf(root.getPackageName());
            if (owner.equals(asked.optString("app"))) there = true;
            else if (!owner.equals(own) || window.isActive()) return false;
        }
        return there;
    }

    /** Whether what a finger would meet at that point belongs to the app it is meant for. */
    private static boolean belongs(@NonNull UiAutomation ua, @NonNull JSONObject asked, @NonNull String own, float x, float y) {
        Rect at = new Rect();
        for (AccessibilityWindowInfo window : ua.getWindows()) {
            window.getBoundsInScreen(at);
            if (!at.contains((int) x, (int) y)) continue;
            AccessibilityNodeInfo root = window.getRoot();
            if (root == null || root.getPackageName() == null) return false;
            String owner = root.getPackageName().toString();
            return !owner.equals(own) && owner.equals(asked.optString("app"));
        }
        return false;
    }

    @Nullable
    private String tap(@NonNull UiAutomation ua, @NonNull JSONObject asked, @NonNull String own, boolean hold) {
        long held = hold ? 700L : 60L;
        if (asked.has("x")) {
            int x = asked.optInt("x"), y = asked.optInt("y");
            if (!belongs(ua, asked, own, x, y)) return CHANGED;
            touch(ua, x, y, held);
            return null;
        }
        AccessibilityNodeInfo node = same(asked);
        if (node == null) return CHANGED;
        if (!node.isEnabled()) return "it is switched off now";
        // Asked of the app itself: it reaches the element whatever lies over it.
        if ((hold ? node.isLongClickable() : node.isClickable())
            && node.performAction(hold ? AccessibilityNodeInfo.ACTION_LONG_CLICK : AccessibilityNodeInfo.ACTION_CLICK)) return null;
        Rect at = new Rect();
        node.getBoundsInScreen(at);
        if (!belongs(ua, asked, own, at.centerX(), at.centerY())) return "something else lies over it";
        touch(ua, at.centerX(), at.centerY(), held);
        return null;
    }

    @Nullable
    private String type(@NonNull UiAutomation ua, @NonNull JSONObject asked, @NonNull String own) {
        AccessibilityNodeInfo node = same(asked);
        if (node == null) return CHANGED;
        if (node.isPassword()) return "it is a password field";
        String text = asked.optString("text");
        node.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
        Bundle set = new Bundle();
        set.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
        if (node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, set)) return null;
        // One that takes only keys, as a terminal does. There a new line is an Enter, which is asked about by itself.
        if (text.indexOf('\n') >= 0) return "it takes one line at a time";
        Rect at = new Rect();
        node.getBoundsInScreen(at);
        if (!belongs(ua, asked, own, at.centerX(), at.centerY())) return "something else lies over it";
        touch(ua, at.centerX(), at.centerY(), 60L);
        settle(ua);
        AccessibilityNodeInfo field = ua.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        if (field == null || field.isPassword() || !asked.optString("app").contentEquals(String.valueOf(field.getPackageName()))) return CHANGED;
        KeyEvent[] keys = KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD).getEvents(text.toCharArray());
        if (keys == null) return "it does not take this text";
        for (KeyEvent key : keys) ua.injectInputEvent(key, true);
        return null;
    }

    /** The keyboard's own Enter in the field with the focus. */
    @Nullable
    private String enter(@NonNull UiAutomation ua, @NonNull JSONObject asked) {
        AccessibilityNodeInfo field = ua.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        if (field == null) return "no field has the focus";
        if (!asked.optString("app").contentEquals(String.valueOf(field.getPackageName()))) return CHANGED;
        // What it holds is what the user was asked about.
        if (asked.has("text") && !asked.optString("text").equals(text(field))) return CHANGED;
        if (field.isPassword()) return "it is a password field";
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
            && field.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.getId())) return null;
        long now = SystemClock.uptimeMillis();
        ua.injectInputEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER, 0), true);
        ua.injectInputEvent(new KeyEvent(now, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER, 0), true);
        return null;
    }

    /** Drags the content the way that shows more of it in {@code to}: up, down, left or right. */
    @Nullable
    private String scroll(@NonNull UiAutomation ua, @NonNull JSONObject asked, @NonNull String own) {
        Rect area = new Rect();
        AccessibilityNodeInfo node = asked.has("node") ? same(asked) : null;
        if (node == null) node = largest();
        if (node != null) node.getBoundsInScreen(area);
        else {
            AccessibilityNodeInfo root = ua.getRootInActiveWindow();
            if (root == null) return CHANGED;
            root.getBoundsInScreen(area);
        }
        float w = area.width(), h = area.height(), x = area.exactCenterX(), y = area.exactCenterY();
        float x2 = x, y2 = y;
        switch (asked.optString("to")) {
            case "up":
                y = area.top + h * 0.3f;
                y2 = area.bottom - h * EDGE;
                break;
            case "left":
                x = area.left + w * 0.25f;
                x2 = area.right - w * EDGE;
                break;
            case "right":
                x = area.right - w * 0.25f;
                x2 = area.left + w * EDGE;
                break;
            default:
                y = area.bottom - h * 0.3f;
                y2 = area.top + h * EDGE;
        }
        if (!belongs(ua, asked, own, x, y)) return "something else lies over it";
        drag(ua, x, y, x2, y2);
        return null;
    }

    /** The largest of the last look that scrolls. */
    @Nullable
    private AccessibilityNodeInfo largest() {
        AccessibilityNodeInfo best = null;
        long most = 0L;
        Rect at = new Rect();
        for (AccessibilityNodeInfo node : nodes) {
            if (!node.isScrollable()) continue;
            node.getBoundsInScreen(at);
            long size = (long) at.width() * at.height();
            if (size <= most) continue;
            most = size;
            best = node;
        }
        return best;
    }

    private static void touch(@NonNull UiAutomation ua, float x, float y, long heldMs) {
        long down = SystemClock.uptimeMillis();
        finger(ua, down, down, MotionEvent.ACTION_DOWN, x, y);
        SystemClock.sleep(heldMs);
        finger(ua, down, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x, y);
    }

    /** Slow at its end, so that it does not fling past what is to be read. */
    private static void drag(@NonNull UiAutomation ua, float x, float y, float x2, float y2) {
        int steps = 24;
        long down = SystemClock.uptimeMillis();
        finger(ua, down, down, MotionEvent.ACTION_DOWN, x, y);
        for (int i = 1; i <= steps; i++) {
            float at = 1f - (1f - i / (float) steps) * (1f - i / (float) steps);
            finger(ua, down, SystemClock.uptimeMillis(), MotionEvent.ACTION_MOVE, x + (x2 - x) * at, y + (y2 - y) * at);
            SystemClock.sleep(12L);
        }
        SystemClock.sleep(80L);
        finger(ua, down, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x2, y2);
    }

    private static void finger(@NonNull UiAutomation ua, long down, long now, int action, float x, float y) {
        // No device of the phone's: the launcher's own windows tell such a touch from the user's by it.
        MotionEvent event = MotionEvent.obtain(down, now, action, x, y, 1f, 1f, 0, 1f, 1f, KeyCharacterMap.VIRTUAL_KEYBOARD, 0);
        event.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        ua.injectInputEvent(event, true);
        event.recycle();
    }

    /** From here, as Android does not let an app open another while its user looks at a third. */
    @Nullable
    private static String open(@NonNull String component) throws IOException, InterruptedException {
        // MAIN and LAUNCHER, as from an icon: an app that is open comes back as it was left.
        Process run = new ProcessBuilder("/system/bin/am", "start", "-W", "-a", "android.intent.action.MAIN", "-c",
            "android.intent.category.LAUNCHER", "-f", "0x10200000", "-n", component).redirectErrorStream(true).start();
        run.getOutputStream().close();
        ByteArrayOutputStream said = new ByteArrayOutputStream();
        byte[] buffer = new byte[1024];
        for (int n; (n = run.getInputStream().read(buffer)) > 0; ) said.write(buffer, 0, n);
        run.waitFor();
        String text = said.toString("UTF-8");
        return text.contains("Error") ? text.substring(text.indexOf("Error")).trim() : null;
    }

    /** Where Android's own bars and notifications stand: a message that comes in belongs to another app. */
    @NonNull
    private static List<Rect> notTheApps(@NonNull UiAutomation ua, @NonNull String own) {
        List<Rect> out = new ArrayList<>();
        for (AccessibilityWindowInfo window : ua.getWindows()) {
            if (window.getType() != AccessibilityWindowInfo.TYPE_SYSTEM) continue;
            AccessibilityNodeInfo root = window.getRoot();
            if (root != null && own.contentEquals(String.valueOf(root.getPackageName()))) continue;
            Rect at = new Rect();
            window.getBoundsInScreen(at);
            out.add(at);
        }
        return out;
    }

    /** What the app shows as a JPEG; what it keeps from pictures is black in it, and so is what is not its own. */
    @NonNull
    private static byte[] picture(@NonNull UiAutomation ua, @NonNull JSONObject into, @NonNull String own) throws IOException, JSONException {
        List<Rect> others = notTheApps(ua, own);
        Bitmap shot = ua.takeScreenshot();
        if (shot == null) throw new IOException("Android gave no picture");
        // One may have come up just then.
        others.addAll(notTheApps(ua, own));
        float by = Math.min(1f, PICTURE_SIDE / (float) Math.max(shot.getWidth(), shot.getHeight()));
        Bitmap plain = shot.copy(Bitmap.Config.ARGB_8888, true);
        shot.recycle();
        Canvas over = new Canvas(plain);
        Paint black = new Paint();
        for (Rect other : others) over.drawRect(other, black);
        Bitmap small = by >= 1f ? plain : Bitmap.createScaledBitmap(plain, Math.round(plain.getWidth() * by), Math.round(plain.getHeight() * by), true);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        small.compress(Bitmap.CompressFormat.JPEG, PICTURE_QUALITY, out);
        into.put("wide", small.getWidth()).put("high", small.getHeight()).put("times", plain.getWidth() / (double) small.getWidth());
        return out.toByteArray();
    }
}
