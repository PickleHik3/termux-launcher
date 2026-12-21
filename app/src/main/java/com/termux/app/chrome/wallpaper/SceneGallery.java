package com.termux.app.chrome.wallpaper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.termux.app.chrome.scene.ScenePackage;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.MalformedURLException;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The scene gallery (spec §5b): its index, read from the one host built into the app, and the
 * fetches behind the shader page's Gallery row. Every address the index gives is resolved against
 * the index and must stay on that host over https; an entry that does not, that the launcher
 * already ships, that needs a newer launcher, or that is larger than the import reads is left out.
 */
final class SceneGallery {

    /** The gallery's index; its scenes' files sit beside it. */
    static final String INDEX_URL = "https://picklehik3.github.io/scenes/index.json";
    static final int MAX_INDEX_BYTES = 256 * 1024;
    /** A poster is fetched for a tile: past this it is not read. */
    static final int MAX_POSTER_BYTES = ScenePackage.MAX_POSTER_BYTES;
    private static final int CONNECT_MS = 8000;
    private static final int READ_MS = 15000;
    private static final Pattern SHA256 = Pattern.compile("[0-9a-f]{64}");
    /** A slug names files in the cache, so it is the gallery site's own form and nothing else. */
    private static final Pattern SLUG = Pattern.compile("[a-z0-9][a-z0-9-]{0,63}");
    /** A whole fetch, however slowly the bytes come: past this it is given up. */
    private static final long FETCH_BUDGET_MS = 60_000L;

    private SceneGallery() {}

    /** One scene the gallery offers. */
    static final class Entry {
        @NonNull final String slug;
        @NonNull final String name;
        @NonNull final String tagline;
        @Nullable final String poster;
        @NonNull final String pkg;
        @NonNull final String sha256;

        Entry(@NonNull String slug, @NonNull String name, @NonNull String tagline, @Nullable String poster,
              @NonNull String pkg, @NonNull String sha256) {
            this.slug = slug;
            this.name = name;
            this.tagline = tagline;
            this.poster = poster;
            this.pkg = pkg;
            this.sha256 = sha256;
        }
    }

    /**
     * The entries of index {@code json} fetched from {@code indexUrl} that this launcher can add,
     * in the index's order. An index it cannot read gives none.
     *
     * @param runningVersion the launcher's version, for each entry's {@code minLauncher}
     * @param bundled        slugs the launcher already ships
     */
    @NonNull
    static List<Entry> parse(@NonNull String json, @NonNull String indexUrl, @NonNull String runningVersion,
                             @NonNull Collection<String> bundled) {
        JSONArray scenes;
        try {
            JSONObject o = new JSONObject(json);
            if (o.optInt("format", ScenePackage.FORMAT) != ScenePackage.FORMAT) return Collections.emptyList();
            scenes = o.optJSONArray("scenes");
        } catch (JSONException | RuntimeException e) {
            return Collections.emptyList();
        }
        if (scenes == null) return Collections.emptyList();
        Set<String> skip = new HashSet<>(bundled);
        List<Entry> out = new ArrayList<>();
        for (int i = 0; i < scenes.length(); i++) {
            JSONObject s = scenes.optJSONObject(i);
            if (s == null) continue;
            String slug = s.optString("slug", "").trim();
            String name = s.optString("name", "").trim();
            String sha = s.optString("sha256", "").trim().toLowerCase(Locale.ROOT);
            if (!SLUG.matcher(slug).matches() || name.isEmpty() || !SHA256.matcher(sha).matches()
                || !skip.add(slug)) {
                continue;
            }
            if (s.optLong("size", 0) > SceneImportActivity.MAX_PACKAGE_BYTES) continue;
            if (!ScenePackage.launcherAtLeast(runningVersion, s.optString("minLauncher", ""))) continue;
            String pkg = resolve(indexUrl, s.optString("package", ""));
            if (pkg == null) continue;
            out.add(new Entry(slug, name, s.optString("tagline", "").trim(),
                resolve(indexUrl, s.optString("poster", "")), pkg, sha));
        }
        return out;
    }

    /** {@code ref} against {@code base}, or null unless it is https on {@code base}'s host. */
    @Nullable
    static String resolve(@NonNull String base, @NonNull String ref) {
        if (ref.isEmpty()) return null;
        try {
            URL b = new URL(base);
            URL u = new URL(b, ref);
            if (!"https".equals(u.getProtocol()) || !b.getHost().equalsIgnoreCase(u.getHost())
                || (u.getPort() != -1 && u.getPort() != 443)) {
                return null;
            }
            return u.toString();
        } catch (MalformedURLException e) {
            return null;
        }
    }

    /**
     * {@code url}'s body, at most {@code cap} bytes (null past it); a redirect is not followed,
     * so nothing leaves the gallery's host.
     */
    @WorkerThread
    @Nullable
    static byte[] fetch(@NonNull String url, int cap) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(CONNECT_MS);
            c.setReadTimeout(READ_MS);
            c.setUseCaches(false);
            if (c.getResponseCode() != HttpURLConnection.HTTP_OK) throw new IOException("HTTP " + c.getResponseCode());
            if (c.getContentLengthLong() > cap) return null;
            long deadline = android.os.SystemClock.elapsedRealtime() + FETCH_BUDGET_MS;
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    if (out.size() > cap) return null;
                    if (android.os.SystemClock.elapsedRealtime() > deadline) throw new IOException("too slow");
                }
                return out.toByteArray();
            }
        } finally {
            c.disconnect();
        }
    }
}
