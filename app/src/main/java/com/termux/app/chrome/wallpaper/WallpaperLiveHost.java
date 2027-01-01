package com.termux.app.chrome.wallpaper;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.ComponentActivity;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.termux.R;
import com.termux.ai.LayeredStore;
import com.termux.app.ReducedMotion;
import com.termux.app.chrome.ManagedWallpaper;
import com.termux.app.chrome.scene.ShaderCheck;
import com.termux.app.chrome.scene.ShaderErrors;
import com.termux.app.chrome.scene.ShaderExamples;
import com.termux.app.chrome.scene.ShaderLayeredLink;
import com.termux.app.chrome.scene.ScenePackage;
import com.termux.app.chrome.scene.ScenePreview;
import com.termux.app.chrome.scene.ShaderStore;
import com.termux.app.chrome.scene.VideoFramingStore;
import com.termux.app.chrome.scene.VideoImport;
import com.termux.app.chrome.scene.VideoStaging;
import com.termux.app.chrome.scene.VideoVariants;
import com.termux.app.chrome.scene.ShaderLook;
import com.termux.app.chrome.scene.WallpaperMotion;
import com.termux.shared.logger.Logger;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Photo | Video | Shader at the top of the Wallpaper picker. Photo is the picker page as it always
 * was ({@link WallpaperPickerPage}, untouched); Video is {@link VideoPage}; Shader is the list of
 * saved shaders ({@link ShaderListPage}) and, one level down, the editor ({@link ShaderEditorPage}).
 * The host wraps the picker's root: the sheet that frames the picker gets {@link #root()} instead.
 * Below Android 10 there is no kind row and nothing of Video or Shader shows.
 *
 * <p>It opens on Video or Shader while one is in use ({@link LiveSceneLogic#startKind}). The
 * editor is a sub-page: the sheet's back arrow and the system back go to the list first
 * ({@link #consumeBack}). A shader is written (and so starts) only by Apply, after it compiles
 * and draws one frame, or by a paste into Send to AI's notification after the same check
 * ({@link PhotoShaderNotification}, which this host watches); a video only once it is imported. What Apply and Back to photo do to the
 * phone's wallpaper is {@link LiveWallpaperApplier}; terminal-app mode and Also set as phone
 * wallpaper are the picker's own ({@link WallpaperPickerPage#launcherOnly}, the same remembered
 * setting).</p>
 */
public final class WallpaperLiveHost {

    private static final String LOG_TAG = "WallpaperLiveHost";
    /** The hint line of the video in use, kept at import time. */
    private static final String KEY_VIDEO_HINT = "wallpaper_video_hint";
    /** An imported shader file longer than this is not read (a shader is a few KB). */
    private static final long MAX_IMPORT_BYTES = 1L << 20;
    private static final String[] SHADER_MIME_TYPES = {
        "text/*", "application/octet-stream", "application/zip", "application/x-glsl", "text/x-glsl"
    };
    /** What Choose video or GIF offers: any video, and GIFs (an import converts them). */
    private static final String[] VIDEO_TYPES = {"video/*", "image/gif"};

    private static final ExecutorService DOWNLOAD = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "SceneDownload");
        t.setDaemon(true);
        return t;
    });

    static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "WallpaperLiveHost");
        t.setDaemon(true);
        return t;
    });

    /** What the host tells the activity. */
    public interface Listener {
        /** The phone's Home and Lock changed: the launcher takes up the new picture. */
        void onSystemWallpaperChanged();
    }

    /**
     * Opens the framing step for a picked video. The activity owns it under a fixed key, so the
     * result reaches whichever host is up when it returns, or a rebuilt one
     * ({@link VideoFramingTrip}); this host may be gone by then.
     */
    public interface VideoFramingDoor {
        /** Launches the step for {@code video}; false when it cannot open (the video then imports unframed). */
        boolean launch(@NonNull Uri video, @NonNull WallpaperFramingActivity.Request request);
    }

    /** Copies a picked video or GIF into the app and describes it. Called off the main thread. */
    public interface VideoSource {
        /** The no-op source until the real import is wired in. */
        @NonNull
        VideoSource UNAVAILABLE = (context, uri) -> new Result(false, null, null, "Video arrives in the next build");

        @NonNull
        Result importFile(@NonNull Context context, @NonNull Uri uri);

        /** What versions the stored video has, or null when none is stored or this source has none. Off the main thread. */
        @Nullable
        default VideoVariants.State state(@NonNull Context context) {
            return null;
        }

        /**
         * Makes the version for {@code hz} from the stored video, blocking, reporting a fraction;
         * {@code cancel} set true stops it. Only {@link Result#ok} and {@link Result#error} are set.
         */
        @NonNull
        default Result prepareRate(@NonNull Context context, int hz, @NonNull Progress progress,
                                   @NonNull AtomicBoolean cancel) {
            return new Result(false, null, null, "Video arrives in the next build");
        }

        /**
         * The same, reporting a GIF's conversion as a fraction above 0 up to 1, from the calling
         * (import) thread. Sources without progress keep the plain import.
         */
        @NonNull
        default Result importFile(@NonNull Context context, @NonNull Uri uri, @NonNull Progress progress) {
            return importFile(context, uri);
        }

        /**
         * The same, into {@code into} (edit mode's card: a staging folder, so the stored video
         * stays as it is until Done) instead of the stored video's folder. Off the main thread.
         */
        @NonNull
        default Result importInto(@NonNull Context context, @NonNull Uri uri, @NonNull Progress progress,
                                  @NonNull File into) {
            return new Result(false, null, null, null);
        }

        /** Conversion progress. */
        interface Progress {
            void onProgress(float fraction);
        }

        /** How an import ended. */
        final class Result {
            public final boolean ok;
            /** The stored file's name (for {@code WallpaperMotion.video}); set when {@link #ok}. */
            @Nullable public final String name;
            /** One line about the file: codec, size, frame rate, length, hardware or not. */
            @Nullable public final String hint;
            /** What went wrong, one line; set when not {@link #ok}. */
            @Nullable public final String error;

            public Result(boolean ok, @Nullable String name, @Nullable String hint, @Nullable String error) {
                this.ok = ok;
                this.name = name;
                this.hint = hint;
                this.error = error;
            }
        }
    }

    private enum Page { LIST, EDITOR, VIDEO }

    /** The rate whose version is being made (0: none); main thread. */
    private int mPrepRate;
    /** Stops the running preparation when set; replaced per preparation. */
    @NonNull private AtomicBoolean mPrepCancel = new AtomicBoolean();
    /** Bumped per preparation so a superseded one does not touch the page. */
    private int mPrepToken;

    private final Context mContext;
    @Nullable private Runnable mImeRequested;
    @Nullable private Runnable mImeReleased;
    private final WallpaperPickerPage mPicker;
    private final Listener mListener;
    private final boolean mSupported;
    private final boolean mHomeApp;
    private final LinearLayout mRoot;
    @Nullable private final ShaderListPage mList;
    @Nullable private final ShaderEditorPage mEditor;
    @Nullable private final VideoPage mVideo;
    private final FrameLayout mLive;
    private final View mPhotoRoot;
    @Nullable private MaterialButtonToggleGroup mKindGroup;
    private WallpaperMotion.Kind mKind = WallpaperMotion.Kind.PHOTO;
    @Nullable private Page mPage;
    private final LivePageSwap mSwap = new LivePageSwap();
    /** The list's scroll when the editor opened over it; put back when the list returns. */
    private int mListScrollY;
    /** The row's offset from its leading edge, kept with it. */
    private int mListScrollX;
    private boolean mReleased;
    /** Apply or Back to photo changed what the Photo page read: it reads again when shown. */
    private boolean mPhotoStale;
    /** The editor's shader is on disk (applied once): leaving it keeps the folder. */
    private boolean mEditorSaved;
    @NonNull private VideoSource mVideoSource = VideoSource.UNAVAILABLE;
    /** The choice and video rate when the host was shown (or last committed): what closing without Done goes back to. */
    @NonNull private WallpaperMotion mOpened = WallpaperMotion.photo();
    private int mOpenedRate = 30;
    /** A shader draft was saved and previewed since: its id may carry new source Done must apply. */
    private boolean mDraftApplied;
    /** Done ran: closing keeps the choice. */
    private boolean mCommitted;
    /** Ids of example copies made only to preview; deleted unless Done keeps one. */
    private final List<String> mCopies = new ArrayList<>();
    @Nullable private Supplier<String> mHeldReason;

    @Nullable private ActivityResultLauncher<String[]> mImportLauncher;
    @Nullable private ActivityResultLauncher<PickVisualMediaRequest> mTextureLauncher;
    @Nullable private ActivityResultLauncher<String[]> mVideoLauncher;
    @Nullable private ActivityResultLauncher<Intent> mSceneLauncher;
    @Nullable private ActivityResultLauncher<PickVisualMediaRequest> mDepthLauncher;
    /** The framing step for a picked video: the activity's ({@link VideoFramingDoor}). */
    @Nullable private VideoFramingDoor mVideoFramingDoor;
    /**
     * A pick or framing step this host launched is out and its answer not back yet: the picker
     * must stay up while the launcher is stopped under it, or the answer finds no one.
     */
    private boolean mAwaitingResult;
    private boolean mFramedVideoTaken;
    /** The framing step for a shader's photo, and the pick and shader it is framing. */
    @Nullable private ActivityResultLauncher<WallpaperFramingActivity.Request> mPhotoFramingLauncher;
    @Nullable private Uri mFramingPhoto;
    @Nullable private String mFramingPhotoId;
    @Nullable private String mTextureTarget;
    @Nullable private String mDepthTarget;

    public WallpaperLiveHost(@NonNull Context context, @NonNull WallpaperPickerPage picker,
                             @NonNull Listener listener) {
        mContext = context;
        mPicker = picker;
        mListener = listener;
        // Moving wallpapers play only with Live blur, which Android 13 brings (SceneController#plays).
        mSupported = com.termux.app.chrome.scene.SceneController.isSupported()
            && com.termux.app.chrome.LiveBlurPolicy.offered(android.os.Build.VERSION.SDK_INT);
        mHomeApp = !picker.launcherOnly();
        mPhotoRoot = picker.root();

        mRoot = new LinearLayout(context);
        mRoot.setOrientation(LinearLayout.VERTICAL);
        mRoot.setLayoutDirection(View.LAYOUT_DIRECTION_LOCALE);
        FrameLayout content = new FrameLayout(context);
        mLive = new FrameLayout(context);
        mLive.setVisibility(View.GONE);

        if (mSupported) {
            mRoot.addView(buildKindRow(context), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            mRoot.addView(buildLiveNote(context), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            mList = new ShaderListPage(context, new ShaderListPage.Listener() {
                @Override public void onPick(@NonNull String id) {
                    pickShader(id);
                }

                @Override public void onPickExample(@NonNull String slug) {
                    pickExample(slug);
                }

                @Override public void onGetScene(@NonNull SceneGallery.Entry entry) {
                    getScene(entry);
                }

                @Override public void onOpen(@NonNull String id) {
                    openShader(id, false);
                }

                @Override public void onOpenExample(@NonNull String slug) {
                    openExample(slug);
                }

                @Override public void onNew() {
                    openShader(null, false);
                }

                @Override public void onFromPhoto() {
                    openShader(null, true);
                }

                @Override public void onBackToPhoto() {
                    backToPhoto();
                }
            });
            mEditor = new ShaderEditorPage(context, mHomeApp, new ShaderEditorPage.Actions() {
                @Override public void onApply(@NonNull ShaderEditorPage.Draft draft) {
                    applyShader(draft, null);
                }

                @Override public void onSystemImeRequested() {
                    Runnable r = mImeRequested;
                    if (r != null) r.run();
                }

                @Override public void onSystemImeReleased() {
                    Runnable r = mImeReleased;
                    if (r != null) r.run();
                }

                @Override public void onBackToPhoto() {
                    backToPhoto();
                }

                @Override public void onAlsoPhone(boolean on) {
                    // The Photo page's own checkbox remembers it; one setting for both pages.
                    if (!mReleased) mPicker.alsoPhone().setChecked(on);
                }

                @Override public void onImport() {
                    ActivityResultLauncher<String[]> launcher = mImportLauncher;
                    if (launcher == null) toast(R.string.shader_import_unavailable);
                    else {
                        mAwaitingResult = true;
                        launcher.launch(SHADER_MIME_TYPES);
                    }
                }

                @Override public void onPickTexture(@NonNull String id) {
                    if (mTextureLauncher == null) {
                        toast(R.string.shader_import_unavailable);
                        return;
                    }
                    offerPhotoSources(id);
                }

                @Override public void onPickDepth(@NonNull String id) {
                    ActivityResultLauncher<PickVisualMediaRequest> launcher = mDepthLauncher;
                    if (launcher == null) {
                        toast(R.string.shader_import_unavailable);
                        return;
                    }
                    mDepthTarget = id;
                    mAwaitingResult = true;
                    launcher.launch(new PickVisualMediaRequest.Builder()
                        .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE).build());
                }

                @Override public void beforePicture(@NonNull String id, @NonNull Consumer<Boolean> then) {
                    final Context app = mContext.getApplicationContext();
                    final VisitShaders visit = visit();
                    if (visit == null) {
                        then.accept(true);
                        return;
                    }
                    IO.execute(() -> {
                        boolean safe = true;
                        try {
                            visit.drafts(app, id);
                        } catch (IOException e) {
                            Logger.logStackTraceWithMessage(LOG_TAG, "Keeping the shader as it was failed", e);
                            safe = false;
                        }
                        final boolean kept = safe;
                        mRoot.post(() -> then.accept(kept));
                    });
                }

                @Override public void onDropFile(@NonNull String id, @NonNull String name) {
                    final Context app = mContext.getApplicationContext();
                    IO.execute(() -> ShaderStore.removeTexture(app, id, name));
                }

                @Override public void onDelete(@NonNull String id) {
                    deleteShader(id);
                }

                @Override public boolean deletesForGood() {
                    return mSteps == null;
                }

                @Override public void onShare(@NonNull ShaderEditorPage.Draft draft) {
                    shareShader(draft);
                }

                @Override public void onSendToAi(@NonNull ShaderEditorPage.Draft draft) {
                    sendToAi(draft);
                }
            });
            mVideo = new VideoPage(context, new VideoPage.Actions() {
                @Override public void onChoose() {
                    ActivityResultLauncher<String[]> launcher = mVideoLauncher;
                    if (launcher == null) {
                        toast(R.string.shader_import_unavailable);
                        return;
                    }
                    mAwaitingResult = true;
                    // By type, so videos and GIFs show and still photos do not.
                    launcher.launch(VIDEO_TYPES);
                }

                @Override public void onBackToPhoto() {
                    backToPhoto();
                }

                @Override public void onRate(int hz) {
                    chooseRate(hz);
                }
            });
            mVideo.setContentChangedListener(() -> {
                if (mKind == WallpaperMotion.Kind.VIDEO) notifyContentChanged();
            });
            mList.setContentChangedListener(() -> {
                if (mKind == WallpaperMotion.Kind.SHADER) notifyContentChanged();
            });
            for (View page : new View[] {mList.root(), mEditor.root(), mVideo.root()}) {
                page.setVisibility(View.GONE);
                mLive.addView(page, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            }
            registerLaunchers();
            PhotoShaderNotification.watch(mWatcher);
        } else {
            mList = null;
            mEditor = null;
            mVideo = null;
        }

        content.addView(mPhotoRoot, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        content.addView(mLive, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        mRoot.addView(content, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        if (mSupported) {
            mOpened = readStored();
            SharedPreferences openPrefs = prefs();
            mOpenedRate = openPrefs == null ? 30 : ShaderStore.readVideoRate(openPrefs);
            mainHandler();
            final Context app = context.getApplicationContext();
            // Ahead of this visit's imports on the same worker: tries a dead process left go.
            IO.execute(() -> {
                VideoImport.warm(app);
                mStartedFrom = VideoImport.storedId(app);
                mStartedKnown = true;
                VideoStaging.sweepOnce(app);
                VisitShaders.sweepOnce(app);
            });
            // Before the first list reads them; nothing of this visit is tried yet.
            final WallpaperMotion playing = readStored();
            IO.execute(() -> com.termux.app.chrome.scene.ShippedShaders.sweep(app,
                playing.kind == WallpaperMotion.Kind.SHADER ? playing.id : null));
            showKind(LiveSceneLogic.startKind(readStored(), true));
            // A notification's door opened the picker on one shader: its editor comes up.
            ShaderEditorRequest waiting = ShaderEditorRequest.attach(mRequestTarget);
            if (waiting != null) openRequested(waiting);
        }
    }

    /** What the sheet frames: the picker, with Photo | Video | Shader above it where they are offered. */
    @NonNull
    public View root() {
        return mRoot;
    }

    /** The row the card keeps after its looks ("Also set as phone wallpaper" as a switch); null when none. */
    @Nullable
    public View trailingRow() {
        return mPicker.alsoPhoneRow();
    }

    /** The picker page under the host. */
    @NonNull
    public WallpaperPickerPage picker() {
        return mPicker;
    }

    /** Where Choose video or GIF hands the picked file; until set, it says video is not ready. */
    public void setVideoSource(@NonNull VideoSource source) {
        mVideoSource = source;
    }

    /** Where a picked video goes to be framed; until set, a picked video imports unframed. */
    public void setVideoFramingDoor(@Nullable VideoFramingDoor door) {
        mVideoFramingDoor = door;
    }

    /** Whether a pick or framing step this host launched has not answered yet. */
    public boolean awaitingResult() {
        return mAwaitingResult && !mReleased;
    }

    /** Whether a framed video was handed to this host: its side is Video, whatever side was carried. */
    public boolean tookFramedVideo() {
        return mFramedVideoTaken && !mReleased;
    }

    /** Whether this host was let go: a framing answer then goes to the next one. */
    public boolean isReleased() {
        return mReleased;
    }

    /** The running shader's hold reason (the scene controller's), read when the editor opens. */
    public void setHeldReasonSource(@Nullable Supplier<String> source) {
        mHeldReason = source;
    }

    // --- the surface's page ---

    /** Back from the surface: the editor goes to the list first. True when it was spent here. */
    public boolean consumeBack() {
        if (mReleased || mPage != Page.EDITOR) return false;
        showList();
        return true;
    }

    /** Whether Done has a preview to apply: what the surface's Done asks before it commits. */
    public boolean hasPendingChanges() {
        return mSupported && !mReleased && !mCommitted
            && (LivePreviewLogic.commitHasWork(mOpened, readStored(), draftApplied(readStored()))
                || backToPhotoPending(readStored()) || newestStaged() != null);
    }

    /** Whether {@code current} has been saved anew since the host opened; in edit mode's card an Undo takes that back. */
    private boolean draftApplied(@NonNull WallpaperMotion current) {
        return mDraftApplied && (mSteps == null || current.id == null || VisitShaders.current().changed(current.id));
    }

    /**
     * In edit mode's card, Back to Photo was previewed over the video or shader the host opened
     * with: Done puts the photos back on the phone.
     */
    private boolean backToPhotoPending(@NonNull WallpaperMotion current) {
        return mSteps != null && !current.moves() && mOpened.moves();
    }

    /**
     * Done: the previewed choice goes to the phone as Use as wallpaper did (the stills on Home and
     * Lock). Nothing to apply runs {@code onDone} at once; otherwise one of the callbacks runs when
     * the applier answers.
     */
    public void commit(@NonNull Runnable onDone, @NonNull Runnable onFailed) {
        if (!mSupported || mReleased) {
            onDone.run();
            return;
        }
        final WallpaperMotion current = readStored();
        final boolean work = LivePreviewLogic.commitHasWork(mOpened, current, draftApplied(current));
        final boolean backToPhoto = backToPhotoPending(current);
        final Tried newest = newestTried();
        mCommitted = true;
        dropPreviewCopies(current);
        if (newest != null && newest.staged != null) {
            commitStaged(newest, onDone, onFailed);
            return;
        }
        // Nothing staged is chosen. The tries end, and their staging goes, only once the apply
        // landed: a failed Done leaves the scene, the tries and the staging as they were.
        final Runnable landed = () -> {
            endPreview();
            dropStaging();
        };
        if (backToPhoto) {
            final WallpaperMotion openedBefore = mOpened;
            final boolean draftBefore = mDraftApplied;
            mOpened = WallpaperMotion.photo();
            mDraftApplied = false;
            LiveWallpaperApplier.backToPhoto(mContext, result -> {
                if (result == LiveWallpaperApplier.Result.SET) mListener.onSystemWallpaperChanged();
                if (result == LiveWallpaperApplier.Result.FAILED) {
                    mOpened = openedBefore;
                    mDraftApplied = draftBefore;
                    if (!mReleased) toast(R.string.wallpaper_picker_apply_failed);
                    doneFailed(onFailed);
                } else {
                    landed.run();
                    onDone.run();
                }
            });
            return;
        }
        if (!work) {
            landed.run();
            onDone.run();
            return;
        }
        commitMotion(current, result -> {
            if (result == LiveWallpaperApplier.Result.FAILED) {
                doneFailed(onFailed);
            } else {
                landed.run();
                onDone.run();
            }
        });
    }

    /**
     * Done did not land: the choice and the files stay as they were and the tries stay in the card
     * to retry. A card that was let go meanwhile has nobody to retry, so its preview and staging go.
     */
    private void doneFailed(@NonNull Runnable onFailed) {
        mCommitted = false;
        if (mReleased) {
            endPreview();
            dropStaging();
        }
        onFailed.run();
    }

    /**
     * Done with a staged video newest: on the worker its folder becomes the stored video and the
     * choice names it in one synchronous write; the old video goes only after that. Then, on
     * main, the video starts as Use as wallpaper does. A move or write that fails leaves the
     * stored video as it was and the try playing.
     */
    private void commitStaged(@NonNull Tried newest, @NonNull Runnable onDone, @NonNull Runnable onFailed) {
        final Context app = mContext.getApplicationContext();
        final SharedPreferences prefs = prefs();
        final WallpaperMotion motion = newest.motion;
        final File staged = newest.staged;
        final String hint = newest.hint == null ? "" : newest.hint;
        final File visit = VideoStaging.visitDir(app, mVisit);
        final Object owner = this;
        final AtomicReference<File> movedTo = new AtomicReference<>();
        final Handler main = mainHandler();
        if (prefs == null || staged == null) {
            if (!mReleased) toast(R.string.wallpaper_picker_apply_failed);
            doneFailed(onFailed);
            return;
        }
        mPrepCancel.set(true);
        setBusy(true);
        IO.execute(() -> {
            // The rate the import's frame rate allows goes in with the choice, not before it.
            final int rate = VideoImport.rateAfterImport(staged, ShaderStore.readVideoRate(prefs));
            // The choice from when the card opened: after a failed Done memory names a folder the disk does not.
            final String startedFrom = mStartedKnown ? mStartedFrom : VideoImport.storedId(app);
            final String id = VideoStaging.promote(app, staged, startedFrom,
                new VideoStaging.Write(prefs, motion.format(), KEY_VIDEO_HINT, hint, rate),
                dir -> {
                    movedTo.set(dir);
                    ScenePreview.retarget(owner, dir);
                });
            // The other tries of the visit are not wanted once the newest is the stored video.
            if (id != null) VideoStaging.drop(visit);
            // A main handler, not the root's queue: the card may be detached by now, and Done must finish.
            main.post(() -> {
                if (!mReleased) setBusy(false);
                if (id == null) {
                    Logger.logError(LOG_TAG, "Done: the tried video could not become the stored one");
                    // A folder moved in whose choice did not land stays on disk, released or not: only
                    // the next start's sweep deletes under video/ (a failed commit still changes memory).
                    final File stranded = movedTo.get();
                    // A retry of Done moves the folder that is there now, not the staged path it left.
                    if (!mReleased && stranded != null && newestTried() == newest) {
                        mTried.set(mTried.size() - 1, new Tried(motion, stranded, newest.hint));
                    }
                    if (!mReleased) toast(R.string.wallpaper_picker_apply_failed);
                    doneFailed(onFailed);
                    return;
                }
                mTried.clear();
                commitMotion(motion, result -> {
                    if (result == LiveWallpaperApplier.Result.FAILED) {
                        mCommitted = false;
                        onFailed.run();
                    } else {
                        onDone.run();
                    }
                });
                ScenePreview.clear(owner);
            });
        });
    }

    /** The one main-thread handler, made on first use (never at class load, so plain JVM tests load the class). */
    @NonNull
    private Handler mainHandler() {
        if (mMain == null) mMain = new Handler(Looper.getMainLooper());
        return mMain;
    }

    @Nullable private Handler mMain;
    /** The folder the stored choice named when the card opened, before any Done of this visit (worker-set). */
    @Nullable private volatile String mStartedFrom;
    private volatile boolean mStartedKnown;

    /** Deletes the preview-only copies except the one {@code keep} names and any the user has edited since. */
    private void dropPreviewCopies(@NonNull WallpaperMotion keep) {
        final Context app = mContext.getApplicationContext();
        final List<String> drop = new ArrayList<>();
        for (String id : mCopies) if (LivePreviewLogic.dropsCopy(keep, id)) drop.add(id);
        mCopies.clear();
        if (drop.isEmpty()) return;
        IO.execute(() -> {
            for (String id : drop) {
                if (com.termux.app.chrome.scene.ShippedShaders.isUntouched(app, id)) ShaderStore.delete(app, id);
            }
        });
    }

    /**
     * Closing without Done: the tries of the visit stop playing and their staged files go; the
     * stored choice was never written, so only what a non-card pick wrote (and a rate
     * tapped or moved by an import) goes back. The preview copies go too.
     */
    private void revertPreview() {
        final SharedPreferences prefs = prefs();
        final WallpaperMotion openedWith = mOpened;
        final int openedRate = mOpenedRate;
        Logger.logInfo(LOG_TAG, "release without Done: " + mTried.size() + " tried, back to "
            + openedWith.format() + " at " + openedRate + " Hz");
        if (!mTried.isEmpty()) mPrepCancel.set(true);
        endPreview();
        dropStaging();
        if (prefs != null) {
            WallpaperMotion stored = ShaderStore.readMotion(prefs);
            if (!openedWith.equals(stored)) ShaderStore.apply(mContext.getApplicationContext(), prefs, openedWith);
            if (ShaderStore.readVideoRate(prefs) != openedRate) ShaderStore.writeVideoRate(prefs, openedRate);
        }
        // The saved source of a shader the user edited stays; only a copy made for the preview goes.
        dropPreviewCopies(WallpaperMotion.photo());
    }

    /** The tries end: the stored choice plays again. Main thread, no file calls. */
    private void endPreview() {
        mTried.clear();
        // The stored shader may be one that is being put back.
        VisitShaders.whenWritten(() -> ScenePreview.clear(this));
    }

    /** The visit's staging folder goes, on the worker (behind any import still writing to it). */
    private void dropStaging() {
        if (mSteps == null) return;
        final File visit = VideoStaging.visitDir(mContext.getApplicationContext(), mVisit);
        IO.execute(() -> VideoStaging.drop(visit));
    }

    /** The visit ends with this page still drawing: its tries are undone unless Done set them. */
    @MainThread
    public void onLeaving() {
        if (mSupported && !mCommitted && !mReleased) revertPreview();
    }

    public void release() {
        Logger.logInfo(LOG_TAG, "release (supported " + mSupported + ", committed " + mCommitted
            + ", released " + mReleased + ")");
        // Again after onLeaving: an import may have finished on the way down.
        if (mSupported && !mCommitted && !mReleased) revertPreview();
        else if (!mCommitted) ScenePreview.clear(this);
        mReleased = true;
        PhotoShaderNotification.unwatch(mWatcher);
        ShaderEditorRequest.detach(mRequestTarget);
        mSwap.cancel();
        if (mPage == Page.EDITOR) discardEditor();
        if (mEditor != null) mEditor.release();
        if (mList != null) mList.release();
        if (mImportLauncher != null) mImportLauncher.unregister();
        if (mTextureLauncher != null) mTextureLauncher.unregister();
        if (mDepthLauncher != null) mDepthLauncher.unregister();
        if (mVideoLauncher != null) mVideoLauncher.unregister();
        if (mSceneLauncher != null) mSceneLauncher.unregister();
        if (mPhotoFramingLauncher != null) mPhotoFramingLauncher.unregister();
        mPhotoFramingLauncher = null;
        mImportLauncher = null;
        mTextureLauncher = null;
        mDepthLauncher = null;
        mVideoLauncher = null;
        mSceneLauncher = null;
        if (mList != null) mLive.setVisibility(View.GONE);
    }

    // --- Photo | Video | Shader ---

    /** Says, under the kind row, that Video and Shader play only with Live blur on. */
    @Nullable private LinearLayout mLiveNote;

    @NonNull
    private View buildLiveNote(@NonNull Context context) {
        LinearLayout holder = new LinearLayout(context);
        holder.setOrientation(LinearLayout.VERTICAL);
        TextView note = new TextView(context);
        int gutter = context.getResources().getDimensionPixelSize(R.dimen.settings_gutter);
        int top = Math.round(8 * context.getResources().getDisplayMetrics().density);
        note.setPaddingRelative(gutter, top, gutter, 0);
        note.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyMedium);
        note.setTextColor(com.google.android.material.color.MaterialColors.getColor(note,
            com.google.android.material.R.attr.colorOnSurfaceVariant));
        note.setText(R.string.wallpaper_moving_needs_live_blur);
        holder.addView(note);
        holder.setVisibility(View.GONE);
        mLiveNote = holder;
        return holder;
    }

    /** The window is back, maybe from Live blur's setting: its row shows or goes, and the card fits. */
    @MainThread
    public void onWindowBack() {
        if (mReleased) return;
        syncLiveNote();
        notifyContentChanged();
    }

    /** Shows the note on Video and Shader while Live blur is off, as its row in Settings reads. */
    private void syncLiveNote() {
        View note = mLiveNote;
        if (note == null) return;
        TermuxAppSharedPreferences prefs = null;
        try {
            prefs = TermuxAppSharedPreferences.build(mContext.getApplicationContext(), false);
        } catch (RuntimeException ignored) {
            // No store: the note stays as it was.
        }
        boolean show = mKind != WallpaperMotion.Kind.PHOTO && prefs != null
            && !com.termux.app.settings.EffectsPreset.of(mContext, prefs).isLiveBlurOn();
        int want = show ? View.VISIBLE : View.GONE;
        if (note.getVisibility() != want) note.setVisibility(want);
    }

    @NonNull
    private View buildKindRow(@NonNull Context context) {
        View row = LayoutInflater.from(context).inflate(R.layout.preference_segmented_pill, null, false);
        mKindRow = row;
        // The settings row's title and summary header is not wanted: the segments are the row.
        ((ViewGroup) row).getChildAt(0).setVisibility(View.GONE);
        MaterialButtonToggleGroup group = row.findViewById(R.id.segmented_pill_track);
        MaterialButton photo = row.findViewById(R.id.segmented_pill_default);
        MaterialButton video = row.findViewById(R.id.segmented_pill_capsule);
        MaterialButton shader = row.findViewById(R.id.segmented_pill_third);
        photo.setText(R.string.wallpaper_kind_photo);
        video.setText(R.string.wallpaper_kind_video);
        shader.setText(R.string.wallpaper_kind_shader);
        // The segment style already tints icons with the same selector as the label, so the
        // glyphs follow checked / unchecked and the theme. 18dp + 4dp is the style's own size:
        // at font scale 1.3 "Shader" (about 57dp) plus 24dp padding fits a ~110dp segment.
        float density = context.getResources().getDisplayMetrics().density;
        setKindGlyph(photo, R.drawable.ic_wallpaper_kind_photo, density);
        setKindGlyph(video, R.drawable.ic_wallpaper_kind_video, density);
        setKindGlyph(shader, R.drawable.ic_wallpaper_kind_shader, density);
        shader.setVisibility(View.VISIBLE);
        ((ViewGroup.MarginLayoutParams) group.getLayoutParams()).topMargin = 0;
        group.setContentDescription(context.getString(R.string.wallpaper_kind_label));
        mKindGroup = group;
        final int photoId = photo.getId();
        final int videoId = video.getId();
        group.addOnButtonCheckedListener((g, checkedId, isChecked) -> {
            if (!isChecked || mReleased) return;
            showKind(checkedId == photoId ? WallpaperMotion.Kind.PHOTO
                : checkedId == videoId ? WallpaperMotion.Kind.VIDEO : WallpaperMotion.Kind.SHADER);
        });
        return row;
    }

    private static void setKindGlyph(@NonNull MaterialButton button, int drawableRes, float density) {
        button.setIconResource(drawableRes);
        button.setIconGravity(MaterialButton.ICON_GRAVITY_TEXT_START);
        button.setIconSize(Math.round(18 * density));
        button.setIconPadding(Math.round(4 * density));
        button.setSingleLine(true);
        button.setEllipsize(android.text.TextUtils.TruncateAt.END);
    }

    /**
     * Whether the Video or Shader side is up. The Photo picker is then GONE and never sizes its
     * centred card, so whoever waits on the picker's readiness must not wait while this is true.
     */
    public boolean showingLive() {
        return mKind != WallpaperMotion.Kind.PHOTO;
    }

    /**
     * How far the shader list is scrolled: where it stands, or stood when the editor now open
     * over it opened. A relaunch carries it ({@link #restoreSide}).
     */
    public int gridScrollY() {
        if (mList == null) return 0;
        return mPage == Page.EDITOR ? mListScrollY : mList.scrollY();
    }

    /** How far the shader row is scrolled from its leading edge: its own number beside {@link #gridScrollY}. */
    public int gridScrollX() {
        if (mList == null) return 0;
        return mPage == Page.EDITOR ? mListScrollX : mList.scrollX();
    }

    /** Shows the page as it stood: the Shader side or not, and how far each way its list was scrolled. */
    public void restoreSide(boolean live, int gridScrollX, int gridScrollY) {
        if (mReleased || !mSupported) return;
        WallpaperMotion.Kind kind = WallpaperMotion.Kind.PHOTO;
        if (live) {
            WallpaperMotion.Kind stored = readStored().kind;
            kind = stored == WallpaperMotion.Kind.VIDEO ? stored : WallpaperMotion.Kind.SHADER;
        }
        if (kind != mKind) showKind(kind);
        if (kind == WallpaperMotion.Kind.SHADER && mList != null) {
            mListScrollY = gridScrollY;
            mListScrollX = gridScrollX;
            mList.restoreScrollX(gridScrollX);
            mList.restoreScrollYWhenLaidOut(gridScrollY);
        }
    }

    /** The card's own Photo | Video | Shader tabs, once {@link #forCard} made them. */
    @Nullable private CardRows.Tabs mKindTabs;
    private static final WallpaperMotion.Kind[] KINDS = {WallpaperMotion.Kind.PHOTO, WallpaperMotion.Kind.VIDEO,
        WallpaperMotion.Kind.SHADER};

    /**
     * The host as edit mode's Wallpaper card holds it: Photo | Video | Shader as the cards' tabs in
     * place of the settings row's pill, and the pages in the cards' rows and buttons.
     * {@code openLiveBlur} opens Live blur's own setting.
     */
    @MainThread
    public void forCard(@NonNull CardRows rows, @NonNull Runnable openLiveBlur) {
        View row = mKindRow;
        MaterialButtonToggleGroup group = mKindGroup;
        if (row == null || group == null || mKindTabs != null) return;
        if (mList != null) mList.forCard();
        if (mVideo != null) mVideo.forCard(rows);
        row.setPadding(0, 0, 0, 0);
        group.setVisibility(View.GONE);
        CardRows.Tabs tabs = rows.tabs(mContext, new int[] {R.string.wallpaper_kind_photo,
            R.string.wallpaper_kind_video, R.string.wallpaper_kind_shader}, index -> {
                if (!mReleased && mKind != KINDS[index]) showKind(KINDS[index]);
            });
        ((ViewGroup) row).addView(tabs.row(), new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        mKindTabs = tabs;
        syncKindTabs();
        LinearLayout note = mLiveNote;
        if (note == null) return;
        // One row: Live blur, off, and what for; it opens the setting.
        note.removeAllViews();
        LinearLayout line = new LinearLayout(mContext);
        line.setOrientation(LinearLayout.VERTICAL);
        rows.single(line);
        rows.showValue(rows.valueDoor(mContext, line,
            mContext.getString(R.string.settings_performance_live_blur_title), v -> openLiveBlur.run()),
            mContext.getString(R.string.wallpaper_live_blur_off));
        TextView why = rows.note(mContext);
        why.setText(R.string.wallpaper_live_blur_why);
        why.setPadding(0, 0, 0, Math.round(8 * mContext.getResources().getDisplayMetrics().density));
        line.addView(why);
        note.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT));
        rows.dress(note);
    }

    private void syncKindTabs() {
        CardRows.Tabs tabs = mKindTabs;
        if (tabs == null) return;
        for (int i = 0; i < KINDS.length; i++) if (KINDS[i] == mKind) tabs.select(i);
    }

    private void showKind(@NonNull WallpaperMotion.Kind kind) {
        if (mPage == Page.EDITOR) discardEditor();
        mSwap.cancel();
        mKind = kind;
        syncKindTabs();
        MaterialButtonToggleGroup group = mKindGroup;
        if (group != null) {
            int id = kind == WallpaperMotion.Kind.PHOTO ? R.id.segmented_pill_default
                : kind == WallpaperMotion.Kind.VIDEO ? R.id.segmented_pill_capsule : R.id.segmented_pill_third;
            if (group.getCheckedButtonId() != id) group.check(id);
        }
        boolean photo = kind == WallpaperMotion.Kind.PHOTO;
        if (photo && mPhotoStale) {
            mPhotoStale = false;
            mPicker.refreshStored();
        }
        mPhotoRoot.setVisibility(photo ? View.VISIBLE : View.GONE);
        mLive.setVisibility(photo ? View.GONE : View.VISIBLE);
        syncLiveNote();
        if (photo) {
            hidePages();
            mPage = null;
        } else if (kind == WallpaperMotion.Kind.VIDEO) {
            showVideo();
        } else {
            mPage = null;
            showList();
        }
        notifyContentChanged();
    }

    @Nullable private Runnable mContentChanged;
    /** The Photo | Video | Shader row, measured for the card's height. */
    @Nullable private View mKindRow;

    /** Runs when the side or the picker's strip changed (the card re-fits its height); null stops it. */
    public void setContentChangedListener(@Nullable Runnable listener) {
        mContentChanged = listener;
        mPicker.setStripChangedListener(listener == null ? null : this::notifyContentChanged);
    }

    private void notifyContentChanged() {
        Runnable changed = mContentChanged;
        if (changed != null && !mReleased) changed.run();
    }

    /**
     * The height at {@code widthPx} of Photo (the picker's controls), Video or Shader's list (all of
     * its page), with the kind row; -1 for a page that fills the room it is given (the shader
     * editor, and the list until its tiles are in).
     */
    public int contentHeightPx(int widthPx) {
        if (mReleased || widthPx <= 0) return -1;
        boolean video = mKind == WallpaperMotion.Kind.VIDEO && mVideo != null;
        int shaders = mKind == WallpaperMotion.Kind.SHADER && mList != null && mPage == Page.LIST
            ? mList.contentHeightPx(widthPx) : -1;
        if (mKind != WallpaperMotion.Kind.PHOTO && !video && shaders < 0) return -1;
        int row = 0;
        View kindRow = mKindRow;
        if (kindRow != null) {
            kindRow.measure(View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            row = kindRow.getMeasuredHeight();
        }
        View note = mLiveNote;
        if (note != null && note.getVisibility() == View.VISIBLE) {
            note.measure(View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            ViewGroup.MarginLayoutParams air = (ViewGroup.MarginLayoutParams) note.getLayoutParams();
            row += air.topMargin + note.getMeasuredHeight() + air.bottomMargin;
        }
        if (shaders >= 0) return row + shaders;
        return row + (video ? mVideo.contentHeightPx(widthPx) : mPicker.contentHeightPx(widthPx));
    }

    private void hidePages() {
        if (mList == null || mEditor == null || mVideo == null) return;
        mList.root().setVisibility(View.GONE);
        mEditor.root().setVisibility(View.GONE);
        mVideo.root().setVisibility(View.GONE);
    }

    @Nullable
    private View pageView(@Nullable Page page) {
        if (page == null || mList == null || mEditor == null || mVideo == null) return null;
        switch (page) {
            case EDITOR: return mEditor.root();
            case VIDEO: return mVideo.root();
            default: return mList.root();
        }
    }

    /** Makes {@code next} the page: a fade from the one up, or a cut. */
    private void goTo(@NonNull Page next, boolean fade) {
        View in = pageView(next);
        View out = pageView(mPage);
        if (in == null) return;
        if (fade && out != null && out != in && out.getVisibility() == View.VISIBLE) {
            mSwap.swap(out, in, ReducedMotion.isEnabled(mContext));
        } else {
            mSwap.cancel();
            hidePages();
            in.setVisibility(View.VISIBLE);
            in.setAlpha(1f);
        }
        boolean changed = mPage != next;
        mPage = next;
        // The list is as tall as its content; the editor fills the room.
        if (changed) notifyContentChanged();
    }

    private void showVideo() {
        if (mVideo == null) return;
        SharedPreferences prefs = prefs();
        WallpaperMotion stored = readStored();
        mVideo.show(stored, prefs == null ? 30 : ShaderStore.readVideoRate(prefs));
        mVideo.setHint(stored.kind == WallpaperMotion.Kind.VIDEO && stored.id != null
            ? videoStatus(stored.id, videoHint(prefs)) : null);
        goTo(Page.VIDEO, false);
        if (mPrepRate > 0) mVideo.startPreparing(mPrepRate);
        refreshVideoState(true);
    }

    /** Reads the clip's versions off the main thread, then draws the rate row and status, and resumes a missing version. */
    private void refreshVideoState(boolean resume) {
        if (mVideo == null) return;
        final Context app = mContext.getApplicationContext();
        final VideoSource source = mVideoSource;
        IO.execute(() -> {
            VideoVariants.State st = null;
            try {
                st = source.state(app);
            } catch (RuntimeException e) {
                Logger.logStackTraceWithMessage(LOG_TAG, "Reading the video versions failed", e);
            }
            final VideoVariants.State state = st;
            mRoot.post(() -> {
                if (mReleased || mVideo == null) return;
                applyVideoState(state);
                SharedPreferences prefs = prefs();
                int rate = prefs == null ? 30 : ShaderStore.readVideoRate(prefs);
                if (resume && state != null && mPrepRate == 0 && readStored().kind == WallpaperMotion.Kind.VIDEO
                    && VideoRateLogic.startsPrepare(state.fps, state.gif, state.ready, rate)) {
                    startPrepare(rate);
                }
            });
        });
    }

    /** Draws the rate row for the clip and appends the made version to the status line. */
    private void applyVideoState(@Nullable VideoVariants.State state) {
        if (mVideo == null) return;
        WallpaperMotion stored = readStored();
        // A clip left on disk is not "in use" unless the stored motion is a video.
        mVideo.setClip(VideoRateLogic.clipInUse(stored.kind == WallpaperMotion.Kind.VIDEO, state));
        SharedPreferences prefs = prefs();
        if (prefs != null) mVideo.selectRate(ShaderStore.readVideoRate(prefs));
        if (state == null || prefs == null || stored.kind != WallpaperMotion.Kind.VIDEO || stored.id == null) return;
        String suffix = VideoRateLogic.statusSuffix(state.fps, state.gif, state.ready, state.sizeBytes,
            ShaderStore.readVideoRate(prefs), mContext.getString(R.string.video_version_suffix));
        if (suffix == null) return;
        mVideo.setHint(videoStatus(stored.id, videoHint(prefs)) + " \u00b7 " + suffix);
    }

    /**
     * A rate pill: the rate is written at once, so what plays draws at it. In edit mode's card that
     * is one Undo step; Done keeps the rate, and closing without it puts the opened one back.
     */
    private void chooseRate(int hz) {
        SharedPreferences prefs = prefs();
        if (prefs != null) {
            final int was = ShaderStore.readVideoRate(prefs);
            ShaderStore.writeVideoRate(prefs, hz);
            if (mOtherSteps != null && was != hz) mOtherSteps.accept(() -> rateBack(was));
        }
        onVideoRate(hz);
    }

    /** The journal's Undo of a rate: also with the card let go, as the rate is stored by then. */
    private boolean rateBack(int hz) {
        SharedPreferences prefs = prefs();
        if (prefs == null) return false;
        ShaderStore.writeVideoRate(prefs, hz);
        if (!mReleased && mVideo != null) mVideo.selectRate(hz);
        onVideoRate(hz);
        return true;
    }

    /** A rate pill was tapped (the draw rate is already written): make that version when it is missing. */
    private void onVideoRate(int hz) {
        if (mVideo == null || mReleased) return;
        final Context app = mContext.getApplicationContext();
        final VideoSource source = mVideoSource;
        IO.execute(() -> {
            VideoVariants.State st = null;
            try {
                st = source.state(app);
            } catch (RuntimeException e) {
                Logger.logStackTraceWithMessage(LOG_TAG, "Reading the video versions failed", e);
            }
            final VideoVariants.State state = st;
            mRoot.post(() -> {
                if (mReleased || mVideo == null) return;
                // With a photo in use a rate tap only stores the choice: the leftover clip is not playing.
                boolean inUse = readStored().kind == WallpaperMotion.Kind.VIDEO;
                boolean wants = state != null
                    && VideoRateLogic.rateTapStartsPrepare(inUse, state.fps, state.gif, state.ready, hz);
                if (wants) {
                    if (mPrepRate != hz) startPrepare(hz);
                } else if (mPrepRate > 0) {
                    mPrepCancel.set(true);
                    mPrepRate = 0;
                    mPrepToken++;
                    mVideo.endPreparing();
                }
                if (state != null) applyVideoState(state);
            });
        });
    }

    /** Makes the version for hz on its own thread, with the bar; a running one is stopped first. */
    private void startPrepare(final int hz) {
        if (mVideo == null || mReleased) return;
        mPrepCancel.set(true);
        final AtomicBoolean cancel = new AtomicBoolean();
        mPrepCancel = cancel;
        mPrepRate = hz;
        final int token = ++mPrepToken;
        mVideo.setHint(null);
        mVideo.startPreparing(hz);
        final Context app = mContext.getApplicationContext();
        final VideoSource source = mVideoSource;
        Thread t = new Thread(() -> {
            VideoSource.Result result;
            try {
                result = source.prepareRate(app, hz, fraction -> mRoot.post(() -> {
                    if (!mReleased && mVideo != null && token == mPrepToken) mVideo.onImportProgress(fraction);
                }), cancel);
            } catch (RuntimeException e) {
                Logger.logStackTraceWithMessage(LOG_TAG, "Preparing the video version failed", e);
                result = new VideoSource.Result(false, null, null, null);
            }
            final VideoSource.Result done = result;
            mRoot.post(() -> {
                if (mReleased || mVideo == null || token != mPrepToken) return;
                mPrepRate = 0;
                mVideo.endPreparing();
                if (!done.ok) {
                    mVideo.setHint(done.error != null ? done.error : mContext.getString(R.string.video_failed));
                    return;
                }
                SharedPreferences prefs = prefs();
                WallpaperMotion stored = readStored();
                if (prefs != null && stored.kind == WallpaperMotion.Kind.VIDEO && stored.id != null) {
                    mVideo.setHint(videoStatus(stored.id, videoHint(prefs)));
                }
                refreshVideoState(false);
            });
        }, "WallpaperVideoPrepare");
        t.setDaemon(true);
        t.start();
    }

    private void showList() {
        if (mList == null || mEditor == null) return;
        boolean fromEditor = mPage == Page.EDITOR;
        if (fromEditor) {
            discardEditor();
            mEditor.onClosed();
        }
        mList.bind(readStored());
        if (fromEditor) {
            mList.restoreScrollY(mListScrollY);
            mList.restoreScrollX(mListScrollX);
        }
        goTo(Page.LIST, fromEditor);
    }

    private void openShader(@Nullable String id, boolean photoFlow) {
        if (mList == null || mEditor == null || mReleased) return;
        ShaderStore.Meta meta = null;
        String source = null;
        if (id != null) {
            meta = ShaderStore.readMeta(mContext, id);
            source = ShaderStore.readText(ShaderStore.sourceFile(mContext, id));
        }
        mEditor.show(id, meta, source, LiveSceneLogic.showsBackToPhoto(readStored()),
            mPicker.alsoPhone().isChecked(), heldReason(), LiveSceneLogic.inUse(readStored(), id));
        if (photoFlow) mEditor.setPhotoFlow(true);
        mEditorSaved = id != null;
        mListScrollY = mList.scrollY();
        mListScrollX = mList.scrollX();
        goTo(Page.EDITOR, true);
    }

    /** The copy of {@code example} already saved, the one playing first; null when there is none. */
    @Nullable
    private String playingCopy(@NonNull ShaderExamples.Example example) {
        WallpaperMotion now = readStored();
        String copy = com.termux.app.chrome.scene.ShippedShaders.copyOf(mContext, example,
            now.kind == WallpaperMotion.Kind.SHADER ? now.id : null);
        return copy == null || VisitShaders.isOff(copy) ? null : copy;
    }

    /** A bundled example in the editor; nothing is saved until Apply, which saves a copy. */
    private void openExample(@NonNull String slug) {
        if (mList == null || mEditor == null || mReleased) return;
        ShaderExamples.Example example = ShaderExamples.find(mContext, slug);
        if (example == null || example.source == null) return;
        String copy = playingCopy(example);
        if (copy != null) {
            openShader(copy, false);
            return;
        }
        mEditor.showExample(example.meta(), example.source, LiveSceneLogic.showsBackToPhoto(readStored()),
            mPicker.alsoPhone().isChecked(), heldReason());
        mEditorSaved = false;
        mListScrollY = mList.scrollY();
        mListScrollX = mList.scrollX();
        goTo(Page.EDITOR, true);
    }

    /**
     * The editor goes without applying: a new shader's folder, or a photo or depth picked and not
     * saved, is dropped; not while Send to AI's notification holds it, whose close drops it then.
     */
    private void discardEditor() {
        if (mEditor == null) return;
        final String id = mEditor.id();
        final VisitShaders visit = visit();
        if (visit != null && !PhotoShaderNotification.holds(id)) {
            final Context app = mContext.getApplicationContext();
            IO.execute(() -> visit.dropsDraft(app, id));
        }
        if (!PhotoShaderHandoff.editorDrops(mEditorSaved, PhotoShaderNotification.holds(id))) return;
        final String unsaved = mEditor.unsavedTexture();
        final String unsavedDepth = mEditor.unsavedDepth();
        final Context app = mContext.getApplicationContext();
        if (mEditor.isNew()) IO.execute(() -> ShaderStore.delete(app, id));
        else if (unsaved != null || unsavedDepth != null) {
            IO.execute(() -> {
                ShaderStore.removeTexture(app, id, unsaved);
                ShaderStore.removeTexture(app, id, unsavedDepth);
            });
        }
    }

    // --- Send to AI ---

    /** What the notification asks of the picker while it is open. */
    private final PhotoShaderNotification.Watcher mWatcher = new PhotoShaderNotification.Watcher() {
        @Override public boolean isEditing(@NonNull String id) {
            return !mReleased && mPage == Page.EDITOR && mEditor != null && id.equals(mEditor.id());
        }

        @Override public void onMotionApplied(@NonNull WallpaperMotion motion) {
            appliedFromNotification(motion);
        }

        @Override public void onUndone(@NonNull String id) {
            undoneFromNotification(id);
        }

        @Override public void onSystemWallpaperChanged() {
            if (!mReleased) mListener.onSystemWallpaperChanged();
        }

        @NonNull @Override public Context context() {
            return mContext;
        }
    };

    /**
     * Send to AI: the notification takes the shader from here. Its folder keeps the photo, the
     * depth image and the settings the paste is saved with; with notifications off, the prompt
     * alone goes on the clipboard.
     */
    private void sendToAi(@NonNull ShaderEditorPage.Draft draft) {
        if (mEditor == null || mReleased || draft.texture == null) return;
        final Context app = mContext.getApplicationContext();
        if (!PhotoShaderNotification.post(app, draft.id)) {
            boolean copied = mEditor.copyPrompt(draft.depth != null);
            mEditor.showSendNote(copied ? R.string.photo_shader_send_blocked : 0);
            return;
        }
        mEditor.showSendNote(R.string.photo_shader_sent);
        // Only a shader never saved: a saved one's settings change on Apply alone.
        if (!draft.isNew || mEditorSaved) return;
        final ShaderStore.Meta meta = draft.meta();
        IO.execute(() -> {
            try {
                ShaderStore.writeMeta(app, draft.id, meta);
            } catch (IOException | RuntimeException e) {
                Logger.logStackTraceWithMessage(LOG_TAG, "Keeping the shader for the notification failed", e);
            }
        });
    }

    /**
     * {@code motion} became the wallpaper outside Done: from the notification (a paste or its
     * Undo), or a photo set by command. It becomes what this sheet opened with, so neither Done nor closing without it
     * writes the old choice back; an editor open on the pasted shader goes to the list, as after
     * Apply, so no stale draft is left to save over it.
     */
    private void appliedFromNotification(@NonNull WallpaperMotion motion) {
        if (mReleased) return;
        mOpened = motion;
        SharedPreferences prefs = prefs();
        if (prefs != null) mOpenedRate = ShaderStore.readVideoRate(prefs);
        mDraftApplied = false;
        mPhotoStale = true;
        boolean moves = motion.moves();
        if (mEditor != null) mEditor.setBackToPhotoVisible(moves);
        if (mVideo != null) mVideo.setBackToPhotoVisible(moves);
        if (mPage == Page.EDITOR && mEditor != null && motion.kind == WallpaperMotion.Kind.SHADER
            && mEditor.id().equals(motion.id)) {
            mEditorSaved = true;
            showList();
        } else if (mPage == Page.LIST && mList != null) {
            mList.bind(readStored());
        }
    }

    /**
     * The notification's Undo put shader {@code id}'s earlier source back (and the earlier
     * wallpaper, through {@link #appliedFromNotification}). An editor open on it holds the undone
     * code: it goes to the list as after an apply, so nothing saves that code back. The shader
     * stays saved.
     */
    private void undoneFromNotification(@NonNull String id) {
        if (mReleased) return;
        if (mPage == Page.EDITOR && mEditor != null && id.equals(mEditor.id())) {
            mEditorSaved = true;
            showList();
        } else if (mPage == Page.LIST && mList != null) {
            mList.bind(readStored());
        }
    }

    /** Where Send to AI's Edit and body tap reach this picker ({@link ShaderEditorRequest}). */
    private final ShaderEditorRequest.Target mRequestTarget = this::openRequested;

    /**
     * Opens the editor on the shader a notification named, on the Shader side. An editor open on
     * another shader with changes stays, and says so; a shader that is gone shows the list.
     */
    private void openRequested(@NonNull ShaderEditorRequest request) {
        if (!mSupported || mReleased || mList == null || mEditor == null) return;
        boolean editorOpen = mPage == Page.EDITOR;
        boolean exists = !VisitShaders.isOff(request.id) && (ShaderStore.sourceFile(mContext, request.id).isFile()
            || (request.photoFlow && ShaderStore.metaFile(mContext, request.id).isFile()));
        ShaderEditorRequest.Landing landing = ShaderEditorRequest.landing(editorOpen,
            request.id.equals(mEditor.id()), editorOpen && mEditor.hasUnsavedEdits(), exists);
        Logger.logInfo(LOG_TAG, "shader door " + request.id + " (photo flow " + request.photoFlow + "): " + landing);
        switch (landing) {
            case STAYS:
                return;
            case KEEPS_EDITS:
                toast(R.string.shader_open_kept_edits);
                return;
            default:
                break;
        }
        if (mKind != WallpaperMotion.Kind.SHADER) showKind(WallpaperMotion.Kind.SHADER);
        else if (mPage != Page.LIST) showList();
        if (landing == ShaderEditorRequest.Landing.EDITOR) openShader(request.id, request.photoFlow);
    }

    @Nullable
    private String heldReason() {
        Supplier<String> s = mHeldReason;
        return s == null ? null : s.get();
    }

    /** The surface shows the page (again); the thumbnails follow their own visibility. */
    public void onShown() {
        if (mReleased || mKind != WallpaperMotion.Kind.SHADER || mPage != Page.LIST) return;
        if (mList != null) mList.bind(readStored());
    }

    // --- Apply, Back to photo ---

    /** A tap on a saved shader's tile: applies it as it is saved; errors open its editor. */
    private void pickShader(@NonNull String id) {
        if (mList == null || mEditor == null || mReleased) return;
        ShaderStore.Meta meta = ShaderStore.readMeta(mContext, id);
        String source = ShaderStore.readText(ShaderStore.sourceFile(mContext, id));
        if (source == null || source.trim().isEmpty()) {
            openShader(id, false);
            return;
        }
        applyShader(new ShaderEditorPage.Draft(id, meta.name, source, meta.quality, meta.rateHz, meta.texture,
            meta.texture, meta.depth, meta.depth, false, false, meta.keepMoving, meta.knobs, meta.about), id);
    }

    /**
     * A tap on an example's tile: applies a copy of it, as Apply does from its editor. A scene
     * drawn over the user's photo takes a copy of the Home photo; with none to take, its editor
     * opens so the Photo row can pick one.
     */
    void pickExample(@NonNull String slug) {
        if (mList == null || mEditor == null || mReleased) return;
        ShaderExamples.Example example = ShaderExamples.find(mContext, slug);
        if (example == null || example.source == null) return;
        // The copy an earlier tap made plays again, so one shader never becomes a row of them.
        String copy = playingCopy(example);
        if (copy != null) {
            pickShader(copy);
            return;
        }
        final ShaderStore.Meta meta = example.meta();
        final String id = ShaderStore.newId();
        final String source = example.source;
        if (!example.overPhoto()) {
            applyShader(new ShaderEditorPage.Draft(id, meta.name, source, meta.quality,
                meta.rateHz, null, null, null, null, true, true, meta.keepMoving, meta.knobs, meta.about), slug);
            return;
        }
        final Context app = mContext.getApplicationContext();
        setBusy(true);
        IO.execute(() -> {
            String photoName = null;
            java.io.File home = WallpaperSlots.homePhoto(app);
            if (home != null && home.isFile()) {
                try {
                    photoName = ShaderStore.importTexture(app, id, Uri.fromFile(home), "home-" + home.getName(),
                        null, null);
                    // The part of the photo Home shows, not its centre.
                    com.termux.app.chrome.FramedPicture.carryFraming(home,
                        new java.io.File(ShaderStore.shaderDir(app, id), photoName));
                } catch (IOException | RuntimeException e) {
                    Logger.logStackTraceWithMessage(LOG_TAG, "Copying the Home photo failed", e);
                }
            }
            final String photo = photoName;
            mRoot.post(() -> {
                if (mReleased || mEditor == null) {
                    // Gone before it was applied: the copy of the photo goes too.
                    if (photo != null) IO.execute(() -> ShaderStore.delete(app, id));
                    return;
                }
                setBusy(false);
                if (photo == null) {
                    openExample(slug);
                    return;
                }
                applyShader(new ShaderEditorPage.Draft(id, meta.name, source, meta.quality,
                    meta.rateHz, photo, null, null, null, true, true, meta.keepMoving, meta.knobs, meta.about), slug);
            });
        });
    }

    /**
     * @param listKey set when the tap came from a tile (the shader's id, or the example's slug): on
     *                errors that shader's editor opens to show them
     */
    private void applyShader(@NonNull ShaderEditorPage.Draft draft, @Nullable String listKey) {
        if (mEditor == null || mReleased) return;
        setBusy(true);
        final Context app = mContext.getApplicationContext();
        final boolean inCard = mSteps != null;
        final VisitShaders visit = VisitShaders.current();
        final int applying = inCard ? visit.applying() : 0;
        IO.execute(() -> {
            List<ShaderErrors.Error> errors = ShaderCheck.run(draft.source);
            final boolean discarded = inCard && visit.discarded(applying);
            if (discarded || ShaderEditorLogic.applyDecision(errors) == ShaderEditorLogic.Decision.STAY) {
                // A picked example's folder holds only the photo copied for it: nothing keeps it.
                if (draft.isExample && listKey != null && draft.texture != null) ShaderStore.delete(app, draft.id);
                mRoot.post(() -> {
                    if (mReleased || mEditor == null) return;
                    setBusy(false);
                    if (discarded) return;
                    if (listKey != null) {
                        if (draft.isExample) openExample(listKey);
                        else openShader(listKey, false);
                    }
                    mEditor.showErrors(errors);
                });
                return;
            }
            // An example is never edited in place: Apply saves a copy (draft.id is a fresh id),
            // its name made different from every saved shader's.
            final ShaderEditorPage.Draft toSave = ShaderEditorLogic.savesAsCopy(draft.isExample, draft.isNew)
                && draft.isExample ? withUniqueName(app, draft) : draft;
            // A shader the user brought in stays when its Apply is undone: nothing else has its text.
            final VisitShaders.Change change;
            boolean saved = false;
            VisitShaders.Change written = null;
            try {
                if (inCard && listKey == null && (!toSave.isNew || toSave.isExample)) {
                    written = visit.applies(app, toSave.id, !toSave.isExample);
                }
                saved = saveShader(app, toSave);
            } catch (IOException e) {
                Logger.logStackTraceWithMessage(LOG_TAG, "Keeping the shader as it was failed", e);
            }
            change = written;
            final boolean done = saved;
            mRoot.post(() -> {
                if (!done && change != null) visit.failed(change);
                if (mReleased || mEditor == null) return;
                if (!done) {
                    setBusy(false);
                    toast(R.string.wallpaper_picker_apply_failed);
                    return;
                }
                mEditorSaved = true;
                if (draft.isExample) mCopies.add(draft.id);
                if (listKey == null) mDraftApplied = true;
                mEditor.showErrors(null);
                previewMotion(WallpaperMotion.shader(draft.id), null, null, change);
            });
        });
    }

    /** Edit mode's visit, which takes back what was done to a saved shader; null outside its card, where nothing does. */
    @Nullable
    private VisitShaders visit() {
        return mSteps == null ? null : VisitShaders.current();
    }

    @NonNull
    private static ShaderEditorPage.Draft withUniqueName(@NonNull Context app, @NonNull ShaderEditorPage.Draft d) {
        List<String> names = new ArrayList<>();
        for (ShaderStore.Entry e : ShaderStore.list(app)) names.add(e.name);
        String unique = ShaderEditorLogic.uniqueName(d.name, names);
        return unique.equals(d.name) ? d : d.withName(unique);
    }

    private static boolean saveShader(@NonNull Context app, @NonNull ShaderEditorPage.Draft d) {
        try {
            ShaderStore.writeSource(app, d.id, d.source);
            ShaderStore.writeMeta(app, d.id, d.meta());
            if (d.savedTexture != null && !d.savedTexture.equals(d.texture)) {
                ShaderStore.removeTexture(app, d.id, d.savedTexture);
            }
            if (d.savedDepth != null && !d.savedDepth.equals(d.depth)) {
                ShaderStore.removeTexture(app, d.id, d.savedDepth);
            }
            return true;
        } catch (IOException | RuntimeException e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Saving the shader failed", e);
            return false;
        }
    }

    /**
     * A pick only writes the choice, so the scene behind the sheet shows it; Done applies it
     * ({@link #commit}) and closing any other way puts the opened-with choice back. In edit
     * mode's card nothing is written: the pick is tried ({@link ScenePreview}), one Undo step.
     */
    void previewMotion(@NonNull WallpaperMotion motion) {
        previewMotion(motion, null, null, null);
    }

    /**
     * The same; {@code staged} holds an imported video only tried (edit mode's card), whose Undo
     * drops it, and {@code change} what was done to a saved shader for it, which is part of the step.
     */
    private void previewMotion(@NonNull WallpaperMotion motion, @Nullable File staged, @Nullable String hint,
                               @Nullable VisitShaders.Change change) {
        if (mReleased) return;
        setBusy(false);
        SharedPreferences prefs = prefs();
        if (prefs == null) {
            toast(R.string.wallpaper_picker_apply_failed);
            return;
        }
        if (mSteps != null) {
            final WallpaperMotion before = readStored();
            final boolean other = staged != null || !before.format().equals(motion.format());
            final Tried tried = other ? new Tried(motion, staged, hint) : null;
            if (tried != null) mTried.add(tried);
            if (change != null) recordChange(change, tried);
            else if (tried != null) mSteps.accept(() -> undoTried(tried));
            // Shown again even when unchanged: an applied draft of the same shader re-reads its source.
            ScenePreview.show(this, motion, staged);
        } else {
            ShaderStore.apply(mContext.getApplicationContext(), prefs, motion);
        }
        mPhotoStale = true;
        boolean moves = motion.moves();
        if (mEditor != null) mEditor.setBackToPhotoVisible(moves);
        if (mVideo != null) mVideo.setBackToPhotoVisible(moves);
        // A previewed shader goes back to the list, where "In use" shows it.
        if (mPage == Page.EDITOR) showList();
        else if (mPage == Page.LIST && mList != null) mList.bind(readStored());
    }

    /** One step for what was done to a saved shader and, with {@code tried}, what plays since. */
    private void recordChange(@NonNull VisitShaders.Change change, @Nullable Tried tried) {
        final VisitShaders visit = VisitShaders.current();
        WallpaperSteps.Back back = () -> {
            visit.undo(change);
            if (tried != null) undoTried(tried);
            shadersChanged(Collections.singleton(change.id));
            return true;
        };
        if (tried != null) mSteps.accept(back);
        else if (mOtherSteps != null) mOtherSteps.accept(back);
    }

    /** The saved shaders {@code ids} were put back or came back: the pages show them as they are now, and no editor stands on an old one. */
    private void shadersChanged(@NonNull Collection<String> ids) {
        VisitShaders.whenWritten(() -> {
            if (mReleased) return;
            if (mPage == Page.EDITOR && mEditor != null && ids.contains(mEditor.id())) showList();
            finishUndo(readStored());
        });
    }

    /** Where each previewed video or shader is recorded as one Undo step (edit mode's journal); null for none. */
    @Nullable private Consumer<WallpaperSteps.Back> mSteps;
    /** The same for a change that is not the choice of what plays: the video's frame rate. */
    @Nullable private Consumer<WallpaperSteps.Back> mOtherSteps;

    /**
     * Each preview of a video or shader goes to {@code motion} with the way back to what it
     * replaced, and a change that leaves the choice alone (the frame rate) to {@code other}.
     */
    public void setStepRecorder(@Nullable Consumer<WallpaperSteps.Back> motion,
                                @Nullable Consumer<WallpaperSteps.Back> other) {
        mSteps = motion;
        mOtherSteps = other;
    }

    /** The activity's system-keyboard hooks, for a field in one of the editor's dialogs. */
    public void setImeHooks(@Nullable Runnable requested, @Nullable Runnable released) {
        mImeRequested = requested;
        mImeReleased = released;
    }

    /**
     * The visit's photo tries as edit mode's wallpaper reports them: a photo tried while a video or
     * shader plays stops that preview (the last choice wins), and Undo of the photo brings the
     * scene back. The photo's own Undo step is edit mode's; here it only stands in the tries.
     */
    @NonNull
    public EditWallpaper.PhotoTries photoTries() {
        return new EditWallpaper.PhotoTries() {
            @Override public void tried(@NonNull File photo) {
                photoTried(photo);
            }

            @Override public void gone(@NonNull File photo) {
                photoGone(photo);
            }

            @Override public void shadersChanged(@NonNull Collection<String> ids) {
                WallpaperLiveHost.this.shadersChanged(ids);
            }

            @Override public void putOpeningBack() {
                playOpening();
                if (!mReleased && mOtherSteps != null) chooseRate(mOpenedRate);
            }

            @Override public void done() {
                SharedPreferences prefs = prefs();
                if (prefs != null) mOpenedRate = ShaderStore.readVideoRate(prefs);
            }
        };
    }

    private void photoTried(@NonNull File photo) {
        if (mReleased || mSteps == null || !readStored().moves()) return;
        mTried.add(new Tried(WallpaperMotion.photo(), null, null, photo));
        ScenePreview.show(this, WallpaperMotion.photo(), null);
        refreshChoice();
    }

    /** Revert: the video, shader or photos the card opened with, as one more try over the others. */
    private void playOpening() {
        if (mReleased || mSteps == null || newestTried() == null || newestTried().opening) return;
        final Tried opening = Tried.opening(mOpened);
        mTried.add(opening);
        mSteps.accept(() -> undoTried(opening));
        playNewest();
        finishUndo(mOpened);
    }

    /** The newest try plays; with none, or the one the card opened with, the stored choice does. */
    private void playNewest() {
        // A shader that is being put back plays once its files are whole.
        VisitShaders.whenWritten(() -> {
            if (mReleased) return;
            Tried newest = newestTried();
            if (newest == null || newest.opening) ScenePreview.clear(this);
            else ScenePreview.show(this, newest.motion, newest.staged);
        });
    }

    private void photoGone(@NonNull File photo) {
        if (mReleased || mSteps == null) return;
        boolean was = false;
        for (int i = mTried.size() - 1; i >= 0; i--) {
            if (photo.equals(mTried.get(i).photo)) {
                mTried.remove(i);
                was = true;
            }
        }
        if (!was) return;
        playNewest();
        refreshChoice();
    }

    /** The pages that name the running choice follow it. */
    private void refreshChoice() {
        boolean moves = readStored().moves();
        if (mEditor != null) mEditor.setBackToPhotoVisible(moves);
        if (mVideo != null) mVideo.setBackToPhotoVisible(moves);
        if (mPage == Page.LIST && mList != null) mList.bind(readStored());
        else if (mPage == Page.VIDEO) refreshVideoState(false);
    }

    /** One choice edit mode's card tried: a staged video carries its folder and hint. */
    private static final class Tried {
        @NonNull final WallpaperMotion motion;
        @Nullable final File staged;
        @Nullable final String hint;
        /** The photo a photo try is for (it carries no step of its own here); null for any other try. */
        @Nullable final File photo;
        /** Revert's: the choice the card opened with, over the tries it put away. */
        final boolean opening;

        Tried(@NonNull WallpaperMotion motion, @Nullable File staged, @Nullable String hint) {
            this(motion, staged, hint, null);
        }

        Tried(@NonNull WallpaperMotion motion, @Nullable File staged, @Nullable String hint, @Nullable File photo) {
            this(motion, staged, hint, photo, false);
        }

        @NonNull
        static Tried opening(@NonNull WallpaperMotion motion) {
            return new Tried(motion, null, null, null, true);
        }

        private Tried(@NonNull WallpaperMotion motion, @Nullable File staged, @Nullable String hint,
                      @Nullable File photo, boolean opening) {
            this.opening = opening;
            this.motion = motion;
            this.staged = staged;
            this.hint = hint;
            this.photo = photo;
        }
    }

    /** What the card's visit tried, oldest first; the newest plays. Main thread. */
    private final List<Tried> mTried = new ArrayList<>();
    /** This visit's staging folder name ({@link VideoStaging}). */
    private final String mVisit = VideoStaging.newVisit();

    @Nullable
    private Tried newestTried() {
        return mTried.isEmpty() ? null : mTried.get(mTried.size() - 1);
    }

    @Nullable
    private File newestStaged() {
        Tried t = newestTried();
        return t == null ? null : t.staged;
    }

    /**
     * The journal's Undo of a try: it stops, the one before it (or the stored choice) plays again,
     * and a staged import's files go on the worker. Nothing stored changes, nothing waits.
     */
    private boolean undoTried(@NonNull Tried tried) {
        if (mReleased) return true;
        if (!mTried.remove(tried)) return true;
        if (tried.staged != null) {
            mPrepCancel.set(true);
            final File staged = tried.staged;
            // A try rebound to a folder under video/ (a failed Done's retry) is forgotten, not deleted.
            if (VideoStaging.inside(VideoStaging.visitDir(mContext.getApplicationContext(), mVisit), staged)) {
                IO.execute(() -> VideoStaging.drop(staged));
            }
        }
        playNewest();
        shadersChanged(Collections.emptySet());
        return true;
    }

    private void finishUndo(@NonNull WallpaperMotion before) {
        if (mReleased) return;
        mPhotoStale = true;
        boolean moves = before.moves();
        if (mEditor != null) mEditor.setBackToPhotoVisible(moves);
        if (mVideo != null) mVideo.setBackToPhotoVisible(moves);
        if (mPage == Page.LIST && mList != null) mList.bind(readStored());
        else if (mPage == Page.VIDEO) refreshVideoState(false);
    }

    /** Starts {@code motion} and puts its still on Home and Lock where that applies; it becomes the opened-with state. */
    private void commitMotion(@NonNull WallpaperMotion motion, @NonNull LiveWallpaperApplier.Callback cb) {
        if (!mReleased) setBusy(true);
        boolean also = mPicker.alsoPhone().isChecked();
        final LiveWallpaperApplier.Callback applied = result -> {
            if (!mReleased) setBusy(false);
            if (result == LiveWallpaperApplier.Result.SET) mListener.onSystemWallpaperChanged();
            if (!mReleased) {
                if (result == LiveWallpaperApplier.Result.STILL_FAILED) toast(R.string.live_still_failed);
                else if (result == LiveWallpaperApplier.Result.FAILED) toast(R.string.wallpaper_picker_apply_failed);
                mPhotoStale = true;
                if (mEditor != null) mEditor.setBackToPhotoVisible(true);
                if (mVideo != null) mVideo.setBackToPhotoVisible(true);
            }
            if (result != LiveWallpaperApplier.Result.FAILED) {
                mOpened = motion;
                SharedPreferences prefs = prefs();
                if (prefs != null) mOpenedRate = ShaderStore.readVideoRate(prefs);
                mDraftApplied = false;
            }
            cb.onDone(result);
        };
        if (mApplyOverride != null) mApplyOverride.accept(motion, applied);
        else LiveWallpaperApplier.useMotion(mContext, motion, mHomeApp, also, applied);
    }

    /** Tests: answers Done's apply in place of the applier. */
    @Nullable BiConsumer<WallpaperMotion, LiveWallpaperApplier.Callback> mApplyOverride;

    private void backToPhoto() {
        if (mReleased) return;
        if (mSteps != null) {
            // Edit mode's card: a preview and one Undo step like any pick; Done puts the photos
            // back on the phone, and closing without it brings the scene back.
            previewMotion(WallpaperMotion.photo());
            if (mPage == Page.VIDEO) showVideo();
            return;
        }
        // A deliberate button, not a pick: the photo is what the sheet goes back to from here on.
        mOpened = WallpaperMotion.photo();
        mDraftApplied = false;
        setBusy(true);
        LiveWallpaperApplier.backToPhoto(mContext, result -> {
            if (mReleased) return;
            setBusy(false);
            mPhotoStale = true;
            if (result == LiveWallpaperApplier.Result.SET) mListener.onSystemWallpaperChanged();
            else if (result == LiveWallpaperApplier.Result.FAILED) toast(R.string.wallpaper_picker_apply_failed);
            // Back on the list (or the video page), with nothing in use.
            if (mPage == Page.EDITOR) showList();
            else if (mPage == Page.VIDEO) showVideo();
            else if (mList != null) mList.bind(readStored());
        });
    }

    /** Writes the shader as the editor shows it as a file, and opens the share sheet with it. */
    private void shareShader(@NonNull ShaderEditorPage.Draft d) {
        if (mReleased) return;
        final Context app = mContext.getApplicationContext();
        final ShaderLook look = ShaderLook.resolve(mContext);
        setBusy(true);
        IO.execute(() -> {
            File file = SceneExport.write(app, d.meta(), d.source, look);
            Uri uri = null;
            if (file != null) {
                try {
                    uri = androidx.core.content.FileProvider.getUriForFile(app,
                        com.termux.app.ShareFileProvider.AUTHORITY, file);
                } catch (IllegalArgumentException e) {
                    uri = null;
                }
            }
            final Uri shared = uri;
            mRoot.post(() -> {
                if (mReleased) return;
                setBusy(false);
                if (shared == null) {
                    toast(R.string.shader_share_failed);
                    return;
                }
                Intent send = new Intent(Intent.ACTION_SEND)
                    .setType("application/octet-stream")
                    .putExtra(Intent.EXTRA_STREAM, shared)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                try {
                    mContext.startActivity(Intent.createChooser(send,
                        mContext.getString(R.string.shader_share_chooser)));
                } catch (RuntimeException e) {
                    toast(R.string.shader_share_failed);
                }
            });
        });
    }

    private void deleteShader(@NonNull String id) {
        if (mReleased) return;
        final Context app = mContext.getApplicationContext();
        if (mSteps != null) {
            deleteInCard(id);
            return;
        }
        mEditorSaved = true;
        mCopies.remove(id);
        if (mOpened.kind == WallpaperMotion.Kind.SHADER && id.equals(mOpened.id)) mOpened = WallpaperMotion.photo();
        if (LiveSceneLogic.inUse(readStored(), id)) {
            mOpened = WallpaperMotion.photo();
            mDraftApplied = false;
            // The running shader goes: the photo is back first, so nothing draws a deleted shader.
            setBusy(true);
            LiveWallpaperApplier.backToPhoto(mContext, result -> {
                if (mReleased) return;
                setBusy(false);
                mPhotoStale = true;
                if (result == LiveWallpaperApplier.Result.SET) mListener.onSystemWallpaperChanged();
                deleteThenShowList(app, id);
            });
        } else {
            deleteThenShowList(app, id);
        }
    }

    /** Edit mode's card: off the list at once, as one step; where it plays, the photo does instead. */
    private void deleteInCard(@NonNull String id) {
        final boolean plays = LiveSceneLogic.inUse(readStored(), id);
        VisitShaders.Change change = VisitShaders.current().delete(mContext, id);
        if (plays) {
            previewMotion(WallpaperMotion.photo(), null, null, change);
        } else {
            recordChange(change, null);
            showList();
        }
    }

    /** The folder is gone before the list reads again, so the deleted shader does not come back as a tile. */
    private void deleteThenShowList(@NonNull Context app, @NonNull String id) {
        IO.execute(() -> {
            ShaderStore.delete(app, id);
            mRoot.post(() -> {
                if (!mReleased) showList();
            });
        });
    }

    /**
     * Where the shader's photo comes from: the gallery, or a made Layered photo, which brings its
     * depth map and subject mask along (ticket 476). With no Layered photo it is the gallery at once.
     */
    private void offerPhotoSources(@NonNull String id) {
        final Context app = mContext.getApplicationContext();
        IO.execute(() -> {
            final List<LayeredStore.Entry> made = LayeredStore.list(app);
            mRoot.post(() -> {
                if (mReleased || mEditor == null || !id.equals(mEditor.id())) return;
                if (made.isEmpty()) {
                    launchGallery(id);
                    return;
                }
                String[] labels = new String[made.size() + 1];
                labels[0] = mContext.getString(R.string.shader_photo_gallery);
                java.text.DateFormat format = java.text.DateFormat.getDateTimeInstance(
                    java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT);
                for (int i = 0; i < made.size(); i++) {
                    long at = made.get(i).choices.createdAtMs;
                    labels[i + 1] = mContext.getString(R.string.shader_photo_layered,
                        at > 0L ? format.format(new Date(at)) : String.valueOf(i + 1));
                }
                new MaterialAlertDialogBuilder(mContext)
                    .setTitle(R.string.shader_photo_source_title)
                    .setItems(labels, (dialog, which) -> {
                        if (which == 0) launchGallery(id);
                        else importLayered(id, made.get(which - 1).id);
                    })
                    .show();
            });
        });
    }

    private void launchGallery(@NonNull String id) {
        ActivityResultLauncher<PickVisualMediaRequest> launcher = mTextureLauncher;
        if (launcher == null) return;
        mTextureTarget = id;
        mAwaitingResult = true;
        launcher.launch(new PickVisualMediaRequest.Builder()
            .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE).build());
    }

    /**
     * A Layered photo was chosen as the shader's photo: its photo and depth map are copied in as a
     * gallery pick copies them, and a link to it is written so the shader also gets its subject
     * mask and the widget behind it ({@link ShaderLayeredLink}). No model runs.
     */
    private void importLayered(@NonNull String id, @NonNull String layeredId) {
        if (mReleased || mEditor == null) return;
        final Context app = mContext.getApplicationContext();
        final ShaderEditorPage.Draft d = mEditor.draft();
        final String previousDepth = ShaderEditorLogic.unsavedFileToDrop(d.depth, d.savedDepth);
        final VisitShaders visit = visit();
        IO.execute(() -> {
            String photoName = null;
            String depthName = null;
            try {
                if (visit != null) visit.drafts(app, id);
                java.io.File dir = LayeredStore.dir(app, layeredId);
                java.io.File photo = LayeredStore.photoIn(dir);
                java.io.File depth = new java.io.File(dir, LayeredStore.DEPTH_FILE);
                if (photo != null) {
                    photoName = ShaderStore.importTexture(app, id, Uri.fromFile(photo),
                        "layered-" + photo.getName(), null, null);
                    if (depth.isFile()) {
                        depthName = ShaderStore.importDepth(app, id, Uri.fromFile(depth),
                            "layered-" + LayeredStore.DEPTH_FILE, previousDepth, photoName);
                    }
                    ShaderLayeredLink.write(app, id, new ShaderLayeredLink(photoName, layeredId));
                }
            } catch (IOException | RuntimeException e) {
                Logger.logStackTraceWithMessage(LOG_TAG, "Copying the Layered photo failed", e);
                photoName = null;
            }
            final String photoStored = photoName;
            final String depthStored = depthName;
            mRoot.post(() -> {
                if (mReleased || mEditor == null || !id.equals(mEditor.id())) return;
                if (photoStored == null) {
                    toast(R.string.shader_texture_failed);
                    return;
                }
                mEditor.setTexture(photoStored);
                if (depthStored != null) mEditor.setDepth(depthStored);
            });
        });
    }

    private void setBusy(boolean busy) {
        if (mEditor != null) mEditor.setBusy(busy);
        if (mList != null) mList.setBusy(busy);
        if (mVideo != null) mVideo.setBusy(busy);
    }

    // --- the pickers' results ---

    private void registerLaunchers() {
        ComponentActivity activity = activityOf(mContext);
        if (activity == null) return;
        String prefix = "tl_wallpaper_live_" + System.identityHashCode(this) + "_";
        mImportLauncher = activity.getActivityResultRegistry().register(prefix + "import",
            new ActivityResultContracts.OpenDocument(), this::onShaderFilePicked);
        mTextureLauncher = activity.getActivityResultRegistry().register(prefix + "texture",
            new ActivityResultContracts.PickVisualMedia(), this::onTexturePicked);
        mDepthLauncher = activity.getActivityResultRegistry().register(prefix + "depth",
            new ActivityResultContracts.PickVisualMedia(), this::onDepthPicked);
        mVideoLauncher = activity.getActivityResultRegistry().register(prefix + "video",
            new ActivityResultContracts.OpenDocument(), this::onVideoPicked);
        mSceneLauncher = activity.getActivityResultRegistry().register(prefix + "scene",
            new ActivityResultContracts.StartActivityForResult(), this::onSceneAdded);
        mPhotoFramingLauncher = activity.getActivityResultRegistry().register(prefix + "photo_framing",
            new WallpaperFramingActivity.Contract(), this::onPhotoFramed);
    }

    @Nullable
    private static ComponentActivity activityOf(@NonNull Context context) {
        Context c = context;
        while (c instanceof ContextWrapper) {
            if (c instanceof ComponentActivity) return (ComponentActivity) c;
            c = ((ContextWrapper) c).getBaseContext();
        }
        return null;
    }

    private void onShaderFilePicked(@Nullable Uri uri) {
        mAwaitingResult = false;
        if (uri == null || mReleased || mEditor == null) return;
        final Context app = mContext.getApplicationContext();
        IO.execute(() -> {
            // A shader wallpaper package (a zip) opens its import preview instead.
            final boolean scene = isZip(app, uri);
            String text = scene ? null : readText(app, uri);
            mRoot.post(() -> {
                if (mReleased || mEditor == null) return;
                if (scene) openScene(uri);
                else if (text == null) toast(R.string.shader_import_failed);
                else mEditor.setSource(text);
            });
        });
    }

    /** A shader wallpaper package from Import: its card, answering with the shader it added. */
    private void openScene(@NonNull Uri uri) {
        openScene(uri, null);
    }

    /** As above; a gallery download carries the sha256 its index gave, which the card checks. */
    private void openScene(@NonNull Uri uri, @Nullable String sha256) {
        ActivityResultLauncher<Intent> launcher = mSceneLauncher;
        if (launcher == null) {
            toast(R.string.shader_import_unavailable);
            return;
        }
        mAwaitingResult = true;
        Intent intent = SceneImportActivity.pickIntent(mContext, uri);
        if (sha256 != null) intent.putExtra(SceneImportActivity.EXTRA_SHA256, sha256);
        launcher.launch(intent);
    }

    /** A gallery tile: downloads its package into the cache, then opens its card. */
    private void getScene(@NonNull SceneGallery.Entry entry) {
        if (mReleased) return;
        final Context app = mContext.getApplicationContext();
        setBusy(true);
        // Its own thread: a slow download holds none of the sheet's other reads and writes.
        DOWNLOAD.execute(() -> {
            File file = null;
            try {
                byte[] bytes = SceneGallery.fetch(entry.pkg, SceneImportActivity.MAX_PACKAGE_BYTES);
                File dir = new File(app.getCacheDir(), "gallery");
                if (bytes != null && (dir.isDirectory() || dir.mkdirs())) {
                    file = new File(dir, entry.slug + ScenePackage.EXTENSION);
                    try (FileOutputStream out = new FileOutputStream(file, false)) {
                        out.write(bytes);
                    }
                }
            } catch (IOException | RuntimeException e) {
                Logger.logStackTraceWithMessage(LOG_TAG, "Downloading a gallery scene failed", e);
                file = null;
            }
            final File got = file;
            mRoot.post(() -> {
                if (mReleased) return;
                setBusy(false);
                if (got == null) toast(R.string.shader_gallery_get_failed);
                else openScene(Uri.fromFile(got), entry.sha256);
            });
        });
    }

    /** The card added a shader: it is tried as its tile's tap would, or opened to pick its photo. */
    private void onSceneAdded(@Nullable androidx.activity.result.ActivityResult result) {
        mAwaitingResult = false;
        if (mReleased || result == null || result.getData() == null) return;
        String id = result.getData().getStringExtra(SceneImportActivity.RESULT_ID);
        if (id == null) return;
        if (result.getData().getBooleanExtra(SceneImportActivity.RESULT_NEEDS_PHOTO, false)) openShader(id, false);
        else pickShader(id);
    }

    private static boolean isZip(@NonNull Context app, @NonNull Uri uri) {
        try (InputStream in = app.getContentResolver().openInputStream(uri)) {
            if (in == null) return false;
            byte[] head = new byte[4];
            int got = 0;
            int n;
            while (got < 4 && (n = in.read(head, got, 4 - got)) > 0) got += n;
            return got == 4 && head[0] == 'P' && head[1] == 'K' && head[2] == 3 && head[3] == 4;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    @Nullable
    private static String readText(@NonNull Context app, @NonNull Uri uri) {
        try (InputStream in = app.getContentResolver().openInputStream(uri)) {
            if (in == null) return null;
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                if (out.size() > MAX_IMPORT_BYTES) return null;
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Reading the shader file failed", e);
            return null;
        }
    }

    /**
     * A shader's photo was picked: it goes to the framing step, which keeps it whole and records
     * where the home view is (ADR 0047); then it becomes the texture. With no way to open the step
     * the photo is copied as it always was.
     */
    private void onTexturePicked(@Nullable Uri uri) {
        final String id = mTextureTarget;
        mTextureTarget = null;
        mAwaitingResult = false;
        if (uri == null || id == null || mReleased || mEditor == null) return;
        final ActivityResultLauncher<WallpaperFramingActivity.Request> framing = mPhotoFramingLauncher;
        if (framing == null) {
            importTexture(uri, id);
            return;
        }
        final Context app = mContext.getApplicationContext();
        final VisitShaders visit = visit();
        IO.execute(() -> {
            ShaderStore.discardPendingPhoto(app, id);
            try {
                // Before the framed photo waits among the files.
                if (visit != null) visit.drafts(app, id);
            } catch (IOException e) {
                Logger.logStackTraceWithMessage(LOG_TAG, "Keeping the shader as it was failed", e);
                mRoot.post(() -> toast(R.string.shader_texture_failed));
                return;
            }
            //noinspection ResultOfMethodCallIgnored
            ShaderStore.shaderDir(app, id).mkdirs();
            mRoot.post(() -> {
                if (mReleased || mEditor == null || !id.equals(mEditor.id())) return;
                int[] size = ManagedWallpaper.portraitSize(app);
                mFramingPhoto = uri;
                mFramingPhotoId = id;
                mAwaitingResult = true;
                framing.launch(WallpaperFramingActivity.Request.shaderPhoto(uri, size[0], size[1],
                    ShaderStore.pendingPhoto(app, id)));
            });
        });
    }

    /** The framing step ended: Apply adopts the framed photo; Cancel leaves the photo as it was; a failed step copies the photo unframed. */
    private void onPhotoFramed(@Nullable Integer resultCode) {
        final Uri uri = mFramingPhoto;
        final String id = mFramingPhotoId;
        mFramingPhoto = null;
        mFramingPhotoId = null;
        mAwaitingResult = false;
        final Context app = mContext.getApplicationContext();
        if (uri == null || id == null) return;
        if (mReleased || mEditor == null || !id.equals(mEditor.id())
            || (resultCode != null && resultCode == Activity.RESULT_CANCELED)) {
            IO.execute(() -> ShaderStore.discardPendingPhoto(app, id));
            return;
        }
        final String depthName = mEditor.draft().depth;
        final VisitShaders visit = visit();
        IO.execute(() -> {
            String stored = null;
            if (resultCode != null && resultCode == Activity.RESULT_OK) {
                try {
                    if (visit != null) visit.drafts(app, id);
                    stored = ShaderStore.adoptPendingPhoto(app, id, displayName(app, uri), depthName);
                } catch (IOException | RuntimeException e) {
                    Logger.logStackTraceWithMessage(LOG_TAG, "Adopting the framed photo failed", e);
                }
            }
            if (stored == null) {
                ShaderStore.discardPendingPhoto(app, id);
                mRoot.post(() -> importTexture(uri, id));
                return;
            }
            final String name = stored;
            mRoot.post(() -> {
                if (mReleased || mEditor == null || !id.equals(mEditor.id())) return;
                mEditor.setTexture(name);
            });
        });
    }

    private void importTexture(@NonNull Uri uri, @NonNull String id) {
        if (mReleased || mEditor == null) return;
        final Context app = mContext.getApplicationContext();
        final String depthName = mEditor.draft().depth;
        final VisitShaders visit = visit();
        IO.execute(() -> {
            String stored = null;
            try {
                if (visit != null) visit.drafts(app, id);
                stored = ShaderStore.importTexture(app, id, uri, displayName(app, uri), null, depthName);
            } catch (IOException | RuntimeException e) {
                Logger.logStackTraceWithMessage(LOG_TAG, "Copying the texture failed", e);
            }
            final String name = stored;
            mRoot.post(() -> {
                if (mReleased || mEditor == null || !id.equals(mEditor.id())) return;
                if (name == null) toast(R.string.shader_texture_failed);
                else mEditor.setTexture(name);
            });
        });
    }

    private void onDepthPicked(@Nullable Uri uri) {
        final String id = mDepthTarget;
        mDepthTarget = null;
        mAwaitingResult = false;
        if (uri == null || id == null || mReleased || mEditor == null) return;
        final Context app = mContext.getApplicationContext();
        final ShaderEditorPage.Draft d = mEditor.draft();
        // A depth picked here and not saved is replaced; a saved one goes on Apply.
        final String previous = ShaderEditorLogic.unsavedFileToDrop(d.depth, d.savedDepth);
        final VisitShaders visit = visit();
        IO.execute(() -> {
            String stored = null;
            try {
                if (visit != null) visit.drafts(app, id);
                stored = ShaderStore.importDepth(app, id, uri, displayName(app, uri), previous, d.texture);
            } catch (IOException | RuntimeException e) {
                Logger.logStackTraceWithMessage(LOG_TAG, "Copying the depth image failed", e);
            }
            final String name = stored;
            mRoot.post(() -> {
                if (mReleased || mEditor == null || !id.equals(mEditor.id())) return;
                if (name == null) toast(R.string.shader_texture_failed);
                else mEditor.setDepth(name);
            });
        });
    }

    @Nullable
    private static String displayName(@NonNull Context app, @NonNull Uri uri) {
        ContentResolver cr = app.getContentResolver();
        try (Cursor c = cr.query(uri, new String[] {OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) return c.getString(0);
        } catch (RuntimeException ignored) {
            // No name: the texture is stored under a plain one.
        }
        return null;
    }

    /**
     * A video or GIF was picked: a still frame of it goes to the framing step, which opens on the
     * fit the video has always had (ADR 0047); then it is imported. With no frame to show, or no
     * way to open the step, the video is imported as it always was.
     */
    private void onVideoPicked(@Nullable Uri uri) {
        mAwaitingResult = false;
        if (uri == null || mReleased || mVideo == null) return;
        final VideoFramingDoor door = mVideoFramingDoor;
        if (door == null) {
            importPicked(uri);
            return;
        }
        final Context app = mContext.getApplicationContext();
        IO.execute(() -> {
            VideoFramingStore.discardPending(app);
            boolean framed = VideoFramingStore.writeFrame(app, uri, VideoImport.isGif(displayName(app, uri)));
            mRoot.post(() -> {
                if (mReleased || mVideo == null) return;
                if (!framed) {
                    importPicked(uri);
                    return;
                }
                int[] size = ManagedWallpaper.portraitSize(app);
                if (!door.launch(uri, WallpaperFramingActivity.Request.video(
                        Uri.fromFile(VideoFramingStore.frameFile(app)), size[0], size[1],
                        VideoFramingStore.pending(app)))) {
                    importPicked(uri);
                }
            });
        });
    }

    /**
     * The framing step for {@code uri} ended. The activity hands it to the host up now, which
     * need not be the one that launched it: the picker turns to Video, Apply (or a fit left as it
     * opened) imports the video, Cancel leaves everything as it was. False when this host was let
     * go and did nothing.
     */
    public boolean takeFramedVideo(@NonNull Uri uri, @Nullable Integer resultCode) {
        if (mReleased || mVideo == null) return false;
        mFramedVideoTaken = true;
        if (mKind != WallpaperMotion.Kind.VIDEO) showKind(WallpaperMotion.Kind.VIDEO);
        if (resultCode != null && resultCode == Activity.RESULT_CANCELED) {
            final Context app = mContext.getApplicationContext();
            IO.execute(() -> VideoFramingStore.discardPending(app));
            return true;
        }
        // A step that failed leaves no framing pending: the video keeps its fit.
        importPicked(uri);
        return true;
    }

    private void importPicked(@NonNull Uri uri) {
        mPrepCancel.set(true);
        mPrepRate = 0;
        mPrepToken++;
        mVideo.startImport();
        mVideo.setHint(null);
        final Context app = mContext.getApplicationContext();
        final VideoSource source = mVideoSource;
        final SharedPreferences ratePrefs = prefs();
        final int rate = ratePrefs == null ? 30 : ShaderStore.readVideoRate(ratePrefs);
        // Edit mode's card imports into the visit's staging: the stored video stays as it is
        // until Done, and Undo, Back and Revert only drop the try.
        final String visit = mSteps != null ? mVisit : null;
        IO.execute(() -> {
            final File staged = visit == null ? null : VideoStaging.newImport(app, visit);
            if (visit != null && staged == null) {
                VideoFramingStore.discardPending(app);
                mRoot.post(() -> {
                    if (mReleased || mVideo == null) return;
                    mVideo.endImport();
                    mVideo.setHint(mContext.getString(R.string.video_failed));
                });
                return;
            }
            final boolean gif = VideoImport.isGif(displayName(app, uri));
            mRoot.post(() -> {
                if (!mReleased && mVideo != null) mVideo.setImportRate(gif ? 0 : rate);
            });
            VideoSource.Result result;
            try {
                VideoSource.Progress progress = fraction -> mRoot.post(() -> {
                    if (!mReleased && mVideo != null) mVideo.onImportProgress(fraction);
                });
                result = staged != null ? source.importInto(app, uri, progress, staged)
                    : source.importFile(app, uri, progress);
            } catch (RuntimeException e) {
                Logger.logStackTraceWithMessage(LOG_TAG, "Importing the video failed", e);
                result = new VideoSource.Result(false, null, null, null);
            }
            final VideoSource.Result done = result;
            final boolean ok = done.ok && done.name != null;
            // The framing the step wrote belongs to this video; a failed import drops it.
            if (ok && staged != null) VideoFramingStore.adoptPending(app, staged);
            else if (ok) VideoFramingStore.adoptPending(app);
            else VideoFramingStore.discardPending(app);
            if (!ok && staged != null) VideoStaging.drop(staged);
            mRoot.post(() -> {
                if (mReleased) {
                    // The card went while this imported: its try goes (Back dropped the rest).
                    if (staged != null && ok) IO.execute(() -> VideoStaging.drop(staged));
                    return;
                }
                if (mVideo == null) return;
                if (!ok) {
                    mVideo.endImport();
                    mVideo.setHint(done.error != null ? done.error : mContext.getString(R.string.video_failed));
                    return;
                }
                WallpaperMotion imported = WallpaperMotion.video(done.name);
                mVideo.endImport();
                if (staged != null) {
                    previewMotion(imported, staged, done.hint, null);
                } else {
                    SharedPreferences prefs = prefs();
                    if (prefs != null) prefs.edit().putString(KEY_VIDEO_HINT, done.hint == null ? "" : done.hint).apply();
                    if (LivePreviewLogic.importCommitsAtOnce(mOpened)) {
                        // Importing deleted the previous video's files: over a video there is nothing to go back to.
                        commitMotion(imported, r -> {});
                    } else {
                        previewMotion(imported);
                    }
                }
                mVideo.setHint(videoStatus(done.name, done.hint));
                refreshVideoState(false);
            });
        });
    }

    /** "In use: name" and, under it, the import's one-line hint. */
    @NonNull
    private String videoStatus(@NonNull String name, @Nullable String hint) {
        String line = mContext.getString(R.string.video_in_use, name);
        return hint == null || hint.isEmpty() ? line : line + "\n" + hint;
    }

    private void toast(@StringRes int res) {
        com.termux.app.notice.AppNotice.show(mContext, com.termux.app.notice.AppNoticeItem.Kind.ERROR,
            R.drawable.ic_rl_wallpaper, mContext.getString(res), null, true);
    }

    /** The app's preferences store, or null when it cannot be built. */
    @Nullable
    private SharedPreferences prefs() {
        try {
            TermuxAppSharedPreferences p = TermuxAppSharedPreferences.build(mContext.getApplicationContext(), false);
            if (p != null) return p.getSharedPreferences();
        } catch (RuntimeException e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Reading the wallpaper preferences failed", e);
        }
        return null;
    }

    /**
     * What plays: the newest try of edit mode's card, else the stored choice. A Revert plays the
     * stored choice too, which a command may have changed since the card opened.
     */
    @NonNull
    private WallpaperMotion readStored() {
        Tried newest = newestTried();
        if (newest != null && !newest.opening) return newest.motion;
        SharedPreferences prefs = prefs();
        return prefs == null ? WallpaperMotion.photo() : ShaderStore.readMotion(prefs);
    }

    /** The hint line of the video that plays: a staged try's own, else the stored one's. */
    @Nullable
    private String videoHint(@Nullable SharedPreferences prefs) {
        Tried newest = newestTried();
        if (newest != null && newest.staged != null) return newest.hint;
        return prefs == null ? null : prefs.getString(KEY_VIDEO_HINT, null);
    }

    // --- tests ---

    @NonNull
    WallpaperMotion.Kind kind() {
        return mKind;
    }

    @Nullable
    ShaderListPage list() {
        return mList;
    }

    @Nullable
    ShaderEditorPage editor() {
        return mEditor;
    }

    @Nullable
    VideoPage video() {
        return mVideo;
    }

    boolean editorShown() {
        return mPage == Page.EDITOR;
    }
}
