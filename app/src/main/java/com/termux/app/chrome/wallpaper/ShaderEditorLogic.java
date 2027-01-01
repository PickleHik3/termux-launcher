package com.termux.app.chrome.wallpaper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.chrome.scene.ShaderErrors;
import com.termux.app.chrome.scene.ShaderSafety;

import java.util.List;

/** The pure parts of the shader editor: the error strip's text and what Apply does with a check. */
public final class ShaderEditorLogic {

    /** The error strip shows at most this many errors. */
    public static final int MAX_ERRORS = 3;
    /** A shader's name is at most this long. */
    public static final int MAX_NAME = 60;

    /** What Apply does after {@code ShaderCheck}. */
    public enum Decision {
        /** Errors: show them and do nothing else. */
        STAY,
        /** A pass: save the shader, make it the motion, then set the still. */
        SAVE_AND_APPLY,
    }

    private ShaderEditorLogic() {}

    @NonNull
    public static Decision applyDecision(@Nullable List<ShaderErrors.Error> errors) {
        return errors != null && errors.isEmpty() ? Decision.SAVE_AND_APPLY : Decision.STAY;
    }

    /**
     * The strip's text: up to {@link #MAX_ERRORS} errors, one per line, "Line N: message" (the
     * message alone when it has no line). Empty when there are none, and the strip is then hidden.
     */
    @NonNull
    public static String errorText(@Nullable List<ShaderErrors.Error> errors) {
        if (errors == null || errors.isEmpty()) return "";
        StringBuilder b = new StringBuilder();
        int n = Math.min(MAX_ERRORS, errors.size());
        for (int i = 0; i < n; i++) {
            if (i > 0) b.append('\n');
            b.append(errors.get(i).toString());
        }
        return b.toString();
    }

    /** The name to save: what was typed, trimmed and cut; {@code fallback} when it is blank. */
    @NonNull
    public static String nameOrDefault(@Nullable String typed, @NonNull String fallback) {
        String n = typed == null ? "" : typed.trim();
        if (n.isEmpty()) return fallback;
        return n.length() > MAX_NAME ? n.substring(0, MAX_NAME).trim() : n;
    }

    /**
     * Whether Apply saves a new shader rather than updating the open one: an example is read-only,
     * so applying it always saves a copy under a fresh id.
     */
    public static boolean savesAsCopy(boolean isExample, boolean isNew) {
        return isExample || isNew;
    }

    /**
     * {@code name} when no saved shader has it (compared without case), else {@code name 2},
     * {@code name 3} and so on, cut so the result stays within {@link #MAX_NAME}.
     */
    @NonNull
    public static String uniqueName(@NonNull String name, @NonNull java.util.Collection<String> existing) {
        java.util.HashSet<String> taken = new java.util.HashSet<>();
        for (String e : existing) taken.add(e.toLowerCase(java.util.Locale.ROOT));
        if (!taken.contains(name.toLowerCase(java.util.Locale.ROOT))) return name;
        for (int n = 2; ; n++) {
            String suffix = " " + n;
            String base = name.length() + suffix.length() > MAX_NAME
                ? name.substring(0, MAX_NAME - suffix.length()).trim() : name;
            String candidate = base + suffix;
            if (!taken.contains(candidate.toLowerCase(java.util.Locale.ROOT))) return candidate;
        }
    }

    /** One tile of the Shader list. */
    public static final class Slot {
        /** Whether it is one of the app's own shaders. */
        public final boolean bundled;
        /** Index into the user's shaders or the app's. */
        public final int index;

        Slot(boolean bundled, int index) {
            this.bundled = bundled;
            this.index = index;
        }
    }

    /**
     * The row's order: the one in use, then the user's shaders, then the app's.
     *
     * @param ownInUse     the user's shader in use, or -1
     * @param bundledInUse the app's shader in use, or -1
     */
    @NonNull
    public static List<Slot> listOrder(int ownCount, int bundledCount, int ownInUse, int bundledInUse) {
        List<Slot> out = new java.util.ArrayList<>();
        if (ownInUse >= 0) out.add(new Slot(false, ownInUse));
        if (bundledInUse >= 0) out.add(new Slot(true, bundledInUse));
        for (int i = 0; i < ownCount; i++) if (i != ownInUse) out.add(new Slot(false, i));
        for (int i = 0; i < bundledCount; i++) if (i != bundledInUse) out.add(new Slot(true, i));
        return out;
    }

