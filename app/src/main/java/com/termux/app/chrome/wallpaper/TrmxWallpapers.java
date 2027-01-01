package com.termux.app.chrome.wallpaper;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.termux.R;
import com.termux.shared.logger.Logger;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The wallpapers that come with the app: for each a portrait and a landscape picture and a
 * thumbnail, under {@code assets/wallpapers/<id>/}. One is set like any photo, from a file of its
 * own copied out on first use; which one a picture is, is told by its bytes ({@link #of}), so
 * nothing about it has to be stored or kept in step with the managed copy.
 */
public final class TrmxWallpapers {

    private static final String LOG_TAG = "TrmxWallpapers";

    public static final String RIDGE = "ridge";
    public static final String DUSK = "dusk";
    public static final String DUNE = "dune";
    public static final String CARBON = "carbon";

    private static final List<String> IDS =
        Collections.unmodifiableList(Arrays.asList(RIDGE, DUSK, DUNE, CARBON));

    /**
     * The portrait pictures released before these, up to 2.0.0-pre.17: whoever set one keeps it, and a
     * screen on its side still draws its landscape picture ({@link ForScreen}).
     */
    private static final Earlier[] EARLIER = {
        new Earlier(RIDGE, 117676L, "ce371f21c7e9f4c99d1d7fc497d3da35c19fd1a6bf239d5954c18b6edea84506"),
        new Earlier(DUSK, 114656L, "42d41d2fc156c327d977283ffc12a037fd0563db8db80bc9eb5fea80fdfd65b5"),
        new Earlier(DUNE, 206890L, "ebeee4f88029aa32c96b50e5e3b5ecf7754282898268f3fb34a4d20be0549cdd"),
        new Earlier(CARBON, 118586L, "cca796a30d9da18091824b9d0d5749b5be55bfa118d485d5660a0ed50cab4212"),
    };

    private static final class Earlier {
        final String id;
        final long length;
        final String sha256;

        Earlier(String id, long length, String sha256) {
            this.id = id;
            this.length = length;
            this.sha256 = sha256;
        }
    }

    private TrmxWallpapers() {
    }

    /** Every one, in the order they are offered. */
    @NonNull
    public static List<String> ids() {
        return IDS;
    }

    @StringRes
    public static int nameRes(@NonNull String id) {
        switch (id) {
            case DUSK: return R.string.trmx_wallpaper_dusk;
            case DUNE: return R.string.trmx_wallpaper_dune;
            case CARBON: return R.string.trmx_wallpaper_carbon;
            default: return R.string.trmx_wallpaper_ridge;
        }
    }

    /** The portrait picture as a file, copied out when it is not there yet; null when it cannot be. Blocking. */
    @Nullable
    public static File portrait(@NonNull Context context, @NonNull String id) {
        return copiedOut(context, id, "portrait.webp", id + ".webp");
    }

    /** Every {@link #portrait} by id, in order. Blocking. */
    @NonNull
    public static Map<String, File> portraits(@NonNull Context context) {
        Map<String, File> files = new LinkedHashMap<>();
        for (String id : IDS) {
            File file = portrait(context, id);
            if (file != null) files.put(id, file);
        }
        return files;
    }

    /** As {@link #portrait}, the picture made for a screen on its side. */
    @Nullable
    public static File landscape(@NonNull Context context, @NonNull String id) {
        return copiedOut(context, id, "landscape.webp", id + "-landscape.webp");
    }

    /** The small picture a tile shows (144 x 320); null when it cannot be read. */
    @Nullable
    public static Bitmap thumbnail(@NonNull Context context, @NonNull String id) {
        try (InputStream in = context.getAssets().open(asset(id, "thumbnail.webp"))) {
            return BitmapFactory.decodeStream(in);
        } catch (IOException e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Reading a thumbnail failed", e);
            return null;
        }
    }

    /**
     * Which one {@code picture} is, by its bytes; null for any other, one of an earlier release too: that one
     * is not offered any more. Any other picture differs within the first bytes (a WebP says its length
     * there), so only one of these is read through.
     */
    @Nullable
    public static String of(@NonNull Context context, @NonNull File picture) {
        if (!picture.isFile()) return null;
        for (String id : IDS) {
            if (same(context, asset(id, "portrait.webp"), picture)) return id;
        }
        return null;
    }

    /** As {@link #of}, a picture of an earlier release ({@link #EARLIER}) included; its length tells any other. */
    @Nullable
    private static String ofAnyRelease(@NonNull Context context, @NonNull File picture) {
        String id = of(context, picture);
        if (id != null) return id;
        long length = picture.length();
        for (Earlier earlier : EARLIER) {
            if (earlier.length == length && earlier.sha256.equals(sha256(picture))) return earlier.id;
        }
        return null;
    }

    /** The file's SHA-256 in lower-case hex; empty when it cannot be read. */
    @NonNull
    private static String sha256(@NonNull File file) {
        try (InputStream in = new FileInputStream(file)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[16384];
            int read;
            while ((read = in.read(buffer)) != -1) digest.update(buffer, 0, read);
            StringBuilder hex = new StringBuilder(64);
            for (byte b : digest.digest()) hex.append(Character.forDigit((b >> 4) & 0xF, 16)).append(Character.forDigit(b & 0xF, 16));
            return hex.toString();
        } catch (IOException | NoSuchAlgorithmException e) {
            return "";
        }
    }

    @NonNull
    private static String asset(@NonNull String id, @NonNull String name) {
        return "wallpapers/" + id + "/" + name;
    }

    @Nullable
    private static synchronized File copiedOut(@NonNull Context context, @NonNull String id,
                                               @NonNull String name, @NonNull String as) {
        File dir = new File(new File(context.getFilesDir(), "wallpaper"), "trmx");
        File out = new File(dir, as);
        String asset = asset(id, name);
        // An update can bring a new picture under the same name.
        if (out.isFile() && same(context, asset, out)) return out;
        if (!dir.isDirectory() && !dir.mkdirs()) return null;
        File part = new File(dir, as + ".part");
        try {
            try (InputStream in = context.getAssets().open(asset);
                 OutputStream to = new FileOutputStream(part)) {
                byte[] buffer = new byte[16384];
                int read;
                while ((read = in.read(buffer)) != -1) to.write(buffer, 0, read);
            }
            if (!part.renameTo(out)) throw new IOException("rename failed");
            return out;
        } catch (IOException e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Copying out " + asset + " failed", e);
            return null;
        } finally {
            //noinspection ResultOfMethodCallIgnored
            part.delete();
        }
    }

    private static boolean same(@NonNull Context context, @NonNull String asset, @NonNull File file) {
        try (InputStream a = context.getAssets().open(asset);
             InputStream b = new FileInputStream(file)) {
            byte[] of = new byte[16384];
            byte[] with = new byte[16384];
            int read;
            do {
                read = fill(a, of);
                if (read != fill(b, with) || !Arrays.equals(of, with)) return false;
            } while (read == of.length);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    /** Reads until {@code buffer} is full or {@code in} ends; how much it holds, the rest zeroed. */
    private static int fill(@NonNull InputStream in, @NonNull byte[] buffer) throws IOException {
        int at = 0;
        int read;
        while (at < buffer.length && (read = in.read(buffer, at, buffer.length - at)) != -1) at += read;
        Arrays.fill(buffer, at, buffer.length, (byte) 0);
        return at;
    }

    /**
     * Which file a screen on its side draws for the managed copy: the landscape picture when the
     * copy is one of these, of any release, else the copy. Asked for every glass surface, so the answer is held
     * until the copy changes. Main thread.
     */
    public static final class ForScreen {
        private long mModified = -1L;
        private long mLength = -1L;
        @Nullable private File mLandscape;

        @NonNull
        public File file(@NonNull Context context, @NonNull File managed, boolean onItsSide) {
            if (!onItsSide) return managed;
            long modified = managed.lastModified();
            long length = managed.length();
            if (modified != mModified || length != mLength) {
                mModified = modified;
                mLength = length;
                String id = ofAnyRelease(context, managed);
                mLandscape = id == null ? null : landscape(context, id);
            }
            File landscape = mLandscape;
            return landscape == null ? managed : landscape;
        }
    }
}
