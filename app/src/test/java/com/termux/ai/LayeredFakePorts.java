package com.termux.ai;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.ai.LayeredMakeJob.MaskResult;
import com.termux.ai.LayeredMakeJob.Result;
import com.termux.ai.LayeredMakeJob.Step;
import com.termux.ai.LayeredMakeJob.SubjectResult;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

/** Stand-in ports for the making job: each step writes a small file and answers from a script. */
class LayeredFakePorts implements LayeredMakeJob.Ports {
    static final String DEPTH_MODEL = TaiModelCatalog.DEPTH_ANYTHING_3_SMALL_ID;

    TaiSubjectChoice.Outcome remembered = TaiSubjectChoice.Outcome.UNKNOWN;
    Result downloadResult = Result.ok();
    Result depthResult = Result.ok();
    SubjectResult subjectResult = new SubjectResult(true, false, "", "", TaiModelCatalog.ORMBG_ID);
    MaskResult inspectResult = new MaskResult(true, "", "", false, Float.NaN);
    /** The cut's answer; its level is what the fake reports back when the job asked for the default. */
    MaskResult cutResult = new MaskResult(true, "", "", false, 0.5f);
    Result fillResult = Result.ok();
    Result objectsResult = Result.ok();
    /** Percents of a model the subject step fetches on the way (the CPU fallback); none by default. */
    int[] subjectDownload = new int[0];

    final List<String> calls = new ArrayList<>();
    final List<Step> cancelled = new ArrayList<>();
    final List<TaiLayeredSet> sets = new ArrayList<>();
    final List<Float> cutLevels = new ArrayList<>();
    @Nullable File lastFillMask;
    boolean lastFillMaskNull;
    /** Run inside a step, before it answers: lets a test cancel or block there. */
    @Nullable Runnable inDownload;
    @Nullable Runnable inDepth;
    @Nullable Runnable inSubject;
    @Nullable Runnable inFill;
    @Nullable Runnable inObjects;
    /** When set, any call fails the test: a made photo runs nothing. */
    boolean forbidden;

    private void enter(@NonNull String call) {
        if (forbidden) throw new AssertionError("unexpected call " + call);
        calls.add(call);
    }

    int count(@NonNull String call) {
        int n = 0;
        for (String c : calls) {
            if (c.equals(call)) n++;
        }
        return n;
    }

    private static void write(@NonNull File file, @NonNull String text) {
        try {
            Files.write(file.toPath(), text.getBytes("UTF-8"));
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }

    @NonNull
    @Override
    public TaiSubjectChoice.Outcome remembered() {
        return remembered;
    }

    @NonNull
    @Override
    public String depthModelId() {
        return DEPTH_MODEL;
    }

    @NonNull
    @Override
    public Result download(@NonNull TaiLayeredSet set, boolean allowMetered, @NonNull IntConsumer percent) {
        enter("download");
        sets.add(set);
        percent.accept(10);
        percent.accept(60);
        if (inDownload != null) inDownload.run();
        return downloadResult;
    }

    @NonNull
    @Override
    public Result depth(@NonNull File photo, @NonNull File out, @NonNull IntConsumer percent) {
        enter("depth");
        percent.accept(50);
        if (inDepth != null) inDepth.run();
        if (depthResult.ok) write(out, "depth");
        return depthResult;
    }

    @NonNull
    @Override
    public SubjectResult subject(@NonNull File photo, @NonNull File out, boolean allowMetered,
                                 @NonNull IntConsumer percent, @NonNull IntConsumer downloading) {
        enter("subject");
        for (int p : subjectDownload) downloading.accept(p);
        percent.accept(50);
        if (inSubject != null) inSubject.run();
        if (subjectResult.ok) write(out, "subject");
        return subjectResult;
    }

    @NonNull
    @Override
    public MaskResult harden(@NonNull File mask) {
        enter("harden");
        return inspectResult;
    }

    @NonNull
    @Override
    public MaskResult cut(@NonNull File depth, float level, @NonNull File out) {
        enter("cut");
        cutLevels.add(level);
        if (cutResult.ok) write(out, "cut");
        return Float.isNaN(level) ? cutResult
            : new MaskResult(cutResult.ok, cutResult.code, cutResult.message, cutResult.empty, level);
    }

    @NonNull
    @Override
    public Result objects(@NonNull File photo, @NonNull File out, @NonNull IntConsumer percent) {
        enter("objects");
        percent.accept(50);
        if (inObjects != null) inObjects.run();
        if (objectsResult.ok) write(out, "features");
        return objectsResult;
    }

    @NonNull
    @Override
    public Result fill(@NonNull File photo, @Nullable File mask, @NonNull File out, @NonNull File matteOut) {
        enter("fill");
        lastFillMask = mask;
        lastFillMaskNull = mask == null;
        if (inFill != null) inFill.run();
        if (fillResult.ok) {
            try {
                if (mask != null) Files.write(matteOut.toPath(), "matte".getBytes("UTF-8"));
                Files.write(out.toPath(), mask == null ? Files.readAllBytes(photo.toPath()) : "filled".getBytes("UTF-8"));
            } catch (IOException e) {
                throw new AssertionError(e);
            }
        }
        return fillResult;
    }

    @Override
    public void cancel(@NonNull Step step) {
        cancelled.add(step);
    }
}
