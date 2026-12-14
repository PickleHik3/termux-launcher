package com.termux.ai;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;

/**
 * Downloads a {@link TaiLayeredSet} as one job with one figure: every missing model is queued with
 * the ordinary downloader (through {@link Port}), and this watches them until the last is installed,
 * reporting bytes done over the set's bytes. It owns no transfer code: a model's resume, hash check
 * and free-space check are the downloader's, and queuing a model again continues its partial file.
 * Blocking; the caller supplies the thread. Mobile data counts only when the caller allows it: a
 * transfer paused for the network or the app closing is then resumed at once, and otherwise the job
 * ends as {@link #CODE_PAUSED} and the download goes on by itself on an unmetered network. A failure
 * ends the job without stopping the other models' transfers: they finish on their own and a second
 * run picks the set up from there. Only a cancel stops them.
 */
final class TaiLayeredDownload {
    static final String CODE_OK = "ok";
    static final String CODE_CANCELLED = "cancelled";
    static final String CODE_DOWNLOAD_FAILED = TaiDepthFlow.CODE_DOWNLOAD_FAILED;
    static final String CODE_DOWNLOAD_START_FAILED = TaiDepthFlow.CODE_DOWNLOAD_START_FAILED;
    static final String CODE_NO_SPACE = TaiDepthFlow.CODE_NO_SPACE;
    /** A model's file failed its hash check. */
    static final String CODE_HASH_MISMATCH = "hash_mismatch";
    /** A transfer is waiting for an unmetered network and the caller did not allow mobile data. */
    static final String CODE_PAUSED = "download_paused";

    /** Where one model's transfer is. */
    enum State { QUEUED, RUNNING, VERIFYING, PAUSED_AUTO, PAUSED_WAITING, INSTALLED, FAILED, GONE }

    /** One poll of one model's transfer. */
    static final class Transfer {
        @NonNull final State state;
        final long bytesRead;
        final long totalBytes;
        /** The downloader's error text for a failed transfer. */
        @NonNull final String error;
        final boolean noSpace;

        Transfer(@NonNull State state, long bytesRead, long totalBytes, @NonNull String error, boolean noSpace) {
            this.state = state;
            this.bytesRead = bytesRead;
            this.totalBytes = totalBytes;
            this.error = error;
            this.noSpace = noSpace;
        }
    }

    /** The downloader, as this job needs it. */
    interface Port {
        boolean installed(@NonNull String modelId);

        /** Queues the model's download (continuing a partial file); false when it could not be queued. */
        boolean start(@NonNull String modelId);

        /** The model's transfer now, or null when there is none. */
        @Nullable Transfer transfer(@NonNull String modelId);

        /** Continues a transfer paused for the network or the app closing. */
        void resume(@NonNull String modelId);

        /** Stops the model's transfer. */
        void cancel(@NonNull String modelId);

        /** Waits between polls. */
        void pause();
    }

    /** Progress, on the caller's thread. */
    interface Listener {
        /** Once, before anything is fetched: the bytes this job will fetch (what is missing of the set). */
        void onStart(long bytesToFetch, long setBytes);

        /** Bytes of the missing models done so far over {@code bytesToFetch}; only ever grows. */
        void onProgress(long doneBytes, long bytesToFetch);
    }

    /** How the job ended. */
    static final class Result {
        final boolean ok;
        final boolean cancelled;
        @NonNull final String code;
        @NonNull final String message;
        /** The model the failure is about, or "". */
        @NonNull final String modelId;
        final long doneBytes;
        final long bytesToFetch;

        Result(boolean ok, boolean cancelled, @NonNull String code, @NonNull String message,
               @NonNull String modelId, long doneBytes, long bytesToFetch) {
            this.ok = ok;
            this.cancelled = cancelled;
            this.code = code;
            this.message = message;
            this.modelId = modelId;
            this.doneBytes = doneBytes;
            this.bytesToFetch = bytesToFetch;
        }
    }

    private final Port port;

    TaiLayeredDownload(@NonNull Port port) {
        this.port = port;
    }

