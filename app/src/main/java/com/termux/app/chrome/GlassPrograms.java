package com.termux.app.chrome;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Paint;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The programs a blurred picture is drawn through, or none where the look, the phone or the
 * driver gives none: the program the picture is drawn through, a second for the picture it is
 * crossfading from, and a spare kept from the last crossfade so the next one never compiles a
 * shader mid-motion.
 *
 * <p>The surface keeps its frames and decides when to dress; this decides program or plain, makes
 * and reuses the programs, and puts each picture on its paint. Dressed on a frame or look change,
 * never per draw: a program captures its input when it is set.</p>
 */
public final class GlassPrograms {

    @NonNull private final Paint mPaint;
    @Nullable private final Paint mPreviousPaint;
    @Nullable private GlassRefraction.Program mProgram;
    @Nullable private GlassRefraction.Program mPrevious;
    @Nullable private GlassRefraction.Program mSpare;

    /**
     * @param paint         the paint the picture is drawn with
     * @param previousPaint the paint the picture it crossfades from is drawn with; null for a
     *                      surface that never crossfades
     */
    public GlassPrograms(@NonNull Paint paint, @Nullable Paint previousPaint) {
        mPaint = paint;
        mPreviousPaint = previousPaint;
    }

    /**
     * Puts {@code shader} on the paint through the program when {@code look} is set, the phone
     * runs the program and its driver compiles it; plain otherwise. With {@code previousShader},
     * the picture being crossfaded from goes on the previous paint through its own program; null
     * hands its program to the spare.
     *
     * @param look    the glass to draw, or null for the plain picture
     * @param density the screen's, which converts the look's dp
     * @return the program the picture is drawn through, or null when it is drawn plain
     */
    @Nullable
    public GlassRefraction.Program dress(@Nullable GlassRefraction.Look look, float density,
                                         @Nullable BitmapShader shader,
                                         @Nullable BitmapShader previousShader) {
        if (look == null || shader == null || !GlassRefraction.available()) {
            mProgram = null;
            mPrevious = null;
            mSpare = null;
            mPaint.setShader(shader);
            return null;
        }
        GlassRefraction.Program program = mProgram;
        if (program == null || program.density() != density) {
            program = GlassRefraction.Program.create(density);
        }
        mProgram = program;
        if (program == null) {
            // The driver refused the program: the plain picture is the look this phone gets.
            mPrevious = null;
            mPaint.setShader(shader);
            return null;
        }
        program.setLook(look);
        program.setInput(shader);
        program.applyTo(mPaint);
        if (previousShader == null || mPreviousPaint == null) {
            endCrossfade();
            return program;
        }
        GlassRefraction.Program previous = mPrevious;
        if (previous == null || previous.density() != density) {
            GlassRefraction.Program spare = mSpare;
            mSpare = null;
            previous = spare != null && spare.density() == density
                ? spare : GlassRefraction.Program.create(density);
        }
        mPrevious = previous;
        if (previous != null) {
            previous.setLook(look);
            previous.setInput(previousShader);
            previous.applyTo(mPreviousPaint);
        }
        return program;
    }

    /** The crossfade is over: its program is kept as the spare for the next one. */
    public void endCrossfade() {
        if (mPrevious != null) mSpare = mPrevious;
        mPrevious = null;
    }

    /**
     * Hands the program a clearer frame the rim may read through, at its pixel size against
     * {@code frame}'s; nothing when either is missing. A plain picture ignores it.
     */
    public void setClarity(@Nullable Bitmap frame, @Nullable Bitmap clear,
                           @Nullable BitmapShader clearShader) {
        GlassRefraction.Program program = mProgram;
        if (program == null) return;
        if (frame == null || clear == null || clearShader == null || clear.isRecycled()) {
            program.setClarityInput(null, 1f, 1f);
            return;
        }
        program.setClarityInput(clearShader,
            clear.getWidth() / (float) Math.max(1, frame.getWidth()),
            clear.getHeight() / (float) Math.max(1, frame.getHeight()));
    }

    /** The program the picture is drawn through, or null when it is drawn plain. */
    @Nullable
    public GlassRefraction.Program program() {
        return mProgram;
    }

    /** The program the crossfaded-from picture is drawn through, or null when there is none. */
    @Nullable
    public GlassRefraction.Program previous() {
        return mPrevious;
    }
}
