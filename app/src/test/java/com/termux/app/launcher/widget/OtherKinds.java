package com.termux.app.launcher.widget;

import android.app.Activity;
import android.view.View;

import androidx.annotation.NonNull;

import com.termux.app.chrome.wallpaper.WallpaperCardRig;
import com.termux.app.controlbar.dock.DockLayoutDefaults;
import com.termux.app.controlbar.dock.DockLayouts;
import com.termux.app.controlbar.dock.edit.DockEdit;
import com.termux.app.controlbar.dock.edit.DockEditSession;
import com.termux.app.controlbar.dock.editor.keys.KeyEditSteps;
import com.termux.app.controlbar.dock.model.DockAct;
import com.termux.app.controlbar.dock.model.DockButton;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockLayoutKind;
import com.termux.app.controlbar.dock.model.DockRow;
import com.termux.app.editmode.EditSession;
import com.termux.app.journal.EditJournal;
import com.termux.app.look.MemoryLookStore;
import com.termux.app.look.StoredTrmxLookStore;
import com.termux.app.look.TrmxLookStore;
import com.termux.app.look.TrmxProperty;
import com.termux.app.look.TrmxSurface;
import com.termux.app.terminal.inappkeyboard.KeyEdits;

import java.io.File;
import java.util.Collections;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;

/**
 * The kinds of change edit mode's journal holds beside Home's widgets and pages, each kept as the
 * app keeps it: the Dock, the keyboard's keys, the Looks and the Wallpaper card.
 */
final class OtherKinds {

    private static final DockLayoutKind DOCK = DockLayoutKind.TERMINAL;
    private static final TrmxSurface[] SURFACES = {TrmxSurface.KEYBOARD, TrmxSurface.CONTROL_BAR};

    /** The Terminal's Dock as one row with room to add keys: the shipped rows fill their cells. */
    private DockLayouts mDockNow = DockLayoutDefaults.shipped(true, false, false).with(DOCK,
        DockLayout.of(Collections.singletonList(DockRow.of(DockRow.Show.ALWAYS, true, Collections.singletonList(
            DockItem.button(DockButton.of(DockAct.key("home")), 0, DockLayout.UNITS / 10))))));
    private final DockEditSession mDock = new DockEditSession(mDockNow, mDockNow, new DockEditSession.Sink() {
        @Override public boolean save(@NonNull DockLayouts layouts) {
            mDockNow = layouts;
            return true;
        }

        @NonNull @Override public DockLayouts live() {
            return mDockNow;
        }
    });
    private KeyEdits mKeysNow = KeyEdits.NONE;
    private final KeyEditSteps mKeys = new KeyEditSteps(new KeyEditSteps.Store() {
        @NonNull @Override public KeyEdits read() {
            return mKeysNow;
        }

        @Override public void write(@NonNull KeyEdits edits) {
            mKeysNow = edits;
        }
    });
    private final TrmxLookStore mLooksNow = new StoredTrmxLookStore(new MemoryLookStore());
    private final EditSession mLooks = EditSession.begin(mLooksNow);
    private final WallpaperCardRig mWallpaper;

    /** All of them on {@code journal}, the Wallpaper card in {@code activity}. */
    OtherKinds(@NonNull Activity activity, @NonNull File folder, @NonNull EditJournal journal) throws Exception {
        mDock.attachJournal(journal);
        mKeys.attach(journal);
        mLooks.attachJournal(journal);
        mWallpaper = new WallpaperCardRig(activity, folder, journal);
    }

    /** One change of any of them, or none where it cannot be made now; what it was. */
    @NonNull
    String change(@NonNull Random random) throws Exception {
        switch (random.nextInt(11)) {
            case 0: return dockKey(random);
            case 1: {
                String key = "Char:" + (char) ('a' + random.nextInt(3));
                String to = random.nextBoolean() ? "esc" : KeyEdits.NOTHING;
                mKeys.change(mKeysNow.with(key, random.nextInt(2), to));
                return "the key " + key + " to " + to;
            }
            case 2:
            case 3: {
                TrmxSurface surface = SURFACES[random.nextInt(SURFACES.length)];
                TrmxProperty property = random.nextBoolean() ? TrmxProperty.OPACITY : TrmxProperty.BLUR;
                int value = 10 * random.nextInt(4);
                mLooks.dragStarted(surface, property);
                mLooks.set(surface, property, value);
                mLooks.dragEnded(surface, property);
                return surface + " " + property + " to " + value;
            }
            case 4: return press(WallpaperCardRig.Page.PHOTO, "Recent photo " + (1 + random.nextInt(2)));
            case 5: return press(WallpaperCardRig.Page.VIDEO, new String[] {"15 fps", "30 fps", "60 fps"}[random.nextInt(3)]);
            case 6: return press(WallpaperCardRig.Page.SHADER, random.nextBoolean() ? "Rain" : "Waves");
            case 7:
            case 8: {
                String name = random.nextBoolean() ? "Rain" : "Waves";
                if (!mWallpaper.openEditor(name, " " + random.nextInt(1000))) return "no " + name + " to apply";
                return name + ": " + pressHere("Apply");
            }
            case 9: {
                String name = random.nextBoolean() ? "Rain" : "Waves";
                if (!mWallpaper.openEditor(name, "")) return "no " + name + " to delete";
                return name + ": " + pressHere("Delete");
            }
            default: return press(WallpaperCardRig.Page.SHADER, "Back to photo");
        }
    }

    /** A key onto the Dock. */
    @NonNull
    String dockKey(@NonNull Random random) {
        String name = random.nextBoolean() ? "esc" : "tab";
        mDock.apply(DockEdit.add(mDock.current(), DOCK, 0, 0, DockButton.of(DockAct.key(name))));
        return "Dock key " + name;
    }

    @NonNull
    private String press(@NonNull WallpaperCardRig.Page page, @NonNull String control) throws Exception {
        mWallpaper.show(page);
        return pressHere(control);
    }

    @NonNull
    private String pressHere(@NonNull String control) throws Exception {
        View view = mWallpaper.controls().get(control);
        if (view == null) return "no " + control + " to press";
        view.performClick();
        mWallpaper.settle();
        return control;
    }

    /** Lets a photo on its way land: its worker answers an Undo or a Revert only later. */
    void settle() throws Exception {
        mWallpaper.settle();
    }

    /** What each kind holds now, by its name in the journal. */
    @NonNull
    Map<String, String> state() {
        Map<String, String> out = new TreeMap<>();
        out.put(EditJournal.DOMAIN_DOCK, mDockNow.toString());
        out.put(mKeys.id(), mKeysNow.stored());
        StringBuilder looks = new StringBuilder();
        for (TrmxSurface surface : SURFACES) {
            for (TrmxProperty property : TrmxProperty.values()) {
                looks.append(surface).append(' ').append(property).append(' ')
                    .append(mLooksNow.holdsOwn(surface, property) ? "own " : "the Look's ")
                    .append(mLooksNow.value(surface, property)).append("; ");
            }
        }
        out.put(EditJournal.DOMAIN_LOOKS, looks.toString());
        out.put(EditJournal.DOMAIN_WALLPAPER, mWallpaper.state().toString());
        return out;
    }

    void close() throws Exception {
        mWallpaper.close();
    }
}
