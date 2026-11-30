package com.termux.app.controlbar;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.termux.R;
import com.termux.app.overview.StackOverviewModel;
import com.termux.app.overview.WindowCard;
import com.termux.app.tiling.WindowKind;

import java.util.Collections;
import java.util.List;

/**
 * The thumb switcher's screen (Terl spec B, mockup C): no sheet and no card behind it, only the
 * pills floating over the place in front, and the joystick at the thumb when it was held open.
 * The places are a short column of pills, the picked one larger with an accent rim; the picked
 * place's windows are pills either side, each its picture when the store has one, else its glyph
 * and a short title. Everything wears the sheets' glass as one panel, clipped to the union of the
 * pills and the joystick, so the screen costs one glass registration. The view only applies what
 * {@link Switcher} decides ({@link ThumbPills}); it draws when a step or a picture changes it and
 * never at rest.
 */
@SuppressLint("ViewConstructor")
final class SwitcherView extends FrameLayout {

    /** The joystick's knob radius, in dp; it follows the finger, held on the ring. */
    static final float KNOB_R_DP = 18f;
    /** A window pill's glyph and its inset, in dp. */
    static final float GLYPH_DP = 16f;
    static final float INSET_DP = 8f;

    /** What the screen wears. */
    interface Style {
        @Nullable Drawable glass(float radiusPx, @NonNull View anchor);

        float cornerRadiusPx();

        int ink();

        int accent();

        @Nullable Drawable appIcon(@NonNull String appId);

        /** Window {@code windowId}'s picture; null for its glyph and title. */
        @Nullable Bitmap picture(long windowId);

        /** The bay a window pill stands for (the map's tile, ADR 0048); null for a window alone. */
        @Nullable default com.termux.app.tiling.Bays.Shape bayOf(long windowId) {
            return null;
        }
    }

    /** What a touch on the screen asks, when it was opened with no finger. */
    interface Listener {
        /** A tap on place {@code place}'s pill (window -1), or on window {@code window} of it. */
        void onTap(int place, int window);

        /** A tap outside the pills. */
        void onDismiss();
    }

    /** The panel: the one glass, clipped to the pills' outline. */
    private static final class Panel extends FrameLayout {
        @NonNull final Path outline = new Path();

        Panel(@NonNull Context context) {
            super(context);
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            if (outline.isEmpty()) return;
            int save = canvas.save();
            canvas.clipPath(outline);
            super.draw(canvas);
            canvas.restoreToCount(save);
        }
    }

    @NonNull private final Style mStyle;
    @NonNull private final Listener mListener;
    private final float mDensity;
    @NonNull private final Panel mPanel;
    @NonNull private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final Paint mStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final Paint mDashed = new Paint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final Paint mPicture = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    @NonNull private final TextPaint mText = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final TextPaint mSmall = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    @NonNull private final RectF mRect = new RectF();
    @NonNull private final Rect mSrc = new Rect();
    @NonNull private final Path mClip = new Path();
    @Nullable private final Drawable mHome;
    @NonNull private List<StackOverviewModel.Row> mRows = Collections.emptyList();
    /** The AI page stands as place 0, before Home's row. */
    private boolean mAi;
    @Nullable private final Drawable mAiGlyph;
    /** Each place's pill text (its number, + for the waiting one), built once per opening. */
    @NonNull private String[] mPlaceText = new String[0];
    @Nullable private ThumbPills.Layout mLayout;
    private int mPlace = -1;
    private int mWindow = -1;
    @NonNull private JoystickSteps.Dir mKnob = JoystickSteps.Dir.NONE;
    /** The shown windows' faces, rebuilt only when the shown windows change. */
    @NonNull private long[] mWindowIds = new long[0];
    @NonNull private Bitmap[] mPictures = new Bitmap[0];
    @NonNull private Drawable[] mGlyphs = new Drawable[0];
    @NonNull private CharSequence[] mTitles = new CharSequence[0];
    private boolean mGlass;
    private boolean mHeld;
    /** The knob's offset from the joystick's centre, px: the finger's, held on the ring. */
    private float mKnobDx;
    private float mKnobDy;

