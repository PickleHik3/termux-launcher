package com.termux.app.assistant.extensions;

import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;

import com.termux.app.assistant.agent.tools.BashTool;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * Starts the Node host: its script from the app, copied beside pi under a name with the protocol's
 * version and written again whenever it differs, so what lies there is what this app ships.
 */
public final class NodeExtensionHosts implements AssistantExtensions.Hosts {
    private static final long READY_MS = 30_000;
    private static final long GRACE_MS = 5_000;

    /** The host's script as the app ships it. */
    public interface Script {
        @NonNull InputStream open() throws IOException;
    }

    private final BashTool.Starter starter;
    private final File home;
    private final Script script;
    private final Supplier<File> pi;

    public NodeExtensionHosts(@NonNull BashTool.Starter starter, @NonNull File home, @NonNull Script script) {
        this(starter, home, script, () -> ExtensionInstall.piFolder(home));
    }

    /** With pi where a test has it. */
    @VisibleForTesting
    @NonNull
    public static NodeExtensionHosts forTest(@NonNull BashTool.Starter starter, @NonNull File home, @NonNull Script script, @NonNull File pi) {
        return new NodeExtensionHosts(starter, home, script, () -> pi);
    }

    private NodeExtensionHosts(BashTool.Starter starter, File home, Script script, Supplier<File> pi) {
        this.starter = starter;
        this.home = home;
        this.script = script;
        this.pi = pi;
    }

    @NonNull
    @Override
    public ExtensionHost start(@NonNull ExtensionHost.Listener listener, @NonNull BooleanSupplier cancelled) throws IOException {
        File folder = ExtensionInstall.folder(home);
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("Cannot make " + folder);
        File installed = pi.get();
        if (!new File(installed, "package.json").isFile()) throw new IOException("pi is not installed for the Assistant.");
        File host = new File(folder, "host-" + NodeExtensionHost.PROTOCOL + ".mjs");
        write(host);
        File log = new File(folder, "host.log");
        // The protocol gets descriptors 3 and 4; what extensions print goes to the log, and they read nothing.
        String command = "export PI_CODING_AGENT_DIR=" + ExtensionPackages.quoted(new File(folder, "agent").getPath())
            + " PI_SKIP_VERSION_CHECK=1 PI_TELEMETRY=0; exec node " + ExtensionPackages.quoted(host.getPath())
            + " --pi " + ExtensionPackages.quoted(installed.getPath()) + " --expect " + ExtensionInstall.PI_VERSION
            + " --in-fd 4 --out-fd 3 3>&1 4<&0 0</dev/null >" + ExtensionPackages.quoted(log.getPath()) + " 2>&1";
        return new NodeExtensionHost(starter, command, folder, listener, READY_MS, GRACE_MS, cancelled);
    }

    private void write(File host) throws IOException {
        java.io.ByteArrayOutputStream shipped = new java.io.ByteArrayOutputStream();
        try (InputStream in = script.open()) {
            byte[] buffer = new byte[16 * 1024];
            for (int n; (n = in.read(buffer)) > 0; ) shipped.write(buffer, 0, n);
        }
        if (host.isFile() && host.length() == shipped.size()
            && java.util.Arrays.equals(java.nio.file.Files.readAllBytes(host.toPath()), shipped.toByteArray())) return;
        try (OutputStream out = new FileOutputStream(host)) {
            out.write(shipped.toByteArray());
        }
    }
}
