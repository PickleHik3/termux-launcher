package com.termux.app.network;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.shared.logger.Logger;
import com.termux.shared.termux.TermuxConstants;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Keeps one {@code resolv.conf} that mirrors the DNS servers and search domains of Android's active
 * network, for programs that read the file themselves (glibc: Nix, proot distros). Termux's own
 * bionic programs already ask Android. glibc reloads the file when its mtime changes, so it is
 * written only when its text changed.
 *
 * <p>The file lives at {@link #FILE_PATH}; the nix-on-droid fork links {@code /etc/resolv.conf} to
 * it. {@link #decide} is the pure part; the rest reads {@link ConnectivityManager} through a
 * default-network callback (no polling, no thread of its own) and never throws.
 */
public final class AndroidDnsMirror {

    private static final String LOG_TAG = "AndroidDnsMirror";

    /** The app-side file; {@code /etc/android-dns/resolv.conf} inside the Nix proot. */
    public static final String FILE_PATH = TermuxConstants.TERMUX_PREFIX_DIR_PATH + "/etc/android-dns/resolv.conf";

    /** glibc's MAXNS: more nameserver lines are ignored. */
    static final int MAX_SERVERS = 3;
    /** glibc's MAXDNSRCH. */
    static final int MAX_DOMAINS = 6;

    /** What to do with the file: write {@link #text}, or keep it and say why in {@link #reason}. */
    static final class Decision {
        @Nullable final String text;
        @Nullable final String reason;

        private Decision(@Nullable String text, @Nullable String reason) {
            this.text = text;
            this.reason = reason;
        }

        boolean write() {
            return text != null;
        }
    }

    /** What {@code launcherctl dns} shows. */
    static final class State {
        @NonNull String network = "";
        @NonNull List<String> servers = new ArrayList<>();
        @NonNull List<String> domains = new ArrayList<>();
        /** Why the file was kept as it is, or null when it mirrors the network. */
        @Nullable String kept;
        boolean synced;
    }

    @NonNull
    static Decision decide(@Nullable List<String> servers, @Nullable String domains,
                           @Nullable String iface, @Nullable String privateDnsHost,
                           @Nullable String appName) {
        if (privateDnsHost != null && !oneLine(privateDnsHost).isEmpty()) {
            return new Decision(null, "Android encrypts lookups to " + oneLine(privateDnsHost)
                + ", so Linux programs keep their current servers instead of sending lookups unencrypted.");
        }
        List<String> ns = servers(servers);
        if (ns.isEmpty()) return new Decision(null, "Android has no DNS servers right now.");
        StringBuilder out = new StringBuilder();
        String app = appName == null || oneLine(appName).isEmpty() ? "Termux Launcher" : oneLine(appName);
        out.append("# Kept by ").append(app).append(" from Android's active network (")
            .append(iface == null || oneLine(iface).isEmpty() ? "unknown" : oneLine(iface))
            .append("). Refresh: launcherctl dns sync\n");
        List<String> search = domains(domains);
        if (!search.isEmpty()) out.append("search ").append(join(search)).append('\n');
        for (String s : ns) out.append("nameserver ").append(s).append('\n');
        return new Decision(out.toString(), null);
    }

    /** Android's order, duplicates dropped, at most {@link #MAX_SERVERS}. */
    @NonNull
    static List<String> servers(@Nullable List<String> raw) {
        Set<String> seen = new LinkedHashSet<>();
        if (raw != null) {
            for (String s : raw) {
                if (s == null) continue;
                String t = s.trim();
                if (t.startsWith("/")) t = t.substring(1);
                if (t.isEmpty() || t.indexOf(' ') >= 0 || t.indexOf('\n') >= 0) continue;
                seen.add(t);
                if (seen.size() == MAX_SERVERS) break;
            }
        }
        return new ArrayList<>(seen);
    }

    /** {@code LinkProperties.getDomains()}: comma or space separated, may be null. */
    @NonNull
    static List<String> domains(@Nullable String raw) {
        Set<String> seen = new LinkedHashSet<>();
        if (raw != null) {
            for (String d : raw.split("[,\\s]+")) {
                if (d.isEmpty()) continue;
                seen.add(d);
                if (seen.size() == MAX_DOMAINS) break;
            }
        }
        return new ArrayList<>(seen);
    }

    /** The answer {@code launcherctl dns} prints. */
    @NonNull
    static String statusText(@NonNull State s, @NonNull String filePath) {
        StringBuilder out = new StringBuilder();
        if (s.kept != null) {
            out.append("Servers kept: ").append(s.kept).append('\n');
        } else if (s.synced) {
            out.append("Following ").append(s.network).append(": ").append(join(s.servers)).append('\n');
            out.append("Search domains: ").append(s.domains.isEmpty() ? "none" : join(s.domains)).append('\n');
        } else {
            out.append("Not following a network yet.\n");
        }
        out.append("File: ").append(filePath);
        return out.toString();
    }

    @NonNull
    private static String join(@NonNull List<String> items) {
        StringBuilder b = new StringBuilder();
        for (String i : items) {
            if (b.length() > 0) b.append(' ');
            b.append(i);
        }
        return b.toString();
    }

    @NonNull
    private static String oneLine(@NonNull String s) {
        return s.replaceAll("[\\r\\n]+", " ").trim();
    }

    // ---- Android part ----

    private static AndroidDnsMirror sInstance;

    @NonNull
    public static synchronized AndroidDnsMirror get(@NonNull Context context) {
        if (sInstance == null) sInstance = new AndroidDnsMirror(context.getApplicationContext());
        return sInstance;
    }

    @NonNull private final Context mContext;
    @NonNull private final State mState = new State();
    @Nullable private ConnectivityManager.NetworkCallback mCallback;

    private AndroidDnsMirror(@NonNull Context context) {
        mContext = context;
    }

    /** Registers for the default network; its first delivery is the sync at start. */
    public synchronized void start() {
        if (mCallback != null) return;
        try {
            ConnectivityManager cm = manager();
            if (cm == null) return;
            ConnectivityManager.NetworkCallback cb = new ConnectivityManager.NetworkCallback() {
                @Override public void onAvailable(@NonNull Network network) {
                    sync(network);
                }

                @Override public void onLinkPropertiesChanged(@NonNull Network network,
                                                              @NonNull LinkProperties properties) {
                    sync(network);
                }
            };
            cm.registerDefaultNetworkCallback(cb);
            mCallback = cb;
        } catch (RuntimeException e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Could not follow the default network", e);
        }
    }

    public synchronized void stop() {
        ConnectivityManager.NetworkCallback cb = mCallback;
        mCallback = null;
        if (cb == null) return;
        try {
            ConnectivityManager cm = manager();
            if (cm != null) cm.unregisterNetworkCallback(cb);
        } catch (RuntimeException e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Could not stop following the default network", e);
        }
    }

    /** Re-reads the active network now; returns what {@code launcherctl dns} shows. */
    @NonNull
    public synchronized String syncNow() {
        try {
            ConnectivityManager cm = manager();
            sync(cm == null ? null : cm.getActiveNetwork());
        } catch (RuntimeException e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Could not read the active network", e);
        }
        return status();
    }

    @NonNull
    public synchronized String status() {
        return statusText(mState, FILE_PATH);
    }

    @Nullable
    private ConnectivityManager manager() {
        Object service = mContext.getSystemService(Context.CONNECTIVITY_SERVICE);
        return service instanceof ConnectivityManager ? (ConnectivityManager) service : null;
    }

    private synchronized void sync(@Nullable Network network) {
        try {
            ConnectivityManager cm = manager();
            LinkProperties props = cm == null || network == null ? null : cm.getLinkProperties(network);
            List<String> servers = new ArrayList<>();
            String domains = null;
            String iface = null;
            String privateHost = null;
            if (props != null) {
                for (InetAddress a : props.getDnsServers()) {
                    if (a != null) servers.add(a.getHostAddress());
                }
                domains = props.getDomains();
                iface = props.getInterfaceName();
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) privateHost = props.getPrivateDnsServerName();
            }
            Decision decision = decide(servers, domains, iface, privateHost, appName());
            mState.kept = decision.reason;
            if (decision.write()) {
                mState.network = label(cm, network, iface);
                mState.servers = servers(servers);
                mState.domains = domains(domains);
                mState.synced = true;
                writeIfChanged(decision.text);
            }
        } catch (RuntimeException e) {
            // SecurityException included: the home screen never falls over for a resolver file.
            Logger.logStackTraceWithMessage(LOG_TAG, "Could not mirror Android's DNS", e);
        }
    }

    @NonNull
    private String appName() {
        try {
            CharSequence label = mContext.getApplicationInfo().loadLabel(mContext.getPackageManager());
            return label == null ? "" : label.toString();
        } catch (RuntimeException e) {
            return "";
        }
    }

    @NonNull
    private static String label(@Nullable ConnectivityManager cm, @Nullable Network network,
                                @Nullable String iface) {
        String kind = "network";
        try {
            NetworkCapabilities caps = cm == null || network == null ? null : cm.getNetworkCapabilities(network);
            if (caps != null) {
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) kind = "VPN";
                else if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) kind = "Wi-Fi";
                else if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) kind = "mobile data";
                else if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) kind = "Ethernet";
            }
        } catch (RuntimeException ignored) {
            // The label is cosmetic.
        }
        return iface == null ? kind : kind + " (" + iface + ")";
    }

    private void writeIfChanged(@NonNull String text) {
        File file = new File(FILE_PATH);
        File temp = null;
        try {
            byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
            if (file.isFile() && Arrays.equals(Files.readAllBytes(file.toPath()), bytes)) return;
            File dir = file.getParentFile();
            if (dir != null && !dir.isDirectory() && !dir.mkdirs() && !dir.isDirectory()) {
                Logger.logError(LOG_TAG, "Could not create " + dir);
                return;
            }
            temp = File.createTempFile("resolv", ".tmp", dir);
            try (FileOutputStream out = new FileOutputStream(temp)) {
                out.write(bytes);
            }
            //noinspection ResultOfMethodCallIgnored
            temp.setReadable(true, false);
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING);
            temp = null;
        } catch (IOException | RuntimeException e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Could not write " + FILE_PATH, e);
        } finally {
            //noinspection ResultOfMethodCallIgnored
            if (temp != null) temp.delete();
        }
    }
}