    SwitcherView(@NonNull Context context, @NonNull Style style, @NonNull Listener listener) {
        super(context);
        mStyle = style;
        mListener = listener;
        mDensity = context.getResources().getDisplayMetrics().density;
        mPanel = new Panel(context);
        addView(mPanel, new LayoutParams(0, 0, Gravity.TOP | Gravity.LEFT));
        setClipChildren(false);
        setWillNotDraw(false);
        int ink = style.ink();
        mText.setColor(ink);
        mText.setTypeface(Typeface.DEFAULT_BOLD);
        mText.setTextAlign(Paint.Align.CENTER);
        mText.setTextSize(context.getResources().getDimension(R.dimen.overview_label_text));
        mSmall.setColor(ink);
        mSmall.setTextSize(context.getResources().getDimension(R.dimen.overview_label_text) * 0.85f);
        mStroke.setStyle(Paint.Style.STROKE);
        mDashed.setStyle(Paint.Style.STROKE);
        mDashed.setStrokeWidth(Math.max(1f, mDensity));
        mDashed.setColor(withAlpha(ink, 0x99));
        mDashed.setPathEffect(new DashPathEffect(new float[] {4f * mDensity, 3f * mDensity}, 0f));
        Drawable home = ContextCompat.getDrawable(context, R.drawable.ic_ms_home);
        mHome = home == null ? null : home.mutate();
        Drawable ai = ContextCompat.getDrawable(context, R.drawable.ic_ms_auto_awesome);
        mAiGlyph = ai == null ? null : ai.mutate();
    }

    /**
     * Shows {@code layout} for {@code rows}, place {@code place} and its window {@code window}
     * picked (-1 for none), the knob pushed {@code knob}; once per step.
     */
    void bind(@NonNull List<StackOverviewModel.Row> rows, boolean ai, @NonNull ThumbPills.Layout layout,
              int place, int window, @NonNull JoystickSteps.Dir knob) {
        if (mRows != rows || mAi != ai) {
            mRows = rows;
            mAi = ai;
            mPlaceText = new String[ThumbHome.places(rows.size(), ai)];
            for (int i = 0; i < mPlaceText.length; i++) {
                if (ThumbHome.isAi(i, ai)) {
                    mPlaceText[i] = "";
                    continue;
                }
                StackOverviewModel.Row row = rows.get(ThumbHome.rowOf(i, ai));
                mPlaceText[i] = row.waiting ? "+" : row.isHome() ? "" : String.valueOf(row.place.workspaceNumber());
            }
        }
        mLayout = layout;
        mPlace = place;
        mWindow = window;
        mKnob = knob;
        bindWindows(rows.get(ThumbHome.rowOf(place, ai)), layout);
        // The panel: every pill and the joystick together.
        ThumbPills.Box b = layout.bounds;
        float left = b.left;
        float top = b.top;
        float right = b.right;
        float bottom = b.bottom;
        if (layout.joyR > 0f) {
            left = Math.min(left, layout.joyX - layout.joyR);
            top = Math.min(top, layout.joyY - layout.joyR);
            right = Math.max(right, layout.joyX + layout.joyR);
            bottom = Math.max(bottom, layout.joyY + layout.joyR);
        }
        LayoutParams params = (LayoutParams) mPanel.getLayoutParams();
        int w = Math.max(1, Math.round(right - left));
        int h = Math.max(1, Math.round(bottom - top));
        int l = Math.round(left);
        int t = Math.round(top);
        if (params.width != w || params.height != h || params.leftMargin != l || params.topMargin != t) {
            params.width = w;
            params.height = h;
            params.leftMargin = l;
            params.topMargin = t;
            mPanel.setLayoutParams(params);
        }
        if (!mGlass) {
            mGlass = true;
            Drawable glass = mStyle.glass(ThumbPills.PLACE_H_DP * mDensity / 2f, mPanel);
            if (glass != null) mPanel.setBackground(glass);
            else mPanel.setBackgroundColor(scrim(mStyle.ink()));
        }
        Path outline = mPanel.outline;
        outline.reset();
        for (ThumbPills.Box box : layout.places) addPill(outline, box, l, t);
        for (ThumbPills.Box box : layout.windows) addPill(outline, box, l, t);
        if (layout.joyR > 0f) outline.addCircle(layout.joyX - l, layout.joyY - t, layout.joyR, Path.Direction.CW);
        mPanel.invalidate();
        invalidate();
    }

