package com.termux.ai;

import androidx.annotation.NonNull;

import java.util.Locale;

/** What a model's download weighs, and how its size reads. */
public final class ModelSize {

    private ModelSize() {}

    private static final long MIB = 1024L * 1024L;
    private static final long GIB = 1024L * MIB;

    /** The size of one catalogue download; the app reads {@link #catalog}, tests a map. */
    public interface Of {
        long bytesOf(@NonNull String modelId);
    }

    /** The catalogue's sizes; TinyASR's is what its chosen languages would download. */
    @NonNull
    public static Of catalog(@NonNull android.content.Context context) {
        return modelId -> {
            if (TinyAsrPacks.MODEL_ID.equals(modelId)) return TinyAsrLanguages.entry(context).sizeBytes;
            TaiModelCatalog.CatalogEntry entry = TaiModelCatalog.get(modelId);
            return entry == null ? 0L : entry.sizeBytes;
        };
    }

    /**
     * A size to two significant figures, in binary units as the Model Centre counts: 2.6 GB,
     * 94 MB, 100 MB, 12 GB. Under a megabyte it says "&lt;1 MB"; zero is "0 MB".
     */
    @NonNull
    public static String text(long bytes) {
        if (bytes <= 0L) return "0 MB";
        if (bytes < MIB) return "<1 MB";
        double rounded = roundTwoSignificant(bytes / (double) MIB);
        if (rounded >= 1000d) return unit(roundTwoSignificant(bytes / (double) GIB), "GB");
        return unit(rounded, "MB");
    }

    private static double roundTwoSignificant(double value) {
        if (value < 10d) return Math.round(value * 10d) / 10d;
        double scale = Math.pow(10d, Math.floor(Math.log10(value)) - 1d);
        return Math.round(value / scale) * scale;
    }

    private static String unit(double value, String unit) {
        if (value < 10d) return String.format(Locale.US, "%.1f %s", value, unit);
        return String.format(Locale.US, "%d %s", Math.round(value), unit);
    }
}
