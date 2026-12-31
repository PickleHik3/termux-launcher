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
import android.graphics.RectF;
import android.graphics.Picture;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.termux.ai.LayeredStore;
import com.termux.app.chrome.wallpaper.DepthLookStore;
import com.termux.app.chrome.wallpaper.LayeredPhotoPictureStore;
import com.termux.app.chrome.wallpaper.LayeredPhotoPictures;
import com.termux.app.chrome.wallpaper.SubjectEdges;
import com.termux.app.chrome.wallpaper.BehindLayer;
import com.termux.app.chrome.wallpaper.BehindScene;
import com.termux.app.wall.BehindBox;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * What the launcher draws over a shader whose photo came from a Layered photo (ticket 476): the
 * widget behind the subject (ADR 0064), then the subject (the photo through its mask) in front of
 * it, as in the Layered photo. It is a plain view directly above the shader's surface, so nothing
 * is read back from the GL output and nothing is drawn offscreen per frame: the front is one bitmap
 * made once on a worker, and the view redraws only when the widget's picture changes, which it
 * does at most once a second and only while the window is visible ({@link BehindLayer}).
 *
 * <p>The front is the photo at the home view ({@code tlPhotoHome}'s rectangle), so it registers
 * with a shader that draws the photo there and not with one that moves or distorts it. A photo
 * with no subject (or one that cannot be drawn) gets the widget alone, on top.</p>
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
    @NonNull private final float[] mBox = new float[BehindBox.BOX_SIZE];
    @NonNull private final RectF mBehindBox = new RectF();
    /** Asks the launcher's stage for the widget; null without one (nothing behind is drawn). */
    @Nullable private final BehindLayer mStage;
    @Nullable private final BehindLayer.Client mClient;
    @NonNull private final BehindLayer.Listener mPictureListener = this::invalidate;

    @Nullable private Bitmap mFront;
    @NonNull private final Rect mFrontRect = new Rect();
    @Nullable private BehindScene mBehind;
    private float mPanPx;
    private float mPanDownPx;
    /** The size the pictures were asked for; a different size asks again. */
    private int mAskedW, mAskedH;
    private int mGeneration;
    private boolean mDestroyed;

    ShaderFrontView(@NonNull Context context, @NonNull String layeredId, @Nullable float[] photoHome,
                    @NonNull java.util.function.BooleanSupplier followsPan, @Nullable BehindLayer stage) {
        super(context);
        mStage = stage;
        mClient = stage == null ? null : stage.client();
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

    /** How much of the widget behind the subject shows, 0 to 1: all on Home, none in a Workspace. */
    private float mBehindShare = 1f;

    void setBehindShare(float share) {
        if (share == mBehindShare) return;
        mBehindShare = share;
        if (mBehind != null) invalidate();
    }

    private boolean hasContent() {
        return mFront != null || mBehind != null;
    }

    /** Lets go of the picture and the widget for good. */
    void destroy() {
        mDestroyed = true;
        mGeneration++;
        if (mStage != null) {
            mStage.removeListener(mPictureListener);
            if (mClient != null) mStage.drop(mClient);
        }
        Bitmap front = mFront;
        mFront = null;
        mBehind = null;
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
        mBehind = made.behind;
        mBehindBox.setEmpty();
        if (made.behind != null && made.behind.frameWidth > 0 && made.behind.frameHeight > 0) {
            made.behind.boxInto(0f, 0f, (float) w / made.behind.frameWidth,
                (float) h / made.behind.frameHeight, mBox);
            mBehindBox.set(mBox[BehindBox.LEFT], mBox[BehindBox.TOP], mBox[BehindBox.RIGHT], mBox[BehindBox.BOTTOM]);
        }
        if (mClient != null) {
            if (made.behind == null || mBehindBox.isEmpty()) {
                mClient.hide();
            } else {
                mClient.show(made.behind.widget, Math.round(mBehindBox.width()), Math.round(mBehindBox.height()));
            }
        }
        invalidate();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (mStage != null && !mDestroyed) mStage.addListener(mPictureListener);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (mStage != null) mStage.removeListener(mPictureListener);
    }

    // ---- Drawing: the widget, then the subject in front of it ----

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        boolean pans = (mPanPx != 0f || mPanDownPx != 0f) && mFollowsPan.getAsBoolean();
        int save = canvas.save();
        if (pans) canvas.translate(-mPanPx, -mPanDownPx);
        Picture picture = mClient == null || mBehind == null ? null : mClient.picture();
        if (picture != null && !mBehindBox.isEmpty() && mBehindShare > 0f
            && com.termux.app.chrome.wallpaper.BehindLayer.drawsOn(canvas, picture)) {
            int layer = mBehindShare < 1f ? canvas.saveLayerAlpha(mBehindBox, Math.round(255f * mBehindShare))
                : canvas.save();
            canvas.drawPicture(picture, mBehindBox);
            canvas.restoreToCount(layer);
        }
        Bitmap front = mFront;
        if (front != null && !front.isRecycled()) {
            canvas.drawBitmap(front, mFrontRect.left, mFrontRect.top, mPaint);
        }
        canvas.restoreToCount(save);
    }

    // ---- Making the pictures, on the worker ----

    /** What the worker made: the front and where it goes, and where the widget behind stands. Either may be null. */
    private static final class Made {
        @Nullable Bitmap front;
        @NonNull final Rect frontRect = new Rect();
        @Nullable BehindScene behind;
    }

    /**
     * The front (the photo through the mask, over the subject's bounds only) and the widget behind of the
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
        com.termux.app.chrome.wallpaper.BehindWidget widget = DepthLookStore.seeded(context).behind;
        made.behind = widget == null ? null : BehindScene.of(widget, placement);
        LayeredStore.Choices choices = LayeredStore.readChoices(dir);
        // Nothing behind: nothing is drawn over the shader, so a shader that moves its photo is left
        // alone. A mask that covers too little to be a front: the widget is drawn on top.
        if (made.behind == null || choices == null || choices.empty) return made;
        LayeredPhotoPictures.Load load = LayeredPhotoPictures.load(id, dir, placement,
            LayeredPhotoPictureStore.budgetForThisPhone(context));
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
