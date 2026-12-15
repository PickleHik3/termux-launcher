package com.termux.ai;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONObject;

import com.termux.shared.logger.Logger;

import java.io.File;
import java.io.IOException;
import java.util.concurrent.CountDownLatch;
import java.util.function.IntConsumer;

import com.termux.ai.LayeredMakeJob.MaskResult;
import com.termux.ai.LayeredMakeJob.Result;
import com.termux.ai.LayeredMakeJob.Step;
import com.termux.ai.LayeredMakeJob.SubjectResult;

/**
 * The real ports of {@link LayeredMakeJob}: the set download, the depth and subject runs (all
 * through the facades the shell and the editor already use, so they run in the AI runtime process
 * as it does for them) and the fill and cut, which run here on the making worker thread on plain
 * arrays that are released when each call returns. One instance per make; holds the application
 * context only.
 */
final class LayeredMakePorts implements LayeredMakeJob.Ports {

    private static final String LOG_TAG = "LayeredMakePorts";
    private final Context app;
    /** The depth step in flight: its request handle and the latch its caller waits on. */
    private final Object depthLock = new Object();
    @Nullable private TaiDepth.Handle depthHandle;
    @Nullable private CountDownLatch depthLatch;
    private volatile boolean depthCancelled;

    LayeredMakePorts(@NonNull Context app) {
        this.app = app;
    }

    @NonNull
    @Override
    public TaiSubjectChoice.Outcome remembered() {
        return TaiLayeredPhoto.recall(app);
    }

    @NonNull
    @Override
    public String depthModelId() {
        return TaiDepth.modelId(app);
    }

    @NonNull
    @Override
    public Result download(@NonNull TaiLayeredSet set, boolean allowMetered, @NonNull IntConsumer percent) {
        // The facade computes the same set from the same two answers.
        JSONObject r = TaiLayeredPhoto.download(app, allowMetered, new TaiLayeredPhoto.Listener() {
            @Override
            public void onStart(long bytesToFetch, long setBytes) {
                percent.accept(0);
            }

            @Override
            public void onProgress(long doneBytes, long bytesToFetch) {
                percent.accept(bytesToFetch <= 0L ? 100 : (int) Math.min(100L, doneBytes * 100L / bytesToFetch));
            }
        });
        if (r.optBoolean("ok", false)) return Result.ok();
        if (r.optBoolean("cancelled", false)) return Result.cancelled();
        return Result.failed(r.optString("code", "download_failed"), r.optString("message", ""));
    }

    @NonNull
    @Override
    public Result depth(@NonNull File photo, @NonNull File out, @NonNull IntConsumer percent) {
        CountDownLatch done = new CountDownLatch(1);
        String[] failure = new String[1];
        synchronized (depthLock) {
            depthCancelled = false;
            depthLatch = done;
        }
        TaiDepth.Handle handle = TaiDepth.start(app, photo, out, new TaiDepth.Listener() {
            @Override
            public void onDownloading(int p) {
            }

            @Override
            public void onMaking(int p) {
                percent.accept(p);
            }

            @Override
            public void onDone(@NonNull File file) {
                done.countDown();
            }

            @Override
            public void onFailed(@NonNull String code) {
                failure[0] = code;
                done.countDown();
            }
        });
        synchronized (depthLock) {
            depthHandle = handle;
            if (depthCancelled) handle.cancel();
        }
        try {
            done.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            handle.cancel();
            return Result.cancelled();
        } finally {
            synchronized (depthLock) {
                depthHandle = null;
                depthLatch = null;
            }
        }
        if (depthCancelled) {
            //noinspection ResultOfMethodCallIgnored
            out.delete();
            return Result.cancelled();
        }
        return failure[0] == null ? Result.ok() : Result.failed(failure[0], "");
    }

    @NonNull
    @Override
    public SubjectResult subject(@NonNull File photo, @NonNull File out, boolean allowMetered,
                                 @NonNull IntConsumer percent, @NonNull IntConsumer downloading) {
        SubjectMaker.Result r = TaiSubject.run(app, photo, out, null, null, "", allowMetered, new TaiSubject.Listener() {
            @Override
            public void onDownloading(int p) {
                downloading.accept(p);
            }

            @Override
            public void onMaking(@NonNull String stage, int p) {
                percent.accept(p);
            }
        });
        return new SubjectResult(r.ok, r.cancelled, r.code, r.message, r.model);
    }