    /** Downloads what {@code set} is missing; never throws. */
    @NonNull
    Result run(@NonNull TaiLayeredSet set, boolean allowMetered, @NonNull Listener listener,
               @NonNull BooleanSupplier cancelled) {
        Set<String> installed = new HashSet<>();
        for (TaiLayeredSet.Member member : set.members) {
            if (port.installed(member.modelId)) installed.add(member.modelId);
        }
        List<TaiLayeredSet.Member> missing = set.missing(installed);
        long toFetch = set.missingBytes(installed);
        listener.onStart(toFetch, set.totalBytes);
        if (missing.isEmpty()) return new Result(true, false, CODE_OK, "", "", 0L, 0L);
        for (TaiLayeredSet.Member member : missing) {
            if (!port.start(member.modelId)) {
                return new Result(false, false, CODE_DOWNLOAD_START_FAILED,
                    "The download could not be started.", member.modelId, 0L, toFetch);
            }
        }
        long reported = 0L;
        Set<String> seen = new HashSet<>();
        while (true) {
            if (cancelled.getAsBoolean()) {
                cancelAll(missing);
                return new Result(false, true, CODE_CANCELLED, "Cancelled.", "", reported, toFetch);
            }
            long done = 0L;
            int installedNow = 0;
            for (TaiLayeredSet.Member member : missing) {
                Transfer transfer = port.transfer(member.modelId);
                if (transfer == null || transfer.state == State.GONE) {
                    // A record that was there and is gone was cancelled, or the model deleted, behind us.
                    if (port.installed(member.modelId)) {
                        done += member.sizeBytes;
                        installedNow++;
                    } else if (seen.contains(member.modelId)) {
                        return fail(CODE_DOWNLOAD_FAILED, "The download was stopped.", member, reported, toFetch);
                    }
                    continue;
                }
                seen.add(member.modelId);
                switch (transfer.state) {
                    case INSTALLED:
                        done += member.sizeBytes;
                        installedNow++;
                        break;
                    case FAILED:
                        return failed(transfer, member, reported, toFetch);
                    case PAUSED_AUTO:
                        if (!allowMetered) {
                            return fail(CODE_PAUSED, "The download is waiting for Wi-Fi.", member, reported, toFetch);
                        }
                        port.resume(member.modelId);
                        done += within(transfer.bytesRead, member.sizeBytes);
                        break;
                    case PAUSED_WAITING:
                        return fail(transfer.noSpace ? CODE_NO_SPACE : CODE_PAUSED,
                            transfer.noSpace ? "There is not enough free storage for the download."
                                : "The download is paused.", member, reported, toFetch);
                    case VERIFYING:
                        done += member.sizeBytes;
                        break;
                    default:
                        done += within(transfer.bytesRead, member.sizeBytes);
                        break;
                }
            }
            if (done > reported) {
                reported = done;
                listener.onProgress(reported, toFetch);
            }
            if (installedNow == missing.size()) {
                if (reported < toFetch) listener.onProgress(toFetch, toFetch);
                return new Result(true, false, CODE_OK, "", "", toFetch, toFetch);
            }
            port.pause();
        }
    }

    private static long within(long bytes, long size) {
        return Math.max(0L, Math.min(bytes, size));
    }

    @NonNull
    private static Result fail(@NonNull String code, @NonNull String message, @NonNull TaiLayeredSet.Member member,
                               long done, long toFetch) {
        return new Result(false, false, code, message, member.modelId, done, toFetch);
    }

    @NonNull
    private static Result failed(@NonNull Transfer transfer, @NonNull TaiLayeredSet.Member member, long done,
                                 long toFetch) {
        if (transfer.noSpace) {
            return fail(CODE_NO_SPACE, "There is not enough free storage for the download.", member, done, toFetch);
        }
        if (transfer.error.contains("SHA-256")) {
            return fail(CODE_HASH_MISMATCH, "A downloaded file did not pass its check. Download again.",
                member, done, toFetch);
        }
        return fail(CODE_DOWNLOAD_FAILED, "The download failed. Download again to continue where it stopped.",
            member, done, toFetch);
    }

    private void cancelAll(@NonNull List<TaiLayeredSet.Member> members) {
        List<String> ids = new ArrayList<>();
        for (TaiLayeredSet.Member member : members) ids.add(member.modelId);
        for (String id : ids) {
            if (!port.installed(id)) port.cancel(id);
        }
    }
}
