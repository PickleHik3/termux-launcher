package com.termux.app.controlbar;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;

/**
 * The quick reply's card ({@link QuickReply}), over the whole sheets layer so a tap outside the
 * card closes it. The card wears the sheets' glass and clips to its own round outline; its insides
 * are padded and rounded by {@link QuickReplyGeometry}, so nothing is cut at the corners. It shows
 * one conversation (icon, sender, title, the last lines and the reply field), or one quiet line
 * (nothing to reply to, sent), or the ask for notification access. It only applies what it is
 * given; at rest it draws nothing new.
 */
@SuppressLint("ViewConstructor")
final class QuickReplyView extends FrameLayout {

    /** What the view reads from the launcher. */
    interface Style {
        @Nullable Drawable glass(float radiusPx, @NonNull View anchor);

        float cornerRadiusPx();

        int ink();

        /**
         * The ink for the card's text where {@code card} stands: the glass under it is clear, so
         * it follows what shows through. {@link #ink} until told.
         */
        default int inkAt(@NonNull View card) {
            return ink();
        }

        int accent();

        /** Whether a raw screen point is on the in-app keyboard: its touches pass through. */
        boolean onKeyboard(float rawX, float rawY);
    }

    /** What the view tells the controller. */
    interface Listener {
        void onSend(@NonNull String text);

        void onSwipe(@NonNull QuickReplyGesture.Swipe swipe);

        void onDismiss();

    }

    @NonNull private final Style mStyle;
    @NonNull private final Listener mListener;
    private final float mDensity;
    private final float mScale;
    private int mShownLines = QuickReplyPicks.MAX_LINES;
    @NonNull private final Card mCard;
    @NonNull private final LinearLayout mBody;
    @NonNull private final ImageView mIcon;
    @NonNull private final TextView mSender;
    @NonNull private final TextView mTitle;
    @NonNull private final LinearLayout mLines;
    @NonNull private final TextView[] mLineViews = new TextView[QuickReplyPicks.MAX_LINES];
    @NonNull private final LinearLayout mFieldRow;
    @NonNull private final EditText mField;
    @NonNull private final TextView mSend;
    @NonNull private final LinearLayout mNotice;
    @NonNull private final TextView mNoticeText;
    @NonNull private final GradientDrawable mLinesFace = new GradientDrawable();
    @NonNull private final GradientDrawable mFieldFace = new GradientDrawable();
    private float mRadius;
    private float mInnerRadius = -1f;
    private boolean mGlass;
    private int mPad = -1;
    /** The ink the text was last dressed in ({@link #applyInk}). */
    private int mInk;
    /** The card wears the ink's scrim, not glass: it follows the ink. */
    private boolean mScrim;

