package com.termux.app.setup.practice;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.color.MaterialColors;
import com.termux.app.setup.film.FilmView;

/**
 * Practice's card, along the top of the window over the launcher, and the finger that shows a move
 * where it is made. Only the card takes touches: everything under it works as always.
 */
@SuppressLint("ViewConstructor")
final class PracticeView extends FrameLayout {

    interface Listener {
        /** End practice, or Done on the last card. */
        void onLeave();

        void onShowMe();
    }

    /** A finger's way over the screen; NONE for a tap. */
    enum Way { NONE, UP, DOWN, LEFT, RIGHT }

    private static final float WIDEST_DP = 440f;
    private static final int TEXT_MS = 140;
    /** One showing of a move, and when in it the finger has done it. */
    private static final int SHOW_MS = 1700;
    private static final float DONE_AT = .72f;

    private final float mDensity;
    private final int mInk;
    private final int mAccent;
    @NonNull private final LinearLayout mCard;
    @NonNull private final LinearLayout mWords;
    @NonNull private final TextView mTitle;
    @NonNull private final TextView mLine;
    @NonNull private final TextView mCount;
    @NonNull private final TextView mLeave;
    @NonNull private final TextView mShow;

    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect mTarget = new Rect();
    @NonNull private Way mWay = Way.NONE;
    /** Where in the showing it is, or below 0 with nothing shown. */
    private float mAt = -1f;
    @Nullable private ValueAnimator mShowing;
    @Nullable private Runnable mThen;
    private final Runnable mStillOver = this::stillOver;

    PracticeView(@NonNull Context context, @NonNull Listener listener) {
        super(context);
        mDensity = getResources().getDisplayMetrics().density;
        mAccent = MaterialColors.getColor(this, androidx.appcompat.R.attr.colorPrimary, 0xFFA6D9CF);
        float[] hct = new float[3];
        ColorUtils.colorToM3HCT(mAccent, hct);
        // Light whatever the theme: it stands over terminals, wallpaper and sheets alike.
        int ground = ColorUtils.M3HCTToColor(hct[0], Math.min(hct[1], 16f), 92f);
        mInk = ColorUtils.M3HCTToColor(hct[0], Math.min(hct[1], 16f), 10f);
        int quiet = ColorUtils.M3HCTToColor(hct[0], Math.min(hct[1], 16f), 32f);

        mCard = new LinearLayout(context);
        mCard.setOrientation(LinearLayout.VERTICAL);
        mCard.setPadding(px(18), px(14), px(8), px(4));
        GradientDrawable face = new GradientDrawable();
        face.setCornerRadius(px(22));
        face.setColor(ground);
        mCard.setBackground(face);
        mCard.setElevation(px(8));
        // Its own touches stop here; the launcher's begin beside it.
        mCard.setClickable(true);
        mCard.setFocusable(false);

        mWords = new LinearLayout(context);
        mWords.setOrientation(LinearLayout.VERTICAL);
        mWords.setPadding(0, 0, px(10), 0);
        mTitle = text(18f, mInk);
        mTitle.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        mLine = text(15f, quiet);
        mWords.addView(mTitle);
        LinearLayout.LayoutParams under = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        under.topMargin = px(2);
        mWords.addView(mLine, under);
        // Read as one, and read out when it says something new.
        mWords.setFocusable(true);
        ViewCompat.setAccessibilityLiveRegion(mWords, ViewCompat.ACCESSIBILITY_LIVE_REGION_POLITE);
        mCard.addView(mWords);

        LinearLayout foot = new LinearLayout(context);
        foot.setGravity(Gravity.CENTER_VERTICAL);
        mCount = text(13f, quiet);
        foot.addView(mCount, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        mLeave = button(quiet, listener::onLeave);
        mShow = button(mInk, listener::onShowMe);
        foot.addView(mLeave);
        foot.addView(mShow);
        mCard.addView(foot, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        LayoutParams place = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT,
            Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        addView(mCard, place);
        setWillNotDraw(false);
        ViewCompat.setOnApplyWindowInsetsListener(this, (view, insets) -> {
            place(insets);
            return insets;
        });
    }

    private int px(float dp) {
        return Math.round(dp * mDensity);
    }

    @NonNull
    private TextView text(float sp, int colour) {
        TextView view = new TextView(getContext());
        view.setTextSize(sp);
        view.setTextColor(colour);
        return view;
    }

    @NonNull
    private TextView button(int colour, @NonNull Runnable tapped) {
        TextView view = new TextView(getContext()) {
            @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(info);
                info.setClassName(android.widget.Button.class.getName());
            }
        };
        view.setTextSize(15f);
        view.setTextColor(colour);
        view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        view.setGravity(Gravity.CENTER);
        view.setMinHeight(px(48));
        view.setMinWidth(px(48));
        view.setPadding(px(12), 0, px(12), 0);
        GradientDrawable mask = new GradientDrawable();
        mask.setCornerRadius(px(24));
        mask.setColor(Color.WHITE);
        view.setBackground(new RippleDrawable(ColorStateList.valueOf(ColorUtils.setAlphaComponent(mInk, 0x29)), null, mask));
        view.setFocusable(true);
        view.setOnClickListener(tap -> tapped.run());
        return view;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(this);
        if (insets != null) place(insets);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        post(() -> {
            WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(this);
            if (insets != null) place(insets);
        });
    }

    /** Clear of the status bar and the camera, no wider than a phone's. */
    private void place(@NonNull WindowInsetsCompat insets) {
        Insets clear = insets.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.statusBars()
            | WindowInsetsCompat.Type.displayCutout() | WindowInsetsCompat.Type.navigationBars());
        LayoutParams at = (LayoutParams) mCard.getLayoutParams();
        int gap = px(10), room = getWidth() - clear.left - clear.right - 2 * gap;
        int width = getWidth() == 0 || room <= px(WIDEST_DP) ? LayoutParams.MATCH_PARENT : px(WIDEST_DP);
        int top = clear.top + px(4), left = clear.left + gap, right = clear.right + gap;
        if (at.width == width && at.topMargin == top && at.leftMargin == left && at.rightMargin == right) return;
        at.width = width;
        at.setMargins(left, top, right, 0);
        mCard.setLayoutParams(at);
    }

