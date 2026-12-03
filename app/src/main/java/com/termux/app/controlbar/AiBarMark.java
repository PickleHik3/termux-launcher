package com.termux.app.controlbar;

import android.graphics.Canvas;
import android.graphics.RectF;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.face.FaceDirector;
import com.termux.app.assistant.face.FaceMark;

/**
 * The AI page's pip in the pages pill: the Dot face's mini (9 x 7 dots). It listens to the face
 * director's bar lane, which publishes only while a request runs (and once when it ends), and asks
 * for a redraw on each frame it is given; at rest it holds {@link FaceMark#READY} and schedules
 * nothing. Main thread only; nothing here allocates per frame.
 *
 * <p>Subscribed only while the view is attached and the AI page's pip is shown; a director that
 * went away with its page is dropped at the next update, and the pip draws the ready face until then.
 */
final class AiBarMark implements FaceDirector.Listener {
    @NonNull private final Runnable mInvalidate;
    /** Asks the host to call {@link #update} soon: the face changed under a drawn pip. */
    @NonNull private final Runnable mRequestUpdate;
    @Nullable private FaceDirector mDirector;
    @Nullable private ControlBar.AiPage mSource;
    private boolean mAttached;
    private boolean mShown;
    private boolean mUpdateRequested;
    private final float[] mFill = new float[4];
    private final RectF mOutline = new RectF();

    AiBarMark(@NonNull Runnable invalidate, @NonNull Runnable requestUpdate) {
        mInvalidate = invalidate;
        mRequestUpdate = requestUpdate;
    }

    /** Where the face comes from; null for none. */
    void source(@Nullable ControlBar.AiPage source) {
        mSource = source;
        update();
    }

    /** The view joined or left a window: the mark follows the face only while it is in one. */
    void attached(boolean attached) {
        mAttached = attached;
        update();
    }

    /** The rows the pill shows: the mark follows the face only while the AI page's pip is among them. */
    void rows(@Nullable ControlBarRows rows) {
        boolean shown = false;
        if (rows != null && rows.home) {
            for (int i = 0; i < rows.marks.size() && !shown; i++) shown = rows.marks.get(i).isAssistant();
        }
        mShown = shown;
        update();
    }

    /** Follows the page's live director while attached and shown; else nothing. */
    void update() {
        mUpdateRequested = false;
        ControlBar.AiPage source = mSource;
        bind(mAttached && mShown && source != null ? source.face() : null);
    }

    /**
     * Follows {@code director}, or nothing when null; letting go of the one followed before. The
     * caller passes the live director only: a destroyed page's one is released (its listeners
     * cleared) and must be dropped with {@code bind(null)}.
     */
    void bind(@Nullable FaceDirector director) {
        if (director == mDirector) return;
        FaceDirector old = mDirector;
        mDirector = null;
        if (old != null) old.removeBarListener(this);
        mDirector = director;
        if (director != null) director.addBarListener(this);
    }

    @Nullable
    FaceDirector director() {
        return mDirector;
    }

    @Override
    public void onFrame(float[] accent, float[] white) {
        mInvalidate.run();
    }

    /** The frame to draw: the director's bar lane, else the parked ready face. */
    @NonNull
    float[] frame() {
        FaceDirector director = mDirector;
        ControlBar.AiPage source = mSource;
        // The page came or went since the last update (its director is made and destroyed with it).
        if (!mUpdateRequested && source != null && source.face() != director) {
            mUpdateRequested = true;
            mRequestUpdate.run();
        }
        float[] frame = director == null ? null : director.barFrame();
        return frame == null ? FaceMark.READY : frame;
    }

    /** Where the mark stands: {@code widthPx} x {@code heightPx} (held to the cell) centred in {@code cell}, into {@code out}. */
    static void place(@NonNull RectF cell, float widthPx, float heightPx, @NonNull RectF out) {
        float w = Math.min(widthPx, cell.width());
        float h = Math.min(heightPx, cell.height());
        out.set(cell.centerX() - w / 2f, cell.centerY() - h / 2f, cell.centerX() + w / 2f,
            cell.centerY() + h / 2f);
    }

    /**
     * The thumb's outline in {@code cell}: the stadium the thumb draws when it stands on the cell
     * ({@link PageSegments#litFill}, rounded to half its height), written into {@code out}.
     */
    static void thumbOutline(@NonNull RectF cell, float density, @NonNull float[] fillScratch,
                             @NonNull RectF out) {
        PageSegments.litFill(cell.left, cell.right, cell.top, cell.height(), density, fillScratch);
        out.set(fillScratch[0], fillScratch[1], fillScratch[2], fillScratch[3]);
    }

    /**
     * The mark centred in {@code cell} at its size, in {@code ink}; lit dots take the full ink. A
     * dot that would leave the thumb's rounded ends is not drawn, whichever page is in front.
     */
    void draw(@NonNull Canvas canvas, @NonNull RectF cell, float widthPx, float heightPx, int ink,
              @NonNull RectF scratch, float density) {
        place(cell, widthPx, heightPx, scratch);
        thumbOutline(cell, density, mFill, mOutline);
        FaceMark.draw(canvas, scratch, frame(), ink, ink, mOutline);
    }
}
