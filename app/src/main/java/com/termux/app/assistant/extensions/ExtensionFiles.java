package com.termux.app.assistant.extensions;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Where extensions lie, and what of them is code. Found as pi finds them (never in a chat's folder,
 * which the model writes), and hashed with all they import from beside them, so that code changed behind
 * the user's back does not run.
 */
final class ExtensionFiles {
    private static final int FILES_MOST = 20_000;
    private static final long BYTES_MOST = 200L * 1024 * 1024;
    /** What a package installed by {@link ExtensionPackages} keeps about itself. */
    static final String PACKAGE_SOURCE = "source.json";
    /** Beside the packages: where the next one is fetched to. */
    static final String STAGING = ".staging";

    private static final Pattern IMPORT = Pattern.compile("(?:\\bfrom\\s*|\\bimport\\s*\\(?\\s*|\\brequire\\s*\\(\\s*)[\"'`]([^\"'`\\n]+)[\"'`]");

    @NonNull final File assistant;
    @NonNull final File pi;
    @NonNull final File packages;
    @NonNull final File mcp;

    ExtensionFiles(@NonNull File home) {
        assistant = new File(home, ".assistant/extensions");
        pi = new File(home, ".pi/agent/extensions");
        packages = new File(home, ".assistant/extension-packages");
        mcp = new File(home, ".assistant/mcp.json");
    }

    /** Everything that could be enabled, not yet marked with what is. Off the main thread. */
    @NonNull
    List<ExtensionInfo> find() {
        List<ExtensionInfo> out = new ArrayList<>();
        in(assistant, ExtensionInfo.Kind.ASSISTANT, out);
        in(pi, ExtensionInfo.Kind.PI, out);
        for (File folder : sorted(packages)) {
            // One being fetched, or cut off meanwhile, is no package yet.
            if (folder.getName().equals(STAGING)) continue;
            JSONObject source = json(new File(folder, PACKAGE_SOURCE));
            if (source == null) continue;
            List<File> entries = packageEntries(new File(folder, source.optString("root")));
            out.add(new ExtensionInfo(folder, ExtensionInfo.Kind.PACKAGE, source.optString("source", folder.getName()), entries,
                false, false, entries.isEmpty() ? "The package has no extension." : null));
        }
        if (mcp.isFile()) {
            out.add(new ExtensionInfo(mcp, ExtensionInfo.Kind.MCP, "MCP servers", new ArrayList<>(), false, false, null));
        }
        return out;
    }

    private void in(File folder, ExtensionInfo.Kind kind, List<ExtensionInfo> out) {
        for (File file : sorted(folder)) {
            List<File> entries;
            if (file.isFile() && isCode(file.getName())) entries = new ArrayList<>(Arrays.asList(file));
            else if (file.isDirectory()) entries = folderEntries(file);
            else continue;
            if (!entries.isEmpty()) out.add(new ExtensionInfo(file, kind, file.getName(), entries, false, false, null));
        }
    }

    private static boolean isCode(String name) {
        return name.endsWith(".ts") || name.endsWith(".js");
    }

    private static List<File> sorted(File folder) {
        File[] files = folder.listFiles();
        if (files == null) return new ArrayList<>();
        Arrays.sort(files);
        return Arrays.asList(files);
    }

    @Nullable
    private static JSONObject json(File file) {
        // Read on the home screen's process: a manifest of this size or depth is none.
        if (!file.isFile() || file.length() > 1024 * 1024) return null;
        try {
            String text = new String(bytes(file), StandardCharsets.UTF_8);
            return JsonDepth.tooDeep(text) ? null : new JSONObject(text);
        } catch (IOException | JSONException e) {
            return null;
        }
    }

    /** What a {@code package.json} declares as {@code pi.extensions}, else the folder's index; as pi does. */
    @NonNull
    private static List<File> folderEntries(File folder) {
        List<File> out = new ArrayList<>();
        JSONObject manifest = json(new File(folder, "package.json"));
        JSONObject pi = manifest == null ? null : manifest.optJSONObject("pi");
        JSONArray declared = pi == null ? null : pi.optJSONArray("extensions");
        for (int i = 0; declared != null && i < declared.length(); i++) {
            File file = new File(folder, declared.optString(i));
            if (file.isFile()) out.add(file);
        }
        if (!out.isEmpty()) return out;
        for (String index : new String[] {"index.ts", "index.js"}) {
            File file = new File(folder, index);
            if (file.isFile()) return new ArrayList<>(Arrays.asList(file));
        }
        return out;
    }

    /** A package's extensions: declared files and folders, else its {@code extensions} folder, else its index. */
    @NonNull
    private static List<File> packageEntries(File root) {
        List<File> out = new ArrayList<>();
        JSONObject manifest = json(new File(root, "package.json"));
        JSONObject pi = manifest == null ? null : manifest.optJSONObject("pi");
        JSONArray declared = pi == null ? null : pi.optJSONArray("extensions");
        if (declared != null) {
            for (int i = 0; i < declared.length(); i++) {
                String path = declared.optString(i);
                // A trailing /* or /*.ts names the folder; other patterns are not read.
                int star = path.indexOf("/*");
                File named = new File(root, star >= 0 ? path.substring(0, star) : path);
                if (named.isFile()) out.add(named);
                else if (named.isDirectory()) inFolder(named, out);
            }
            return out;
        }
        File extensions = new File(root, "extensions");
        if (extensions.isDirectory()) inFolder(extensions, out);
        else out.addAll(folderEntries(root));
        return out;
    }

