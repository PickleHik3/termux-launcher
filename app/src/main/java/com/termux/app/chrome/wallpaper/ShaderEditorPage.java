package com.termux.app.chrome.wallpaper;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.CompoundButton;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.textfield.TextInputEditText;
import com.termux.R;
import com.termux.ai.TaiDepth;
import com.google.android.material.slider.LabelFormatter;
import com.google.android.material.slider.Slider;
import com.termux.app.chrome.scene.ShaderErrors;
import com.termux.app.chrome.scene.ShaderKnobs;
import com.termux.app.chrome.scene.ShaderLook;
import com.termux.app.chrome.scene.ShaderParams;
import com.termux.app.chrome.scene.ShaderSafety;
import com.termux.app.chrome.scene.ShaderStore;

import java.io.File;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The shader editor, top to bottom: name, the knobs (Quality, Frame rate), the Photo row and the
 * Depth area, in the photo flow Send to AI ({@link PhotoShaderNotification}), Apply, Back to photo while a motion is in use,
 * Delete, and last the shader itself: a monospace code box that scrolls sideways, Paste and Import
 * file, the error strip. The page edits a draft; the host checks, saves and applies it
 * ({@link Actions#onApply}). Nothing is written until Apply; Send to AI only writes the settings
 * the notification needs into the shader's folder, which lists no shader until a source is saved.
 */
public final class ShaderEditorPage {

    /** The shader as the page has it now. */
    public static final class Draft {
        /** The folder name: the shader's own, or a fresh one for a new shader. */
        @NonNull public final String id;
        @NonNull public final String name;
        @NonNull public final String source;
        @NonNull public final ShaderSafety.Quality quality;
        public final int rateHz;
        /** The iChannel0 file name inside the shader's folder, or null. */
        @Nullable public final String texture;
        /** The texture the shader was saved with, to remove when it changed. */
        @Nullable public final String savedTexture;
        /** The iChannel1 (depth) file name inside the shader's folder, or null. */
        @Nullable public final String depth;
        /** The depth the shader was saved with, to remove when it changed. */
        @Nullable public final String savedDepth;
        public final boolean isNew;
        /** Opened from a bundled example: Apply saves a copy under {@link #id}, a fresh one. */
        public final boolean isExample;
        /** Keep moving (ADR 0066): carried from the saved settings so an edit keeps it. */
        public final boolean keepMoving;
        /** Speed, Intensity, Colours and the own knobs' values. */
        @NonNull public final ShaderKnobs knobs;
        /** Whose work it is, carried as {@link #keepMoving} is. */
        @NonNull public final ShaderStore.About about;

        Draft(@NonNull String id, @NonNull String name, @NonNull String source,
              @NonNull ShaderSafety.Quality quality, int rateHz, @Nullable String texture,
              @Nullable String savedTexture, @Nullable String depth, @Nullable String savedDepth,
              boolean isNew, boolean isExample, boolean keepMoving, @NonNull ShaderKnobs knobs) {
            this(id, name, source, quality, rateHz, texture, savedTexture, depth, savedDepth, isNew, isExample,
                keepMoving, knobs, ShaderStore.About.NONE);
        }

        Draft(@NonNull String id, @NonNull String name, @NonNull String source,
              @NonNull ShaderSafety.Quality quality, int rateHz, @Nullable String texture,
              @Nullable String savedTexture, @Nullable String depth, @Nullable String savedDepth,
              boolean isNew, boolean isExample, boolean keepMoving, @NonNull ShaderKnobs knobs,
              @NonNull ShaderStore.About about) {
            this.about = about;
            this.keepMoving = keepMoving;
            this.knobs = knobs;
            this.isExample = isExample;
            this.id = id;
            this.name = name;
            this.source = source;
            this.quality = quality;
            this.rateHz = rateHz;
            this.texture = texture;
            this.savedTexture = savedTexture;
            this.depth = depth;
            this.savedDepth = savedDepth;
            this.isNew = isNew;
        }

        /** The same draft under another name. */
        @NonNull
        Draft withName(@NonNull String other) {
            return new Draft(id, other, source, quality, rateHz, texture, savedTexture, depth, savedDepth, isNew,
                isExample, keepMoving, knobs, about);
        }

        /** The settings to save or share it with. */
        @NonNull
        ShaderStore.Meta meta() {
            return new ShaderStore.Meta(name, quality, rateHz, texture, depth, keepMoving, knobs, about);
        }
    }

    /** What the page asks of its host; on the main thread. */
    public interface Actions {
        /** Apply, with the draft as it is now. */
        void onApply(@NonNull Draft draft);

        void onBackToPhoto();

        /** Also set as phone wallpaper was switched (terminal-app mode). */
        void onAlsoPhone(boolean on);

        /** Import file. */
        void onImport();

        /** Choose image for the Photo (the texture). */
        void onPickTexture(@NonNull String id);

        /** Choose image for the Depth. */
        void onPickDepth(@NonNull String id);

        /**
         * The draft is about to write a picture of its own, maybe over the saved one: {@code then} runs once the saved
         * one is safe, with false when it cannot be.
         */
        default void beforePicture(@NonNull String id, @NonNull java.util.function.Consumer<Boolean> then) {
            then.accept(true);
        }

        /** An image the draft no longer uses and never saved: delete the file. */
        void onDropFile(@NonNull String id, @NonNull String name);

        /** Delete, confirmed where it {@link #deletesForGood}. */
        void onDelete(@NonNull String id);

        /** Whether Delete asks first: no Undo brings the shader back. */
        default boolean deletesForGood() {
            return true;
        }

        /** Share, with the draft as it is now, as a file another phone can add. */
        default void onShare(@NonNull Draft draft) {}

        /** Send to AI, with the draft as it is now (it has a photo). */
        default void onSendToAi(@NonNull Draft draft) {}

        /** A dialog's field is about to raise the system keyboard (the Colours field). */
        default void onSystemImeRequested() {}

        /** That dialog went: the system keyboard is let go. */
        default void onSystemImeReleased() {}
    }

    private final Context mContext;
    private final Actions mActions;
    private final View mRoot;
    private final ScrollView mScroll;
    private final View mContent;
    private final View mCopyGroup;
    private final MaterialButton mCopy;
    private final TextView mSendNote;
    private final View mCodeHeading;
    private final TextInputEditText mName;
    private final TextInputEditText mCode;
    private final TextView mErrors;
    private final TextView mTooHeavy;
    private final TextView mDescription;
    private final MaterialButtonToggleGroup mQuality;
    private final MaterialButtonToggleGroup mRate;
    private final ImageRowView mPhotoRow;
    private final ImageRowView mDepthRow;
    private final View mAlsoRow;
    private final View mKeepMovingRow;
    private final MaterialSwitch mKeepMovingSwitch;
    private final View mSpeedRow;
    private final Slider mSpeed;
    private final View mIntensityRow;
    private final Slider mIntensity;
    private final View mColorsRow;
    private final TextView mColorsSummary;
    private final View[] mSwatches = new View[3];
    private final View[] mParamRows = new View[ShaderParams.MAX];
    private final Slider[] mParamSliders = new Slider[ShaderParams.MAX];
    private final MaterialSwitch mAlso;
    private final View mProgress;
    private final MaterialButton mApply;
    private final MaterialButton mBack;
    private final MaterialButton mDelete;
    private final MaterialButton mShare;
    private final MaterialButton mPaste;
    private final MaterialButton mImport;

    @NonNull private String mId = "";
    private boolean mIsNew = true;
    /** The open text is a bundled example: nothing of it is saved until Apply, as a copy. */
    private boolean mIsExample;
    @NonNull private ShaderSafety.Quality mQualityValue = ShaderSafety.Quality.HALF;
    private int mRateValue = 30;
    /** Keep moving, as its switch shows: opened from the saved shader, carried into the draft. */
    private boolean mKeepMoving;
    /** Speed, Intensity, Colours and the own knobs, as the rows show them. */
    @NonNull private ShaderKnobs mKnobs = ShaderKnobs.DEFAULT;
    @NonNull private ShaderStore.About mAbout = ShaderStore.About.NONE;
    /** The own knobs the open text declares, as their rows show them. */
    @NonNull private List<ShaderParams.Param> mParams = java.util.Collections.emptyList();
    /** Re-reads which knob rows apply, a moment after the text stops changing. */
    private final Runnable mReadKnobs = this::showKnobs;
    @Nullable private String mTexture;
    @Nullable private String mSavedTexture;
    @Nullable private String mDepth;
    @Nullable private String mSavedDepth;
    /** A depth picked by hand is kept across a photo change and then may not match it (not stored). */
    private boolean mDepthMayNotMatch;
    private ImageRowLogic.Run mRun = ImageRowLogic.Run.IDLE;
    private int mRunPercent;
    private boolean mDepthFailed;
    @Nullable private TaiDepth.Handle mHandle;
    /** Moves when a run or a model check is cancelled, so their late callbacks are dropped. */
    private int mRunToken;
    @Nullable private android.app.Dialog mDialog;
    private boolean mReleased;
    /** What is saved for the open shader, and whether it is the one in use, for {@link #updateApply}. */
    @Nullable private String mSavedSource;
    @Nullable private ShaderStore.Meta mSavedMeta;
    private boolean mInUse;
    /** The page is working: Apply waits whatever the draft says. */
    private boolean mBusy;
    /** Knobs are being set from code: their listeners stay quiet. */
    private boolean mBinding;
    /** A new shader from a photo: Send to AI shows once a photo is chosen. */
    private boolean mPhotoFlow;
    /** The draft as {@link #show} bound it: what {@link #hasUnsavedEdits} compares against. */
    @Nullable private Draft mShown;

    public ShaderEditorPage(@NonNull Context context, boolean launcherIsHomeApp, @NonNull Actions actions) {
        mContext = context;
        mActions = actions;
        mRoot = LayoutInflater.from(context).inflate(R.layout.shader_editor_page, null, false);
        mScroll = mRoot.findViewById(R.id.shader_editor_scroll);
        mContent = mRoot.findViewById(R.id.shader_editor_content);
        mCopyGroup = mRoot.findViewById(R.id.shader_photo_flow_copy);
        mCopy = mRoot.findViewById(R.id.shader_photo_flow_copy_button);
        mSendNote = mRoot.findViewById(R.id.shader_photo_flow_note);
        mCodeHeading = mRoot.findViewById(R.id.shader_code_heading);
        mName = mRoot.findViewById(R.id.shader_name);
        mCode = mRoot.findViewById(R.id.shader_code);
        mErrors = mRoot.findViewById(R.id.shader_errors);
        mTooHeavy = mRoot.findViewById(R.id.shader_too_heavy);
        mPhotoRow = new ImageRowView(context, mRoot.findViewById(R.id.shader_photo_row), this::onPhotoAction);
        mDepthRow = new ImageRowView(context, mRoot.findViewById(R.id.shader_depth_row), this::onDepthAction);
        mAlsoRow = mRoot.findViewById(R.id.live_also_row);
        mKeepMovingRow = mRoot.findViewById(R.id.shader_keep_moving_row);
        mKeepMovingSwitch = mRoot.findViewById(R.id.shader_keep_moving_switch);
        mSpeedRow = mRoot.findViewById(R.id.shader_knob_speed);
        mSpeed = slider(mSpeedRow, context.getString(R.string.shader_knob_speed), ShaderKnobs.SPEED_MIN,
            ShaderKnobs.SPEED_MAX, SPEED_STEP);
        mSpeed.setValue(ShaderKnobs.SPEED_DEFAULT);
        mIntensityRow = mRoot.findViewById(R.id.shader_knob_intensity);
        mIntensity = slider(mIntensityRow, context.getString(R.string.shader_knob_intensity), 0f, 1f, INTENSITY_STEP);
        mIntensity.setValue(ShaderKnobs.INTENSITY_DEFAULT);
        mColorsRow = mRoot.findViewById(R.id.shader_knob_colors);
        mColorsSummary = mColorsRow.findViewById(R.id.shader_colors_summary);
        mSwatches[0] = mColorsRow.findViewById(R.id.shader_color0);
        mSwatches[1] = mColorsRow.findViewById(R.id.shader_color1);
        mSwatches[2] = mColorsRow.findViewById(R.id.shader_color2);
        mParamRows[0] = mRoot.findViewById(R.id.shader_knob_param0);
        mParamRows[1] = mRoot.findViewById(R.id.shader_knob_param1);
        for (int i = 0; i < ShaderParams.MAX; i++) mParamSliders[i] = slider(mParamRows[i], "", 0f, 1f, 0f);
        mAlso = mRoot.findViewById(R.id.live_also_switch);
        mDescription = mRoot.findViewById(R.id.shader_description);
        mProgress = mRoot.findViewById(R.id.shader_progress);
        mApply = mRoot.findViewById(R.id.shader_apply);
        mBack = mRoot.findViewById(R.id.live_back_to_photo);
        mDelete = mRoot.findViewById(R.id.shader_delete);
        mShare = mRoot.findViewById(R.id.shader_share);
        mPaste = mRoot.findViewById(R.id.shader_paste);
        mImport = mRoot.findViewById(R.id.shader_import);

        mCode.setHorizontallyScrolling(true);
        android.text.TextWatcher watcher = new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}

            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}

            @Override public void afterTextChanged(android.text.Editable s) {
                if (!mBinding) updateApply();
            }
        };
        mCode.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}

            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}

            @Override public void afterTextChanged(android.text.Editable s) {
                if (mBinding) return;
                mRoot.removeCallbacks(mReadKnobs);
                mRoot.postDelayed(mReadKnobs, KNOBS_READ_DELAY_MS);
            }
        });
        mCode.addTextChangedListener(watcher);
        mName.addTextChangedListener(watcher);

        View qualityRow = mRoot.findViewById(R.id.shader_knob_quality);
        ((TextView) qualityRow.findViewById(android.R.id.title)).setText(R.string.shader_knob_quality);
        qualityRow.findViewById(android.R.id.summary).setVisibility(View.GONE);
        mQuality = qualityRow.findViewById(R.id.segmented_pill_track);
        MaterialButton qFull = qualityRow.findViewById(R.id.segmented_pill_default);
        MaterialButton qHalf = qualityRow.findViewById(R.id.segmented_pill_capsule);
        MaterialButton qQuarter = qualityRow.findViewById(R.id.segmented_pill_third);
        qFull.setText(R.string.shader_quality_full);
        qHalf.setText(R.string.shader_quality_half);
        qQuarter.setText(R.string.shader_quality_quarter);
        qQuarter.setVisibility(View.VISIBLE);
        qFull.setTag(ShaderSafety.Quality.FULL);
        qHalf.setTag(ShaderSafety.Quality.HALF);
        qQuarter.setTag(ShaderSafety.Quality.QUARTER);
        mQuality.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (mBinding || !isChecked) return;
            View b = group.findViewById(checkedId);
            if (b != null && b.getTag() instanceof ShaderSafety.Quality) {
                mQualityValue = (ShaderSafety.Quality) b.getTag();
                updateApply();
            }
        });

        View rateRow = mRoot.findViewById(R.id.shader_knob_rate);
        ((TextView) rateRow.findViewById(android.R.id.title)).setText(R.string.live_knob_frame_rate);
        rateRow.findViewById(android.R.id.summary).setVisibility(View.GONE);
        mRate = rateRow.findViewById(R.id.segmented_pill_track);
        MaterialButton b15 = rateRow.findViewById(R.id.segmented_pill_default);
        MaterialButton b30 = rateRow.findViewById(R.id.segmented_pill_capsule);
        MaterialButton b60 = rateRow.findViewById(R.id.segmented_pill_third);
        MaterialButton bStill = rateRow.findViewById(R.id.segmented_pill_fourth);
        b15.setText(R.string.live_rate_still);
        b30.setText(R.string.live_rate_15);
        b60.setText(R.string.live_rate_30);
        bStill.setText(R.string.live_rate_60);
        b60.setVisibility(View.VISIBLE);
        bStill.setVisibility(View.VISIBLE);
        for (MaterialButton rb : new MaterialButton[] {b15, b30, b60, bStill}) {
            rb.setMinWidth(0);
            rb.setSingleLine(true);
            rb.setEllipsize(android.text.TextUtils.TruncateAt.END);
        }
        b15.setTag(0);
        b30.setTag(15);
        b60.setTag(30);
        bStill.setTag(60);
        mRate.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (mBinding || !isChecked) return;
            View b = group.findViewById(checkedId);
            if (b != null && b.getTag() instanceof Integer) {
                mRateValue = (Integer) b.getTag();
                showKeepMoving();
                showKnobs();
                updateApply();
            }
        });

        mCopy.setOnClickListener(v -> mActions.onSendToAi(draft()));
        mPaste.setOnClickListener(v -> paste());
        mImport.setOnClickListener(v -> mActions.onImport());
        mApply.setOnClickListener(v -> apply());
        mBack.setOnClickListener(v -> mActions.onBackToPhoto());
        mDelete.setOnClickListener(v -> confirmDelete());
        mShare.setOnClickListener(v -> mActions.onShare(draft()));

        mKeepMovingSwitch.setOnCheckedChangeListener((CompoundButton button, boolean on) -> {
            if (mBinding) return;
            mKeepMoving = on;
            updateApply();
        });
        ((TextView) mRoot.findViewById(R.id.shader_keep_moving_title)).setLabelFor(R.id.shader_keep_moving_switch);
        mKeepMovingRow.setOnClickListener(v -> mKeepMovingSwitch.toggle());

        mSpeed.addOnChangeListener((s, v, fromUser) -> {
            if (mBinding || !fromUser) return;
            mKnobs = mKnobs.withSpeed(v);
            showKnobValues();
            updateApply();
        });
        mIntensity.addOnChangeListener((s, v, fromUser) -> {
            if (mBinding || !fromUser) return;
            mKnobs = mKnobs.withIntensity(v);
            showKnobValues();
            updateApply();
        });
        for (int i = 0; i < ShaderParams.MAX; i++) {
            final int index = i;
            mParamSliders[i].addOnChangeListener((s, v, fromUser) -> {
                if (mBinding || !fromUser || index >= mParams.size()) return;
                mKnobs = mKnobs.withParam(mParams.get(index).name, v);
                showKnobValues();
                updateApply();
            });
        }
        for (int i = 0; i < mSwatches.length; i++) {
            final int index = i;
            mSwatches[i].setOnClickListener(v -> editColor(index));
        }

        mAlso.setOnCheckedChangeListener((CompoundButton button, boolean on) -> {
            if (mBinding) return;
            mActions.onAlsoPhone(on);
        });
        ((TextView) mRoot.findViewById(R.id.live_also_title)).setLabelFor(R.id.live_also_switch);
        mAlsoRow.setVisibility(LiveSceneLogic.showsAlsoPhone(launcherIsHomeApp) ? View.VISIBLE : View.GONE);
        mAlsoRow.setOnClickListener(v -> mAlso.toggle());
    }

    @NonNull
    public View root() {
        return mRoot;
    }

    /**
     * Opens a shader. {@code id} null is a new one (a fresh id, the defaults, an empty box);
     * otherwise its saved text and knobs.
     *
     * @param meta   the saved settings (ignored for a new shader)
     * @param source the saved text (ignored for a new shader)
     */
    public void show(@Nullable String id, @Nullable ShaderStore.Meta meta, @Nullable String source,
                     boolean motionInUse, boolean alsoPhone, @Nullable String heldReason, boolean inUse) {
        show(id, meta, source, false, motionInUse, alsoPhone, heldReason, inUse);
    }

    /**
     * Opens a bundled example: its name, text and knobs, as a new shader (a fresh id) that is
     * read-only until Apply saves it as a copy. No Delete, and the note says so.
     */
    public void showExample(@NonNull ShaderStore.Meta meta, @NonNull String source,
                            boolean motionInUse, boolean alsoPhone, @Nullable String heldReason) {
        show(null, meta, source, true, motionInUse, alsoPhone, heldReason, false);
    }

    private void show(@Nullable String id, @Nullable ShaderStore.Meta meta, @Nullable String source,
                      boolean example, boolean motionInUse, boolean alsoPhone, @Nullable String heldReason,
                      boolean inUse) {
        mBinding = true;
        try {
            mIsNew = id == null;
            mIsExample = example;
            mId = id == null ? ShaderStore.newId() : id;
            ShaderStore.Meta m = meta == null || (mIsNew && !example)
                ? ShaderStore.Meta.defaults(mContext.getString(R.string.shader_default_name)) : meta;
            mName.setText(mIsNew && !example ? "" : m.name);
            mCode.setText((mIsNew && !example) || source == null ? "" : source);
            mDescription.setText(example ? R.string.shader_example_note : R.string.shader_description);
            mQualityValue = m.quality;
            mRateValue = m.rateHz;
            mKeepMoving = m.keepMoving;
            mKnobs = m.knobs;
            mAbout = m.about;
            cancelRun();
            mTexture = example ? null : m.texture;
            mSavedTexture = mIsNew ? null : m.texture;
            mDepth = example ? null : m.depth;
            mSavedDepth = mIsNew ? null : m.depth;
            mDepthMayNotMatch = false;
            mDepthFailed = false;
            mSavedMeta = mIsNew ? null : meta;
            mSavedSource = mIsNew ? null : source;
            mInUse = inUse;
            checkByTag(mQuality, mQualityValue);
            checkByTag(mRate, Integer.valueOf(mRateValue));
            mKeepMovingSwitch.setChecked(mKeepMoving);
            showKeepMoving();
            mRoot.removeCallbacks(mReadKnobs);
            showKnobs();
            bindImages();
            showErrors(null);
            mAlso.setChecked(alsoPhone);
            mBack.setVisibility(motionInUse ? View.VISIBLE : View.GONE);
            mDelete.setVisibility(mIsNew ? View.GONE : View.VISIBLE);
            mShare.setVisibility(mIsNew ? View.GONE : View.VISIBLE);
            setPhotoFlow(false);
            mScroll.scrollTo(0, 0);
        } finally {
            mBinding = false;
        }
        setHeldReason(heldReason);
        setBusy(false);
        mShown = draft();
    }

    /** Whether the person changed anything since the shader opened: leaving would lose it. */
    boolean hasUnsavedEdits() {
        Draft shown = mShown;
        return shown != null && ShaderEditorLogic.edited(shown, draft());
    }

    /**
     * The photo flow: Send to AI under the Photo and Depth rows once a photo is chosen, and the
     * heading over the shader. Off for every shader opened by {@link #show}; the host turns it on
     * for a new shader from a photo. The note under Send to AI goes.
     */
    void setPhotoFlow(boolean on) {
        mPhotoFlow = on;
        showSendNote(0);
        updateSend();
        int want = on ? View.VISIBLE : View.GONE;
        if (mCodeHeading.getVisibility() != want) mCodeHeading.setVisibility(want);
    }

    /** Send to AI shows only when it can be used: in the photo flow, with a photo. */
    private void updateSend() {
        int want = PhotoShaderHandoff.sendShows(mPhotoFlow, mTexture) ? View.VISIBLE : View.GONE;
        if (mCopyGroup.getVisibility() != want) mCopyGroup.setVisibility(want);
    }

    /** One line under Send to AI ({@code text} 0 hides it). */
    void showSendNote(int text) {
        int want = text == 0 ? View.GONE : View.VISIBLE;
        if (text != 0) mSendNote.setText(text);
        if (mSendNote.getVisibility() != want) mSendNote.setVisibility(want);
    }

    /** Puts the AI prompt on the clipboard, for a shader with or without a depth image; false when it could not. */
    boolean copyPrompt(boolean depth) {
        String text = PhotoShaderPrompt.read(mContext, depth);
        ClipboardManager cm = (ClipboardManager) mContext.getSystemService(Context.CLIPBOARD_SERVICE);
        if (text == null || cm == null) return false;
        try {
            cm.setPrimaryClip(ClipData.newPlainText(mContext.getString(R.string.photo_shader_title), text));
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * A system picker is about to open: no text field keeps focus, so none takes it back (and
     * scrolls the page to itself) when the picker returns.
     */
    private void releaseFocus() {
        if (mName.hasFocus()) mName.clearFocus();
        if (mCode.hasFocus()) mCode.clearFocus();
        if (!mContent.hasFocus()) mContent.requestFocus();
    }

    private static void checkByTag(@NonNull MaterialButtonToggleGroup group, @NonNull Object tag) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View b = group.getChildAt(i);
            if (tag.equals(b.getTag())) {
                group.check(b.getId());
                return;
            }
        }
    }

    /** The draft as the page has it now. */
    @NonNull
    public Draft draft() {
        String name = ShaderEditorLogic.nameOrDefault(textOf(mName), mContext.getString(R.string.shader_default_name));
        return new Draft(mId, name, textOf(mCode), mQualityValue, mRateValue, mTexture, mSavedTexture, mDepth,
            mSavedDepth, mIsNew, mIsExample, mKeepMoving, mKnobs, mAbout);
    }

    @NonNull
    public String id() {
        return mId;
    }

    public boolean isNew() {
        return mIsNew;
    }

    /** Whether the shader's folder holds a texture picked on this page and not saved yet. */
    @Nullable
    public String unsavedTexture() {
        return mTexture != null && !mTexture.equals(mSavedTexture) ? mTexture : null;
    }

    /** The depth picked on this page and not saved yet. */
    @Nullable
    public String unsavedDepth() {
        return mDepth != null && !mDepth.equals(mSavedDepth) ? mDepth : null;
    }

    /** The code box takes {@code text} whole (an imported file). */
    public void setSource(@NonNull String text) {
        mCode.setText(text);
        showErrors(null);
        updateApply();
    }

    /** The photo the draft uses; null for none. A depth made from the old photo goes, a picked one stays. */
    public void setTexture(@Nullable String name) {
        cancelRun();
        mTexture = name;
        mPhotoRow.clearThumb();
        String kept = ShaderEditorLogic.depthAfterPhotoChange(mDepth);
        if (!Objects.equals(kept, mDepth)) {
            dropIfUnsaved(mDepth, mSavedDepth);
            mDepth = kept;
            mDepthRow.clearThumb();
        }
        mDepthMayNotMatch = mDepth != null;
        mDepthFailed = false;
        bindImages();
        updateApply();
        updateSend();
    }

    /** The depth image the draft uses; null for none. */
    public void setDepth(@Nullable String name) {
        cancelRun();
        if (!Objects.equals(name, mDepth)) dropIfUnsaved(mDepth, mSavedDepth);
        mDepth = name;
        mDepthMayNotMatch = false;
        mDepthFailed = false;
        mDepthRow.clearThumb();
        bindImages();
        updateApply();
    }

    private void dropIfUnsaved(@Nullable String name, @Nullable String savedName) {
        String drop = ShaderEditorLogic.unsavedFileToDrop(name, savedName);
        if (drop != null) mActions.onDropFile(mId, drop);
    }

    private void onPhotoAction(@NonNull ImageRowLogic.Action action) {
        if (action == ImageRowLogic.Action.REMOVE) setTexture(null);
        else if (action == ImageRowLogic.Action.CHOOSE || action == ImageRowLogic.Action.CHANGE) {
            releaseFocus();
            mActions.onPickTexture(mId);
        }
    }

    private void onDepthAction(@NonNull ImageRowLogic.Action action) {
        switch (action) {
            case REMOVE: setDepth(null); break;
            case CHOOSE:
            case CHOOSE_DEPTH:
            case CHANGE:
                releaseFocus();
                mActions.onPickDepth(mId);
                break;
            case MAKE:
            case GENERATE_DEPTH:
            case TRY_AGAIN: startMake(); break;
            case CANCEL:
                cancelRun();
                bindImages();
                updateApply();
                break;
            default: break;
        }
    }

    // --- Generate depth ---

    private static final ExecutorService CHECK = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "ShaderDepthCheck");
        t.setDaemon(true);
        return t;
    });

    /** Generate: starts at once when the model is on the phone, else asks about the download first. */
    private void startMake() {
        if (mTexture == null || mRun != ImageRowLogic.Run.IDLE || mReleased) return;
        mDepthFailed = false;
        final int token = ++mRunToken;
        final Context app = mContext.getApplicationContext();
        CHECK.execute(() -> {
            final boolean ready = TaiDepth.modelReady(app);
            final long bytes = ready ? 0L : TaiDepth.downloadBytes(app);
            mRoot.post(() -> {
                if (token != mRunToken || mReleased) return;
                if (ready) beginRun();
                else confirmDownload(bytes);
            });
        });
    }

    private void confirmDownload(long bytes) {
        final int token = mRunToken;
        mDialog = new MaterialAlertDialogBuilder(mContext)
            .setTitle(R.string.shader_depth_confirm_title)
            .setMessage(mContext.getString(R.string.shader_depth_confirm_body, ImageRowLogic.formatSize(bytes)))
            .setNegativeButton(R.string.shader_depth_cancel, null)
            .setPositiveButton(R.string.shader_depth_confirm_download, (d, w) -> {
                if (token == mRunToken && !mReleased) beginRun();
            })
            .setOnDismissListener(d -> mDialog = null)
            .show();
    }

    private void beginRun() {
        if (mTexture == null) return;
        final int token = ++mRunToken;
        mRun = ImageRowLogic.Run.MAKING;
        mRunPercent = 0;
        bindImages();
        updateApply();
        mActions.beforePicture(mId, safe -> {
            if (token != mRunToken || mReleased) return;
            if (safe) makeDepth(token);
            else depthFailed();
        });
    }

    private void makeDepth(int token) {
        final Context app = mContext.getApplicationContext();
        final File dir = ShaderStore.shaderDir(app, mId);
        mHandle = TaiDepth.start(app, new File(dir, mTexture), new File(dir, ShaderStore.MADE_DEPTH_FILE),
            new TaiDepth.Listener() {
                @Override public void onDownloading(int percent) {
                    if (token != mRunToken) return;
                    mRun = ImageRowLogic.Run.DOWNLOADING;
                    mRunPercent = percent;
                    bindImages();
                }

                @Override public void onMaking(int percent) {
                    if (token != mRunToken) return;
                    mRun = ImageRowLogic.Run.MAKING;
                    mRunPercent = percent;
                    bindImages();
                }

                @Override public void onDone(@NonNull File out) {
                    if (token != mRunToken) return;
                    endRun();
                    dropIfUnsaved(mDepth, mSavedDepth);
                    mDepth = ShaderStore.MADE_DEPTH_FILE;
                    mDepthMayNotMatch = false;
                    mDepthRow.clearThumb();
                    bindImages();
                    updateApply();
                }

                @Override public void onFailed(@NonNull String code) {
                    if (token == mRunToken) depthFailed();
                }
            });
    }

    private void depthFailed() {
        endRun();
        mDepthFailed = true;
        bindImages();
        updateApply();
    }

    private void endRun() {
        mRun = ImageRowLogic.Run.IDLE;
        mHandle = null;
    }

    /** Stops a running or pending depth run, and a download question, without a failure. */
    private void cancelRun() {
        mRunToken++;
        TaiDepth.Handle h = mHandle;
        if (h != null) h.cancel();
        endRun();
        android.app.Dialog dialog = mDialog;
        mDialog = null;
        if (dialog != null) dialog.dismiss();
    }

    /** The editor went away (Back, Apply, discard): the run stops and the thumbnails are let go. */
    void onClosed() {
        cancelRun();
        mPhotoRow.clearThumb();
        mDepthRow.clearThumb();
    }

    /** The host is released: as {@link #onClosed}, for good. */
    void release() {
        mReleased = true;
        mRoot.removeCallbacks(mReadKnobs);
        onClosed();
    }

    /** Shows up to three errors on the strip; none hides it. */
    public void showErrors(@Nullable List<ShaderErrors.Error> errors) {
        showErrorText(ShaderEditorLogic.errorText(errors));
    }

    public void showErrorText(@NonNull String text) {
        mErrors.setText(text);
        boolean any = !text.isEmpty();
        mErrors.setVisibility(any ? View.VISIBLE : View.GONE);
        if (any) mErrors.post(() -> mScroll.smoothScrollTo(0, Math.max(0, mErrors.getTop() - mScroll.getHeight() / 3)));
    }

    /** "Too heavy at this quality" above the knobs while the running shader holds at its still. */
    public void setHeldReason(@Nullable String reason) {
        mTooHeavy.setVisibility(ShaderEditorLogic.showsTooHeavy(reason) ? View.VISIBLE : View.GONE);
    }

    /** Shows or hides Back to photo and keeps the page otherwise as it is, for after an apply. */
    public void setBackToPhotoVisible(boolean visible) {
        mBack.setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    /** Working: the buttons wait and the bar shows. */
    public void setBusy(boolean busy) {
        mProgress.setVisibility(busy ? View.VISIBLE : View.INVISIBLE);
        mBusy = busy;
        updateApply();
        mBack.setEnabled(!busy);
        mDelete.setEnabled(!busy);
        mShare.setEnabled(!busy);
        mAlso.setEnabled(!busy);
        mPaste.setEnabled(!busy);
        mImport.setEnabled(!busy);
    }

    private static final float SPEED_STEP = 0.25f;
    private static final float INTENSITY_STEP = 0.05f;
    private static final long KNOBS_READ_DELAY_MS = 300L;

    /** A slider row's title and its slider, set to its range; the row's own summary is not used. */
    @NonNull
    private static Slider slider(@NonNull View row, @NonNull String title, float from, float to, float step) {
        ((TextView) row.findViewById(android.R.id.title)).setText(title);
        row.findViewById(android.R.id.summary).setVisibility(View.GONE);
        Slider slider = row.findViewById(R.id.seekbar);
        slider.setLabelBehavior(LabelFormatter.LABEL_GONE);
        slider.setValueFrom(from);
        slider.setValueTo(to);
        slider.setStepSize(step);
        slider.setValue(from);
        slider.setContentDescription(title);
        return slider;
    }

    /** {@code v} on the slider's grid from {@code from}, inside {@code from..to}. */
    private static float onGrid(float v, float from, float to, float step) {
        float snapped = step > 0f ? from + Math.round((v - from) / step) * step : v;
        return Math.max(from, Math.min(to, snapped));
    }

    /** Which knob rows apply to the text and rate as they are now, with the values they hold. */
    private void showKnobs() {
        if (mReleased) return;
        ShaderEditorLogic.KnobRows rows = ShaderEditorLogic.knobRows(textOf(mCode), mRateValue);
        mParams = rows.params;
        boolean binding = mBinding;
        mBinding = true;
        try {
            mSpeedRow.setVisibility(rows.speed ? View.VISIBLE : View.GONE);
            mSpeed.setValue(onGrid(mKnobs.speed, ShaderKnobs.SPEED_MIN, ShaderKnobs.SPEED_MAX, SPEED_STEP));
            mIntensityRow.setVisibility(rows.intensity ? View.VISIBLE : View.GONE);
            mIntensity.setValue(onGrid(mKnobs.intensity, 0f, 1f, INTENSITY_STEP));
            mColorsRow.setVisibility(rows.colors ? View.VISIBLE : View.GONE);
            for (int i = 0; i < ShaderParams.MAX; i++) {
                ShaderParams.Param p = i < mParams.size() ? mParams.get(i) : null;
                mParamRows[i].setVisibility(p == null ? View.GONE : View.VISIBLE);
                if (p == null) continue;
                ((TextView) mParamRows[i].findViewById(android.R.id.title)).setText(p.label);
                Slider s = mParamSliders[i];
                s.setContentDescription(p.label);
                // The range is checked when the slider draws, so the order here does not matter.
                s.setValueFrom(p.min);
                s.setValueTo(p.max);
                s.setValue(p.clamp(mKnobs.param(p.name, p.def)));
            }
        } finally {
            mBinding = binding;
        }
        showKnobValues();
    }

    /** The values beside the sliders and the Colours row's swatches. */
    private void showKnobValues() {
        java.text.DecimalFormat number = new java.text.DecimalFormat("0.##");
        ((TextView) mSpeedRow.findViewById(R.id.seekbar_value)).setText(
            mContext.getString(R.string.shader_knob_speed_value, number.format(mSpeed.getValue())));
        ((TextView) mIntensityRow.findViewById(R.id.seekbar_value)).setText(
            mContext.getString(R.string.shader_knob_intensity_value, Math.round(mIntensity.getValue() * 100f)));
        for (int i = 0; i < ShaderParams.MAX; i++) {
            ((TextView) mParamRows[i].findViewById(R.id.seekbar_value)).setText(
                number.format(mParamSliders[i].getValue()));
        }
        mColorsSummary.setText(mKnobs.followsLook() ? R.string.shader_colors_look : R.string.shader_colors_own);
        int[] colors = shownColors();
        int size = mContext.getResources().getDimensionPixelSize(R.dimen.settings_touch_target);
        int inset = size / 6;
        for (int i = 0; i < mSwatches.length; i++) {
            android.graphics.drawable.GradientDrawable dot = new android.graphics.drawable.GradientDrawable();
            dot.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            dot.setColor(0xff000000 | colors[i]);
            dot.setStroke(Math.max(1, size / 32), resolveColor(com.google.android.material.R.attr.colorOutlineVariant));
            mSwatches[i].setBackground(new android.graphics.drawable.InsetDrawable(dot, inset));
        }
    }

    /** The three colours as drawn: the Look's while the shader follows it, else the user's own (RGB). */
    @NonNull
    private int[] shownColors() {
        if (!mKnobs.followsLook()) return new int[] {mKnobs.color(0), mKnobs.color(1), mKnobs.color(2)};
        ShaderLook look = ShaderLook.resolve(mContext);
        return new int[] {look.accent & 0xffffff, look.surface & 0xffffff, look.onSurface & 0xffffff};
    }

    private int resolveColor(int attr) {
        android.util.TypedValue v = new android.util.TypedValue();
        return mContext.getTheme().resolveAttribute(attr, v, true) ? v.data : 0xff808080;
    }

    /**
     * One colour's field, prefilled with what it shows. OK takes a colour it can read and makes all
     * three the user's own; Follow the Look (while they are) gives them back to the Look.
     */
    private void editColor(int index) {
        if (mBusy || mReleased) return;
        int[] shown = shownColors();
        int[] names = {R.string.shader_color_accent, R.string.shader_color_surface, R.string.shader_color_on_surface};
        android.widget.EditText input = new android.widget.EditText(mContext);
        input.setTypeface(android.graphics.Typeface.MONOSPACE);
        input.setSingleLine(true);
        input.setHint(R.string.shader_color_hint);
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT
            | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            | android.text.InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        input.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE
            | android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        input.setFilters(new android.text.InputFilter[] {new android.text.InputFilter.LengthFilter(7)});
        input.setText(ShaderKnobs.hex(shown[index]).toUpperCase(java.util.Locale.ROOT));
        input.setSelection(input.length());
        android.widget.FrameLayout holder = new android.widget.FrameLayout(mContext);
        int pad = Math.round(24 * mContext.getResources().getDisplayMetrics().density);
        holder.setPadding(pad, pad / 3, pad, 0);
        holder.addView(input);
        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(mContext)
            .setTitle(names[index])
            .setView(holder)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok, null)
            .setOnDismissListener(d -> {
                mDialog = null;
                mActions.onSystemImeReleased();
            });
        if (!mKnobs.followsLook()) {
            builder.setNeutralButton(R.string.shader_colors_look, (d, w) -> {
                mKnobs = mKnobs.withColors(null);
                showKnobValues();
                updateApply();
            });
        }
        androidx.appcompat.app.AlertDialog dialog = builder.create();
        java.util.function.BooleanSupplier commit = () -> {
            Integer rgb = ShaderKnobs.parseHex(input.getText().toString());
            if (rgb == null) {
                input.selectAll();
                return false;
            }
            int[] next = shown.clone();
            next[index] = rgb;
            mKnobs = mKnobs.withColors(next);
            showKnobValues();
            updateApply();
            return true;
        };
        input.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId != android.view.inputmethod.EditorInfo.IME_ACTION_DONE) return false;
            if (commit.getAsBoolean()) dialog.dismiss();
            return true;
        });
        // OK is wired after show, so a colour it cannot read leaves the dialog up.
        dialog.setOnShowListener(d -> dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE)
            .setOnClickListener(v -> {
                if (commit.getAsBoolean()) dialog.dismiss();
            }));
        if (dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(
                android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        }
        input.requestFocus();
        mDialog = dialog;
        mActions.onSystemImeRequested();
        dialog.show();
    }

    /** Keep moving means nothing at Still: the row goes while the frame rate is Still. */
    private void showKeepMoving() {
        mKeepMovingRow.setVisibility(mRateValue == 0 ? View.GONE : View.VISIBLE);
    }

    /** Apply is on when there is something to apply and the page is not working. */
    private void updateApply() {
        mApply.setEnabled(!mBusy && mRun == ImageRowLogic.Run.IDLE && ShaderEditorLogic.canApply(draft(), mSavedSource, mSavedMeta, mInUse));
    }

    private void apply() {
        Draft d = draft();
        if (d.source.trim().isEmpty()) {
            showErrorText(mContext.getString(R.string.shader_empty));
            return;
        }
        mActions.onApply(d);
    }

    /** Paste: the clipboard's text into the code box, or the error strip's message when it has none. */
    private void paste() {
        ClipboardManager cm = (ClipboardManager) mContext.getSystemService(Context.CLIPBOARD_SERVICE);
        ClipData clip = cm == null ? null : cm.getPrimaryClip();
        CharSequence text = clip == null || clip.getItemCount() == 0 ? null : clip.getItemAt(0).coerceToText(mContext);
        if (text == null || text.toString().trim().isEmpty()) {
            showErrorText(mContext.getString(R.string.shader_clipboard_empty));
            return;
        }
        setSource(text.toString());
    }

    private void confirmDelete() {
        if (!mActions.deletesForGood()) {
            mActions.onDelete(mId);
            return;
        }
        new MaterialAlertDialogBuilder(mContext)
            .setTitle(R.string.shader_delete_confirm)
            .setPositiveButton(R.string.shader_delete_yes, (d, w) -> mActions.onDelete(mId))
            .setNegativeButton(R.string.shader_delete_no, null)
            .show();
    }

    private void bindImages() {
        final File dir = ShaderStore.shaderDir(mContext.getApplicationContext(), mId);
        mPhotoRow.bind(ImageRowLogic.photo(mTexture), mTexture, mTexture == null ? null : new File(dir, mTexture));
        mDepthRow.bind(ImageRowLogic.depth(mTexture != null, mDepth, mDepthMayNotMatch, mRun, mRunPercent,
            mDepthFailed), mDepth, mDepth == null ? null : new File(dir, mDepth));
    }

    @NonNull
    private static String textOf(@NonNull TextInputEditText field) {
        CharSequence t = field.getText();
        return t == null ? "" : t.toString();
    }

    // --- tests ---

    @NonNull
    ImageRowView photoRow() {
        return mPhotoRow;
    }

    @NonNull
    ImageRowView depthRow() {
        return mDepthRow;
    }

    @NonNull
    View applyButton() {
        return mApply;
    }

    @NonNull
    View backToPhotoButton() {
        return mBack;
    }

    @NonNull
    View deleteButton() {
        return mDelete;
    }

    @NonNull
    View shareButton() {
        return mShare;
    }

    @NonNull
    View errorStrip() {
        return mErrors;
    }

    @NonNull
    View tooHeavyLine() {
        return mTooHeavy;
    }

    @NonNull
    View alsoRow() {
        return mAlsoRow;
    }

    @NonNull
    TextInputEditText codeBox() {
        return mCode;
    }
}
