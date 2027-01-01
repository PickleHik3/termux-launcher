package com.termux.app.chrome.scene;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.termux.shared.logger.Logger;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Tells a saved shader that is a bundled one, untouched, from the user's own. A bundled shader plays
 * from a saved copy, so without this each tap left another tile, and the ones the app no longer
 * brings stayed for good.
 *
 * <p>A copy is untouched when its text is one the app shipped, under the name and rate it shipped
 * with, with every knob at rest and no picture but the Home photo the app put there itself.</p>
 */
public final class ShippedShaders {

    private static final String LOG_TAG = "ShippedShaders";
    /**
     * The name of the Home photo the app copies in for a scene drawn over one: the whole name, as a
     * photo the user picked keeps its own ("home-garden.jpg").
     */
    static final String HOME_PHOTO = "home-system-wallpaper-exact.png";

    /** One shipped text: the name and rate a copy of it was saved with. Every one was half quality. */
    private static final class Shipped {
        @NonNull final String name;
        final int rateHz;

        Shipped(@NonNull String name, int rateHz) {
            this.name = name;
            this.rateHz = rateHz;
        }
    }

    /** SHA-256 of each text ever bundled that no build brings now; the current ones are compared as they are. */
    private static final Map<String, Shipped> RETIRED = new HashMap<>();

    /**
     * The {@link #RETIRED} texts whose picture goes on in the bundled scene of the same name, which only draws more of
     * it: a saved copy takes that scene's text ({@link #bringUpToDate}). One that would look another way is not here.
     */
    private static final Set<String> GOES_ON = new HashSet<>();

    private static void retired(@NonNull String name, int rateHz, @NonNull String... hashes) {
        for (String hash : hashes) RETIRED.put(hash, new Shipped(name, rateHz));
    }

    private static void goesOn(@NonNull String name, int rateHz, @NonNull String... hashes) {
        retired(name, rateHz, hashes);
        GOES_ON.addAll(java.util.Arrays.asList(hashes));
    }

    static {
        retired("Aurora", 30,
            "a5971b3da10d30b7c5a74ee14057256050e4996ad1ef9cecd4e51493b48e4d99",
            "8c42c9bf66a1d1c61d43b5ce905436599b095517691a2524d792995425b585f2",
            "0c1d271dad11d523a529d6887bb894524698e3319f40f373c14f2d1b62801227");
        retired("Caustics", 30,
            "8b3b88990bf2ad3be3a55e6df65f5ae934497c86d069dfbfd59921998cce6bc3",
            "95687d63689183561d521ba0f84ecb300e8fa779747d4a755cd40cb843f96afb",
            "8faef80858f11fd2aeac92d4eba310491456a7617b4ea2f087a0382f4690dfde");
        retired("Drift", 30, "abfa305af39b748fa6c07d5941354288202403f9ac66ae3538009d4e76d97a2f");
        retired("Plasma", 30,
            "5291910dfe7a48b30d3c8fc6db2424222bc83ce35afbe4309fb83a7b5be03961",
            "fade08f7a50d85e0fc09c0378297c30dd033e00300e7529e3fbcaaa8e3f2bc2f");
        retired("Starfield", 30,
            "309682cb9e7ed238621a752695878089d8c47b7b8b3194b93b4c685680b7c11f",
            "4e113b538403c07fb3d853c4bece73f1341eeb819fa3cdb30a28d0e0a4f7779a");
        retired("Starfield", 0, "b35a4f3c05ed4a9b14760a8eecd4f9d90c984134d4dcdec5c500fdc6aabe9109");
        retired("Fluted glass", 30, "3514a9762224938ce66d452103cec6bd2bcf1785164cc01ca51a724e8e536a05");
        retired("Mesh gradient", 30, "1dca02eb0d886dec9704fba6001fc62acc5fe18fa3a91e0348a73a9af147d0c0");
        retired("Water", 30,
            "bf3fffa03bae9c6c809363552fc4574c5ebb398e9d479fe8484727cc4f17786a",
            "6f4b782a7ef4bab7d3bc20a02d555adaa2fcab493a6349e41b3affc175b051df",
            "652ac61274c925c83e49ed849b8d9a1cab6f8ab98f1d3f756bfae31974184326");
        retired("Glass Ring", 30, "efea8c949f05a80a433a93181a2a53ff7bab14caccf7e116b8389de1320026cf");
        // From before they showed which Workspace is in front.
        goesOn("Storm District", 30, "8e22cdcacf006a60bff92a8396b45e28200dd93bd4b15699862b566517aab757");
        goesOn("Sea Lanterns", 30,
            "61afce2de37e67588a764556edfa2f0693d628ddbeb49c8e2d4bd93a2b4ede8b",
            "91d3f2fe32114cdf978f52a3abad18068ae3449774e754f97c91986f3f63b795");
        goesOn("Slow Burn", 30, "3332fc0955c83356e7d0a04a0b1bff3083702aa1361aab32899453f07a7d0bd5");
    }

    private ShippedShaders() {}

    /** What a saved shader is to the app. */
    public enum Kind { OWN, BUNDLED, RETIRED }

    /** Whether the saved {@code source} and {@code meta} are {@code example}, untouched. */
    public static boolean isCopyOf(@NonNull ShaderExamples.Example example, @Nullable String source,
                                   @NonNull ShaderStore.Meta meta) {
        return example.source != null && example.source.equals(source)
            && untouched(meta, example.name, example.quality, example.rateHz);
    }