    private static void inFolder(File folder, List<File> out) {
        for (File file : sorted(folder)) {
            if (file.isFile() && isCode(file.getName())) out.add(file);
            else if (file.isDirectory()) out.addAll(folderEntries(file));
        }
    }

    /**
     * One hash over the names and contents of {@code item}'s code: all of a folder, or a file with what it
     * imports from beside it and the {@code node_modules} it takes packages from.
     */
    @NonNull
    String hash(@NonNull ExtensionInfo item) throws IOException {
        TreeMap<String, File> files = new TreeMap<>();
        if (item.kind == ExtensionInfo.Kind.MCP) files.put(item.path.getPath(), item.path);
        else if (item.path.isDirectory()) {
            Set<String> folders = new HashSet<>();
            walk(item.path, files, folders);
            // And what its code imports from outside it.
            Set<String> read = new HashSet<>();
            for (File entry : item.entries) imported(entry, files, folders, read);
        } else {
            imported(item.path, files, new HashSet<>(), new HashSet<>());
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            long total = 0;
            byte[] buffer = new byte[64 * 1024];
            for (File file : files.values()) {
                digest.update((file.getPath() + "\0" + file.length() + "\0").getBytes(StandardCharsets.UTF_8));
                total += file.length();
                if (total > BYTES_MOST) throw new IOException("Too large to watch: over " + BYTES_MOST / (1024 * 1024) + " MB.");
                try (InputStream in = new FileInputStream(file)) {
                    for (int n; (n = in.read(buffer)) > 0; ) digest.update(buffer, 0, n);
                }
            }
            StringBuilder out = new StringBuilder();
            for (byte b : digest.digest()) out.append(String.format(java.util.Locale.ROOT, "%02x", b & 0xff));
            return out.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void add(File file, TreeMap<String, File> files) throws IOException {
        files.put(file.getPath(), file);
        if (files.size() > FILES_MOST) throw new IOException("Too large to watch: over " + FILES_MOST + " files.");
    }

    private static void walk(File folder, TreeMap<String, File> files, Set<String> seen) throws IOException {
        // A link back up would go round for ever.
        if (!seen.add(folder.getCanonicalPath())) return;
        File[] listed = folder.listFiles();
        if (listed == null) throw new IOException("Cannot read " + folder);
        for (File file : listed) {
            if (file.isDirectory()) {
                if (!file.getName().equals(".git")) walk(file, files, seen);
            } else if (file.isFile()) {
                add(file, files);
            }
        }
    }

    private static void imported(File file, TreeMap<String, File> files, Set<String> seen, Set<String> read) throws IOException {
        if (!read.add(file.getPath())) return;
        add(file, files);
        if (file.length() > 4 * 1024 * 1024) return;
        Matcher matcher = IMPORT.matcher(new String(bytes(file), StandardCharsets.UTF_8));
        while (matcher.find()) {
            String named = matcher.group(1);
            if (named.startsWith(".") || named.startsWith("/")) {
                File at = named.startsWith("/") ? new File(named) : new File(file.getParentFile(), named);
                File found = resolve(at);
                if (found == null) continue;
                if (found.isDirectory()) walk(found, files, seen);
                else imported(found, files, seen, read);
            } else if (!provided(named)) {
                String[] parts = named.split("/");
                String name = named.startsWith("@") && parts.length > 1 ? parts[0] + "/" + parts[1] : parts[0];
                for (File up = file.getParentFile(); up != null; up = up.getParentFile()) {
                    File modules = new File(up, "node_modules");
                    if (!new File(modules, name).isDirectory()) continue;
                    // With the whole of it: a package's own dependencies lie beside it.
                    walk(modules, files, seen);
                    break;
                }
            }
        }
    }

    /** What pi itself hands an extension, which no file of the user's replaces. */
    private static boolean provided(String name) {
        return name.startsWith("node:") || name.startsWith("@earendil-works/") || name.startsWith("@mariozechner/")
            || name.equals("typebox") || name.startsWith("typebox/") || name.startsWith("@sinclair/typebox");
    }

    @Nullable
    private static File resolve(File at) {
        for (String end : new String[] {"", ".ts", ".js", ".mjs", ".cjs", ".json"}) {
            File file = new File(at.getPath() + end);
            if (file.isFile()) return file;
        }
        if (at.getName().endsWith(".js")) {
            File ts = new File(at.getPath().substring(0, at.getPath().length() - 3) + ".ts");
            if (ts.isFile()) return ts;
        }
        return at.isDirectory() ? at : null;
    }

    private static byte[] bytes(File file) throws IOException {
        try (InputStream in = new FileInputStream(file)) {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[16 * 1024];
            for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
            return out.toByteArray();
        }
    }
}
