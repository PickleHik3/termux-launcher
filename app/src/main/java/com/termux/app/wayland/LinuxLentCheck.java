package com.termux.app.wayland;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Build;
import android.os.IBinder;
import android.os.RemoteException;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * The lent-frames check the graphics benchmark asks for ({@code launcherctl x11 gpu --lent-check}):
 * of the newest Linux window with an app id, how many frames the host posted, how many of them
 * were lent buffers shown with no copy, and whether the frame on screen has the picture the
 * test program draws. The host answers into a file (its binder is one-way, so a hung host cannot
 * block anybody); this waits for the file a few seconds. Off the main thread only.
 */
public final class LinuxLentCheck {

    /** The test program's app id (tlstore's mesa-wayland-egl add-on, the build after +tl.4; found by the file). */
    public static final String TEST_APP_ID = "tl-gl-check";
    /** The add-on's test program; the benchmark runs it only where it exists. */
    public static final String TEST_PROGRAM_PATH = MesaWaylandOverlay.DIR_PATH + "/bin/tl-gl-check";

    private static final long CONNECT_MS = 3000L;
    private static final long ANSWER_MS = 4000L;

    private LinuxLentCheck() {}

    /** An app id the check takes: letters, digits and . _ - only. */
    public static boolean validAppId(@Nullable String appId) {
        return appId != null && appId.matches("[A-Za-z0-9._-]{1,64}");
    }

    /**
     * "ready" when the benchmark may run the check on this phone, else the first reason as one
     * word: {@code sdk} (own layers need Android 12), {@code switch-off} (the debug view-only
     * switch is on), {@code no-program} (the add-on has no test program).
     */
    @NonNull
    public static String ready(@NonNull Context context) {
        return ready(Build.VERSION.SDK_INT, LinuxLayers.viewOnly(context), new File(TEST_PROGRAM_PATH).canExecute());
    }

    @NonNull
    static String ready(int sdk, boolean viewOnly, boolean programThere) {
        if (sdk < LinuxLayerPolicy.MIN_SDK) return "sdk";
        if (viewOnly) return "switch-off";
        return programThere ? "ready" : "no-program";
    }

    /**
     * What the host answers for {@code appId}: "posts=N lent=M pattern=ok|bad:why", "window=none",
     * or "unavailable" when the host is not running or does not answer in time.
     */
    @NonNull
    public static String query(@NonNull Context context, @NonNull String appId) {
        if (!validAppId(appId)) return "unavailable";
        File dir = new File(context.getCacheDir(), "lent-check");
        File out = new File(dir, "answer.txt");
        if (!dir.isDirectory() && !dir.mkdirs()) return "unavailable";
        //noinspection ResultOfMethodCallIgnored
        out.delete();
        CountDownLatch connected = new CountDownLatch(1);
        final ILinuxWindowsDebug[] debug = new ILinuxWindowsDebug[1];
        ServiceConnection connection = new ServiceConnection() {
            @Override
            public void onServiceConnected(ComponentName name, IBinder service) {
                debug[0] = ILinuxWindowsDebug.Stub.asInterface(service);
                connected.countDown();
            }

            @Override
            public void onServiceDisconnected(ComponentName name) {
            }
        };
        Intent intent = new Intent(context, LinuxWindowsService.class).setAction(LinuxWindowsService.ACTION_DEBUG);
        boolean bound = false;
        try {
            // Without BIND_AUTO_CREATE: a host that is not running stays not running.
            bound = context.bindService(intent, connection, 0);
            if (!bound || !connected.await(CONNECT_MS, TimeUnit.MILLISECONDS) || debug[0] == null) return "unavailable";
            debug[0].lentCheck(appId, out.getPath());
            long until = SystemClock.elapsedRealtime() + ANSWER_MS;
            while (SystemClock.elapsedRealtime() < until) {
                if (out.isFile()) {
                    String line = new String(Files.readAllBytes(out.toPath()), StandardCharsets.UTF_8).trim();
                    if (!line.isEmpty()) return line;
                }
                Thread.sleep(50);
            }
            return "unavailable";
        } catch (RemoteException | java.io.IOException | RuntimeException e) {
            return "unavailable";
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return "unavailable";
        } finally {
            if (bound) {
                try {
                    context.unbindService(connection);
                } catch (IllegalArgumentException ignored) {
                }
            }
            //noinspection ResultOfMethodCallIgnored
            out.delete();
        }
    }
}