    /** What the saved {@code source} and {@code meta} are, beside the {@code bundled} shaders of this build. */
    @NonNull
    public static Kind kindOf(@NonNull Iterable<ShaderExamples.Example> bundled, @Nullable String source,
                              @NonNull ShaderStore.Meta meta) {
        if (source == null) return Kind.OWN;
        for (ShaderExamples.Example e : bundled) if (isCopyOf(e, source, meta)) return Kind.BUNDLED;
        Shipped old = RETIRED.get(hash(source));
        return old != null && untouched(meta, old.name, ShaderSafety.Quality.HALF, old.rateHz)
            ? Kind.RETIRED : Kind.OWN;
    }

    /**
     * Gives the saved shader {@code id} the text its scene has now, where it holds an earlier one of the same picture;
     * its name and settings stay, whoever set them. A few kB read and hashed, and the scene only when it is due.
     *
     * @return whether the text is another one now
     */
    public static boolean bringUpToDate(@NonNull Context context, @NonNull String id) {
        String source = ShaderStore.readText(ShaderStore.sourceFile(context, id));
        String hash = source == null ? null : hash(source);
        if (hash == null || !GOES_ON.contains(hash)) return false;
        Shipped old = RETIRED.get(hash);
        for (ShaderExamples.Example e : ShaderExamples.load(context)) {
            if (e.source == null || !e.name.equals(old.name)) continue;
            try {
                ShaderStore.writeSource(context, id, e.source);
                return true;
            } catch (java.io.IOException failed) {
                // It plays on as it was; the next start tries again.
                Logger.logWarn(LOG_TAG, "No new text for " + id + ": " + failed.getMessage());
                return false;
            }
        }
        return false;
    }

    private static boolean untouched(@NonNull ShaderStore.Meta meta, @NonNull String name,
                                     @NonNull ShaderSafety.Quality quality, int rateHz) {
        return shippedName(meta.name, name) && meta.quality == quality && meta.rateHz == rateHz
            && !meta.keepMoving && meta.knobs.equals(ShaderKnobs.DEFAULT) && meta.depth == null
            && (meta.texture == null || meta.texture.equals(HOME_PHOTO));
    }

    /** {@code name}, or the numbered name a second copy was given ("Aurora 2"). */
    private static boolean shippedName(@NonNull String saved, @NonNull String name) {
        if (saved.equals(name)) return true;
        return saved.startsWith(name + " ") && saved.substring(name.length() + 1).matches("[0-9]{1,4}");
    }

    /**
     * The saved copy that plays {@code example} as it ships, or null when the next tap has to make
     * one: {@code inUse} when that is one, so the shader playing is the one its tile stands for. A
     * scene over the user's photo always takes a new copy, of the photo Home has now.
     */
    @Nullable
    public static String copyOf(@NonNull Context context, @NonNull ShaderExamples.Example example,
                                @Nullable String inUse) {
        if (example.overPhoto()) return null;
        String found = null;
        for (ShaderStore.Entry e : ShaderStore.list(context)) {
            // The settings first: a tap asks this, and few shaders get as far as reading their text.
            ShaderStore.Meta meta = ShaderStore.readMeta(context, e.id);
            if (!untouched(meta, example.name, example.quality, example.rateHz)
                || !isCopyOf(example, ShaderStore.readText(ShaderStore.sourceFile(context, e.id)), meta)) continue;
            if (e.id.equals(inUse)) return e.id;
            if (found == null) found = e.id;
        }
        return found;
    }

    /**
     * Deletes the untouched copies nothing needs: every one the app no longer brings, and all but
     * one of each it still does. The wallpaper in use ({@code inUse}) stays, and so does anything
     * the user changed.
     *
     * @return how many went
     */
    @WorkerThread
    public static int sweep(@NonNull Context context, @Nullable String inUse) {
        java.util.List<ShaderExamples.Example> bundled = ShaderExamples.load(context);
        // Nothing to compare with (assets that cannot be read): nothing is judged.
        if (bundled.isEmpty()) return 0;
        // The one in use was seen to as it started; written under the layer that plays it, it would be built again.
        for (ShaderStore.Entry e : ShaderStore.list(context)) if (!e.id.equals(inUse)) bringUpToDate(context, e.id);
        Set<String> kept = new HashSet<>();
        for (ShaderExamples.Example e : bundled) {
            String id = copyOf(context, e, inUse);
            if (id != null) kept.add(id);
        }
        int gone = 0;
        for (ShaderStore.Entry e : ShaderStore.list(context)) {
            if (e.id.equals(inUse) || kept.contains(e.id)) continue;
            if (kindOf(bundled, ShaderStore.readText(ShaderStore.sourceFile(context, e.id)),
                ShaderStore.readMeta(context, e.id)) == Kind.OWN) continue;
            ShaderStore.delete(context, e.id);
            gone++;
        }
        if (gone > 0) Logger.logInfo(LOG_TAG, "Removed " + gone + " untouched copies of bundled shaders");
        return gone;
    }

    /** Whether the saved shader {@code id} is still one the app ships or shipped, untouched. */
    @WorkerThread
    public static boolean isUntouched(@NonNull Context context, @NonNull String id) {
        return kindOf(ShaderExamples.load(context), ShaderStore.readText(ShaderStore.sourceFile(context, id)),
            ShaderStore.readMeta(context, id)) != Kind.OWN;
    }

    @NonNull
    static String hash(@NonNull String text) {
        try {
            StringBuilder out = new StringBuilder(64);
            for (byte b : MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8))) {
                out.append(String.format(Locale.ROOT, "%02x", b));
            }
            return out.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