    /** The knob follows the finger to ({@code dx}, {@code dy}) from the centre, already on the ring; draws only. */
    void setKnobOffset(float dx, float dy) {
        if (dx == mKnobDx && dy == mKnobDy) return;
        mKnobDx = dx;
        mKnobDy = dy;
        invalidate();
    }

    private void addPill(@NonNull Path path, @NonNull ThumbPills.Box box, float dx, float dy) {
        mRect.set(box.left - dx, box.top - dy, box.right - dx, box.bottom - dy);
        float r = radius(box);
        path.addRoundRect(mRect, r, r, Path.Direction.CW);
    }

    /** A pill's corner: half its height. */
    private static float radius(@NonNull ThumbPills.Box box) {
        return box.height() / 2f;
    }

    /** The shown windows' pictures, glyphs and titles: rebuilt when the shown windows change. */
    private void bindWindows(@NonNull StackOverviewModel.Row row, @NonNull ThumbPills.Layout layout) {
        int n = layout.windows.length;
        boolean same = mWindowIds.length == n;
        for (int i = 0; same && i < n; i++) same = mWindowIds[i] == row.cards.get(layout.firstWindow + i).windowId;
        if (same) return;
        mWindowIds = new long[n];
        mPictures = new Bitmap[n];
        mGlyphs = new Drawable[n];
        mTitles = new CharSequence[n];
        Context context = getContext();
        float glyph = GLYPH_DP * mDensity;
        float inset = INSET_DP * mDensity;
        for (int i = 0; i < n; i++) {
            StackOverviewModel.Card card = row.cards.get(layout.firstWindow + i);
            mWindowIds[i] = card.windowId;
            mPictures[i] = mStyle.picture(card.windowId);
            Drawable own = card.appId != null && card.kind == WindowKind.LINUX_APP ? mStyle.appIcon(card.appId) : null;
            if (own == null) {
                Drawable kind = ContextCompat.getDrawable(context, WindowCard.kindIcon(card.kind));
                if (kind != null) {
                    own = kind.mutate();
                    own.setTint(mStyle.ink());
                }
            }
            mGlyphs[i] = own;
            float room = layout.windows[i].width() - glyph - 3f * inset;
            mTitles[i] = TextUtils.ellipsize(windowLabel(context, card), mSmall, Math.max(0f, room),
                TextUtils.TruncateAt.END);
        }
    }

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        super.dispatchDraw(canvas);
        ThumbPills.Layout layout = mLayout;
        if (layout == null) return;
        int ink = mStyle.ink();
        int accent = mStyle.accent();
        float hair = Math.max(1f, mDensity * 0.5f);
        for (int i = 0; i < layout.places.length; i++) {
            ThumbPills.Box box = layout.places[i];
            int index = layout.firstPlace + i;
            boolean onAi = ThumbHome.isAi(index, mAi);
            StackOverviewModel.Row row = mRows.get(ThumbHome.rowOf(index, mAi));
            boolean picked = index == mPlace;
            mRect.set(box.left, box.top, box.right, box.bottom);
            float r = radius(box);
            if (picked) rim(canvas, r, accent, 2f * mDensity);
            else if (!onAi && row.waiting) canvas.drawRoundRect(mRect, r, r, mDashed);
            else rim(canvas, r, withAlpha(ink, 0x33), hair);
            int color = picked ? accent : ink;
            Drawable glyph = onAi ? mAiGlyph : row.isHome() ? mHome : null;
            if (glyph != null) {
                int size = Math.round(18f * mDensity);
                int cx = Math.round(box.centerX());
                int cy = Math.round(box.centerY());
                glyph.setBounds(cx - size / 2, cy - size / 2, cx + size / 2, cy + size / 2);
                glyph.setTint(color);
                glyph.draw(canvas);
            } else {
                mText.setColor(color);
                canvas.drawText(mPlaceText[index], box.centerX(), box.centerY() - (mText.ascent() + mText.descent()) / 2f, mText);
            }
        }
        float glyph = GLYPH_DP * mDensity;
        float inset = INSET_DP * mDensity;
        for (int i = 0; i < layout.windows.length && i < mPictures.length; i++) {
            ThumbPills.Box box = layout.windows[i];
            mRect.set(box.left, box.top, box.right, box.bottom);
            float r = radius(box);
            Bitmap picture = mPictures[i];
            com.termux.app.tiling.Bays.Shape bay = mStyle.bayOf(mWindowIds[i]);
            if (bay != null) {
                drawBay(canvas, box, bay, mWindowIds[i], ink, accent);
            } else if (picture != null && !picture.isRecycled()) {
                mClip.reset();
                mClip.addRoundRect(mRect, r, r, Path.Direction.CW);
                int save = canvas.save();
                canvas.clipPath(mClip);
                centreCrop(picture, box);
                canvas.drawBitmap(picture, mSrc, mRect, mPicture);
                canvas.restoreToCount(save);
            } else {
                Drawable g = mGlyphs[i];
                int gl = Math.round(box.left + inset);
                int gt = Math.round(box.centerY() - glyph / 2f);
                if (g != null) {
                    g.setBounds(gl, gt, gl + Math.round(glyph), gt + Math.round(glyph));
                    g.draw(canvas);
                }
                CharSequence title = mTitles[i];
                if (title.length() > 0) {
                    canvas.drawText(title, 0, title.length(), box.left + 2f * inset + glyph,
                        box.centerY() - (mSmall.ascent() + mSmall.descent()) / 2f, mSmall);
                }
            }
            boolean lit = layout.firstWindow + i == mWindow;
            rim(canvas, r, lit ? accent : withAlpha(ink, 0x33), lit ? 2f * mDensity : hair);
        }
        if (layout.joyR > 0f) drawJoystick(canvas, layout, ink, accent);
    }

    /** A bay's tile in the map: its panes in their real shape, every pane the same corner, no handles. */
    static final float BAY_PANE_RADIUS_DP = 3f;
    static final float BAY_PANE_GAP_DP = 2f;

    private void drawBay(@NonNull Canvas canvas, @NonNull ThumbPills.Box box,
                         @NonNull com.termux.app.tiling.Bays.Shape bay, long lit, int ink, int accent) {
        float inset = INSET_DP * mDensity / 2f;
        float h = box.height() - 2f * inset;
        float w = Math.min(box.width() - 2f * inset, h * Math.max(0.1f, bay.aspect));
        float left = box.centerX() - w / 2f;
        float top = box.centerY() - h / 2f;
        float gap = BAY_PANE_GAP_DP * mDensity / 2f;
        float r = BAY_PANE_RADIUS_DP * mDensity;
        for (int k = 0; k < bay.ids.length; k++) {
            float pl = left + bay.panes[k * 4] * w + gap;
            float pt = top + bay.panes[k * 4 + 1] * h + gap;
            float pr = left + bay.panes[k * 4 + 2] * w - gap;
            float pb = top + bay.panes[k * 4 + 3] * h - gap;
            if (pr <= pl || pb <= pt) continue;
            mBayFill.setColor(bay.ids[k] == lit ? accent : withAlpha(ink, 0x4D));
            canvas.drawRoundRect(pl, pt, pr, pb, r, r, mBayFill);
        }
    }

    @NonNull private final android.graphics.Paint mBayFill = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);

    private void rim(@NonNull Canvas canvas, float r, int color, float width) {
        mStroke.setColor(color);
        mStroke.setStrokeWidth(width);
        canvas.drawRoundRect(mRect, r, r, mStroke);
    }

    /** The ring, its four ways and the knob, pushed the way of the last step. */
    private void drawJoystick(@NonNull Canvas canvas, @NonNull ThumbPills.Layout layout, int ink, int accent) {
        float cx = layout.joyX;
        float cy = layout.joyY;
        mStroke.setColor(withAlpha(ink, 0x4D));
        mStroke.setStrokeWidth(Math.max(1f, mDensity));
        canvas.drawCircle(cx, cy, layout.joyR, mStroke);
        float tip = layout.joyR - 8f * mDensity;
        float half = 4f * mDensity;
        mFill.setColor(withAlpha(ink, 0x80));
        triangle(canvas, cx, cy - tip, 0f, -1f, half);
        triangle(canvas, cx, cy + tip, 0f, 1f, half);
        triangle(canvas, cx - tip, cy, -1f, 0f, half);
        triangle(canvas, cx + tip, cy, 1f, 0f, half);
        float kx = cx + mKnobDx;
        float ky = cy + mKnobDy;
        float kr = KNOB_R_DP * mDensity;
        mFill.setColor(withAlpha(ink, 0x38));
        canvas.drawCircle(kx, ky, kr, mFill);
        mStroke.setColor(mKnob == JoystickSteps.Dir.NONE ? withAlpha(ink, 0xD9) : accent);
        mStroke.setStrokeWidth(2f * mDensity);
        canvas.drawCircle(kx, ky, kr, mStroke);
    }

    /** A small arrowhead at ({@code x}, {@code y}) pointing ({@code dx}, {@code dy}). */
    private void triangle(@NonNull Canvas canvas, float x, float y, float dx, float dy, float half) {
        mClip.reset();
        mClip.moveTo(x + dx * half, y + dy * half);
        mClip.lineTo(x - dx * half - dy * half, y - dy * half - dx * half);
        mClip.lineTo(x - dx * half + dy * half, y - dy * half + dx * half);
        mClip.close();
        canvas.drawPath(mClip, mFill);
    }

    /** The middle of {@code picture} that fills {@code box} at its aspect, into {@link #mSrc}. */
    private void centreCrop(@NonNull Bitmap picture, @NonNull ThumbPills.Box box) {
        int pw = picture.getWidth();
        int ph = picture.getHeight();
        float aspect = box.width() / Math.max(1f, box.height());
        if (pw / (float) Math.max(1, ph) > aspect) {
            int w = Math.round(ph * aspect);
            mSrc.set((pw - w) / 2, 0, (pw + w) / 2, ph);
        } else {
            int h = Math.round(pw / aspect);
            mSrc.set(0, 0, pw, Math.min(ph, h));
        }
    }

    /** A picture arrived for window {@code windowId}: its pill shows it when shown. */
    void pictureArrived(long windowId, @Nullable Bitmap picture) {
        for (int i = 0; i < mWindowIds.length; i++) {
            if (mWindowIds[i] == windowId && mPictures[i] != picture) {
                mPictures[i] = picture;
                invalidate();
            }
        }
    }

    /** A place's name, as the Overview reads it. */
    @NonNull
    static String label(@NonNull Context context, @NonNull StackOverviewModel.Row row) {
        if (row.isHome()) return context.getString(R.string.overview_stack_home);
        if (row.waiting) return context.getString(R.string.overview_stack_new_workspace);
        int number = row.place.workspaceNumber();
        return row.name != null
            ? context.getString(R.string.overview_stack_workspace_named, number, row.name)
            : context.getString(R.string.overview_stack_workspace, number);
    }

    /** A window's short title, or its kind's name when it has none. */
    @NonNull
    static String windowLabel(@NonNull Context context, @NonNull StackOverviewModel.Card card) {
        return WindowMenuView.windowName(context, card.name, card.kind);
    }

    /** A face behind the ink when there is no glass: the ink's opposite, mostly opaque. */
    static int scrim(int ink) {
        int r = (ink >> 16) & 0xFF;
        int g = (ink >> 8) & 0xFF;
        int b = ink & 0xFF;
        boolean light = (r * 299 + g * 587 + b * 114) / 1000 > 128;
        return light ? 0xD9202020 : 0xD9F4F4F4;
    }

    /** Opened with no finger: taps go to pills, a touch outside dismisses. */
    void holdOpen() {
        mHeld = true;
    }

    boolean held() {
        return mHeld;
    }

    /** The picked place and window now, for tests: {place, window}. */
    @NonNull
    int[] pick() {
        return new int[] {mPlace, mWindow};
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(@NonNull MotionEvent event) {
        if (event.getActionMasked() != MotionEvent.ACTION_UP) return true;
        ThumbPills.Layout layout = mLayout;
        int place = layout == null ? -1 : layout.placeAt(event.getX(), event.getY());
        int window = layout == null ? -1 : layout.windowAt(event.getX(), event.getY());
        if (place >= 0) mListener.onTap(place, -1);
        else if (window >= 0) mListener.onTap(mPlace, window);
        else mListener.onDismiss();
        return true;
    }

    @Override
    public boolean onInterceptTouchEvent(@NonNull MotionEvent event) {
        // Held open, the screen takes every touch itself so a tap on a pill picks it.
        return mHeld;
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (alpha << 24);
    }
}
