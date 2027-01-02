package com.termux.app.editmode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.test.core.app.ApplicationProvider;

import com.termux.app.chrome.wallpaper.WallpaperSteps;
import com.termux.app.controlbar.dock.edit.DockEdit;
import com.termux.app.controlbar.dock.edit.DockEditSession;
import com.termux.app.controlbar.dock.editor.keys.KeyEditSteps;
import com.termux.app.controlbar.dock.DockLayoutDefaults;
import com.termux.app.controlbar.dock.DockLayouts;
import com.termux.app.controlbar.dock.model.DockAct;
import com.termux.app.controlbar.dock.model.DockButton;
import com.termux.app.controlbar.dock.model.DockLayoutKind;
import com.termux.app.journal.EditJournal;
import com.termux.app.journal.StepStack;
import com.termux.app.launcher.data.IconPackChoices;
import com.termux.app.look.MemoryLookStore;
import com.termux.app.look.StoredTrmxLookStore;
import com.termux.app.look.TrmxLookStore;
import com.termux.app.overview.PagesJournal;
import com.termux.app.terminal.inappkeyboard.KeyEdits;
import com.termux.app.settings.ScreenRefresh;
import com.termux.app.things.Thing;
import com.termux.app.things.ThingProvider;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Undo, Revert and Done at the top of edit mode follow the one journal, whoever made a step and from
 * wherever: a shader tried on the Wallpaper card left them saying "nothing to undo" (2026-12-31).
 * Random mixes of steps of every domain, none of which asks edit mode to draw itself again.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w411dp-h891dp")
public class EditModeUndoButtonsTest {

    private static final int RUNS = 12;
    private static final int STEPS = 40;

    private EditModeController mController;
    private FrameLayout mLayer;
    @Nullable private EditJournal mJournal;
    /** The launcher's stored settings, and two of them as the cards read and write them. */
    private final SharedPreferences mStored = ApplicationProvider.getApplicationContext()
        .getSharedPreferences("undo-buttons", Context.MODE_PRIVATE);
    private final EditSession.Keyed mKeyed = new EditSession.Keyed() {
        @Nullable @Override public Object get(@NonNull String key) {
            if (DOCK_CLOCK_FACE.equals(key)) return mStored.getString(TERMUX_APP.KEY_TRMX_DOCK_CLOCK_FACE, "digital");
            if (MONOCHROME.equals(key)) return mStored.getBoolean(TERMUX_APP.KEY_APP_LAUNCHER_BW_ICONS, false) ? "on" : "off";
            return null;
        }
        @Override public void set(@NonNull String key, @NonNull Object value) {
            if (DOCK_CLOCK_FACE.equals(key)) mStored.edit().putString(TERMUX_APP.KEY_TRMX_DOCK_CLOCK_FACE, (String) value).commit();
            if (MONOCHROME.equals(key)) mStored.edit().putBoolean(TERMUX_APP.KEY_APP_LAUNCHER_BW_ICONS, "on".equals(value)).commit();
        }
    };