    QuickReplyView(@NonNull Context context, @NonNull Style style, @NonNull Listener listener) {
        super(context);
        mStyle = style;
        mListener = listener;
        mDensity = context.getResources().getDisplayMetrics().density;
        mScale = Math.max(1f, context.getResources().getConfiguration().fontScale);
        int ink = style.ink();
        mInk = ink;
        int subtle = withAlpha(ink, 0xA6);
        mRadius = Math.max(0f, style.cornerRadiusPx());

        mCard = new Card(context);
        mCard.setClipToOutline(true);
        mCard.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), mRadius);
            }
        });
        addView(mCard, new LayoutParams(0, 0));
        // Once the card stands at its place its text takes the ink that reads there.
        mCard.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> reink());

        mBody = new LinearLayout(context);
        mBody.setOrientation(LinearLayout.VERTICAL);
        mCard.addView(mBody, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        mIcon = new ImageView(context);
        mIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int icon = dp(32);
        header.addView(mIcon, new LinearLayout.LayoutParams(icon, icon));
        LinearLayout names = new LinearLayout(context);
        names.setOrientation(LinearLayout.VERTICAL);
        mSender = line(context, ink, 15f);
        mSender.setTypeface(Typeface.DEFAULT_BOLD);
        mTitle = line(context, subtle, 12f);
        names.addView(mSender);
        names.addView(mTitle);
        LinearLayout.LayoutParams namesLp = new LinearLayout.LayoutParams(0,
            ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        namesLp.setMarginStart(dp(10));
        header.addView(names, namesLp);
        mBody.addView(header, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            sdp(QuickReplyGeometry.HEADER_DP)));

        mLines = new LinearLayout(context);
        mLines.setOrientation(LinearLayout.VERTICAL);
        mLines.setGravity(Gravity.BOTTOM);
        mLinesFace.setColor(withAlpha(ink, 0x0F));
        mLines.setBackground(mLinesFace);
        mLines.setClipToOutline(true);
        for (int i = 0; i < mLineViews.length; i++) {
            mLineViews[i] = line(context, ink, 14f);
            mLines.addView(mLineViews[i], new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, sdp(QuickReplyGeometry.LINE_DP)));
        }
        LinearLayout.LayoutParams linesLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        linesLp.topMargin = dp(QuickReplyGeometry.SPACING_DP);
        linesLp.bottomMargin = dp(QuickReplyGeometry.SPACING_DP);
        mBody.addView(mLines, linesLp);

        mFieldRow = new LinearLayout(context);
        mFieldRow.setOrientation(LinearLayout.HORIZONTAL);
        mFieldRow.setGravity(Gravity.CENTER_VERTICAL);
        mFieldFace.setColor(withAlpha(ink, 0x1A));
        mFieldRow.setBackground(mFieldFace);
        mFieldRow.setClipToOutline(true);
        mField = new EditText(context);
        mField.setSingleLine(true);
        mField.setBackgroundColor(Color.TRANSPARENT);
        mField.setTextColor(ink);
        mField.setHintTextColor(subtle);
        mField.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        mField.setImeOptions(EditorInfo.IME_ACTION_SEND);
        mField.setHint(R.string.notification_card_reply_hint);
        mField.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId != EditorInfo.IME_ACTION_SEND) return false;
            send();
            return true;
        });
        mFieldRow.addView(mField, new LinearLayout.LayoutParams(0,
            ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        mSend = line(context, style.accent(), 14f);
        mSend.setTypeface(Typeface.DEFAULT_BOLD);
        mSend.setGravity(Gravity.CENTER);
        mSend.setText(R.string.notification_card_send);
        mSend.setPadding(dp(14), 0, dp(14), 0);
        mSend.setOnClickListener(v -> send());
        mFieldRow.addView(mSend, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        mField.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) { updateSend(); }
        });
        updateSend();
        mBody.addView(mFieldRow, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            sdp(QuickReplyGeometry.FIELD_DP)));

        mNotice = new LinearLayout(context);
        mNotice.setOrientation(LinearLayout.VERTICAL);
        mNotice.setGravity(Gravity.CENTER);
        mNoticeText = new TextView(context);
        mNoticeText.setTextColor(ink);
        mNoticeText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        mNoticeText.setGravity(Gravity.CENTER);
        mNotice.addView(mNoticeText, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        mCard.addView(mNotice, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        mNotice.setVisibility(GONE);
        setContentDescription(context.getString(R.string.quick_reply));
    }

    @NonNull
    EditText field() {
        return mField;
    }

    @NonNull
    View card() {
        return mCard;
    }

    /** Puts the card at {@code box}; nothing is touched when it already stands there. */
    void place(@NonNull QuickReplyGeometry.Box box) {
        LayoutParams lp = (LayoutParams) mCard.getLayoutParams();
        if (lp.leftMargin != box.left || lp.topMargin != box.top || lp.width != box.width()
                || lp.height != box.height()) {
            lp.leftMargin = box.left;
            lp.topMargin = box.top;
            lp.width = box.width();
            lp.height = box.height();
            mCard.setLayoutParams(lp);
        }
        if (mPad != box.pad) {
            mPad = box.pad;
            mCard.setPadding(box.pad, box.pad, box.pad, box.pad);
            // Sideways only: the area is exactly its lines tall (QuickReplyGeometry).
            int side = Math.max(dp(10), Math.round(box.innerRadius * QuickReplyGeometry.CORNER_CUT));
            mLines.setPadding(side, 0, side, 0);
            mField.setPaddingRelative(Math.max(dp(12), Math.round(box.innerRadius * QuickReplyGeometry.CORNER_CUT)), 0, 0, 0);
        }
        if (mInnerRadius != box.innerRadius) {
            mInnerRadius = box.innerRadius;
            mLinesFace.setCornerRadius(box.innerRadius);
            mFieldFace.setCornerRadius(box.innerRadius);
            mLines.setOutlineProvider(rounded(box.innerRadius));
            mFieldRow.setOutlineProvider(rounded(box.innerRadius));
        }
        mShownLines = Math.min(box.lines, mLineViews.length);
        applyLines();
        if (!mGlass && isAttachedToWindow()) {
            mGlass = true;
            Drawable glass = mStyle.glass(mRadius, mCard);
            mScrim = glass == null;
            if (glass != null) mCard.setBackground(glass);
            else mCard.setBackgroundColor(scrim(mInk));
        }
    }

    /**
     * Asks the ink where the card stands and dresses the text in it when it changed: colours
     * only, so no layout is asked for.
     */
    void reink() {
        if (mCard.getWidth() <= 0 || mCard.getHeight() <= 0) return;
        applyInk(mStyle.inkAt(mCard));
    }

    /** Every colour the ink gives: the lines, the names, the field and its face, the notice. */
    void applyInk(int ink) {
        if (ink == mInk) return;
        mInk = ink;
        int subtle = withAlpha(ink, 0xA6);
        mSender.setTextColor(ink);
        mTitle.setTextColor(subtle);
        mLinesFace.setColor(withAlpha(ink, 0x0F));
        for (TextView line : mLineViews) line.setTextColor(ink);
        mFieldFace.setColor(withAlpha(ink, 0x1A));
        mField.setTextColor(ink);
        mField.setHintTextColor(subtle);
        mNoticeText.setTextColor(ink);
        if (mScrim) mCard.setBackgroundColor(scrim(ink));
    }

    /** The ink the text wears now. */
    int ink() {
        return mInk;
    }

    /** Shows {@code c}, with the app's {@code icon} and {@code label}; the field is emptied. */
    void bind(@NonNull QuickReplyPicks.Conversation c, @Nullable Drawable icon,
              @Nullable CharSequence label) {
        mNotice.setVisibility(GONE);
        mBody.setVisibility(VISIBLE);
        mIcon.setImageDrawable(icon);
        CharSequence sender = !TextUtils.isEmpty(c.sender) ? c.sender : label;
        mSender.setText(sender == null ? "" : sender);
        CharSequence title = !TextUtils.isEmpty(c.title) ? c.title : label;
        if (title != null && sender != null && TextUtils.equals(title, sender)) title = null;
        mTitle.setText(title == null ? "" : title);
        mTitle.setVisibility(TextUtils.isEmpty(title) ? GONE : VISIBLE);
        // The lines fill from the bottom: the newest message sits just above the field.
        int offset = mLineViews.length - c.lines.size();
        for (int i = 0; i < mLineViews.length; i++) {
            int at = i - offset;
            mLineViews[i].setText(at >= 0 && at < c.lines.size() ? c.lines.get(at) : "");
        }
        applyLines();
        mField.setText("");
        if (!TextUtils.isEmpty(sender)) {
            mField.setHint(getContext().getString(R.string.notification_card_reply_to_hint, sender));
        } else {
            mField.setHint(R.string.notification_card_reply_hint);
        }
    }

    /** Shows the newest lines that fit (the last ones), the rest gone. */
    private void applyLines() {
        for (int i = 0; i < mLineViews.length; i++) {
            TextView v = mLineViews[i];
            int want = i >= mLineViews.length - mShownLines && !TextUtils.isEmpty(v.getText()) ? VISIBLE : GONE;
            if (v.getVisibility() != want) v.setVisibility(want);
        }
    }

    /** Shows the conversation again after a quiet line, its typed text kept. */
    void showBody() {
        mNotice.setVisibility(GONE);
        mBody.setVisibility(VISIBLE);
    }

    /** Shows one quiet line in place of a conversation. */
    void notice(int text) {
        mBody.setVisibility(GONE);
        mNotice.setVisibility(VISIBLE);
        mNoticeText.setText(text);
        announceForAccessibility(getContext().getString(text));
    }

    private void send() {
        String text = mField.getText() == null ? "" : mField.getText().toString().trim();
        if (!text.isEmpty()) mListener.onSend(text);
    }

    private void updateSend() {
        boolean any = mField.getText() != null && mField.getText().toString().trim().length() > 0;
        mSend.setEnabled(any);
        mSend.setAlpha(any ? 1f : 0.45f);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        // The keyboard's keys are what the card is typed with: their touches pass through.
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN
                && mStyle.onKeyboard(event.getRawX(), event.getRawY())) {
            return false;
        }
        return super.dispatchTouchEvent(event);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        // Whatever reaches this far landed outside the card: it closes, with no change.
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            mListener.onDismiss();
        }
        return true;
    }

    /** The card: a swipe on it steps conversations or closes; taps go to its insides. */
    private final class Card extends FrameLayout {
        private final float mSlop;
        private float mDownX;
        private float mDownY;
        private boolean mSwiping;

        Card(@NonNull Context context) {
            super(context);
            mSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    mDownX = event.getRawX();
                    mDownY = event.getRawY();
                    mSwiping = false;
                    return false;
                case MotionEvent.ACTION_MOVE:
                    if (QuickReplyGesture.moved(event.getRawX() - mDownX, event.getRawY() - mDownY, mSlop)) {
                        mSwiping = true;
                        return true;
                    }
                    return false;
                default:
                    return false;
            }
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override
        public boolean onTouchEvent(MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    mDownX = event.getRawX();
                    mDownY = event.getRawY();
                    mSwiping = false;
                    return true;
                case MotionEvent.ACTION_UP: {
                    QuickReplyGesture.Swipe swipe = QuickReplyGesture.swipe(
                        event.getRawX() - mDownX, event.getRawY() - mDownY, mDensity);
                    mSwiping = false;
                    if (swipe != QuickReplyGesture.Swipe.NONE) mListener.onSwipe(swipe);
                    return true;
                }
                case MotionEvent.ACTION_CANCEL:
                    mSwiping = false;
                    return true;
                default:
                    return true;
            }
        }
    }

    @NonNull
    private TextView line(@NonNull Context context, int color, float sp) {
        TextView v = new TextView(context);
        v.setTextColor(color);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        v.setSingleLine(true);
        v.setEllipsize(TextUtils.TruncateAt.END);
        v.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        return v;
    }

    @NonNull
    private static ViewOutlineProvider rounded(final float radius) {
        return new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
            }
        };
    }

    /** A height that grows with the font scale, as {@link QuickReplyGeometry} counts it. */
    private int sdp(float value) {
        return Math.round(value * mDensity * mScale);
    }

    private int dp(float value) {
        return Math.round(value * mDensity);
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (alpha << 24);
    }

    /** A face behind the ink when there is no glass: the ink's opposite, mostly opaque. */
    static int scrim(int ink) {
        int r = (ink >> 16) & 0xFF;
        int g = (ink >> 8) & 0xFF;
        int b = ink & 0xFF;
        boolean light = (r * 299 + g * 587 + b * 114) / 1000 > 128;
        return light ? 0xD9202020 : 0xD9F4F4F4;
    }
}
