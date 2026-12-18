package com.termux.app.chrome.scene;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.text.format.DateFormat;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.termux.ai.LayeredStore;
import com.termux.app.chrome.wallpaper.DepthLookStore;
import com.termux.app.chrome.wallpaper.LayeredPhotoPictureStore;
import com.termux.app.chrome.wallpaper.LayeredPhotoPictures;
import com.termux.app.chrome.wallpaper.SubjectEdges;
import com.termux.app.chrome.wallpaper.WallpaperClockArt;
import com.termux.app.chrome.wallpaper.WallpaperClockScene;
import com.termux.app.wall.WallpaperClockPolicy;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * What the launcher draws over a shader whose photo came from a Layered photo (ticket 476): the
 * wallpaper clock, then the subject (the photo through its mask) in front of it, so the clock sits
 * behind the subject as in the Layered photo. It is a plain view directly above the shader's
 * surface, so nothing is read back from the GL output and nothing is drawn offscreen per frame:
 * the front is one bitmap made once on a worker, and the view redraws only on the clock's minute,
 * which ticks only while the window is visible.
 *
 * <p>The front is the photo at the home view ({@code tlPhotoHome}'s rectangle), so it registers
 * with a shader that draws the photo there and not with one that moves or distorts it. A photo
 * with no subject (or one that cannot be drawn) gets the clock alone, on top.</p>
 */
final class ShaderFrontView extends View {

    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "ShaderFront");
        t.setDaemon(true);
        return t;
    });

    @NonNull private final String mId;
    @NonNull private final File mDir;
    @Nullable private final float[] mPhotoHome;
    @NonNull private final java.util.function.BooleanSupplier mFollowsPan;
    @NonNull private final Paint mPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    @NonNull private final float[] mBoxes = new float[WallpaperClockPolicy.OUT_SIZE];
    @NonNull private final Runnable mMinute = this::onMinute;

    @Nullable private Bitmap mFront;
    @NonNull private final Rect mFrontRect = new Rect();
    @Nullable private WallpaperClockScene mClock;
    @Nullable private WallpaperClockArt mArt;
    private boolean mIs24 = true;
    private boolean mTickPosted;
    private float mPanPx;
    private float mPanDownPx;
    /** The size the pictures were asked for; a different size asks again. */
    private int mAskedW, mAskedH;
    private int mGeneration;
    private boolean mDestroyed;

    ShaderFrontView(@NonNull Context context, @NonNull String layeredId, @Nullable float[] photoHome,
                    @NonNull java.util.function.BooleanSupplier followsPan) {
        super(context);
        mId = layeredId;
        mDir = LayeredStore.dir(context, layeredId);
        mPhotoHome = photoHome == null ? null : photoHome.clone();
        mFollowsPan = followsPan;
        setWillNotDraw(false);
        setClickable(false);
        setFocusable(false);
    }

    /** The wall's pan in pixels; applied only while the shader follows it. */
    void setPanPx(float panPx) {
        if (panPx == mPanPx) return;
        mPanPx = panPx;
        if (mFollowsPan.getAsBoolean() && hasContent()) invalidate();
    }

    /** Trmx's stack pan down in pixels; applied only while the shader follows the pan. */
    void setPanDownPx(float panPx) {
        if (panPx == mPanDownPx) return;
        mPanDownPx = panPx;
        if (mFollowsPan.getAsBoolean() && hasContent()) invalidate();
    }

    private boolean hasContent() {
        return mFront != null || mClock != null;
    }

    /** Lets go of the picture and the tick for good. */
    void destroy() {
        mDestroyed = true;
        mGeneration++;
        removeCallbacks(mMinute);
        mTickPosted = false;
        Bitmap front = mFront;
        mFront = null;
        mClock = null;
        if (front != null) front.recycle();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (mDestroyed || w <= 0 || h <= 0 || (w == mAskedW && h == mAskedH)) return;
        mAskedW = w;
        mAskedH = h;
        final int generation = ++mGeneration;
        final Context app = getContext().getApplicationContext();
        WORKER.execute(() -> {
            Made made = make(app, mId, mDir, mPhotoHome, w, h);
            post(() -> {
                if (mDestroyed || generation != mGeneration) {
                    if (made.front != null) made.front.recycle();
                    return;
                }
                land(made, w, h);
            });
        });
    }

    private void land(@NonNull Made made, int w, int h) {
        Bitmap old = mFront;
        mFront = made.front;
        if (made.front != null) mFrontRect.set(made.frontRect);
        if (old != null) old.recycle();
        mClock = made.clock;
        if (made.clock != null) {
            if (mArt == null) mArt = new WallpaperClockArt(getContext());
            mIs24 = DateFormat.is24HourFormat(getContext());
            mArt.configure(made.clock.clock, made.clock.ink, made.clock.ground, mIs24);
            made.clock.boxesInto(0f, 0f, (float) w / made.clock.frameWidth,
                (float) h / made.clock.frameHeight, mBoxes);
            mArt.setBoxes(mBoxes);
            mArt.setTime(System.currentTimeMillis());
        }
        syncTick();
        invalidate();
    }

    // ---- The clock's minute ----

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility == VISIBLE) onMinute();
        else syncTick();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        syncTick();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        removeCallbacks(mMinute);
        mTickPosted = false;
    }

    /** True while the minute tick should run: a clock to move, and the window in front. */
    private boolean wantsTick() {
        return mClock != null && mArt != null && !mDestroyed && isAttachedToWindow()
            && getWindowVisibility() == VISIBLE;
    }

    private void syncTick() {
        boolean want = wantsTick();
        if (want == mTickPosted) return;
        mTickPosted = want;
        if (want) {
            postDelayed(mMinute, WallpaperClockPolicy.msToNextMinute(System.currentTimeMillis()));
        } else {
            removeCallbacks(mMinute);
        }
    }

    private void onMinute() {
        removeCallbacks(mMinute);
        mTickPosted = false;
        WallpaperClockArt art = mArt;
        if (art == null || !wantsTick()) return;
        boolean is24 = DateFormat.is24HourFormat(getContext());
        WallpaperClockScene clock = mClock;
        boolean changed = clock != null && art.configure(clock.clock, clock.ink, clock.ground, is24);
        changed |= art.setTime(System.currentTimeMillis());
        mIs24 = is24;
        if (changed) invalidate();
        syncTick();
    }

    // ---- Drawing: the clock, then the subject in front of it ----

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        boolean pans = (mPanPx != 0f || mPanDownPx != 0f) && mFollowsPan.getAsBoolean();
        int save = canvas.save();
        if (pans) canvas.translate(-mPanPx, -mPanDownPx);
        WallpaperClockArt art = mArt;
        if (mClock != null && art != null) art.draw(canvas);
        Bitmap front = mFront;
        if (front != null && !front.isRecycled()) {
            canvas.drawBitmap(front, mFrontRect.left, mFrontRect.top, mPaint);
        }
        canvas.restoreToCount(save);
    }

    // ---- Making the pictures, on the worker ----

    /** What the worker made: the front and where it goes, and the clock. Either may be null. */
    private static final class Made {
        @Nullable Bitmap front;
        @NonNull final Rect frontRect = new Rect();
        @Nullable WallpaperClockScene clock;
    }

    /**
     * The front (the photo through the mask, over the subject's bounds only) and the clock of the
     * Layered photo in {@code dir}, for a {@code w x h} screen showing {@code photoHome}.
     */
    @WorkerThread
    @NonNull
    private static Made make(@NonNull Context context, @NonNull String id, @NonNull File dir,
                             @Nullable float[] photoHome, int w, int h) {
        Made made = new Made();
        File photo = LayeredStore.photoIn(dir);
        if (photo == null) return made;
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(photo.getPath(), bounds);
        int pw = bounds.outWidth, ph = bounds.outHeight;
        if (pw <= 0 || ph <= 0) return made;
        float[] part = new float[4];
        ShaderFrontPlan.homeInPhotoInto(photoHome, pw, ph, w, h, part);
        LayeredPhotoPictures.Placement placement = new LayeredPhotoPictures.Placement(w, h, pw, ph, pw,
            ph, null, part);
        made.clock = WallpaperClockScene.load(dir, placement, DepthLookStore.seeded(context).clock);
        LayeredStore.Choices choices = LayeredStore.readChoices(dir);
        // No clock: nothing is drawn over the shader, so a shader that moves its photo is left alone.
        // A mask that covers too little to be a front: the clock is drawn on top.
        if (made.clock == null || choices == null || choices.empty) return made;
        LayeredPhotoPictures.Load load = LayeredPhotoPictures.load(id, dir, placement,
            LayeredPhotoPictureStore.BUDGET_BYTES);
        LayeredPhotoPictures pictures = load.pictures;
        if (pictures == null) return made;
        try {
            float[] m = new float[4];
            if (!LayeredPhotoPictures.photoToFrame(placement, pw, ph, m)) return made;
            made.front = frontOf(photo, pw, ph, pictures, m);
            if (made.front != null) made.frontRect.set(pictures.subjectBounds);
        } finally {
            pictures.recycle();
        }
        return made;
    }

    /**
     * The photo through the mask, its edge unmixed ({@link SubjectEdges}), in the size of the
     * subject's bounds. Null when it cannot be drawn.
     */
    @Nullable
    private static Bitmap frontOf(@NonNull File photo, int pw, int ph, @NonNull LayeredPhotoPictures pictures,
                                  @NonNull float[] photoToFrame) {
        Rect subject = pictures.subjectBounds;
        int sample = 1;
        while (photoToFrame[0] * sample * 2f <= 1f) sample *= 2;
        try {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = sample;
            options.inPreferredConfig = Bitmap.Config.ARGB_8888;
            Bitmap decoded = BitmapFactory.decodeFile(photo.getPath(), options);
            if (decoded == null) return null;
            Bitmap front = Bitmap.createBitmap(subject.width(), subject.height(), Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(front);
            // The photo first, whole; its edge then loses the old background (it is drawn over the
            // shader, not over that background), and the matte last keeps only the subject.
            Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
            Matrix photoToFront = new Matrix();
            photoToFront.setScale((float) pw / decoded.getWidth() * photoToFrame[0],
                (float) ph / decoded.getHeight() * photoToFrame[1]);
            photoToFront.postTranslate(photoToFrame[2] - subject.left, photoToFrame[3] - subject.top);
            canvas.drawBitmap(decoded, photoToFront, paint);
            Bitmap plate = pictures.patch.copy(Bitmap.Config.ARGB_8888, false);
            if (plate != null) {
                try {
                    SubjectEdges.unmix(front, subject, plate, subject, pictures.mask, pictures.maskToFrame);
                } finally {
                    plate.recycle();
                }
            }
            Matrix maskToFront = new Matrix(pictures.maskToFrame);
            maskToFront.postTranslate(-subject.left, -subject.top);
            paint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
            canvas.drawBitmap(pictures.mask, maskToFront, paint);
            decoded.recycle();
            return front;
        } catch (RuntimeException | OutOfMemoryError failed) {
            return null;
        }
    }
}
