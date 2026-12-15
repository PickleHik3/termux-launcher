package com.termux.ai;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/**
 * The layers a Layered photo draws, derived from its photo and its front ({@link
 * LayeredStore#SUBJECT_FILE}, which the model, the depth cut and the taps make): the matte, the
 * front refined against the photo's own edges ({@link LayeredMatte}), and the background, the
 * photo filled behind the matte ({@link LayeredFill}). The one place they are made, for a make, a
 * change in edit mode and a photo made before the matte existed.
 *
 * <p>The hole the background is filled in is the matte where it holds anything at all
 * ({@link #HOLE_LEVEL}), widened by a few pixels ({@link #holeGrowPx}) and then blended back into
 * the photo over {@link #FEATHER_PX}: the matte's edge is where the subject is, so what lies past
 * it is the photo's own background and is kept. Filling far past the edge, as the way before the
 * matte did, showed a blurred ring round the subject even at rest.</p>
 *
 * <p>Writes go through a temporary file each, and every write of a photo's layer files, here or in
 * {@link LayeredTapping#commit}, holds {@link #LOCK}, so a wallpaper bringing old layers up to date
 * never interleaves with a change being saved.</p>
 */
public final class LayeredLayers {
    /**
     * How the layer files are derived now, as {@link LayeredStore.Choices#edges} records it: 2 is
     * the matte and the background filled behind it; 0 (no record) is the background filled behind
     * the front itself, with no matte.
     */
    public static final int EDGES = 2;
    /** A matte value at or above this (of 255) is in the hole the background is filled in. */
    static final int HOLE_LEVEL = 8;
    /** How far past the matte the hole reaches, as a share of the picture's longer side... */
    static final float HOLE_GROW_SHARE = 0.0015f;
    /** ...and at least this many pixels. */
    static final int HOLE_GROW_MIN = 2;
    /** The band, in pixels, past the hole where the fill gives way to the photo. */
    static final int FEATHER_PX = 2;

    /** Held by every write of a Layered photo's layer files. */
    public static final Object LOCK = new Object();

    private LayeredLayers() {}

    /** How far past the matte the hole reaches in a {@code w x h} picture. */
    static int holeGrowPx(int w, int h) {
        return Math.max(HOLE_GROW_MIN, Math.round(HOLE_GROW_SHARE * Math.max(w, h)));
    }

    /**
     * How far past the front's bounds a background {@code w x h} differs from the photo, whichever
     * way it was derived: the pictures' patch must reach that far, or its edge would show.
     */
    public static int patchGrowPx(int w, int h) {
        return Math.max(LayeredFill.growPx(w, h), holeGrowPx(w, h) + FEATHER_PX) + 1;
    }

    /** The two layers of one photo, at the photo's size. */
    static final class Made {
        /** 0..255 a pixel, white = front; all zero for an empty front. */
        @NonNull final byte[] matte;
        /** Packed opaque ARGB. */
        @NonNull final int[] background;

        Made(@NonNull byte[] matte, @NonNull int[] background) {
            this.matte = matte;
            this.background = background;
        }
    }

    /**
     * The matte and the background of the photo {@code argb} ({@code w x h}) for {@code front}
     * ({@code fw x fh}, any size of the photo's shape; null: nothing in front, so the matte is empty
     * and the background is the photo).
     */
    @NonNull
    static Made make(@NonNull int[] argb, int w, int h, @Nullable byte[] front, int fw, int fh) {
        int n = w * h;
        if (front == null) {
            int[] copy = new int[n];
            System.arraycopy(argb, 0, copy, 0, n);
            return new Made(new byte[n], copy);
        }
        byte[] matte = LayeredMatte.refine(argb, w, h, front, fw, fh);
        return new Made(matte, behind(argb, matte, w, h));
    }

    /**
     * The photo filled behind {@code matte}: the hole is the matte from {@link #HOLE_LEVEL},
     * widened by {@link #holeGrowPx}; the fill reaches {@link #FEATHER_PX} further, where it is
     * blended into the photo, so the fill meets the photo without a seam.
     */
    @NonNull
    static int[] behind(@NonNull int[] argb, @NonNull byte[] matte, int w, int h) {
        int n = w * h;
        byte[] core = new byte[n];
        boolean any = false;
        for (int i = 0; i < n; i++) {
            if ((matte[i] & 0xFF) >= HOLE_LEVEL) {
                core[i] = 1;
                any = true;
            }
        }
        if (!any) {
            int[] copy = new int[n];
            System.arraycopy(argb, 0, copy, 0, n);
            return copy;
        }
        int grow = holeGrowPx(w, h);
        LayeredFill.grow(core, w, h, grow);
        byte[] reach = core.clone();
        LayeredFill.grow(reach, w, h, FEATHER_PX);
        int[] out = LayeredFill.fillHole(argb, reach, w, h);
        // The band between the hole and the fill's reach: the fill fades into the photo by how
        // close it stands to the hole (the share of hole pixels within the feather's square).
        float[] near = nearness(core, w, h, FEATHER_PX);
        for (int i = 0; i < n; i++) {
            if (reach[i] == 0 || core[i] != 0) continue;
            float t = near[i];
            out[i] = mix(argb[i], out[i], t);
        }
        return out;
    }

