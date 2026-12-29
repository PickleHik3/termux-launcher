package com.termux.app.assistant.extensions;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.agent.tools.BashTool;
import com.termux.app.install.InstallScript;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Node and pi for the extension host: whether they are there, and the one explicit call that installs
 * them. pi is downloaded on the user's request, pinned to the version the host was written against, into
 * the Assistant's own folder, running none of its packages' scripts. Nothing here runs by itself.
 */
@Keep
public final class ExtensionInstall {
    public static final String PI_VERSION = "1.12.0";
    private static final int NODE_MAJOR = 22;
    private static final int NODE_MINOR = 19;
    private static final String PI = "@earendil-works/pi-coding-agent";

    @Keep
    public enum State { NODE_MISSING, NODE_TOO_OLD, PI_MISSING, PI_WRONG_VERSION, READY }

    @Keep
    public static final class Status {
        @NonNull public final State state;
        /** "v22.19.0", or null. */
        @Nullable public final String node;
        @Nullable public final String pi;

        Status(@NonNull State state, @Nullable String node, @Nullable String pi) {
            this.state = state;
            this.node = node;
            this.pi = pi;
        }
    }

    private final BashTool.Starter starter;
    private final String bash;
    private final File folder;

    public ExtensionInstall(@NonNull BashTool.Starter starter, @NonNull String bash, @NonNull File home) {
        this.starter = starter;
        this.bash = bash;
        this.folder = folder(home);
    }

    /** Where the host and its pi lie. */
    @NonNull
    static File folder(@NonNull File home) {
        return new File(home, ".assistant/extension-host");
    }

    @NonNull
    static File piFolder(@NonNull File home) {
        return new File(folder(home), "node_modules/" + PI);
    }

    /** Off the main thread. */
    @NonNull
    public Status status() {
        String node = nodeVersion();
        String pi = piVersion(new File(folder, "node_modules/" + PI));
        return new Status(state(node, pi), node, pi);
    }

    @NonNull
    static State state(@Nullable String node, @Nullable String pi) {
        if (node == null) return State.NODE_MISSING;
        Matcher version = Pattern.compile("v?(\\d+)\\.(\\d+)").matcher(node);
        if (!version.find()) return State.NODE_MISSING;
        int major = Integer.parseInt(version.group(1));
        if (major < NODE_MAJOR || major == NODE_MAJOR && Integer.parseInt(version.group(2)) < NODE_MINOR) return State.NODE_TOO_OLD;
        if (pi == null) return State.PI_MISSING;
        return PI_VERSION.equals(pi) ? State.READY : State.PI_WRONG_VERSION;
    }

    @Nullable
    private String nodeVersion() {
        try {
            if (!folder.isDirectory() && !folder.mkdirs()) return null;
            Process process = starter.start("command -v node >/dev/null 2>&1 && node --version", folder);
            process.getOutputStream().close();
            if (!process.waitFor(20, TimeUnit.SECONDS)) {
                starter.end(process);
                return null;
            }
            String said = read(process.getInputStream()).trim();
            return process.exitValue() == 0 && said.startsWith("v") ? said : null;
        } catch (IOException e) {
            return null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        }
    }

    @Nullable
    private static String piVersion(File pi) {
        try (InputStream in = new FileInputStream(new File(pi, "package.json"))) {
            String version = new JSONObject(read(in)).optString("version");
            return version.isEmpty() ? null : version;
        } catch (IOException | JSONException e) {
            return null;
        }
    }

    private static String read(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    /** The install for {@code state}: Node's package only where no good enough one is. Pure. */
    @NonNull
    static String command(@NonNull State state, @NonNull File folder) {
        String check = "node -e 'const [a,b]=process.versions.node.split(\".\").map(Number);process.exit(a>" + NODE_MAJOR
            + "||(a==" + NODE_MAJOR + "&&b>=" + NODE_MINOR + ")?0:1)'";
        String node = state == State.NODE_MISSING || state == State.NODE_TOO_OLD
            ? InstallScript.sayWhichIfFails("pkg install -y nodejs-lts", "nodejs-lts") + " && " : "";
        return node
            + "{ command -v npm >/dev/null 2>&1 || " + InstallScript.sayWhichIfFails("pkg install -y npm", "npm") + "; }"
            + " && { " + check + " || { echo \"Node.js is still older than " + NODE_MAJOR + "." + NODE_MINOR
            + ": run pkg upgrade, then try again.\"; false; }; }"
            + " && " + InstallScript.sayWhichIfFails("npm install --prefix " + ExtensionScripts.quoted(folder.getPath())
            + " --git=git --ignore-scripts --no-audit --no-fund --save-exact " + PI + "@" + PI_VERSION, "pi " + PI_VERSION);
    }

    /**
     * Installs what is missing; returns once the status is {@link State#READY}. Call only when the user
     * asked. Off the main thread; it takes minutes.
     */
    public void install(@NonNull Consumer<String> progress, @NonNull BooleanSupplier cancelled) throws IOException {
        State state = status().state;
        if (state == State.READY) return;
        ExtensionScripts.run(starter, bash, folder, command(state, folder), progress, cancelled);
        State after = status().state;
        if (after != State.READY) throw new IOException("The install ended, but " + after + ".");
    }
}