    /**
     * Whether Apply has something to do: a new shader or an example always has; a saved one when
     * it is not the one in use, or when its text or knobs differ from what is saved.
     */
    public static boolean canApply(@NonNull ShaderEditorPage.Draft d, @Nullable String savedSource,
                                   @Nullable com.termux.app.chrome.scene.ShaderStore.Meta savedMeta,
                                   boolean inUse) {
        if (d.isNew || d.isExample || !inUse || savedSource == null || savedMeta == null) return true;
        return !d.source.equals(savedSource) || !d.name.equals(savedMeta.name)
            || d.quality != savedMeta.quality || d.rateHz != savedMeta.rateHz
            || d.keepMoving != savedMeta.keepMoving || !d.knobs.equals(savedMeta.knobs)
            || !java.util.Objects.equals(d.texture, savedMeta.texture)
            || !java.util.Objects.equals(d.depth, savedMeta.depth);
    }

    /** Whether draft {@code now} differs from {@code shown}, the same shader as it opened: its text, name, knobs or images. */
    public static boolean edited(@NonNull ShaderEditorPage.Draft shown, @NonNull ShaderEditorPage.Draft now) {
        return !now.source.equals(shown.source) || !now.name.equals(shown.name)
            || now.quality != shown.quality || now.rateHz != shown.rateHz
            || now.keepMoving != shown.keepMoving || !now.knobs.equals(shown.knobs)
            || !java.util.Objects.equals(now.texture, shown.texture)
            || !java.util.Objects.equals(now.depth, shown.depth);
    }

    /**
     * The depth image the draft keeps once its photo changed or went: one made from the old photo
     * goes (null), one picked by hand stays and is flagged "may not match" by the page.
     */
    @Nullable
    public static String depthAfterPhotoChange(@Nullable String depth) {
        return com.termux.app.chrome.scene.ShaderStore.isMadeDepth(depth) ? null : depth;
    }

    /**
     * The file to delete now that the draft no longer uses {@code name}: the file itself when it
     * was not saved with the shader, null when it is the saved one (that goes on Apply).
     */
    @Nullable
    public static String unsavedFileToDrop(@Nullable String name, @Nullable String savedName) {
        return name != null && !name.equals(savedName) ? name : null;
    }

    /** Which knob rows the shader's page shows (ADR 0066): only those that change what is drawn. */
    public static final class KnobRows {
        /** The clock moves (a frame rate, not Still) and the text reads it. */
        public final boolean speed;
        /** The text reads {@code tlIntensity}. */
        public final boolean intensity;
        /** The text reads one of {@code tlColor0..2}. */
        public final boolean colors;
        /** The shader's own knobs, as {@link com.termux.app.chrome.scene.ShaderParams#parse} gives them. */
        @NonNull public final List<com.termux.app.chrome.scene.ShaderParams.Param> params;

        KnobRows(boolean speed, boolean intensity, boolean colors,
                 @NonNull List<com.termux.app.chrome.scene.ShaderParams.Param> params) {
            this.speed = speed;
            this.intensity = intensity;
            this.colors = colors;
            this.params = params;
        }
    }

    @NonNull
    public static KnobRows knobRows(@NonNull String source, int rateHz) {
        // The prelude's own test: a name only in a comment is not read.
        String code = com.termux.app.chrome.scene.ShaderPrelude.stripComments(source);
        boolean clock = reads(code, "iTime") || reads(code, "time") || reads(code, "iTimeDelta");
        return new KnobRows(rateHz != 0 && clock, reads(code, "tlIntensity"),
            reads(code, "tlColor0") || reads(code, "tlColor1") || reads(code, "tlColor2"),
            com.termux.app.chrome.scene.ShaderParams.parse(source));
    }

    private static boolean reads(@NonNull String source, @NonNull String name) {
        return com.termux.app.chrome.scene.ShaderPrelude.mentions(source, name);
    }

    /** Whether "Too heavy at this quality" shows above the knobs. */
    public static boolean showsTooHeavy(@Nullable String heldReason) {
        return ShaderSafety.REASON_TOO_HEAVY.equals(heldReason);
    }
}