    /** The share of pixels within {@code r} (a square) of each pixel that are 1 in {@code flags}. */
    @NonNull
    private static float[] nearness(@NonNull byte[] flags, int w, int h, int r) {
        int[] rows = new int[w * h];
        for (int y = 0; y < h; y++) {
            int base = y * w;
            int count = 0;
            for (int x = 0; x < Math.min(r, w); x++) count += flags[base + x];
            for (int x = 0; x < w; x++) {
                if (x + r < w) count += flags[base + x + r];
                if (x - r - 1 >= 0) count -= flags[base + x - r - 1];
                rows[base + x] = count;
            }
        }
        float[] out = new float[w * h];
        float area = (2 * r + 1) * (2 * r + 1);
        for (int x = 0; x < w; x++) {
            int count = 0;
            for (int y = 0; y < Math.min(r, h); y++) count += rows[y * w + x];
            for (int y = 0; y < h; y++) {
                if (y + r < h) count += rows[(y + r) * w + x];
                if (y - r - 1 >= 0) count -= rows[(y - r - 1) * w + x];
                out[y * w + x] = Math.min(1f, count / area * 2f);
            }
        }
        return out;
    }

    /** {@code from} carried {@code t} (0..1) of the way to {@code to}; opaque. */
    private static int mix(int from, int to, float t) {
        int r = Math.round(((from >> 16) & 0xFF) + (((to >> 16) & 0xFF) - ((from >> 16) & 0xFF)) * t);
        int g = Math.round(((from >> 8) & 0xFF) + (((to >> 8) & 0xFF) - ((from >> 8) & 0xFF)) * t);
        int b = Math.round((from & 0xFF) + ((to & 0xFF) - (from & 0xFF)) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    // ---- Files -------------------------------------------------------------------------------

    /**
     * Makes the layers of {@code photo} for the front in {@code front} (null: nothing in front)
     * and writes them to {@code backgroundOut} and {@code matteOut} (with nothing in front no matte
     * is written and any at {@code matteOut} is removed). Each file is whole or untouched. The
     * caller holds {@link #LOCK} when the files are a made photo's own.
     *
     * @throws IOException when a picture cannot be read or written
     */
    @WorkerThread
    static void writeIn(@NonNull File photo, @Nullable File front, @NonNull File backgroundOut,
                        @NonNull File matteOut) throws IOException {
        LayeredImages.Argb picture = LayeredImages.decodeArgb(photo);
        byte[] plane = null;
        int fw = 0;
        int fh = 0;
        if (front != null) {
            LayeredImages.Gray gray = LayeredImages.decodeGray(front);
            if (!LayeredMath.isEmpty(gray.pixels)) {
                plane = gray.pixels;
                fw = gray.width;
                fh = gray.height;
            }
        }
        Made made = make(picture.pixels, picture.width, picture.height, plane, fw, fh);
        try {
            LayeredImages.writeRgb(backgroundOut, made.background, picture.width, picture.height);
            if (plane == null) {
                //noinspection ResultOfMethodCallIgnored
                matteOut.delete();
            } else {
                LayeredImages.writeGray(matteOut, made.matte, picture.width, picture.height);
            }
        } catch (IOException e) {
            throw new WriteFailed(e);
        }
    }

    /** The layers were made but could not be written (storage full, say): the photo itself was read. */
    static final class WriteFailed extends IOException {
        WriteFailed(@NonNull IOException cause) {
            super(cause.getMessage(), cause);
        }
    }

    /**
     * Brings the layers of the made Layered photo in {@code dir} up to {@link #EDGES}: a photo
     * made before the matte gets its matte and its background made again from its photo and front,
     * no model run, and its choices say so. Nothing happens when they are current, the folder is
     * not a made photo, or anything fails (the old layers stay and draw as they did).
     *
     * @return true when the layers are current now
     */
    @WorkerThread
    public static boolean ensureCurrent(@NonNull File dir) {
        synchronized (LOCK) {
            LayeredStore.Choices choices = LayeredStore.readChoices(dir);
            if (choices == null || !choices.made || !LayeredStore.isMade(dir)) return false;
            File matte = new File(dir, LayeredStore.MATTE_FILE);
            if (isCurrent(choices, matte)) return true;
            File photo = LayeredStore.photoIn(dir);
            if (photo == null) return false;
            File background = new File(dir, LayeredStore.BACKGROUND_FILE);
            File backgroundPart = new File(dir, LayeredStore.BACKGROUND_FILE + ".part");
            File mattePart = new File(dir, LayeredStore.MATTE_FILE + ".part");
            try {
                writeIn(photo, choices.empty ? null : new File(dir, LayeredStore.SUBJECT_FILE), backgroundPart,
                    mattePart);
                if (mattePart.isFile()) {
                    Files.move(mattePart.toPath(), matte.toPath(), StandardCopyOption.REPLACE_EXISTING);
                } else {
                    //noinspection ResultOfMethodCallIgnored
                    matte.delete();
                }
                Files.move(backgroundPart.toPath(), background.toPath(), StandardCopyOption.REPLACE_EXISTING);
                // Read again: a clock or a switch saved while the layers were made is kept.
                LayeredStore.Choices now = LayeredStore.readChoices(dir);
                LayeredStore.writeChoices(dir, (now != null ? now : choices).withEdges(EDGES));
                return true;
            } catch (IOException | RuntimeException | OutOfMemoryError e) {
                return false;
            } finally {
                //noinspection ResultOfMethodCallIgnored
                backgroundPart.delete();
                //noinspection ResultOfMethodCallIgnored
                mattePart.delete();
            }
        }
    }

    /** True when {@code choices}' layers were made the current way and the matte they need is there. */
    static boolean isCurrent(@NonNull LayeredStore.Choices choices, @NonNull File matte) {
        return choices.edges >= EDGES && (choices.empty || (matte.isFile() && matte.length() > 0L));
    }
}
