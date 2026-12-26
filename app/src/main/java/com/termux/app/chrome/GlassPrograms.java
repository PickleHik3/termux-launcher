package com.termux.app.chrome;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Shader;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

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

    /**
     * Whether Live blur is on, so a surface that takes either route as the ground beneath it
     * moves or stills (ADR 0067) may be on the live one, whose edge keeps the frost ({@link
     * #setFrostsWhileLive}). With Live blur off every surface is stored and its bevel shows the
     * sharp picture behind it.
     */
    private static volatile boolean sLiveOn;

    /** Set before the glass is dressed again for a Live blur change. */
    public static void setLiveOn(boolean on) {
        sLiveOn = on;
    }

    /**
     * This surface's stored edge keeps the frost while Live blur is on, as its live route's does,
     * so it looks the same on both (a widget's card: stored over a still wallpaper, live over a
     * moving one).
     */
    private boolean mFrostsWhileLive;

    /** Live blur as it stood when {@link #setFrostsWhileLive} last answered: the edge follows both. */
    private boolean mFrostLiveOn;

    /**
     * @return whether the edge it asks for may have changed since the last ask: the flag moved, or
     *     Live blur was turned on or off between (a card is worn again after either)
     */
    public boolean setFrostsWhileLive(boolean frost) {
        boolean live = sLiveOn;
        if (mFrostsWhileLive == frost && mFrostLiveOn == live) return false;
        mFrostsWhileLive = frost;
        mFrostLiveOn = live;
        return true;
    }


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
     * @return whether the picture is drawn through a program, false when it is drawn plain
     */
    public boolean dress(@Nullable GlassRefraction.Look look, float density,
                                         @Nullable BitmapShader shader,
                                         @Nullable BitmapShader previousShader) {
        if (look == null || shader == null || !GlassRefraction.available()) {
            mProgram = null;
            mPrevious = null;
            mSpare = null;
            mPaint.setShader(shader);
            return false;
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
            return false;
        }
        program.setLook(look);
        program.setInput(shader);
        program.applyTo(mPaint);
        if (previousShader == null || mPreviousPaint == null) {
            endCrossfade();
            return true;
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
        return true;
    }

    /** The flat face of the slab being drawn, and the paints it and a slab at rest are drawn with: {@link #draw}. */
    @NonNull private final Rect mFace = new Rect();
    @Nullable private Paint mFacePaint;
    @Nullable private Paint mRestPaint;

    /** Draws the slab's picture over the rect given: through its program, or plain. */
    public void draw(@NonNull Canvas canvas, int left, int top, int right, int bottom) {
        draw(canvas, left, top, right, bottom, mProgram, mPaint);
    }

    /** {@link #draw} for the picture it crossfades from. */
    public void drawPrevious(@NonNull Canvas canvas, int left, int top, int right, int bottom) {
        if (mPreviousPaint != null) draw(canvas, left, top, right, bottom, mPrevious, mPreviousPaint);
    }

    /**
     * The flat face through its own small shader and the program, the smaller one for a slab at rest
     * where it is, over the band round it alone: the same pixels as the whole program over the whole
     * slab. Each piece ends on whole px, so no pixel is drawn twice or left out.
     */
    private void draw(@NonNull Canvas canvas, int left, int top, int right, int bottom,
                      @Nullable GlassRefraction.Program program, @NonNull Paint paint) {
        if (program == null) {
            canvas.drawRect(left, top, right, bottom, paint);
            return;
        }
        Paint rest = mRestPaint;
        if (rest == null) mRestPaint = rest = new Paint();
        // The slab's own alpha and filter under the other shader, here and for the face.
        likePaint(rest, paint);
        if (program.applyRestTo(rest)) paint = rest;
        Rect face = mFace;
        if (!program.faceRect(face) || !face.intersect(left, top, right, bottom)) {
            canvas.drawRect(left, top, right, bottom, paint);
            return;
        }
        Paint facePaint = mFacePaint;
        if (facePaint == null) mFacePaint = facePaint = new Paint();
        likePaint(facePaint, paint);
        if (!program.applyFaceTo(facePaint)) {
            canvas.drawRect(left, top, right, bottom, paint);
            return;
        }
        canvas.drawRect(face, facePaint);
        if (top < face.top) canvas.drawRect(left, top, right, face.top, paint);
        if (face.bottom < bottom) canvas.drawRect(left, face.bottom, right, bottom, paint);
        if (left < face.left) canvas.drawRect(left, face.top, face.left, face.bottom, paint);
        if (face.right < right) canvas.drawRect(face.right, face.top, right, face.bottom, paint);
    }

    /**
     * Makes {@code to} draw as {@code from} does but for its shader. Not {@link Paint#set}: a Paint
     * takes a new filter only as it is drawn with, and {@code set} copies the one it had till then
     * without {@code to} hearing of it, so a pane's face stayed dimmed once its pane was in front.
     */
    @VisibleForTesting
    static void likePaint(@NonNull Paint to, @NonNull Paint from) {
        to.setFlags(from.getFlags());
        to.setAlpha(from.getAlpha());
        to.setColorFilter(from.getColorFilter());
    }

    /** The crossfade is over: its program is kept as the spare for the next one. */
    public void endCrossfade() {
        if (mPrevious != null) mSpare = mPrevious;
        mPrevious = null;
    }

    /**
     * Hands the program a clearer frame the rim may read through, at its pixel size against
     * {@code frame}'s; nothing when either is missing or the edge keeps the frost
     * ({@link #setFrostsWhileLive}). A plain picture ignores it.
     */
    public void setClarity(@Nullable Bitmap frame, @Nullable Bitmap clear,
                           @Nullable BitmapShader clearShader) {
        GlassRefraction.Program program = mProgram;
        if (program == null) return;
        if ((sLiveOn && mFrostsWhileLive) || frame == null || clear == null || clearShader == null || clear.isRecycled()) {
            program.setClarityInput(null, 1f, 1f);
            return;
        }
        program.setClarityInput(clearShader,
            clear.getWidth() / (float) Math.max(1, frame.getWidth()),
            clear.getHeight() / (float) Math.max(1, frame.getHeight()));
    }

    /** Whether the program is handed a clearer picture for its edge now; for tests. */
    @androidx.annotation.VisibleForTesting
    boolean bindsClarity() {
        return mProgram != null && mProgram.hasClarityInput();
    }

    /** Whether the picture is drawn through a program now, not plain. */
    public boolean drawn() {
        return mProgram != null;
    }

    /** Whether a crossfaded-from picture is drawn through a program of its own now. */
    public boolean crossfading() {
        return mPrevious != null;
    }

    /** The density the programs were made at; the screen's while none is. */
    public float density(float screenDensity) {
        return mProgram != null ? mProgram.density() : screenDensity;
    }

    /**
     * The picture's shader was made anew (a live scene rebinding its frame): the program takes
     * it. False while the picture is drawn plain, so the caller puts it on its paint itself.
     */
    public boolean rebind(@NonNull Shader input) {
        if (mProgram == null) return false;
        mProgram.setInput(input);
        return true;
    }

    // ----- the slab: what the surface says about where and how it stands, on both programs.

    /** The slab's pose: a turn or a scale changes the glass as it would change a real slab. */
    public void pose(@NonNull GlassPose pose) {
        if (mProgram != null) mProgram.setPose(pose);
        if (mPrevious != null) mPrevious.setPose(pose);
    }

    /**
     * Where the frame is aimed: {@code scaleOffset} (scale x, y, offset x, y) from the slab's
     * pixels to the frame's, the frame's pixel size, and the rest of the page's transform
     * ({@code local}).
     */
    public void aim(@NonNull float[] scaleOffset, float frameWidth, float frameHeight,
                    @Nullable Matrix local) {
        aim(mProgram, scaleOffset, frameWidth, frameHeight, local);
        aim(mPrevious, scaleOffset, frameWidth, frameHeight, local);
    }

    private static void aim(@Nullable GlassRefraction.Program program, @NonNull float[] scaleOffset,
                            float frameWidth, float frameHeight, @Nullable Matrix local) {
        if (program == null) return;
        program.setAim(scaleOffset[0], scaleOffset[1], scaleOffset[2], scaleOffset[3]);
        program.setFrameSize(frameWidth, frameHeight);
        program.setLocal(local);
    }

    /** The screen effect's curve on the picture ({@link ScreenCurve}), in the slab's pixels. */
    public void curve(float bend, @NonNull float[] rect) {
        if (mProgram != null) mProgram.setCurve(bend, rect[0], rect[1], rect[2], rect[3]);
        if (mPrevious != null) mPrevious.setCurve(bend, rect[0], rect[1], rect[2], rect[3]);
    }

    /** The rounded rect the rim runs along, in the slab's pixels. */
    public void rect(float left, float top, float right, float bottom, float cornerRadiusPx) {
        if (mProgram != null) mProgram.setRect(left, top, right, bottom, cornerRadiusPx);
        if (mPrevious != null) mPrevious.setRect(left, top, right, bottom, cornerRadiusPx);
    }

    /** The program the picture is drawn through, or null when it is drawn plain. */
    @Nullable
    GlassRefraction.Program program() {
        return mProgram;
    }

    /** The program the crossfaded-from picture is drawn through, or null when there is none. */
    @Nullable
    GlassRefraction.Program previous() {
        return mPrevious;
    }
}