    // ---- the words -------------------------------------------------------------------------------

    /** @param show the button that shows the move, or null for none; {@code count} null hides that line */
    void say(@NonNull CharSequence title, @NonNull CharSequence line, @Nullable CharSequence count,
             @NonNull CharSequence leave, @Nullable CharSequence show) {
        Runnable set = () -> {
            mTitle.setText(title);
            mLine.setText(line);
            mWords.setContentDescription(title + ". " + line);
        };
        mCount.setText(count == null ? "" : count);
        mLeave.setText(leave);
        mLeave.setTextColor(show == null ? mInk : mCount.getCurrentTextColor());
        mShow.setText(show);
        mShow.setVisibility(show == null ? GONE : VISIBLE);
        mWords.animate().cancel();
        if (mTitle.length() == 0 || !isAttachedToWindow()) {
            mWords.setAlpha(1f);
            set.run();
            return;
        }
        mWords.animate().alpha(0f).setDuration(TEXT_MS).withEndAction(() -> {
            set.run();
            mWords.animate().alpha(1f).setDuration(TEXT_MS);
        });
    }

    /** A move was made. */
    void praise() {
        performHapticFeedback(android.os.Build.VERSION.SDK_INT >= 30 ? HapticFeedbackConstants.CONFIRM
            : HapticFeedbackConstants.VIRTUAL_KEY);
    }

    void arrive() {
        mCard.setAlpha(0f);
        mCard.setTranslationY(-px(24));
        mCard.animate().alpha(1f).translationY(0f).setDuration(260)
            .setInterpolator(new android.view.animation.DecelerateInterpolator());
    }

    void leave() {
        stop();
        mCard.animate().alpha(0f).translationY(-px(24)).setDuration(180).withEndAction(this::remove);
    }

    void remove() {
        stop();
        mCard.animate().cancel();
        mWords.animate().cancel();
        if (getParent() instanceof ViewGroup) ((ViewGroup) getParent()).removeView(this);
    }

    // ---- the finger ------------------------------------------------------------------------------

    boolean isShowing() {
        return mAt >= 0f;
    }

