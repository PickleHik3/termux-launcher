package com.termux.app.chrome.wallpaper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.app.Dialog;
import android.content.DialogInterface;
import android.os.Build;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import com.google.android.material.slider.Slider;
import com.termux.app.chrome.wallpaper.WallpaperCardRig.Page;
import com.termux.app.journal.EditJournal;

import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowDialog;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * The controls of the Wallpaper card's pages, with a shader of the user's playing and open in the
 * editor: what one stores or puts on screen is one step of edit mode's journal, and Undo puts it
 * back. The frame rate was stored with no step, so Undo, Revert and Done did not know of it
 * (2026-12-31). Edit mode's own cards and the Dock's are swept by {@code EditCardsSweepTest} and
 * {@code DockCardsSweepTest}, Depth effects have {@code DepthEffectsTest}; the Fonts page, which the
 * Workspace card opens, is a page of Settings and makes no steps. Not seen here: the editor on a new
 * or a bundled shader, a photo in the editor, a video chosen, and what is greyed out.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.TIRAMISU, qualifiers = "w411dp-h891dp-xxhdpi", application = Application.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class WallpaperCardStepsTest {

    /** The controls that store something no Undo puts back whole, and why each may. */
    private static final Map<String, String> WITHOUT_A_STEP = new HashMap<>();
    static {
        WITHOUT_A_STEP.put("EDITOR / Apply",
            "it saves the shader itself, over what it was: no Undo brings the old text and settings back");
        WITHOUT_A_STEP.put("EDITOR / Delete", "a deleted shader is gone, as the question before it says");
        WITHOUT_A_STEP.put("PHOTO / Also set as phone wallpaper", "where Done sets a picture, not a part of the look");
        WITHOUT_A_STEP.put("EDITOR / Also set as phone wallpaper", "the same switch, in the shader's editor");
    }

    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    private Activity mActivity;
    private EditJournal mJournal;
    @Nullable private WallpaperCardRig mCard;
    /** The controls that stored something or changed the screen, and those of them that may do so without a step. */
    private final TreeSet<String> mChanging = new TreeSet<>();
    private final TreeSet<String> mWorked = new TreeSet<>();
    private final TreeSet<String> mExcused = new TreeSet<>();
    private final List<String> mRed = new ArrayList<>();

    /** The card anew on {@code page}: the settings, the shaders and the journal as a visit finds them. */
    @NonNull
    private WallpaperCardRig open(@NonNull Page page) throws Exception {
        close();
        mJournal = new EditJournal();
        mCard = new WallpaperCardRig(mActivity, tmp.newFolder(), mJournal);
        mCard.show(page);
        return mCard;
    }

    @After
    public void close() throws Exception {
        if (mCard != null) mCard.close();
        mCard = null;
    }

    @Test
    public void whatEachControlStoresIsAStepThatUndoTakesBack() throws Exception {
        mActivity = Robolectric.buildActivity(Activity.class).setup().get();
        for (Page page : Page.values()) sweep(page);

        assertEquals(Collections.emptyList(), mRed);
        assertEquals("every excuse is still needed", WITHOUT_A_STEP.keySet(), mExcused);
        // The sweep did reach what it is for.
        for (String control : new String[] {"PHOTO / Recent photo 1", "VIDEO / 60 fps", "VIDEO / Back to photo",
            "SHADER / Rain", "SHADER / Back to photo", "EDITOR / Back to photo"}) {
            assertTrue(control + " among " + mChanging, mChanging.contains(control));
        }
        for (String control : new String[] {"EDITOR / Speed", "EDITOR / Warp", "EDITOR / 60 fps", "EDITOR / Keep moving"}) {
            assertTrue(control + " among " + mWorked, mWorked.contains(control));
        }
    }

    /** Works every control of {@code page}, and says yes to the question one asks. */
    private void sweep(@NonNull Page page) throws Exception {
        WallpaperCardRig card = open(page);
        List<String> names = new ArrayList<>(card.controls().keySet());
        for (String name : names) {
            String control = page + " / " + name;
            View view = card.controls().get(name);
            assertNotNull(control, view);
            mWorked.add(control);
            Map<String, String> before = card.state();
            ShadowDialog.reset();
            if (view instanceof Slider) drag((Slider) view);
            else view.performClick();
            card.settle();
            Dialog dialog = ShadowDialog.getLatestDialog();
            if (dialog instanceof AlertDialog && dialog.isShowing()) {
                ((AlertDialog) dialog).getButton(DialogInterface.BUTTON_POSITIVE).performClick();
                card.settle();
            }
            Map<String, String> after = card.state();
            int steps = mJournal.changes();
            if (!after.equals(before)) {
                mChanging.add(control);
                mJournal.undo();
                card.settle();
                Map<String, String> undone = card.state();
                boolean whole = steps == 1 && undone.equals(before);
                if (WITHOUT_A_STEP.containsKey(control)) {
                    mExcused.add(control);
                    if (whole) mRed.add(control + " is a step now: take it off the list");
                } else if (!whole) {
                    mRed.add(control + ": " + steps + " steps; " + before + " became " + after + ", Undo left " + undone);
                }
            } else if (steps != 0) {
                mRed.add(control + ": a step for nothing");
            } else if (dialog == null && names.equals(new ArrayList<>(card.controls().keySet()))) {
                // Nothing came of it but perhaps a slider's place: the next control takes the same card.
                continue;
            }
            card = open(page);
        }
    }

    /** Moves the thumb off its value, from the middle of the track to a quarter from its other end. */
    private static void drag(@NonNull Slider slider) {
        float was = slider.getValue();
        float middle = slider.getWidth() / 2f;
        float to = was > (slider.getValueFrom() + slider.getValueTo()) / 2f ? middle / 2f : middle * 1.5f;
        long down = SystemClock.uptimeMillis();
        touch(slider, down, MotionEvent.ACTION_DOWN, middle);
        touch(slider, down, MotionEvent.ACTION_MOVE, to);
        touch(slider, down, MotionEvent.ACTION_UP, to);
        assertNotEquals("the slider moved", was, slider.getValue(), 0.01f);
    }

    private static void touch(@NonNull View view, long down, int action, float x) {
        MotionEvent event = MotionEvent.obtain(down, down + 16, action, x, view.getHeight() / 2f, 0);
        view.dispatchTouchEvent(event);
        event.recycle();
    }
}