    @Before
    public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(com.google.android.material.R.style.Theme_MaterialComponents_DayNight);
        mLayer = new FrameLayout(activity);
        activity.setContentView(mLayer);
        TrmxLookStore looks = new StoredTrmxLookStore(new MemoryLookStore());
        mController = new EditModeController(new EditModeController.PanesHost() {
            @NonNull @Override public Context context() { return activity; }
            @Override public ViewGroup editorLayer() { return mLayer; }
            @NonNull @Override public TrmxLookStore looks() { return looks; }
            @Nullable @Override public View keyboardView() { return null; }
            @Override public boolean isKeyboardShown() { return false; }
            @Override public boolean showKeyboard() { return false; }
            @Override public void hideKeyboard() { }
            @Nullable @Override public EditSession.Launcher launcher() { return null; }
            @NonNull @Override public List<IconPackChoices.Entry> iconPacks() { return Collections.emptyList(); }
            @Override public void warmIconPack(@NonNull String pack) { }
            @Nullable @Override public EditSession.Wallpaper wallpaper() { return null; }
            @Nullable @Override public EditSession.Home home() { return null; }
            @Nullable @Override public LegibilityMeter.Reading legibility() { return null; }
            @Override public void onLeft() { }
            @Nullable @Override public EditSession.Keyed panes() { return mKeyed; }
            @NonNull @Override public List<String[]> installedFonts() { return Collections.emptyList(); }
            @Override public void openFonts() { }
            @Nullable @Override public EditSession.Bar bar() { return null; }
            @Nullable @Override public View barView() { return null; }
            @Override public boolean raiseBar() { return false; }
            @Override public void lowerBar() { }
        });
        // Edit mode hands its journal to every provider as it opens.
        mController.registerProvider(new ThingProvider() {
            @Nullable @Override public Thing hitTest(float x, float y) { return null; }
            @Override public void things(@NonNull List<Thing> out) { }
            @Override public void attach(@Nullable EditJournal journal) {
                if (journal != null) mJournal = journal;
            }
        });
        mController.open(null);
        idle();
        assertNotNull(mJournal);
    }

    private void idle() {
        mLayer.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2340, View.MeasureSpec.EXACTLY));
        mLayer.layout(0, 0, 1080, 2340);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    @Nullable
    private static WidgetEditBar barIn(@NonNull View view) {
        if (view instanceof WidgetEditBar) return (WidgetEditBar) view;
        if (!(view instanceof ViewGroup)) return null;
        for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) {
            WidgetEditBar found = barIn(((ViewGroup) view).getChildAt(i));
            if (found != null) return found;
        }
        return null;
    }

    /** What the three buttons say, and Done's number. */
    @NonNull
    private String buttons() {
        WidgetEditBar bar = barIn(mLayer);
        assertNotNull(bar);
        return bar.undoButton().getContentDescription() + " | " + bar.revertButton().getContentDescription() + " | "
            + bar.doneButton().getContentDescription() + " | " + bar.doneBadge();
    }

    private String said(int undo, int changes) {
        android.content.res.Resources res = mLayer.getResources();
        return res.getString(undo) + " | "
            + (changes == 0 ? res.getString(com.termux.R.string.edit_mode_revert_label_none)
                : res.getQuantityString(com.termux.R.plurals.edit_mode_revert_label, changes, changes));
    }

    /** A setting changed on a card and then written by a command is the command's: its step goes, and the buttons say so. */
    @Test
    public void aSettingACommandWritesMeanwhileLeavesTheButtons() {
        ScreenRefresh screen = new ScreenRefresh(mStored, new Handler(Looper.getMainLooper())::post, part -> {
            if (part == ScreenRefresh.Part.EDIT_CARD) mController.refreshFromOutside();
        });
        for (String key : new String[] {EditSession.Keyed.DOCK_CLOCK_FACE, EditSession.Keyed.MONOCHROME}) {
            boolean clock = EditSession.Keyed.DOCK_CLOCK_FACE.equals(key);
            mController.setKeyedChoice(key, clock ? "analog" : "on");
            idle();
            assertTrue(key + ": " + buttons(), buttons().startsWith(said(com.termux.R.string.edit_mode_undo_label, 1)));
            mKeyed.set(key, clock ? "flip" : "off");
            idle();
            assertTrue(key + ": " + buttons(), buttons().startsWith(said(com.termux.R.string.edit_mode_undo_label_none, 0)));
        }
        screen.close();
    }

    @Test
    public void aShaderTriedLightsTheButtons_andItsUndoPutsThemOut() {
        WallpaperSteps wallpaper = new WallpaperSteps();
        wallpaper.attach(mJournal);
        assertTrue(buttons(), buttons().startsWith(said(com.termux.R.string.edit_mode_undo_label_none, 0)));

        wallpaper.record(WallpaperSteps.Kind.MOTION, () -> true);
        idle();
        assertTrue(buttons(), buttons().startsWith(said(com.termux.R.string.edit_mode_undo_label, 1)));

        assertTrue(mJournal.undo());
        idle();
        assertTrue(buttons(), buttons().startsWith(said(com.termux.R.string.edit_mode_undo_label_none, 0)));
    }

    /** A photo's Undo ends on a worker: its step goes only when the engine says so. */
    @Test
    public void aPhotoUndoneOnItsWorkerPutsTheButtonsOut() {
        WallpaperSteps wallpaper = new WallpaperSteps();
        wallpaper.attach(mJournal);
        wallpaper.syncPhotos(Collections.singletonList(new File("a")), photo -> () -> false);
        idle();
        assertTrue(buttons(), buttons().startsWith(said(com.termux.R.string.edit_mode_undo_label, 1)));

        mJournal.undo();
        wallpaper.syncPhotos(Collections.emptyList(), photo -> () -> false);
        idle();
        assertTrue(buttons(), buttons().startsWith(said(com.termux.R.string.edit_mode_undo_label_none, 0)));
    }

    @Test
    public void afterAnyMixOfStepsTheButtonsSayWhatTheJournalHolds() {
        for (int seed = 0; seed < RUNS; seed++) {
            Random random = new Random(seed);
            Steps steps = new Steps(mJournal, random);
            StringBuilder done = new StringBuilder("seed " + seed + ":");
            for (int i = 0; i < STEPS; i++) {
                done.append(' ').append(steps.any()).append(';');
                idle();
                String after = buttons();
                mController.refreshNow();
                assertEquals(done + " the buttons, against all of edit mode drawn again", buttons(), after);
            }
            // The next run finds the journal without steps.
            mJournal.revert();
            idle();
        }
    }

    /** One of each domain that makes steps, on edit mode's journal; the widgets' own needs a whole Home. */
    private static final class Steps {
        private final Random mRandom;
        private final EditJournal mJournal;
        private final WallpaperSteps mWallpaper = new WallpaperSteps();
        private List<File> mPhotos = new ArrayList<>();
        private int mPhoto;
        private KeyEdits mKeys = KeyEdits.NONE;
        private final KeyEditSteps mKeySteps = new KeyEditSteps(new KeyEditSteps.Store() {
            @NonNull @Override public KeyEdits read() { return mKeys; }
            @Override public void write(@NonNull KeyEdits edits) { mKeys = edits; }
        });
        private final Pages mPages = new Pages();
        private final PagesJournal mPageSteps = new PagesJournal(mPages);
        private DockLayouts mDockNow = DockLayoutDefaults.shipped(true, false, false);
        private final DockEditSession mDock = new DockEditSession(mDockNow, mDockNow, new DockEditSession.Sink() {
            @Override public boolean save(@NonNull DockLayouts layouts) {
                mDockNow = layouts;
                return true;
            }
            @NonNull @Override public DockLayouts live() { return mDockNow; }
        });
        private final Widgets mWidgets = new Widgets();

        Steps(EditJournal journal, Random random) {
            mJournal = journal;
            mRandom = random;
            mWallpaper.attach(journal);
            mKeySteps.attach(journal);
            mPageSteps.attach(journal);
            mDock.attachJournal(journal);
            journal.register(mWidgets);
        }

        String any() {
            switch (mRandom.nextInt(13)) {
                case 0: mWallpaper.record(WallpaperSteps.Kind.MOTION, () -> true); return "video, shader or Back to Photo";
                case 1: mWallpaper.record(WallpaperSteps.Kind.OTHER, () -> true); return "Depth effects";
                case 2: mPhotos = new ArrayList<>(mPhotos); mPhotos.add(new File("p" + mPhoto++)); photos(); return "photo";
                case 3: if (!mPhotos.isEmpty()) mPhotos = new ArrayList<>(mPhotos.subList(0, mPhotos.size() - 1));
                    photos(); return "photo gone";
                case 4: if (!mPhotos.isEmpty()) mPhotos.remove(0); mWallpaper.dropped(); return "oldest photo dropped";
                case 5: mPhotos.clear(); mWallpaper.abandoned(); return "photos abandoned";
                case 6: mKeySteps.change(mKeys.with("Char:" + (char) ('a' + mRandom.nextInt(26)), 0,
                    mRandom.nextBoolean() ? "esc" : KeyEdits.NOTHING)); return "key";
                case 7: mPageSteps.addedHomePage(mPages.addHomePage(mPages.homePageCount())); return "page";
                case 8: mDock.apply(DockEdit.add(mDock.current(), DockLayoutKind.TERMINAL, mRandom.nextInt(2), 0,
                    DockButton.of(DockAct.key(mRandom.nextBoolean() ? "esc" : "tab")))); return "Dock key";
                case 9: mWidgets.step(mJournal); return "widget";
                case 10: mJournal.revertAsStep(); return "Revert";
                default: mJournal.undo(); return "Undo";
            }
        }

        private void photos() {
            mWallpaper.syncPhotos(mPhotos, photo -> () -> false);
        }
    }

    private static final class Widgets implements EditJournal.Domain {
        private final StepStack<String> mSteps = new StepStack<>();

        void step(EditJournal journal) { journal.recorded(this, mSteps.push("moved")); }
        @NonNull @Override public String id() { return EditJournal.DOMAIN_WIDGETS; }
        @Override public boolean hasStep(long token) { return mSteps.has(token); }
        @Override public boolean undoLast() { return mSteps.removeLast() != null; }
        @Override public boolean revertAll() { mSteps.clear(); return true; }
        @Override public boolean revertAsStep() { return revertAll(); }
        @Override public void forget(long token) { mSteps.forget(token); }
        @Override public boolean survivesRebuild() { return true; }
    }

    /** Home pages only, each its wall id. */
    private static final class Pages implements PagesJournal.Ops {
        private final List<Integer> mIds = new ArrayList<>(Collections.singletonList(1));
        private int mNext = 2;

        @Override public int homePageCount() { return mIds.size(); }
        @Override public int homePageId(int index) { return index >= 0 && index < mIds.size() ? mIds.get(index) : -1; }
        @Override public int homePageIndex(int id) { return mIds.indexOf(id); }
        @Override public int workspaceCount() { return 0; }
        @Override public long workspaceKey(int number) { return 0L; }
        @Override public int workspaceNumber(long key) { return 0; }
        @Override public boolean moveWorkspace(int from, int to) { return false; }
        @Override public int addHomePage(int at) { mIds.add(at, mNext++); return at; }
        @Override public int homePageContents(int index) { return 0; }
        @Override public boolean removeEmptyHomePage(int index) { mIds.remove(index); return true; }
        @Override public int addWorkspace() { return 0; }
        @Override public long freshPane(int number) { return 0L; }
        @Override public long newestPaneId() { return 0L; }
        @Override public boolean removeFreshWorkspace(int number, long paneId) { return false; }
        @Nullable @Override public Object keepHomePage(int index) { return mIds.get(index); }
        @Override public int putBackHomePage(@NonNull Object kept, int at) { mIds.add(at, mNext); return mNext++; }
    }
}
