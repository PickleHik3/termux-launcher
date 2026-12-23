package com.termux.app.chrome.wallpaper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.journal.EditJournal;
import com.termux.app.journal.StepStack;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The wallpaper's steps in edit mode's one Undo journal ({@link EditJournal#DOMAIN_WALLPAPER}): a
 * picked photo, video or shader, and each Depth effects or clock change, is one step. Each step
 * carries its own way back ({@link Back}); a photo's goes through {@link PendingWallpaper#undo},
 * which the caller runs off the main thread: its Back declines at once and the step goes when the
 * worker confirms ({@link #undone}). Revert ({@link #setOpeningBack}) puts what the visit opened
 * with back as steps of its own. Leaving without keeping takes every step back, newest first; with
 * a photo revert set ({@link #setPhotoRevert}) the photos go back through it, once, even when their
 * steps have left the bounded journal.
 *
 * <p>Main thread only. The engine's own events ({@link #abandoned}, {@link #dropped}) arrive here
 * after the caller posts them over. Steps do not outlive a rebuild of the window: a pending photo
 * is put back by {@link PendingWallpaper#discard} when edit mode closes without Done.</p>
 */
public final class WallpaperSteps {

    /** One step's way back; true when it was taken. */
    public interface Back {
        boolean undo();
    }

    /** The way back of the photo step that showed {@code photo}. */
    public interface PhotoBack {
        @NonNull Back forPhoto(@NonNull File photo);
    }

    /**
     * What kind of step, so the engine's events touch only photo steps: a photo, a video, shader
     * or Back to Photo ({@code MOTION}), or anything else (Depth effects, the clock).
     */
    public enum Kind { PHOTO, MOTION, OTHER }

    private static final class Step {
        @NonNull final Kind kind;
        @NonNull final Back back;

        Step(@NonNull Kind kind, @NonNull Back back) {
            this.kind = kind;
            this.back = back;
        }
    }

    private final StepStack<Step> mSteps = new StepStack<>();
    /** The photo steps' tokens, oldest first, with the candidate each showed (null when not named). */
    private final LinkedHashMap<Long, File> mPhotos = new LinkedHashMap<>();
    /** The motion steps' tokens. */
    private final java.util.TreeSet<Long> mMotions = new java.util.TreeSet<>();
    @Nullable private EditJournal mJournal;
    /** Puts the committed picture back whatever photo steps are left, for good. */
    @Nullable private Runnable mRevertPhotos;
    /** Puts what the visit opened with back, recording a step for each thing it changes. */
    @Nullable private Runnable mOpeningBack;

    private final EditJournal.Domain mDomain = new EditJournal.Domain() {
        @NonNull @Override public String id() {
            return EditJournal.DOMAIN_WALLPAPER;
        }

        @Override public boolean hasStep(long token) {
            return mSteps.has(token);
        }

        @Override public boolean undoLast() {
            Step step = mSteps.peekLast();
            if (step == null || !step.back.undo()) return false;
            mPhotos.remove(mSteps.lastToken());
            mMotions.remove(mSteps.lastToken());
            mSteps.removeLast();
            return true;
        }

        @Override public boolean revertAsStep() {
            Runnable opening = mOpeningBack;
            if (opening == null) return revertAll();
            opening.run();
            return true;
        }

        @Override public boolean revertAll() {
            Runnable photos = mRevertPhotos;
            boolean all = true;
            while (!mSteps.isEmpty()) {
                Step step = mSteps.peekLast();
                // With a photo revert the photo steps go without their own way back: it puts the
                // committed picture back whatever steps are left.
                boolean skip = step != null && step.kind == Kind.PHOTO && photos != null;
                if (step == null || (!skip && !step.back.undo())) {
                    all = false;
                    break;
                }
                mPhotos.remove(mSteps.lastToken());
                mMotions.remove(mSteps.lastToken());
                mSteps.removeLast();
            }
            if (photos != null) photos.run();
            return all;
        }

        @Override public void forget(long token) {
            mSteps.forget(token);
            mPhotos.remove(token);
            mMotions.remove(token);
        }

        @Override public boolean survivesRebuild() {
            return false;
        }
    };

    /** Joins {@code journal} (null leaves the one it was in). */
    public void attach(@Nullable EditJournal journal) {
        if (mJournal != null && mJournal != journal) mJournal.unregister(mDomain);
        mJournal = journal;
        if (journal != null) journal.register(mDomain);
    }

    /** What the Revert button runs: each thing it puts back is a step like any other. */
    public void setOpeningBack(@Nullable Runnable openingBack) {
        mOpeningBack = openingBack;
    }

    /**
     * What leaving without keeping runs for the photos, once, in place of their steps' own ways back: the steps of
     * a photo may have left the bounded journal while its picture is still on screen.
     */
    public void setPhotoRevert(@Nullable Runnable revert) {
        mRevertPhotos = revert;
    }

    /**
     * The step {@code token}'s undo was confirmed after its {@link Back} declined to wait for it:
     * the step goes, and the journal drops its entry as dead.
     */
    public void undone(long token) {
        mSteps.forget(token);
        mPhotos.remove(token);
        mMotions.remove(token);
    }

    /** Whether the step {@code token} still stands (not undone, not dropped); a token of 0 never does. */
    @NonNull
    public java.util.function.BooleanSupplier standing(final long token) {
        return () -> token != 0L && mSteps.has(token);
    }

    /** A photo is on its way to the screen: a Revert pressed before it lands puts the opening one back over it. */
    public void onItsWay() {
        if (mJournal != null) mJournal.touched(mDomain);
    }

    /** Records one step; its token, or 0 when no journal is attached (nothing is kept). */
    public long record(@NonNull Kind kind, @NonNull Back back) {
        EditJournal journal = mJournal;
        if (journal == null) return 0L;
        long token = mSteps.push(new Step(kind, back));
        if (kind == Kind.PHOTO) mPhotos.put(token, null);
        if (kind == Kind.MOTION) mMotions.add(token);
        journal.recorded(mDomain, token);
        return token;
    }

    /** Records the photo step that showed {@code photo}; its token, or 0 when no journal is attached. */
    public long recordPhoto(@NonNull File photo, @NonNull Back back) {
        EditJournal journal = mJournal;
        if (journal == null) return 0L;
        long token = mSteps.push(new Step(Kind.PHOTO, back));
        mPhotos.put(token, photo);
        journal.recorded(mDomain, token);
        return token;
    }

    /**
     * Makes the photo steps the engine's {@code chain} ({@link PendingWallpaper#shownChain}, as the
     * worker left it): a step whose candidate is not in it goes, and a candidate without a step gets
     * one (newest last), its way back from {@code backs}. Run after every worker step, in the order
     * they ran, so Undo always matches the screen. A candidate older than one with a step has lost
     * its own to the journal's bound and gets none: it could only be recorded out of its order.
     */
    public void syncPhotos(@NonNull List<File> chain, @NonNull PhotoBack backs) {
        for (Map.Entry<Long, File> e : new ArrayList<>(mPhotos.entrySet())) {
            if (e.getValue() != null && chain.contains(e.getValue())) continue;
            mSteps.forget(e.getKey());
            mPhotos.remove(e.getKey());
        }
        int from = 0;
        for (int i = 0; i < chain.size(); i++) if (mPhotos.containsValue(chain.get(i))) from = i + 1;
        for (File photo : chain.subList(from, chain.size())) recordPhoto(photo, backs.forPhoto(photo));
    }

    /**
     * Another set replaced Home's picture under a pending photo: the photo steps have nothing left
     * to undo, so they go (the journal prunes them as dead).
     */
    public void abandoned() {
        for (Long token : new ArrayList<>(mPhotos.keySet())) mSteps.forget(token);
        mPhotos.clear();
    }

    /** The engine dropped its oldest candidate: the oldest photo step goes with it. */
    public void dropped() {
        if (mPhotos.isEmpty()) return;
        Long oldest = mPhotos.keySet().iterator().next();
        mPhotos.remove(oldest);
        mSteps.forget(oldest);
    }

    /** Edit mode closed (Done or Revert): nothing is left to undo. */
    public void clear() {
        mSteps.clear();
        mPhotos.clear();
        mMotions.clear();
    }

    /**
     * The kind of the newest photo or motion step still standing ({@link Kind#PHOTO} or
     * {@link Kind#MOTION}): the user's last wallpaper choice; null when there is none.
     */
    @Nullable
    public Kind newestChoice() {
        long photo = 0L;
        for (Long token : mPhotos.keySet()) photo = Math.max(photo, token);
        long motion = mMotions.isEmpty() ? 0L : mMotions.last();
        if (photo == 0L && motion == 0L) return null;
        return photo > motion ? Kind.PHOTO : Kind.MOTION;
    }

    public int size() {
        return mSteps.size();
    }
}