    /**
     * Shows a finger making a move on {@code target} (window px), {@code times} over; {@code then} runs
     * once, when it has first done it.
     */
    void show(@NonNull Rect target, @NonNull Way way, int times, @Nullable Runnable then) {
        stop();
        aim(target);
        mWay = way;
        mThen = then;
        if (FilmView.isStill(getContext())) {
            // No motion wanted: the finger and its way stand there for a moment.
            mAt = .5f;
            postDelayed(mStillOver, SHOW_MS * times);
            invalidate();
            return;
        }
        ValueAnimator showing = ValueAnimator.ofFloat(0f, 1f).setDuration(SHOW_MS);
        showing.setInterpolator(null);
        showing.setRepeatCount(times - 1);
        showing.addUpdateListener(animation -> {
            mAt = (float) animation.getAnimatedValue();
            if (mAt >= DONE_AT) runThen();
            invalidate();
        });
        showing.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                if (mShowing != animation) return;
                mShowing = null;
                mAt = -1f;
                invalidate();
                runThen();
            }
        });
        mShowing = showing;
        showing.start();
    }

    /** What the finger points at moved, or stands where it stood. */
    void aim(@NonNull Rect target) {
        int[] at = new int[2];
        getLocationInWindow(at);
        mTarget.set(target);
        mTarget.offset(-at[0], -at[1]);
    }

    private void stillOver() {
        mAt = -1f;
        invalidate();
        runThen();
    }

    private void runThen() {
        Runnable then = mThen;
        mThen = null;
        if (then != null) then.run();
    }

    void stop() {
        removeCallbacks(mStillOver);
        mThen = null;
        ValueAnimator showing = mShowing;
        mShowing = null;
        if (showing != null) showing.cancel();
        if (mAt >= 0f) invalidate();
        mAt = -1f;
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        if (mAt < 0f || mTarget.isEmpty()) return;
        float in = seg(mAt, 0f, .14f), out = 1f - seg(mAt, .86f, 1f), shown = Math.min(in, out);
        float edge = px(3), corner = Math.min(px(20), (Math.min(mTarget.width(), mTarget.height()) + 2 * edge) / 2f);
        mPaint.setStyle(Paint.Style.STROKE);
        mPaint.setStrokeWidth(px(2.5f));
        mPaint.setColor(mAccent);
        mPaint.setAlpha(Math.round(255 * shown));
        canvas.drawRoundRect(mTarget.left - edge, mTarget.top - edge, mTarget.right + edge, mTarget.bottom + edge,
            corner, corner, mPaint);
        float fromX = mTarget.exactCenterX(), fromY = mTarget.exactCenterY(), toX = fromX, toY = fromY;
        float margin = px(16);
        switch (mWay) {
            case UP: toY = Math.max(margin, fromY - px(120)); break;
            case DOWN:
                // The Dock stands low: the finger comes down onto it and off the end.
                toY = Math.min(getHeight() - margin, fromY + px(90));
                fromY = Math.min(fromY, toY - px(60));
                break;
            case LEFT: fromX += px(64); toX = fromX - px(128); break;
            case RIGHT: fromX -= px(64); toX = fromX + px(128); break;
            default: break;
        }
        float press = seg(mAt, .16f, .24f) - seg(mAt, DONE_AT, DONE_AT + .08f);
        float go = ease(seg(mAt, .26f, .7f)), x = fromX + (toX - fromX) * go, y = fromY + (toY - fromY) * go;
        if (mWay != Way.NONE) {
            // Where it has been, fading behind it.
            mPaint.setStrokeCap(Paint.Cap.ROUND);
            mPaint.setStrokeWidth(px(16));
            mPaint.setColor(Color.WHITE);
            mPaint.setAlpha(Math.round(70 * shown * press));
            canvas.drawLine(fromX, fromY, x, y, mPaint);
        }
        float round = px(13) * (1f - .16f * press);
        mPaint.setStyle(Paint.Style.FILL);
        mPaint.setColor(Color.BLACK);
        mPaint.setAlpha(Math.round(60 * shown));
        canvas.drawCircle(x, y + px(2), round + px(2), mPaint);
        mPaint.setColor(Color.WHITE);
        mPaint.setAlpha(Math.round(245 * shown));
        canvas.drawCircle(x, y, round, mPaint);
        mPaint.setStyle(Paint.Style.STROKE);
        mPaint.setStrokeWidth(px(2));
        mPaint.setAlpha(Math.round(200 * shown * press));
        canvas.drawCircle(x, y, round + px(9) * press, mPaint);
    }

    private static float seg(float t, float from, float to) {
        return Math.max(0f, Math.min(1f, (t - from) / (to - from)));
    }

    private static float ease(float t) {
        return t * t * (3f - 2f * t);
    }
}
