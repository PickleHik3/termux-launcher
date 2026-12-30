package com.termux.privileged.phone;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.annotation.SuppressLint;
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
 * element is still what it was when it was last read ({@link ScreenPage}), so a yes to one button never presses another.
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
    /** How much of a picture is compared around a place, and how far its colours may be off, of 255. */
    private static final int PIECE = 48, PIECE_OFF_MOST = 3;
    private static final long PIECE_MOST_MS = 1_000L;

    /** Said when it is no longer there or something else; the caller looks again. */
    static final String CHANGED = "changed";
    private static final String OVER = "something else lies over it";
    private static final String BESIDE = "another app stands beside this one or over it, and it would be in the picture. Work from the list";
    private static final String NO_STOP = "the Stop button was not on the screen just then";

    private final android.os.Handler idle;
    private final Runnable letGo = this::disconnect;
    @Nullable private UiAutomation automation;
    /** Android's own end of it, which keeps the rotation. */
    @Nullable private Object connection;
    /** The last look, which outlives the connection: the user may take their time over a question. */
    private Look last = new Look();
    /** The last one's number. */
    private int look;
    /** The picture that was taken at the last look; null for none. */
    @Nullable private Bitmap shot;
    /** All that the last look showed. */
    private String shows = "";
    private boolean silent = true;

    /** One look at the screen: its elements by their number, and what they say. */
    private static final class Look {
        final List<AccessibilityNodeInfo> nodes = new ArrayList<>();
        final ScreenPage page = new ScreenPage();
        final JSONArray list = new JSONArray();
        /** The app in front; "" when Android does not say. */
        String app = "", title = "";
        /** Whether Stop is on the screen, and whether something of Android's lies over it. */
        boolean stop, covered;
    }

    public ScreenDriver() {
        HandlerThread thread = new HandlerThread("phone-idle");
        thread.start();
        idle = new android.os.Handler(thread.getLooper());
    }

    /**
     * Does what {@code request} says and answers with the screen as it is then: a line of JSON, and after it the bytes
     * of a picture when one was asked for. {@code own}: the launcher's package, whose windows are never read or touched.
     * {@code app}: the one the caller knows to be in front; nothing is done to another. {@code exact}: the user said yes to
     * this very step; {@code theirs}: and they touched the screen since it was read, so all of it has to be the same.
     * {@code drawn}: the app has no word for what the step is about, so its picture has to be the same.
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
                last = new Look();
                shot = null;
                disconnect();
                return bytes(answer.put("ok", true), picture);
            }
            UiAutomation ua = connect();
            // It may have been waited for, so the caller asks whether the step is still wanted before it asks for one.
            if (asked.optString("do").equals("ready")) {
                idle.postDelayed(letGo, IDLE_MS);
                return bytes(answer.put("ok", true), picture);
            }
            Rect stopAt = rect(asked.optJSONArray("stopAt"));
            // To leave is always possible; anything else only with Stop in the user's reach.
            String problem = asked.optString("do").matches("tap|hold|type|enter|scroll") && !stopShows(ua, own) ? NO_STOP : null;
            if (problem == null) switch (asked.getString("do")) {
                case "look":
                    break;
                case "picture":
                    // Not of a screen where another app stands beside the one that may be seen.
                    problem = notAlone(ua, asked, own);
                    if (problem == null) picture = picture(ua, answer, own);
                    // One that came up meanwhile may be in it.
                    if (problem == null) problem = notAlone(ua, asked, own);
                    if (problem != null) {
                        picture = new byte[0];
                        answer = new JSONObject();
                    }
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
                    problem = enter(ua, asked, own);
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
            if (picture.length == 0) shot = null;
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
    @SuppressLint("SoonBlockedPrivateApi") // Lint takes this for the app's own process.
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

    /** Reads the screen for {@code into}, as the new last look. {@code stopAt}: where the launcher drew Stop. */
    private void read(@NonNull UiAutomation ua, @NonNull String own, @Nullable Rect stopAt, @NonNull JSONObject into) throws JSONException {
        last = seen(ua, own, stopAt);
        into.put("look", ++look).put("app", last.app).put("title", last.title).put("nodes", last.list).put("stop", last.stop)
            .put("covered", last.covered && !last.stop);
    }

    @NonNull
    private static Look seen(@NonNull UiAutomation ua, @NonNull String own, @Nullable Rect stopAt) throws JSONException {
        Look out = new Look();
        List<ScreenPage.Window> windows = new ArrayList<>();
        List<AccessibilityNodeInfo> roots = new ArrayList<>();
        List<CharSequence> titles = new ArrayList<>();
        for (AccessibilityWindowInfo window : ua.getWindows()) {
            boolean system = window.getType() == AccessibilityWindowInfo.TYPE_SYSTEM;
            if (window.getType() != AccessibilityWindowInfo.TYPE_APPLICATION && !system) continue;
            AccessibilityNodeInfo root = window.getRoot();
            if (root == null || root.getPackageName() == null) continue;
            if (isStop(window, own)) out.stop = true;
            else if (stopAt != null && system) {
                Rect at = new Rect();
                window.getBoundsInScreen(at);
                out.covered |= at.contains(stopAt);
            }
            windows.add(new ScreenPage.Window(system, root.getPackageName().toString(), window.isActive(), window.isFocused()));
            roots.add(root);
            titles.add(window.getTitle());
        }
        ScreenPage.Window front = ScreenPage.front(windows);
        if (front == null) return out;
        out.app = front.owner;
        CharSequence title = titles.get(windows.indexOf(front));
        out.title = title == null ? "" : title.toString();
        for (int i = 0; i < windows.size(); i++) if (ScreenPage.isRead(windows.get(i), front, own)) walk(roots.get(i), i, -1, 0, out);
        return out;
    }

    private boolean saysNothing() {
        for (AccessibilityNodeInfo node : last.nodes) {
            if (node.getText() != null && node.getText().length() > 0 || node.getContentDescription() != null) return false;
        }
        return true;
    }

    /** {@code window}: its number, the topmost first. {@code under}: the number of the element it is part of that can be pressed, or -1. */
    private static void walk(@NonNull AccessibilityNodeInfo node, int window, int under, int depth, @NonNull Look into) throws JSONException {
        if (into.nodes.size() >= NODES_MOST || depth > DEPTH_MOST) return;
        int number = -1;
        boolean presses = node.isClickable() || node.isCheckable();
        if (node.isVisibleToUser()) {
            Rect at = new Rect();
            node.getBoundsInScreen(at);
            // A switch the user has turned meanwhile would be turned back.
            String on = !node.isCheckable() ? "" : checked(node) ? "|on" : "|off";
            number = into.page.add(new ScreenPage.Element(node.getViewIdResourceName() + "|" + node.getText() + "|" + node.getContentDescription() + on + "\n",
                node.isEditable(), node.isScrollable(), presses, window, at.left, at.top, at.right, at.bottom));
            into.nodes.add(node);
            into.list.put(written(node, at, under).put("window", window));
        }
        int inside = number >= 0 && presses ? number : under;
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child != null) walk(child, window, inside, depth + 1, into);
        }
        if (number >= 0) into.page.ended(number);
    }

    @NonNull
    private static JSONObject written(@NonNull AccessibilityNodeInfo node, @NonNull Rect at, int under) throws JSONException {
        JSONObject out = new JSONObject();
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

    /** The element that {@code asked} names of the last look, as it is now; null when it is gone, or says something else. */
    @Nullable
    private AccessibilityNodeInfo same(@NonNull UiAutomation ua, @NonNull JSONObject asked, @NonNull String own) throws JSONException {
        int number = asked.optInt("node", -1);
        if (asked.optInt("look") != look || number < 0 || number >= last.nodes.size()) return null;
        Look now = seen(ua, own, null);
        // Its place in the app's own tree, which stays when it is read again.
        int there = now.nodes.indexOf(last.nodes.get(number));
        boolean exact = asked.optBoolean("exact");
        if (there < 0 || !last.page.same(number, now.page, there, exact) || exact && asked.optBoolean("theirs") && !last.page.same(now.page)) return null;
        return now.nodes.get(there);
    }

    /** Whether the screen is as it was at the last look, for a step that names no element of it. */
    private boolean isSame(@NonNull UiAutomation ua, @NonNull JSONObject asked, @NonNull String own) throws JSONException {
        return asked.optInt("look") == look && (!asked.optBoolean("exact") || last.page.same(seen(ua, own, null).page));
    }

    /**
     * Whether what stands at a point is what stood there at the last look, by its place in the app and its words. When the
     * user said yes to it the whole screen counts, and what is only {@code drawn} there has to look the same too.
     */
    private boolean isSameAt(@NonNull UiAutomation ua, @NonNull JSONObject asked, @NonNull String own, int x, int y) throws JSONException {
        if (asked.optInt("look") != look) return false;
        Look now = seen(ua, own, null);
        boolean exact = asked.optBoolean("exact");
        if (exact && !last.page.same(now.page)) return false;
        int was = last.page.at(x, y), is = now.page.at(x, y);
        if (was >= 0 && is >= 0) {
            if (!last.nodes.get(was).equals(now.nodes.get(is)) || !last.page.same(was, now.page, is, exact)) return false;
        } else if (was != is) {
            return false;
        }
        if (!asked.optBoolean("drawn")) return true;
        return !(exact && asked.optBoolean("theirs")) && looksSame(ua, own, x, y);
    }

    /** Whether the piece of the screen around that point looks as in the last picture. The question over it may still be going away. */
    private boolean looksSame(@NonNull UiAutomation ua, @NonNull String own, int x, int y) {
        Bitmap was = shot;
        if (was == null) return false;
        long until = SystemClock.uptimeMillis() + PIECE_MOST_MS;
        while (true) {
            Bitmap is = theApps(ua, own);
            Bitmap small = is == null ? null : small(is);
            // Else the screen was turned.
            if (small != null && small.getWidth() == was.getWidth() && small.getHeight() == was.getHeight()) {
                float by = was.getWidth() / (float) is.getWidth();
                if (off(was, small, Math.round(x * by), Math.round(y * by)) <= PIECE_OFF_MOST) return true;
            }
            if (SystemClock.uptimeMillis() > until) return false;
            SystemClock.sleep(AGAIN_MS);
        }
    }

    /** How far the colours of two pictures of one size are off around a point, on average. */
    private static int off(@NonNull Bitmap was, @NonNull Bitmap is, int x, int y) {
        int left = Math.max(0, x - PIECE / 2), top = Math.max(0, y - PIECE / 2);
        int wide = Math.min(PIECE, was.getWidth() - left), high = Math.min(PIECE, was.getHeight() - top);
        if (wide <= 0 || high <= 0) return 255;
        int[] a = new int[wide * high], b = new int[wide * high];
        was.getPixels(a, 0, wide, left, top, wide, high);
        is.getPixels(b, 0, wide, left, top, wide, high);
        long sum = 0L;
        for (int i = 0; i < a.length; i++) {
            for (int shift = 0; shift <= 16; shift += 8) sum += Math.abs((a[i] >> shift & 255) - (b[i] >> shift & 255));
        }
        return (int) (sum / (3L * a.length));
    }

    /** Why no picture is taken: another app has a window of its own beside {@code asked}'s, or is there instead. Null when it is alone. */
    @Nullable
    private static String notAlone(@NonNull UiAutomation ua, @NonNull JSONObject asked, @NonNull String own) {
        boolean there = false, others = false;
        for (AccessibilityWindowInfo window : ua.getWindows()) {
            if (window.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
            AccessibilityNodeInfo root = window.getRoot();
            String owner = root == null ? "" : String.valueOf(root.getPackageName());
            if (owner.equals(asked.optString("app"))) there = true;
            else if (!owner.equals(own) || window.isActive()) others = true;
        }
        return !there ? CHANGED : others ? BESIDE : null;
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
    private String tap(@NonNull UiAutomation ua, @NonNull JSONObject asked, @NonNull String own, boolean hold) throws JSONException {
        long held = hold ? 700L : 60L;
        if (asked.has("x")) {
            int x = asked.optInt("x"), y = asked.optInt("y");
            if (!isSameAt(ua, asked, own, x, y) || !belongs(ua, asked, own, x, y)) return CHANGED;
            touch(ua, x, y, held);
            return null;
        }
        AccessibilityNodeInfo node = same(ua, asked, own);
        if (node == null) return CHANGED;
        if (!node.isEnabled()) return "it is switched off now";
        // Asked of the app itself: it reaches the element whatever lies over it.
        if ((hold ? node.isLongClickable() : node.isClickable())
            && node.performAction(hold ? AccessibilityNodeInfo.ACTION_LONG_CLICK : AccessibilityNodeInfo.ACTION_CLICK)) return null;
        Rect at = new Rect();
        node.getBoundsInScreen(at);
        if (!belongs(ua, asked, own, at.centerX(), at.centerY())) return OVER;
        touch(ua, at.centerX(), at.centerY(), held);
        return null;
    }

    @Nullable
    private String type(@NonNull UiAutomation ua, @NonNull JSONObject asked, @NonNull String own) throws JSONException {
        AccessibilityNodeInfo node = same(ua, asked, own);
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
        if (!belongs(ua, asked, own, at.centerX(), at.centerY())) return OVER;
        touch(ua, at.centerX(), at.centerY(), 60L);
        settle(ua);
        if (!stopShows(ua, own)) return NO_STOP;
        AccessibilityNodeInfo field = ua.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        if (field == null || field.isPassword() || !asked.optString("app").contentEquals(String.valueOf(field.getPackageName()))) return CHANGED;
        KeyEvent[] keys = KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD).getEvents(text.toCharArray());
        if (keys == null) return "it does not take this text";
        for (KeyEvent key : keys) ua.injectInputEvent(key, true);
        return null;
    }

    /** The keyboard's own Enter in the field with the focus, which is the one asked about. */
    @Nullable
    private String enter(@NonNull UiAutomation ua, @NonNull JSONObject asked, @NonNull String own) throws JSONException {
        AccessibilityNodeInfo node = asked.has("node") ? same(ua, asked, own) : null;
        if (asked.has("node") ? node == null : !isSame(ua, asked, own)) return CHANGED;
        // One of a web page knows itself that it has it; Android may name the page.
        AccessibilityNodeInfo field = node != null ? node : ua.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        if (field == null) return "no field has the focus";
        if (node != null ? !node.isFocused() : !asked.optString("app").contentEquals(String.valueOf(field.getPackageName()))) return CHANGED;
        if (field.isPassword()) return "it is a password field";
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
            && field.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.getId())) return null;
        long now = SystemClock.uptimeMillis();
        ua.injectInputEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER, 0), true);
        ua.injectInputEvent(new KeyEvent(now, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER, 0), true);
        return null;
    }

    /**
     * Shows more of the content in {@code to}: up, down, left or right. Up and down with a finger, as some pages move
     * by nothing else. Sideways only by asking what moves that way: a finger drawn across a row deletes it in many lists.
     */
    @Nullable
    private String scroll(@NonNull UiAutomation ua, @NonNull JSONObject asked, @NonNull String own) throws JSONException {
        String to = asked.optString("to");
        boolean sideways = to.equals("left") || to.equals("right"), right = to.equals("right");
        AccessibilityNodeInfo moves;
        if (asked.has("node")) {
            moves = same(ua, asked, own);
            if (moves == null) return CHANGED;
            // A slider only when it is the one that was named: that one was judged.
            for (boolean named = true; moves != null; named = false) {
                if (sideways ? aside(moves, right) != 0 && (named || !slides(moves)) : moves.isScrollable()) break;
                moves = moves.getParent();
            }
            if (moves == null) return "nothing there moves that way";
        } else {
            if (!isSame(ua, asked, own)) return CHANGED;
            moves = largest(seen(ua, own, null), sideways, right);
            if (sideways && moves == null) return "nothing here moves that way";
        }
        if (sideways) return moves.performAction(aside(moves, right)) ? null : "it is at its end";
        if (moves == null) moves = ua.getRootInActiveWindow();
        if (moves == null) return CHANGED;
        Rect area = new Rect();
        moves.getBoundsInScreen(area);
        float h = area.height(), x = area.exactCenterX();
        boolean up = to.equals("up");
        float from = up ? area.top + h * 0.3f : area.bottom - h * 0.3f, end = up ? area.bottom - h * EDGE : area.top + h * EDGE;
        if (!belongs(ua, asked, own, x, from)) return OVER;
        drag(ua, x, from, end);
        return null;
    }

    /** Whether it sets a value and moves no page. */
    private static boolean slides(@NonNull AccessibilityNodeInfo node) {
        String type = String.valueOf(node.getClassName());
        return node.getRangeInfo() != null || type.contains("SeekBar") || type.contains("Slider");
    }

    /** The largest page or list that moves that way. */
    @Nullable
    private static AccessibilityNodeInfo largest(@NonNull Look now, boolean sideways, boolean right) {
        AccessibilityNodeInfo best = null;
        long most = 0L;
        Rect at = new Rect();
        for (AccessibilityNodeInfo node : now.nodes) {
            if (sideways ? aside(node, right) == 0 || slides(node) : !node.isScrollable()) continue;
            node.getBoundsInScreen(at);
            long size = (long) at.width() * at.height();
            if (size <= most) continue;
            most = size;
            best = node;
        }
        return best;
    }

    /** The action that shows more of {@code node} at that side; 0 for one that moves no such way. */
    private static int aside(@NonNull AccessibilityNodeInfo node, boolean right) {
        List<AccessibilityNodeInfo.AccessibilityAction> offers = node.getActionList();
        AccessibilityNodeInfo.AccessibilityAction by = right ? AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_RIGHT
            : AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_LEFT;
        if (offers.contains(by)) return by.getId();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            by = right ? AccessibilityNodeInfo.AccessibilityAction.ACTION_PAGE_RIGHT : AccessibilityNodeInfo.AccessibilityAction.ACTION_PAGE_LEFT;
            if (offers.contains(by)) return by.getId();
        }
        // Older ones know only on and back, which for a list that goes down is down and up.
        AccessibilityNodeInfo.CollectionInfo holds = node.getCollectionInfo();
        String type = String.valueOf(node.getClassName());
        boolean lies = type.contains("Horizontal") || type.contains("Pager") || type.contains("SeekBar") || holds != null && holds.getRowCount() == 1 && holds.getColumnCount() > 1;
        by = right ? AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD : AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD;
        return lies && offers.contains(by) ? by.getId() : 0;
    }

    private static void touch(@NonNull UiAutomation ua, float x, float y, long heldMs) {
        long down = SystemClock.uptimeMillis();
        finger(ua, down, down, MotionEvent.ACTION_DOWN, x, y);
        SystemClock.sleep(heldMs);
        finger(ua, down, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x, y);
    }

    /** Up or down, slow at its end, so that it does not fling past what is to be read. */
    private static void drag(@NonNull UiAutomation ua, float x, float y, float y2) {
        int steps = 24;
        long down = SystemClock.uptimeMillis();
        finger(ua, down, down, MotionEvent.ACTION_DOWN, x, y);
        for (int i = 1; i <= steps; i++) {
            float at = 1f - (1f - i / (float) steps) * (1f - i / (float) steps);
            finger(ua, down, SystemClock.uptimeMillis(), MotionEvent.ACTION_MOVE, x, y + (y2 - y) * at);
            SystemClock.sleep(12L);
        }
        SystemClock.sleep(80L);
        finger(ua, down, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x, y2);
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

    /**
     * Where Android's own bars, its notifications and the keyboard stand: a message that comes in belongs to another app,
     * and a keyboard may offer what was copied in one.
     */
    @NonNull
    private static List<Rect> notTheApps(@NonNull UiAutomation ua, @NonNull String own) {
        List<Rect> out = new ArrayList<>();
        for (AccessibilityWindowInfo window : ua.getWindows()) {
            if (window.getType() == AccessibilityWindowInfo.TYPE_APPLICATION) continue;
            AccessibilityNodeInfo root = window.getRoot();
            if (root != null && own.contentEquals(String.valueOf(root.getPackageName()))) continue;
            Rect at = new Rect();
            window.getBoundsInScreen(at);
            out.add(at);
        }
        return out;
    }

    /** The screen now; what the app keeps from pictures is black in it, and so is what is not its own. */
    @Nullable
    private static Bitmap theApps(@NonNull UiAutomation ua, @NonNull String own) {
        List<Rect> others = notTheApps(ua, own);
        Bitmap shot = ua.takeScreenshot();
        if (shot == null) return null;
        // One may have come up just then.
        others.addAll(notTheApps(ua, own));
        Bitmap plain = shot.copy(Bitmap.Config.ARGB_8888, true);
        shot.recycle();
        Canvas over = new Canvas(plain);
        Paint black = new Paint();
        for (Rect other : others) over.drawRect(other, black);
        return plain;
    }

    @NonNull
    private static Bitmap small(@NonNull Bitmap plain) {
        int[] size = ScreenPage.small(plain.getWidth(), plain.getHeight(), PICTURE_SIDE);
        return size[0] == plain.getWidth() ? plain : Bitmap.createScaledBitmap(plain, size[0], size[1], true);
    }

    /** What the app shows as a JPEG. */
    @NonNull
    private byte[] picture(@NonNull UiAutomation ua, @NonNull JSONObject into, @NonNull String own) throws IOException, JSONException {
        Bitmap plain = theApps(ua, own);
        if (plain == null) throw new IOException("Android gave no picture");
        Bitmap small = small(plain);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        small.compress(Bitmap.CompressFormat.JPEG, PICTURE_QUALITY, out);
        this.shot = small;
        into.put("wide", small.getWidth()).put("high", small.getHeight()).put("times", plain.getWidth() / (double) small.getWidth());
        return out.toByteArray();
    }
}