    @NonNull
    @Override
    public Result objects(@NonNull File photo, @NonNull File out, @NonNull IntConsumer percent) {
        SubjectMaker.Result r = LayeredTapping.encode(app, photo, out, false, percent);
        if (r.ok) return Result.ok();
        if (r.cancelled) return Result.cancelled();
        return Result.failed(r.code, r.message);
    }

    @NonNull
    @Override
    public MaskResult harden(@NonNull File mask) {
        try {
            LayeredImages.Gray gray = LayeredImages.decodeGray(mask);
            // Judged on the mask as the model gave it: hardening hides how unsure it was.
            if (LayeredMath.isUndecided(gray.pixels)) return new MaskResult(true, "", "", false, Float.NaN, true);
            byte[] hard = LayeredMath.harden(gray.pixels, gray.width, gray.height);
            LayeredImages.writeGray(mask, hard, gray.width, gray.height);
            return new MaskResult(true, "", "", LayeredMath.isEmpty(hard), Float.NaN);
        } catch (OutOfMemoryError e) {
            return new MaskResult(false, SubjectMaker.CODE_OUT_OF_MEMORY, trace("harden", e), false, Float.NaN);
        } catch (IOException | RuntimeException e) {
            return new MaskResult(false, SubjectMaker.CODE_RUN_FAILED, trace("harden", e), false, Float.NaN);
        }
    }

    @NonNull
    @Override
    public MaskResult cut(@NonNull File depth, float level, @NonNull File out) {
        try {
            LayeredImages.Gray gray = LayeredImages.decodeGray(depth);
            float used = Float.isNaN(level) ? LayeredMath.defaultLevel(gray.pixels) : level;
            byte[] mask = LayeredMath.harden(LayeredMath.depthCut(gray.pixels, used), gray.width, gray.height);
            LayeredImages.writeGray(out, mask, gray.width, gray.height);
            return new MaskResult(true, "", "", LayeredMath.isEmpty(mask), Math.max(0f, Math.min(1f, used)));
        } catch (IOException e) {
            return new MaskResult(false, SubjectMaker.CODE_WRITE_FAILED, trace("cut", e), false, Float.NaN);
        } catch (OutOfMemoryError e) {
            return new MaskResult(false, SubjectMaker.CODE_OUT_OF_MEMORY, trace("cut", e), false, Float.NaN);
        } catch (RuntimeException e) {
            // A crash is not a memory failure: it says so, and its stack trace goes to logcat.
            return new MaskResult(false, SubjectMaker.CODE_RUN_FAILED, trace("cut", e), false, Float.NaN);
        }
    }

    @NonNull
    @Override
    public Result fill(@NonNull File photo, @Nullable File mask, @NonNull File out, @NonNull File matteOut) {
        try {
            LayeredLayers.writeIn(photo, mask, out, matteOut);
            return Result.ok();
        } catch (LayeredLayers.WriteFailed e) {
            return Result.failed(SubjectMaker.CODE_WRITE_FAILED, trace("fill", e));
        } catch (IOException e) {
            return Result.failed(SubjectMaker.CODE_PHOTO_UNREADABLE, trace("fill", e));
        } catch (OutOfMemoryError e) {
            return Result.failed(SubjectMaker.CODE_OUT_OF_MEMORY, trace("fill", e));
        } catch (RuntimeException e) {
            return Result.failed(SubjectMaker.CODE_RUN_FAILED, trace("fill", e));
        }
    }

    /** Logs {@code e}'s stack trace to logcat and gives its one-line summary for the AI event log. */
    @NonNull
    static String trace(@NonNull String step, @NonNull Throwable e) {
        Logger.logStackTraceWithMessage(LOG_TAG, "The " + step + " step failed", e);
        String message = e.getMessage();
        return e.getClass().getSimpleName() + (message == null ? "" : ": " + message);
    }

    @Override
    public void cancel(@NonNull Step step) {
        switch (step) {
            case DOWNLOAD:
                TaiLayeredPhoto.cancel();
                break;
            case DEPTH:
                synchronized (depthLock) {
                    depthCancelled = true;
                    if (depthHandle != null) depthHandle.cancel();
                    if (depthLatch != null) depthLatch.countDown();
                }
                break;
            case SUBJECT:
            case OBJECTS:
                TaiSubject.cancel();
                break;
            default:
                break;
        }
    }
}
