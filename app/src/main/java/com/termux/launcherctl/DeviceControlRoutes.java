package com.termux.launcherctl;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.app.WallpaperManager;
import android.graphics.Rect;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.termux.app.TermuxActivity;
import com.termux.app.chrome.ManagedWallpaper;
import com.termux.app.chrome.MotionLog;
import com.termux.app.chrome.wallpaper.HomeWallpaper;
import com.termux.app.chrome.wallpaper.PhotoShaderNotification;
import com.termux.app.chrome.wallpaper.WallpaperSlots;
import com.termux.app.haptics.Haptics;
import com.termux.app.notice.AppNotice;
import com.termux.app.terminal.TerminalActionDispatcher;
import com.termux.privileged.PrivilegedBackendManager;
import com.termux.privileged.RootSystemCommands;
import com.termux.shared.termux.TermuxConstants;
import com.termux.app.settings.LauncherSettings;
import com.termux.app.settings.LauncherSettingsAdapters;
import com.termux.app.settings.LayoutCommand;
import com.termux.app.settings.LayoutSettingsAdapter;
import com.termux.app.settings.LookCommand;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * The device routes {@code launcherctl vibrate|torch|battery|volume|toast|wallpaper} sit on: small,
 * self-contained answers about, or requests to, the phone itself, in the shapes the matching
 * {@code termux-*} commands print so a compatibility script can pass the JSON straight through.
 * None of them needs a terminal or the Activity, so unlike the signal routes they never go
 * through {@code TerminalActionDispatcher} and answer while the launcher is in the background.
 *
 * <p>The server's own token check and per-route rate limit have already run by the time
 * {@link #handle} is called; this class only maps a request to a result.
 */
final class DeviceControlRoutes {

    /** Default of {@code termux-vibrate}. */
    static final long DEFAULT_VIBRATE_MS = 1000L;
    /** A runaway script must not be able to hold the motor for minutes. */
    static final long MAX_VIBRATE_MS = 10_000L;

    private DeviceControlRoutes() {
    }

    /** Whether {@code method path} is one of the device routes. */
    static boolean handles(@NonNull String method, @NonNull String path) {
        switch (path) {
            case "/v1/vibrate":
            case "/v1/torch":
            case "/v1/toast":
            case "/v1/look":
            case "/v1/layout":
            case "/v1/config":
            case "/v1/screenshot":
                return "POST".equals(method);
            case "/v1/root/lock":
            case "/v1/root/reboot":
            case "/v1/root/wifi":
            case "/v1/root/data":
            case "/v1/root/airplane":
            case "/v1/root/dnd":
                return "POST".equals(method);
            case "/v1/battery":
            case "/v1/motion-log":
            case "/v1/motion-log/places":
                return "GET".equals(method);
            case "/v1/motion-log/clear":
            case "/v1/motion-log/go":
            case "/v1/motion-log/probe":
                return "POST".equals(method);
            case "/v1/volume":
            case "/v1/wallpaper":
                return "GET".equals(method) || "POST".equals(method);
            default:
                return false;
        }
    }

    @NonNull
    static JSONObject handle(@NonNull Context context, @NonNull String method, @NonNull String path,
                             @Nullable String body) throws JSONException {
        JSONObject arguments;
        if (body == null || body.trim().isEmpty()) {
            arguments = new JSONObject();
        } else {
            try {
                arguments = new JSONObject(body);
            } catch (JSONException e) {
                return error(400, "bad_request", "Request body must be a JSON object");
            }
        }
        switch (path) {
            case "/v1/vibrate":
                return vibrate(context, arguments);
            case "/v1/torch":
                return torch(context, arguments);
            case "/v1/battery":
                return battery(context);
            case "/v1/motion-log":
                return motionLogDump();
            case "/v1/motion-log/clear":
                MotionLog.clear();
                return ok();
            case "/v1/motion-log/places":
            case "/v1/motion-log/go":
                return motionPlaces(path.endsWith("/go") ? arguments.optString("place", "") : null);
            case "/v1/motion-log/probe":
                return motionProbe(arguments.optBoolean("on"));
            case "/v1/screenshot":
                return screenshot(context, arguments);
            case "/v1/look":
                return look(context, arguments);
            case "/v1/layout":
                return layout(context, arguments);
            case "/v1/config":
                return ConfigCommand.handleInOneHop(LauncherSettings.registry(context, LauncherSettingsAdapters::forDevice),
                    LauncherSettings.applier(), arguments, LayoutSettingsAdapter.DEVICE);
            case "/v1/volume":
                return "GET".equals(method) ? volumeList(context) : volumeSet(context, arguments);
            case "/v1/toast":
                return toast(context, arguments);
            case "/v1/wallpaper":
                return "GET".equals(method) ? wallpaperGet(context) : wallpaperSet(context, arguments);
            case "/v1/root/lock":
            case "/v1/root/reboot":
            case "/v1/root/wifi":
            case "/v1/root/data":
            case "/v1/root/airplane":
            case "/v1/root/dnd":
                return root(context, path, arguments);
            default:
                return error(404, "not_found", "Unknown endpoint");
        }
    }

    // ------------------------------------------------------------------------------------- root

    /** How long a root command may take before the route gives up on its answer. */
    static final long ROOT_COMMAND_TIMEOUT_MS = 10_000L;
    /** A restart takes the shell down with it, so its answer is not waited for long. */
    static final long ROOT_REBOOT_WAIT_MS = 2_000L;

    /** What the root routes need from the phone; a test swaps in a fake. */
    interface RootAccess {
        boolean isActive();

        boolean rebootAllowed(@NonNull Context context);

        /** The command's output, or null when it did not answer within {@code timeoutMs}. */
        @Nullable
        String run(@NonNull String command, long timeoutMs);
    }

    private static final RootAccess PHONE_ROOT = new RootAccess() {
        @Override
        public boolean isActive() {
            return PrivilegedBackendManager.getInstance().isRootActive();
        }

        @Override
        public boolean rebootAllowed(@NonNull Context context) {
            Context app = context.getApplicationContext() != null ? context.getApplicationContext() : context;
            TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(app, false);
            return preferences != null && preferences.isLauncherCtlRootRebootEnabled();
        }

        @Nullable
        @Override
        public String run(@NonNull String command, long timeoutMs) {
            try {
                return PrivilegedBackendManager.getInstance().executeCommand(command)
                    .get(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS);
            } catch (java.util.concurrent.TimeoutException e) {
                return null;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return "Error: interrupted";
            } catch (Exception e) {
                return "Error: " + e.getMessage();
            }
        }
    };

    @VisibleForTesting
    static volatile RootAccess rootAccess = PHONE_ROOT;

    /**
     * {@code launcherctl root lock|reboot|wifi|data|airplane|dnd}: a system action run as root. The
     * server's worker thread waits for the answer, never the main thread. 400 for a bad body, 409
     * {@code root_unavailable} without root, 403 {@code reboot_not_allowed} for a restart while the
     * Privileged access switch is off.
     */
    @NonNull
    @VisibleForTesting
    static JSONObject root(@NonNull Context context, @NonNull String path,
                           @NonNull JSONObject arguments) throws JSONException {
        String command;
        boolean reboot = false;
        switch (path) {
            case "/v1/root/lock":
                command = RootSystemCommands.lock();
                break;
            case "/v1/root/reboot": {
                String target = arguments.optString("target", "system");
                reboot = true;
                switch (target) {
                    case "system": command = RootSystemCommands.reboot(); break;
                    case "recovery": command = RootSystemCommands.rebootRecovery(); break;
                    case "bootloader": command = RootSystemCommands.rebootBootloader(); break;
                    default:
                        return error(400, "bad_request",
                            "'target' must be system, recovery or bootloader");
                }
                break;
            }
            case "/v1/root/wifi":
            case "/v1/root/data":
            case "/v1/root/airplane":
            case "/v1/root/dnd": {
                Object on = arguments.opt("on");
                if (!(on instanceof Boolean)) {
                    return error(400, "bad_request", "'on' must be true or false");
                }
                boolean value = (Boolean) on;
                switch (path) {
                    case "/v1/root/wifi": command = RootSystemCommands.wifi(value); break;
                    case "/v1/root/data": command = RootSystemCommands.data(value); break;
                    case "/v1/root/airplane": command = RootSystemCommands.airplane(value); break;
                    default: command = RootSystemCommands.dnd(value);
                }
                break;
            }
            default:
                return error(404, "not_found", "Unknown endpoint");
        }
        RootAccess access = rootAccess;
        if (!access.isActive()) {
            return error(409, "root_unavailable", "Root access is not available");
        }
        if (reboot && !access.rebootAllowed(context)) {
            return error(403, "reboot_not_allowed",
                "Turn on 'Let launcherctl restart the phone' in Privileged access settings first");
        }
        String output = access.run(command, reboot ? ROOT_REBOOT_WAIT_MS : ROOT_COMMAND_TIMEOUT_MS);
        if (output == null) {
            // No answer in time: a restart took the shell down, anything else is stuck.
            return reboot ? ok() : error(504, "timeout", "The command did not finish in time");
        }
        if (output.startsWith("Error")) {
            return error(500, "command_failed", output);
        }
        return ok();
    }

    // ---------------------------------------------------------------------------------- motion log

    /**
     * {@code launcherctl motion-log places} ({@code go} null) and {@code go PLACE}: the stack read
     * or moved on the main thread, for the crossing harness. 503 with no launcher on screen.
     */
    @NonNull
    static JSONObject motionPlaces(@Nullable String go) throws JSONException {
        MotionLog.Places places = MotionLog.places();
        if (places == null) return error(503, "unavailable", "The launcher is not running");
        java.util.concurrent.atomic.AtomicReference<Object> result =
            new java.util.concurrent.atomic.AtomicReference<>();
        java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(1);
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
            try {
                result.set(go == null ? places.describe() : places.go(go));
            } catch (Throwable t) {
                result.set(t);
            } finally {
                latch.countDown();
            }
        });
        try {
            if (!latch.await(3, java.util.concurrent.TimeUnit.SECONDS)) {
                return error(504, "timeout", "The main thread did not answer");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return error(503, "interrupted", "Interrupted");
        }
        Object answer = result.get();
        if (answer instanceof Throwable) return error(500, "failed", String.valueOf(answer));
        if (answer instanceof JSONObject) return ok().put("places", answer);
        return Boolean.TRUE.equals(answer) ? ok().put("place", go)
            : error(404, "no_place", "No such place: " + go);
    }

    @NonNull
    private static JSONObject screenshot(@NonNull Context context, @NonNull JSONObject arguments) throws JSONException {
        java.io.File file = new java.io.File(context.getCacheDir(), "sight-" + System.nanoTime() + ".png");
        java.util.concurrent.CompletableFuture<Boolean> done = new java.util.concurrent.CompletableFuture<>();
        String did = callOnMain(() -> com.termux.app.sight.PlaceSight.take(arguments.optString("place", ""), 1f, bitmap -> {
            boolean kept = false;
            if (bitmap != null) {
                try (java.io.OutputStream out = new java.io.FileOutputStream(file)) {
                    kept = bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out);
                } catch (java.io.IOException e) {
                    android.util.Log.w("sight", e);
                }
            }
            done.complete(kept);
        }));
        try {
            return ok().put("did", did).put("kept", done.get(5, java.util.concurrent.TimeUnit.SECONDS)).put("file", file.getPath());
        } catch (Exception e) {
            return error(500, "failed", did + " " + e);
        }
    }

    /** {@code launcherctl motion-log probe on|off}: {@link com.termux.app.chrome.MotionProbe}, until the app ends. */
    @NonNull
    static JSONObject motionProbe(boolean on) throws JSONException {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q) {
            return error(501, "unsupported", "The probe needs Android 10 or newer");
        }
        new android.os.Handler(android.os.Looper.getMainLooper())
            .post(() -> com.termux.app.chrome.MotionProbe.turn(on));
        return ok().put("probe", on);
    }

    /** {@code {"ok":true,"enabled":bool,"count":N,"lines":[...]}}, oldest line first. */
    @NonNull
    static JSONObject motionLogDump() throws JSONException {
        List<String> lines = MotionLog.dump();
        List<String> counters = MotionLog.counterLines();
        if (!counters.isEmpty()) {
            lines.add(MotionLog.COUNTERS_HEADER);
            lines.addAll(counters);
        }
        return ok().put("enabled", MotionLog.enabled).put("count", lines.size())
            .put("invariants", MotionLog.invariantCount()).put("lines", new org.json.JSONArray(lines));
    }

    // ------------------------------------------------------------------------------------- look

    /**
     * {@code launcherctl look}: the look grid, answered by {@link LookCommand}. What is on the
     * screen hears the write; with no launcher running the next start reads it.
     */
    @NonNull
    private static JSONObject look(@NonNull Context context, @NonNull JSONObject arguments)
            throws JSONException {
        Context app = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(app, false);
        if (preferences == null) return error(503, "unavailable", "The launcher's settings are not ready");
        return LookCommand.handle(preferences.lookGrid(), LauncherSettingsAdapters.terminalBackground(preferences),
            arguments);
    }

    // ----------------------------------------------------------------------------------- layout

    /**
     * {@code launcherctl layout get|set <kind>} (ADR 0020 §6): {@code {"op":"get","kind":k}}
     * answers {@code {"ok":true,"kind":k,"layout":{...}}}; {@code {"op":"set","kind":k,
     * "layout":{...}}} validates the document (400 naming the field), writes it whole on the main
     * thread through {@link LayoutCommand}; the screen hears the write.
     */
    @NonNull
    private static JSONObject layout(@NonNull Context context, @NonNull JSONObject arguments)
            throws JSONException {
        Context app = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        String op = arguments.optString("op", "get");
        String kind = arguments.optString("kind", "");
        if (!LayoutCommand.isName(kind))
            return error(400, "bad_kind", LayoutCommand.refusal(kind, "{}"));
        com.termux.app.place.layout.LayoutStore store =
            com.termux.app.place.layout.LayoutStore.shared(app);
        if ("get".equals(op)) {
            String json = callOnMain(() -> LayoutCommand.get(store, kind));
            if (json == null) return error(503, "unavailable", "The layouts are not ready");
            return ok().put("kind", kind).put("layout", new JSONObject(json));
        }
        if (!"set".equals(op)) return error(400, "bad_op", "op is get or set");
        Object document = arguments.opt("layout");
        String json = document instanceof JSONObject ? document.toString()
            : document instanceof String ? (String) document : null;
        if (json == null) return error(400, "bad_layout", "layout is a JSON object");
        String refused = LayoutCommand.refusal(kind, json);
        if (refused != null) return error(400, "invalid_layout", refused);
        String failed = callOnMain(() -> LayoutCommand.set(store, kind, json));
        if (failed != null) return error(400, "invalid_layout", failed);
        return ok().put("kind", kind);
    }

    /** Runs {@code work} on the main thread and waits for it (the layout store asserts it). */
    @androidx.annotation.Nullable
    private static String callOnMain(@NonNull java.util.concurrent.Callable<String> work) {
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            try {
                return work.call();
            } catch (Exception e) {
                return e.getMessage();
            }
        }
        java.util.concurrent.FutureTask<String> task = new java.util.concurrent.FutureTask<>(work);
        new android.os.Handler(android.os.Looper.getMainLooper()).post(task);
        try {
            return task.get(5, java.util.concurrent.TimeUnit.SECONDS);
        } catch (Exception e) {
            return "the launcher did not answer: " + e;
        }
    }

    // ------------------------------------------------------------------------------------ vibrate

    /** {@code {"duration_ms":1000,"force":false}} in, {@code {"ok":true,"duration_ms":N}} out. */
    @NonNull
    private static JSONObject vibrate(@NonNull Context context, @NonNull JSONObject arguments)
            throws JSONException {
        long duration = arguments.optLong("duration_ms", DEFAULT_VIBRATE_MS);
        if (duration <= 0) return error(400, "bad_request", "'duration_ms' must be a positive number");
        duration = Math.min(duration, MAX_VIBRATE_MS);
        boolean force = arguments.optBoolean("force", false);
        // Haptics owns the silent-mode and user-setting decisions; force is its own override.
        Haptics.vibrate(context, duration, force);
        return ok().put("duration_ms", duration).put("force", force);
    }

    // -------------------------------------------------------------------------------------- torch

    /** {@code {"on":true}} in, {@code {"ok":true,"on":true,"camera":"0"}} out. */
    @NonNull
    private static JSONObject torch(@NonNull Context context, @NonNull JSONObject arguments)
            throws JSONException {
        if (!arguments.has("on") || arguments.isNull("on")) {
            return error(400, "bad_request", "Missing 'on' (true or false)");
        }
        boolean on = arguments.optBoolean("on", false);
        CameraManager manager = (CameraManager) context.getSystemService(Context.CAMERA_SERVICE);
        if (manager == null) return error(404, "no_torch", "This device has no camera service");
        try {
            String cameraId = null;
            for (String id : manager.getCameraIdList()) {
                Boolean flash = manager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                if (Boolean.TRUE.equals(flash)) {
                    cameraId = id;
                    break;
                }
            }
            if (cameraId == null) return error(404, "no_torch", "No camera on this device has a flash");
            // No permission is needed: setTorchMode is exempt from the CAMERA grant.
            manager.setTorchMode(cameraId, on);
            return ok().put("on", on).put("camera", cameraId);
        } catch (CameraAccessException | IllegalArgumentException | SecurityException e) {
            // In use by another app, or the camera went away between listing and switching.
            return error(409, "torch_unavailable", "The torch could not be switched: " + e.getMessage());
        }
    }

    // ------------------------------------------------------------------------------------ battery

    /**
     * The fields and value names {@code termux-battery-status} prints. The sticky
     * {@code ACTION_BATTERY_CHANGED} read is the same one {@code TaiDeviceConditions} does for
     * its bench guards, but that reader folds it to a percentage and a boolean; this one keeps
     * the raw extras, so it reads the broadcast itself.
     */
    @NonNull
    private static JSONObject battery(@NonNull Context context) throws JSONException {
        Intent status = null;
        try {
            status = context.getApplicationContext()
                .registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        } catch (RuntimeException ignored) {
        }
        if (status == null) return error(503, "battery_unavailable", "The battery state could not be read");
        int level = status.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = status.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
        int percentage = level >= 0 && scale > 0 ? Math.round(level * 100f / scale) : -1;
        int temperatureTenths = status.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Integer.MIN_VALUE);
        long currentMicroAmps = 0;
        try {
            BatteryManager manager = (BatteryManager) context.getSystemService(Context.BATTERY_SERVICE);
            if (manager != null) {
                currentMicroAmps = manager.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
            }
        } catch (RuntimeException ignored) {
        }
        JSONObject out = new JSONObject();
        out.put("health", healthName(status.getIntExtra(BatteryManager.EXTRA_HEALTH, 0)));
        out.put("percentage", percentage);
        out.put("plugged", pluggedName(status.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)));
        out.put("status", statusName(status.getIntExtra(BatteryManager.EXTRA_STATUS, 0)));
        out.put("temperature", temperatureTenths == Integer.MIN_VALUE ? JSONObject.NULL
            : (Object) Double.valueOf(temperatureTenths / 10.0));
        out.put("current", currentMicroAmps);
        return out;
    }

    @NonNull
    static String healthName(int health) {
        switch (health) {
            case BatteryManager.BATTERY_HEALTH_COLD: return "COLD";
            case BatteryManager.BATTERY_HEALTH_DEAD: return "DEAD";
            case BatteryManager.BATTERY_HEALTH_GOOD: return "GOOD";
            case BatteryManager.BATTERY_HEALTH_OVERHEAT: return "OVERHEAT";
            case BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE: return "OVER_VOLTAGE";
            case BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE: return "UNSPECIFIED_FAILURE";
            default: return "UNKNOWN";
        }
    }

    @NonNull
    static String pluggedName(int plugged) {
        switch (plugged) {
            case BatteryManager.BATTERY_PLUGGED_AC: return "PLUGGED_AC";
            case BatteryManager.BATTERY_PLUGGED_USB: return "PLUGGED_USB";
            case BatteryManager.BATTERY_PLUGGED_WIRELESS: return "PLUGGED_WIRELESS";
            default: return "UNPLUGGED";
        }
    }

    @NonNull
    static String statusName(int status) {
        switch (status) {
            case BatteryManager.BATTERY_STATUS_CHARGING: return "CHARGING";
            case BatteryManager.BATTERY_STATUS_DISCHARGING: return "DISCHARGING";
            case BatteryManager.BATTERY_STATUS_FULL: return "FULL";
            case BatteryManager.BATTERY_STATUS_NOT_CHARGING: return "NOT_CHARGING";
            default: return "UNKNOWN";
        }
    }

    // ------------------------------------------------------------------------------------ volume

    private static final String[] VOLUME_NAMES = {"alarm", "music", "notification", "ring", "system", "call"};
    private static final int[] VOLUME_STREAMS = {
        AudioManager.STREAM_ALARM, AudioManager.STREAM_MUSIC, AudioManager.STREAM_NOTIFICATION,
        AudioManager.STREAM_RING, AudioManager.STREAM_SYSTEM, AudioManager.STREAM_VOICE_CALL};

    private static JSONObject volumeEntry(@NonNull AudioManager audio, int index) throws JSONException {
        return new JSONObject().put("stream", VOLUME_NAMES[index])
            .put("volume", audio.getStreamVolume(VOLUME_STREAMS[index]))
            .put("max_volume", audio.getStreamMaxVolume(VOLUME_STREAMS[index]));
    }

    /** {@code {"ok":true,"streams":[{stream,volume,max_volume}...]}}, termux-volume's array wrapped. */
    @NonNull
    private static JSONObject volumeList(@NonNull Context context) throws JSONException {
        AudioManager audio = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        if (audio == null) return error(503, "audio_unavailable", "The audio service is not available");
        JSONArray streams = new JSONArray();
        for (int i = 0; i < VOLUME_NAMES.length; i++) streams.put(volumeEntry(audio, i));
        return ok().put("streams", streams);
    }

    /** {@code {"stream":"music","volume":7}} in, the stream's new entry out. */
    @NonNull
    private static JSONObject volumeSet(@NonNull Context context, @NonNull JSONObject arguments)
            throws JSONException {
        String name = arguments.optString("stream", "").trim().toLowerCase(java.util.Locale.ROOT);
        int index = -1;
        for (int i = 0; i < VOLUME_NAMES.length; i++) {
            if (VOLUME_NAMES[i].equals(name)) index = i;
        }
        if (index < 0) {
            return error(400, "bad_request",
                "'stream' must be one of alarm, music, notification, ring, system, call");
        }
        if (!arguments.has("volume") || !(arguments.opt("volume") instanceof Number)) {
            return error(400, "bad_request", "'volume' must be a whole number");
        }
        AudioManager audio = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        if (audio == null) return error(503, "audio_unavailable", "The audio service is not available");
        int max = audio.getStreamMaxVolume(VOLUME_STREAMS[index]);
        int value = Math.max(0, Math.min(max, arguments.optInt("volume", 0)));
        try {
            audio.setStreamVolume(VOLUME_STREAMS[index], value, 0);
        } catch (SecurityException e) {
            // Ring and notification volume are refused while Do Not Disturb is on.
            return error(403, "volume_refused", "Android refused to change that stream: " + e.getMessage());
        }
        JSONObject entry = volumeEntry(audio, index);
        return ok().put("stream", entry.getString("stream")).put("volume", entry.getInt("volume"))
            .put("max_volume", entry.getInt("max_volume"));
    }

    // -------------------------------------------------------------------------------------- toast

    /**
     * {@code {"text":"hi","short":false}} in. This goes through {@link AppNotice}, the app's one
     * toast surface: it draws the themed in-app pill while the launcher is on screen and, when
     * there is no window of ours to draw into, falls back to a stock {@code Toast} by itself
     * (see {@code AppNotice.deliver}), so no visibility check is needed here. It is safe from
     * this worker thread because {@code AppNotice} hops to the main thread. Long is the default,
     * since a script's message is not something the person was waiting for; {@code short} is the
     * quick flash.
     */
    @NonNull
    private static JSONObject toast(@NonNull Context context, @NonNull JSONObject arguments)
            throws JSONException {
        String text = arguments.optString("text", "");
        if (text.trim().isEmpty()) return error(400, "bad_request", "Missing 'text'");
        boolean shortToast = arguments.optBoolean("short", false);
        AppNotice.show(context, text, !shortToast);
        return ok().put("length", text.length());
    }

    // ---------------------------------------------------------------------------------- wallpaper

    /** A picture bigger than this is not a wallpaper, and the system re-encodes it in memory. */
    static final long MAX_WALLPAPER_BYTES = 48L * 1024 * 1024;

    /**
     * Whether {@code canonical} is {@code root} or lies under it. Both must already be canonical,
     * so a symlink out of an allowed folder does not pass; the trailing separator keeps
     * {@code /sdcard2} from matching {@code /sdcard}.
     */
    static boolean isUnderAnyRoot(@NonNull String canonical, @NonNull List<String> roots) {
        for (String root : roots) {
            if (canonical.equals(root) || canonical.startsWith(root.endsWith("/") ? root : root + "/")) {
                return true;
            }
        }
        return false;
    }

    /** Where a wallpaper picture may be read from: the Termux home and shared storage. */
    @NonNull
    private static List<String> wallpaperRoots() {
        List<String> roots = new ArrayList<>();
        String[] candidates = {TermuxConstants.TERMUX_HOME_DIR_PATH,
            Environment.getExternalStorageDirectory().getPath(), "/sdcard", "/storage/emulated"};
        for (String candidate : candidates) {
            try {
                roots.add(new File(candidate).getCanonicalPath());
            } catch (IOException ignored) {
            }
        }
        return roots;
    }

    /**
     * {@code {"path":"/sdcard/a.jpg","target":"home|lock|both"}} in, {@code target} defaulting to
     * {@code both}. It runs the same file-and-system half the in-app picker does
     * ({@link ManagedWallpaper#apply}), so the launcher's stored wallpaper id and exact-picture
     * copy follow; that half needs no Activity, so the wallpaper is always set. The launcher-side
     * re-dress goes through the picker's own in-place apply ({@link #photoLanded}):
     * {@code launcher_refresh} is {@code live} when the launcher is running and
     * {@code on_next_open} when it is not (the wallpaper itself is set either way). Blocks for as
     * long as {@code setStream} does, on the server's worker thread.
     */
    @NonNull
    private static JSONObject wallpaperSet(@NonNull Context context, @NonNull JSONObject arguments)
            throws JSONException {
        String path = arguments.optString("path", "").trim();
        if (!arguments.optString("builtin", "").trim().isEmpty()) {
            return error(400, "bad_request", "'builtin' was removed; use 'path'");
        }
        if (path.isEmpty()) return error(400, "bad_request", "Missing 'path'");
        int flags = ManagedWallpaper.flagsForTarget(arguments.optString("target", "both"));
        if (flags == 0) return error(400, "bad_request", "'target' must be home, lock or both");
        File file = new File(path);
        if (!file.isAbsolute()) return error(400, "bad_request", "'path' must be absolute");
        String canonical;
        try {
            canonical = file.getCanonicalPath();
        } catch (IOException e) {
            return error(400, "bad_request", "'path' could not be resolved");
        }
        if (!isUnderAnyRoot(canonical, wallpaperRoots())) {
            return error(403, "path_not_allowed",
                "The picture must be under the Termux home or shared storage");
        }
        File resolved = new File(canonical);
        if (!resolved.isFile()) return error(404, "not_found", "No such file: " + path);
        if (!resolved.canRead()) return error(403, "unreadable", "The file cannot be read: " + path);
        if (resolved.length() > MAX_WALLPAPER_BYTES) {
            return error(413, "too_large", "The picture is larger than "
                + (MAX_WALLPAPER_BYTES / (1024 * 1024)) + " MB");
        }
        Rect bounds = ManagedWallpaper.fullImageBounds(context, Uri.fromFile(resolved));
        if (bounds == null) return error(415, "not_an_image", "The file is not an image Android can decode");

        Context app = context.getApplicationContext();
        // The picker's Apply runs the same helper: stage through the framing step's pending file (so
        // the exact copy follows), set, then record the slots. Home or both records the Home slot
        // (both makes the Lock slot Same as Home); lock records the Lock slot as a photo and keeps
        // its copy. The picture joins the recent photos either way.
        boolean home = (flags & WallpaperManager.FLAG_SYSTEM) != 0;
        boolean lock = (flags & WallpaperManager.FLAG_LOCK) != 0;
        String lockRecord = !lock ? null : home
            ? com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP.VALUE_WALLPAPER_LOCK_SAME_AS_HOME
            : com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP.VALUE_WALLPAPER_LOCK_PHOTO;
        String failure = WallpaperSlots.applyPhotoNow(app, resolved, flags, home, lockRecord,
            HomeWallpaper.SetKind.CHOSEN_PHOTO);
        if ("stage_failed".equals(failure)) {
            return error(500, "stage_failed", "The picture could not be copied for applying");
        }
        if ("not_found".equals(failure)) return error(404, "not_found", "No such file: " + path);
        if (failure != null) return error(500, "wallpaper_failed", "Android refused the wallpaper");
        boolean live = TerminalActionDispatcher.getInstance().isAttached();
        photoLanded(app, flags);
        return ok().put("target", ManagedWallpaper.targetName(flags))
            .put("width", bounds.width()).put("height", bounds.height())
            .put("launcher_refresh", live ? "live" : "on_next_open");
    }

    /**
     * What the picker does once its Home apply finishes, for a set that reached Home: the picture
     * is ours again, so wallpaper mode goes on and the launcher re-dresses through the picker's
     * own in-place apply (now if on screen, else on its next resume). A recreate only when the
     * mode switched on; one while it was already on closed an open Look editor.
     */
    @VisibleForTesting
    static void homeWallpaperLanded(@NonNull Context app, int flags) {
        if ((flags & WallpaperManager.FLAG_SYSTEM) == 0) return;
        TermuxActivity.onHomeWallpaperApplied(app, true);
    }

    /**
     * {@link #homeWallpaperLanded} for a new photo: one that reached Home ends the shader or the
     * video there, as the picker's Apply does, or it would play on over the photo.
     */
    @VisibleForTesting
    static void photoLanded(@NonNull Context app, int flags) {
        if ((flags & WallpaperManager.FLAG_SYSTEM) == 0) return;
        new Handler(Looper.getMainLooper()).post(() -> PhotoShaderNotification.photoSetOutside(app));
        homeWallpaperLanded(app, flags);
    }

    /** {@code {"ok":true,"home_id","lock_id","live","managed",...}}: what is on screen now. */
    @NonNull
    private static JSONObject wallpaperGet(@NonNull Context context) throws JSONException {
        Context app = context.getApplicationContext();
        WallpaperManager manager = WallpaperManager.getInstance(app);
        int homeId = -1;
        int lockId = -1;
        boolean live = false;
        try {
            homeId = manager.getWallpaperId(WallpaperManager.FLAG_SYSTEM);
            lockId = manager.getWallpaperId(WallpaperManager.FLAG_LOCK);
            live = manager.getWallpaperInfo() != null;
        } catch (RuntimeException ignored) {
        }
        TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(app, false);
        int storedId = preferences == null ? -1 : preferences.getManagedWallpaperSystemId();
        WallpaperSlots.State slots = WallpaperSlots.read(app);
        return ok().put("home_id", homeId).put("lock_id", lockId).put("live", live)
            .put("managed", storedId > 0 && storedId == homeId)
            .put("lock_slot", WallpaperSlots.lockSlotName(slots.lock))
            .put("desired_width", manager.getDesiredMinimumWidth())
            .put("desired_height", manager.getDesiredMinimumHeight());
    }

    // ------------------------------------------------------------------------------------ helpers

    @NonNull
    private static JSONObject ok() throws JSONException {
        return new JSONObject().put("ok", true);
    }

    @NonNull
    private static JSONObject error(int status, @NonNull String code, @NonNull String message)
            throws JSONException {
        return new JSONObject().put("ok", false).put("error", code).put("message", message)
            .put("_statusCode", status);
    }
}
