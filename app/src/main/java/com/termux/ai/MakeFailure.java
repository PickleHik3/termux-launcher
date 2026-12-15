package com.termux.ai;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.termux.R;
import com.termux.shared.logger.Logger;

/**
 * Why a Layered photo make, or a tap on its front, did not finish: one value built from the
 * failure code where the cause is known, read by every screen that says so (the make screen, the
 * Depth effects row, the notice, the tap tool) and by launcherctl, which answers with the same
 * sentence plus the code.
 *
 * <p>A crash is never a memory failure: only a refused memory check
 * ({@code insufficient_memory}) or a real {@link OutOfMemoryError} ({@code out_of_memory}) is.
 */
public final class MakeFailure {

    /** The cause, as the user reads it. */
    public enum Cause {
        CONNECTION, WAITING_FOR_WIFI, NO_SPACE, BUSY, MEMORY, PHOTO, SAVE,
        /** A model the step needs is not on the phone, or cannot be used. */
        MISSING,
        /** Taps only: nothing was found where the user tapped. */
        NOTHING_FOUND,
        /** Taps only: the photo keeps no more taps. */
        TOO_MANY,
        OTHER
    }

    /** One line in the AI event log ({@code files/tai/events.log}) for each failure. */
    static final String EVENT = "layered_make_fail";

    private static final String LOG_TAG = "MakeFailure";

    @NonNull public final String code;
    @NonNull public final Cause cause;

    private MakeFailure(@NonNull String code, @NonNull Cause cause) {
        this.code = code;
        this.cause = cause;
    }

    /** The failure a code stands for; an unknown or null code is {@link Cause#OTHER}. */
    @NonNull
    public static MakeFailure of(@Nullable String code) {
        String c = code == null ? "" : code;
        return new MakeFailure(c, causeOf(c));
    }

    @NonNull
    static Cause causeOf(@NonNull String code) {
        switch (code) {
            case "download_failed":
            case "download_start_failed":
            case "hash_mismatch":
                return Cause.CONNECTION;
            case "no_space":
                return Cause.NO_SPACE;
            case "download_paused":
                return Cause.WAITING_FOR_WIFI;
            case "download_busy":
            case "depth_busy":
            case "runtime_busy":
            case "make_busy":
                return Cause.BUSY;
            case "insufficient_memory":
            case "out_of_memory":
                return Cause.MEMORY;
            case "photo_unreadable":
            case "bad_request":
                return Cause.PHOTO;
            case "write_failed":
                return Cause.SAVE;
            case "subject_model_missing":
            case "depth_model_missing":
            case "model_unusable":
                return Cause.MISSING;
            case "nothing_found":
                return Cause.NOTHING_FOUND;
            case "too_many":
                return Cause.TOO_MANY;
            default:
                return Cause.OTHER;
        }
    }

    /** True when trying again can help: an unreadable photo, an empty tap or a full photo fail the same way every time. */
    public boolean retryable() {
        switch (cause) {
            case PHOTO:
            case NOTHING_FOUND:
            case TOO_MANY:
                return false;
            default:
                return true;
        }
    }

    /** What the make's screens, its notice and launcherctl say. */
    @StringRes
    public int text() {
        switch (cause) {
            case CONNECTION: return R.string.layered_photo_failed_connection;
            case NO_SPACE: return R.string.layered_photo_failed_space;
            case WAITING_FOR_WIFI: return R.string.layered_photo_failed_wifi;
            case BUSY: return R.string.layered_photo_failed_busy;
            case MEMORY: return R.string.layered_photo_failed_memory;
            case PHOTO: return R.string.layered_photo_failed_photo;
            case SAVE: return R.string.layered_photo_failed_save;
            // A model the make could not use: the next try downloads it again.
            default: return R.string.layered_photo_failed_other;
        }
    }

    /** What the tap tool says: a tap downloads nothing, so a model it cannot reach is missing. */
    @StringRes
    public int tapText() {
        switch (cause) {
            case NOTHING_FOUND: return R.string.layered_photo_tap_failed_nothing;
            case BUSY: return R.string.layered_photo_failed_busy;
            case MEMORY: return R.string.layered_photo_failed_memory;
            case MISSING:
            case CONNECTION:
            case WAITING_FOR_WIFI:
            case NO_SPACE:
                return R.string.layered_photo_tap_failed_missing;
            case TOO_MANY: return R.string.layered_photo_tap_failed_too_many;
            default: return R.string.layered_photo_tap_failed_other;
        }
    }

    /** The AI event log's reason for this failure at {@code step}; {@code detail} is the step's own words, if any. */
    @NonNull
    String eventReason(@NonNull String step, @Nullable String detail) {
        String reason = "step=" + step + " code=" + code + " cause=" + cause.name().toLowerCase(java.util.Locale.ROOT);
        return detail == null || detail.trim().isEmpty() ? reason : reason + " " + detail.trim();
    }

    /** Writes the failure to the AI event log, which survives restarts, and to logcat. */
    public void log(@Nullable Context context, @NonNull String step, @Nullable String detail) {
        String reason = eventReason(step, detail);
        Logger.logError(LOG_TAG, "Layered photo make failed: " + reason);
        TaiEventLog.log(context, EVENT, reason);
    }

    /** Two failures are the same when their codes are: the cause follows from the code. */
    @Override
    public boolean equals(Object o) {
        return o instanceof MakeFailure && code.equals(((MakeFailure) o).code);
    }

    @Override
    public int hashCode() {
        return code.hashCode();
    }

    @NonNull
    @Override
    public String toString() {
        return code + " (" + cause + ")";
    }
}
