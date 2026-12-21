package com.termux.app.chrome.wallpaper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

/**
 * The bounded home of the active Layered photo's pictures ({@link LayeredPhotoPictures}): at most
 * one set, never more than {@link #BUDGET_BYTES}, charged from the bytes its bitmaps actually
 * hold. What does not fit is refused and let go, and the wallpaper is then the plain photo.
 *
 * <p>The budget covers what a Layered photo holds beyond a plain photo: a patch of the filled
 * background over the subject's bounds (four bytes a frame pixel) and the subject mask cropped to
 * the same bounds (one byte a mask pixel); the photo itself is the wallpaper frame already held.
 * Memory follows the subject's size: a subject a third of a 1080 x 2400 screen holds about 3.5 MB,
 * and only a subject filling the whole frame of a Layered canvas (about 1.6 x 1.03 screens, some
 * 17 MB) comes near the budget. The figure is to be confirmed against a measurement on pong
 * (project-docs/device-checks.md).</p>
 *
 * <p>Main thread only.</p>
 */
public final class LayeredPhotoPictureStore {

    /** The most the held pictures may take, in bytes. */
    public static final long BUDGET_BYTES = 24L * 1024 * 1024;

    /**
     * The most an edit-mode front ({@link LayeredPhotoPictures.Front}) held for a visit may take:
     * a quarter of the budget, which it is charged against ({@link #reserve}).
     */
    public static final long FRONT_BYTES = BUDGET_BYTES / 4;

    private final long mBudgetBytes;
    @Nullable private LayeredPhotoPictures mHeld;
    /** Bytes held beside the pictures (edit mode's front), charged against the same budget. */
    private long mReserved;

    public LayeredPhotoPictureStore() {
        this(BUDGET_BYTES);
    }

    /** A store whose budget is this phone's tier of {@link #BUDGET_BYTES} (ADR 0065). */
    @androidx.annotation.NonNull
    public static LayeredPhotoPictureStore forThisPhone(@androidx.annotation.NonNull android.content.Context context) {
        return new LayeredPhotoPictureStore(budgetForThisPhone(context));
    }

    /** This phone's tier of {@link #BUDGET_BYTES}. */
    public static long budgetForThisPhone(@androidx.annotation.NonNull android.content.Context context) {
        return com.termux.app.memory.MemoryBudget.of(context).budget(BUDGET_BYTES);
    }

    @VisibleForTesting
    LayeredPhotoPictureStore(long budgetBytes) {
        mBudgetBytes = budgetBytes;
    }

    /** What pictures may take now: the budget less what is {@linkplain #reserve reserved} beside them. */
    public long budgetBytes() {
        return Math.max(0L, mBudgetBytes - mReserved);
    }

    /** {@code bytes} are held beside the pictures from now on (edit mode's front); 0 when none. */
    public void reserve(long bytes) {
        mReserved = Math.max(0L, bytes);
    }

    /** Whether the held pictures and what is reserved beside them fit the budget. */
    public boolean fits() {
        return heldBytes() + mReserved <= mBudgetBytes;
    }

    /** The bytes {@linkplain #reserve reserved} beside the pictures. */
    public long reservedBytes() {
        return mReserved;
    }

    /**
     * Holds {@code pictures} in place of what was held (which is let go), or refuses and lets them
     * go when they are recycled or their bytes exceed the budget; then nothing is held.
     *
     * @return true when they are now held
     */
    public boolean offer(@NonNull LayeredPhotoPictures pictures) {
        release();
        if (!pictures.usable() || pictures.heldBytes() > budgetBytes()) {
            pictures.recycle();
            return false;
        }
        mHeld = pictures;
        return true;
    }

    /** The pictures held, or null. */
    @Nullable
    public LayeredPhotoPictures held() {
        return mHeld;
    }

    /** The bytes charged now: what the held bitmaps hold. */
    public long heldBytes() {
        LayeredPhotoPictures held = mHeld;
        return held == null ? 0L : held.heldBytes();
    }

    /**
     * Hands over the held pictures without letting them go, and holds nothing: the caller takes
     * them off every view, then recycles them.
     */
    @Nullable
    public LayeredPhotoPictures take() {
        LayeredPhotoPictures held = mHeld;
        mHeld = null;
        return held;
    }

    /** Lets go of everything held. The caller has already taken the pictures off every view. */
    public void release() {
        LayeredPhotoPictures held = mHeld;
        mHeld = null;
        if (held != null) held.recycle();
    }
}
