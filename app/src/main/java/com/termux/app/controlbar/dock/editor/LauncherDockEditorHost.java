package com.termux.app.controlbar.dock.editor;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Resources;

import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.controlbar.dock.DockExtraKeysSource;
import com.termux.app.controlbar.dock.DockLayoutKind;
import com.termux.app.controlbar.dock.DockLayoutStore;
import com.termux.app.controlbar.dock.DockLayouts;
import com.termux.app.controlbar.dock.DockNames;
import com.termux.app.controlbar.dock.edit.DockEditSession;
import com.termux.app.controlbar.dock.edit.DockLayoutSink;
import com.termux.app.launcher.data.LauncherAppDataProvider;
import com.termux.app.launcher.data.LauncherConfigRepository;
import com.termux.app.launcher.model.LauncherAppEntry;
import com.termux.app.launcher.model.PinnedAppItem;
import com.termux.app.launcher.model.PinnedItem;
import com.termux.shared.termux.TermuxConstants;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * The Dock editor's host at the activity's control-bar seam: the Dock layout store and its shipped
 * layouts, the stage, the apps, the clipboard, and the editor's views joining the EDITOR layer.
 * The activity hands in only what it alone knows: the layout of the window in front, whether the
 * keyboard is up, and its system-ime Hold.
 */
public final class LauncherDockEditorHost implements DockEditorController.Host, DockEditorApps {

    @NonNull private final Activity mActivity;
    @NonNull private final DockEditorStage mStage;
    @NonNull private final Supplier<DockLayoutKind> mFrontKind;
    @NonNull private final BooleanSupplier mTyping;
    @NonNull private final Runnable mSystemIme;
    @NonNull private final BooleanSupplier mSystemImeOwned;
    @NonNull private final BooleanSupplier mRail;
    @NonNull private final BooleanSupplier mOldStrip;
    @NonNull private final java.util.function.IntSupplier mDockInk;
    @Nullable private final com.termux.app.surfaces.EditSurfaceLook.Glass mSheetGlass;
    /** Runs a job off the main thread; false when it cannot. */
    @NonNull private final Predicate<Runnable> mBackground;
    @NonNull private final DockLayoutStore mStore;
    /** The fingerprint of the extra keys the "Your extra keys" card was answered for. */
    private static final String EXTRA_KEYS_ANSWERED = "dock_editor_extra_keys_answered";

    public LauncherDockEditorHost(@NonNull Activity activity, @NonNull DockEditorStage stage,
                                  @NonNull Supplier<DockLayoutKind> frontKind, @NonNull BooleanSupplier typing,
                                  @NonNull Runnable systemIme, @NonNull BooleanSupplier systemImeOwned,
                                  @NonNull BooleanSupplier rail,
                                  @NonNull BooleanSupplier oldStrip, @NonNull Predicate<Runnable> background,
                                  @NonNull java.util.function.IntSupplier dockInk,
                                  @Nullable com.termux.app.surfaces.EditSurfaceLook.Glass sheetGlass) {
        mSheetGlass = sheetGlass;
        mDockInk = dockInk;
        mRail = rail;
        mOldStrip = oldStrip;
        mBackground = background;
        mActivity = activity;
        mStage = stage;
        mFrontKind = frontKind;
        mTyping = typing;
        mSystemIme = systemIme;
        mSystemImeOwned = systemImeOwned;
        mStore = DockLayoutStore.shared(activity);
    }

    @NonNull @Override public DockEditorStage stage() { return mStage; }
    @NonNull @Override public DockLayouts layouts() { return mStore.current(); }
    @NonNull @Override public DockLayouts shipped() { return mStore.shipped(); }
    @NonNull @Override public DockEditSession.Sink sink() { return new DockLayoutSink(mStore); }
    @NonNull @Override public List<String> launcherActions() { return withFace(mActivity, DockNames.INSTANCE.actionIds()); }

    /** The ids that have a name or an icon to show: nothing nameless is offered. */
    @NonNull
    static List<String> withFace(@NonNull Context context, @NonNull List<String> ids) {
        List<String> out = new ArrayList<>();
        for (String id : ids) {
            if (com.termux.app.controlbar.ControlBar.actionName(context, id) != null
                || com.termux.app.controlbar.ControlBar.toolGlyph(context, com.termux.app.controlbar.dock.DockAct.action(id)) != null) {
                out.add(id);
            }
        }
        return out;
    }
    @NonNull @Override public DockLayoutKind frontKind() { return mFrontKind.get(); }
    @Override public boolean typing() { return mTyping.getAsBoolean(); }
    @Override public int dockInk() { return mDockInk.getAsInt(); }

