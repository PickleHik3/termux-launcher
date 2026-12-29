package com.termux.app.assistant.extensions;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;

import com.termux.app.assistant.agent.tools.BashTool;
import com.termux.app.install.InstallScript;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * pi packages ({@code npm:}, {@code git:}) in the Assistant's own folder, each with its own
 * {@code node_modules}, running no install script. An installed package is off until enabled, and one
 * installed again is changed code: off again. Only the user calls this; only its extensions are used.
 */
@Keep
public final class ExtensionPackages {
    private static final Pattern NPM = Pattern.compile(
        "((?:@[a-z0-9~][a-z0-9._~-]*/)?[a-z0-9~][a-z0-9._~-]*)(@[A-Za-z0-9._+~^-]+)?");
    private static final Pattern GIT = Pattern.compile(
        "((?:https://|ssh://git@|git@)?[A-Za-z0-9][A-Za-z0-9._~-]*(?:[:/][A-Za-z0-9._~-]+)+)(@[A-Za-z0-9][A-Za-z0-9._/-]*)?");

    private final BashTool.Starter starter;
    private final String bash;
    private final File folder;
    private final AssistantExtensions extensions;
    /** Every install fetches into the one staging folder. */
    private final AtomicBoolean installing = new AtomicBoolean();

    public ExtensionPackages(@NonNull BashTool.Starter starter, @NonNull String bash, @NonNull File home,
                             @NonNull AssistantExtensions extensions) {
        this.starter = starter;
        this.bash = bash;
        this.folder = new File(home, ".assistant/extension-packages");
        this.extensions = extensions;
    }

    /** A source taken apart. */
    static final class Source {
        @NonNull final String name;
        /** The command that fetches it into {@code %s}. */
        @NonNull final String fetch;
        /** Where the package lies in what was fetched. */
        @NonNull final String root;

        private Source(String name, String fetch, String root) {
            this.name = name;
            this.fetch = fetch;
            this.root = root;
        }

        @NonNull
        static Source of(@NonNull String source, @NonNull File into) throws IOException {
            String dir = ExtensionScripts.quoted(into.getPath());
            // --git: a fetched package's own .npmrc is read, and would else name the program npm runs as git.
            String npm = "npm install --prefix " + dir + " --git=git --ignore-scripts --omit=dev --omit=peer --no-audit --no-fund";
            if (source.startsWith("npm:")) {
                Matcher matched = NPM.matcher(source.substring(4));
                if (matched.matches()) {
                    return new Source(matched.group(1), npm + " " + ExtensionScripts.quoted(source.substring(4)),
                        "node_modules/" + matched.group(1));
                }
            } else if (source.startsWith("git:") || source.startsWith("https://")) {
                Matcher matched = GIT.matcher(source.startsWith("git:") ? source.substring(4) : source);
                if (matched.matches()) {
                    String url = matched.group(1);
                    if (!url.contains("://") && !url.startsWith("git@")) url = "https://" + url;
                    String git = "git -c core.hooksPath=/dev/null";
                    String clone = "{ command -v git >/dev/null 2>&1 || pkg install -y git; } && " + git + " clone --depth 1 -- "
                        + ExtensionScripts.quoted(url) + " " + dir;
                    if (matched.group(2) != null) {
                        clone += " && " + git + " -C " + dir + " fetch --depth 1 origin " + ExtensionScripts.quoted(matched.group(2).substring(1))
                            + " && " + git + " -C " + dir + " checkout FETCH_HEAD";
                    }
                    return new Source(url, clone + " && { [ ! -f " + dir + "/package.json ] || " + npm + "; }", "");
                }
            }
            throw new IOException("Not a package source: npm:name@version or git:host/owner/repository@ref");
        }
    }

    /** Where {@code source} goes: its versions and refs share one folder. */
    @NonNull
    File folderOf(@NonNull String name) {
        String safe = name.replaceAll("[^A-Za-z0-9._-]+", "-");
        if (safe.length() > 40) safe = safe.substring(safe.length() - 40);
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(name.getBytes(StandardCharsets.UTF_8));
            return new File(folder, safe + String.format(java.util.Locale.ROOT, "-%02x%02x%02x%02x", hash[0], hash[1], hash[2], hash[3]));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Off the main thread; it takes as long as the download. */
    public void install(@NonNull String source, @NonNull Consumer<String> progress, @NonNull BooleanSupplier cancelled) throws IOException {
        if (!installing.compareAndSet(false, true)) throw new IOException("Another package is being installed.");
        try {
            fetch(source, progress, cancelled);
        } finally {
            installing.set(false);
        }
    }

    private void fetch(String source, Consumer<String> progress, BooleanSupplier cancelled) throws IOException {
        File staging = new File(folder, ".staging");
        delete(staging);
        Source taken = Source.of(source.trim(), staging);
        File target = folderOf(taken.name);
        try {
            ExtensionScripts.run(starter, bash, folder, InstallScript.sayWhichIfFails(taken.fetch, "the package"), progress, cancelled);
            try (OutputStream out = new FileOutputStream(new File(staging, ExtensionFiles.PACKAGE_SOURCE))) {
                out.write(new JSONObject().put("source", source.trim()).put("root", taken.root).toString().getBytes(StandardCharsets.UTF_8));
            } catch (JSONException e) {
                throw new IllegalStateException(e);
            }
            extensions.disable(target);
            delete(target);
            if (!staging.renameTo(target)) throw new IOException("Cannot put the package at " + target);
        } finally {
            delete(staging);
        }
    }

    /** {@code path}: a package's {@link ExtensionInfo#path}. */
    public void remove(@NonNull File path) throws IOException {
        if (!folder.equals(path.getParentFile()) || path.getName().startsWith(".")) throw new IOException("Not an installed package: " + path);
        extensions.disable(path);
        delete(path);
    }

    private static void delete(File file) throws IOException {
        // A link is removed, never followed.
        if (file.isDirectory() && !java.nio.file.Files.isSymbolicLink(file.toPath())) {
            File[] inside = file.listFiles();
            if (inside != null) for (File each : inside) delete(each);
        }
        if ((file.exists() || java.nio.file.Files.isSymbolicLink(file.toPath())) && !file.delete()) {
            throw new IOException("Cannot delete " + file);
        }
    }
}