    @Override
    public void copyText(@NonNull String text) {
        ClipboardManager clipboard = (ClipboardManager) mActivity.getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) clipboard.setPrimaryClip(ClipData.newPlainText("terl.conf", text));
    }

    @Override
    public void readExtraKeys(@NonNull Consumer<DockExtraKeysSource.Pages> answer) {
        // The file is read on the activity's background thread; the answer comes back on the main one.
        boolean queued = mBackground.test(() -> {
            DockExtraKeysSource.Pages pages = DockExtraKeysSource.read(mActivity);
            mActivity.runOnUiThread(() -> answer.accept(pages));
        });
        if (!queued) answer.accept(null);
    }

    @Override public boolean oldStripShown() { return mOldStrip.getAsBoolean(); }
    @Override public boolean dockIsRail() { return mRail.getAsBoolean(); }

    @Nullable
    @Override
    public String extraKeysAnswered() {
        return preferences().getString(EXTRA_KEYS_ANSWERED, null);
    }

    /** The launcher's ordinary preferences; {@code apply()} writes in the background. */
    @Override
    public void rememberExtraKeys(@Nullable String fingerprint) {
        SharedPreferences.Editor editor = preferences().edit();
        if (fingerprint == null) editor.remove(EXTRA_KEYS_ANSWERED);
        else editor.putString(EXTRA_KEYS_ANSWERED, fingerprint);
        editor.apply();
    }

    @NonNull
    private SharedPreferences preferences() {
        return mActivity.getSharedPreferences(
            TermuxConstants.TERMUX_DEFAULT_PREFERENCES_FILE_BASENAME_WITHOUT_EXTENSION, Context.MODE_PRIVATE);
    }

    @NonNull
    @Override
    public DockEditorImportNotice.Phrases importPhrases() {
        final Resources res = mActivity.getResources();
        return new DockEditorImportNotice.Phrases() {
            @NonNull @Override public String added(int count) {
                return res.getQuantityString(R.plurals.dock_editor_extra_added, count, count);
            }
            @NonNull @Override public String leftOut(@NonNull String keys) {
                return res.getString(R.string.dock_editor_extra_left_out, keys);
            }
            @NonNull @Override public String noRoom() { return res.getString(R.string.dock_editor_extra_no_room); }
            @NonNull @Override public String nothing() { return res.getString(R.string.dock_editor_extra_nothing); }
        };
    }

    @Nullable
    @Override
    public com.termux.app.surfaces.EditSurfaceLook.Glass sheetGlass() {
        return mSheetGlass;
    }

    /** Who makes the editor's views (edit mode's Dock things), or null before they are told. */
    @Nullable private java.util.function.Function<DockEditorController, DockEditorController.Screen> mScreens;

    @NonNull private Supplier<String> mStatusPlace = () -> com.termux.app.controlbar.StatusPlacement.DOCK;

    /** Where the status row stands ({@code StatusPlacement}); the Dock until told. */
    public void setStatusPlaceSource(@NonNull Supplier<String> source) {
        mStatusPlace = source;
    }

    /** Where the status row stands now. */
    @NonNull
    public String statusPlace() {
        String place = mStatusPlace.get();
        return place == null ? com.termux.app.controlbar.StatusPlacement.DOCK : place;
    }

    /** Edit mode hosts the editor: {@code screens} makes its views; null leaves it without any. */
    public void setScreens(@Nullable java.util.function.Function<DockEditorController, DockEditorController.Screen> screens) {
        mScreens = screens;
    }

    /** The activity the editor's views are made in. */
    @NonNull
    public Activity activity() {
        return mActivity;
    }

    @NonNull
    @Override
    public DockEditorController.Screen createScreen(@NonNull DockEditorController controller) {
        return mScreens != null ? mScreens.apply(controller) : NO_SCREEN;
    }

    /** No views: the editor's model runs, nothing is shown (edit mode's Dock things always set theirs). */
    private static final DockEditorController.Screen NO_SCREEN = new DockEditorController.Screen() {
        @Override public void refresh() { }
        @Override public void notice(@NonNull String message) { }
        @Override public void say(@NonNull DockEditorController.Say what) { }
        @Override public void showCard(@NonNull DockEditorController.Card card) { }
        @Override public void closeCard() { }
        @Override public void showSheet() { }
        @Override public void closeSheet() { }
        @Override public void dispose() { }
    };

    @NonNull
    @Override
    public List<App> pinnedApps() {
        LauncherAppDataProvider provider = LauncherAppDataProvider.getInstance(mActivity);
        List<App> out = new ArrayList<>();
        for (PinnedItem item : LauncherConfigRepository.getInstance(mActivity).loadPinnedItems()) {
            if (!(item instanceof PinnedAppItem)) continue;
            LauncherAppEntry entry = provider.findByRef(((PinnedAppItem) item).appRef);
            if (entry != null) out.add(app(entry));
        }
        return out;
    }

    @NonNull
    @Override
    public List<App> allApps() {
        List<App> out = new ArrayList<>();
        for (LauncherAppEntry entry : LauncherAppDataProvider.getInstance(mActivity).getAllApps()) out.add(app(entry));
        return out;
    }

    @Nullable
    @Override
    public Drawable iconOf(@NonNull App app) {
        return LauncherAppDataProvider.getInstance(mActivity).icons().artwork(app.entry);
    }

    @NonNull
    private static App app(@NonNull LauncherAppEntry entry) {
        return new App(entry);
    }

    @NonNull private java.util.function.Consumer<android.view.View> mSearchFocus = editor -> { };

    /**
     * Who hands the system keyboard to a search field of the editor's cards and lets it go (null):
     * the activity's one owner, the Add sheet's own. Nothing until told.
     */
    public void setSearchFocus(@NonNull java.util.function.Consumer<android.view.View> owner) {
        mSearchFocus = owner;
    }

    /** A search field asks for the system keyboard (the field), or gives it back (null). */
    public void searchFocus(@Nullable android.view.View editor) {
        mSearchFocus.accept(editor);
    }

    @Override
    public void onSystemImeRequested() {
        mSystemIme.run();
    }

    @Override
    public boolean systemImeOwned() {
        return mSystemImeOwned.getAsBoolean();
    }
}
