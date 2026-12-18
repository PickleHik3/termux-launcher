package com.termux.app.controlbar.dock.editor.keys;

import android.graphics.RectF;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.journal.EditJournal;
import com.termux.app.terminal.inappkeyboard.KeyEdits;
import com.termux.app.things.Thing;
import com.termux.app.things.ThingCard;
import com.termux.app.things.ThingIds;
import com.termux.app.things.ThingProvider;
import com.termux.app.things.Selection;

import java.util.List;

import juloo.keyboard2.KeyValue;
import juloo.keyboard2.Keyboard2View;
import juloo.keyboard2.KeyboardData;

/**
 * The keyboard's keys as edit mode's things: once the keyboard (or one of its keys) is selected,
 * a tap on a key selects that key and raises its card ({@link KeyCard}), which sets the key's tap
 * and swipes. A key is named by what its layout puts at its centre, so its edits follow it to
 * every layout ({@link KeyEdits}).
 */
public final class KeyThings implements ThingProvider {

    /** The kind of a key thing; its id is {@link #PREFIX} and the key's identity. */
    public static final String KIND = "key";
    public static final String PREFIX = "key:";

    /** What the keys need from the launcher. */
    public interface Host {
        /** The in-app keyboard's view while it shows; null otherwise. */
        @Nullable Keyboard2View keyboard();

        /** The user's key edits as stored. */
        @NonNull KeyEdits storedEdits();

        /** Stores {@code edits} and shows them on the keyboard. */
        void storeEdits(@NonNull KeyEdits edits);
    }

    @NonNull private final Host mHost;
    @NonNull private final KeyEditSteps mSteps;
    @NonNull private final KeyCard mCard;
    /** Whether the keyboard or one of its keys is selected: only then a tap finds a key. */
    private boolean mKeysAnswer;
    /** The selected key: its thing, and a point inside it in the keyboard view's coordinates. */
    @Nullable private Thing mSelected;
    private float mPointX;
    private float mPointY;

    public KeyThings(@NonNull Host host) {
        mHost = host;
        mSteps = new KeyEditSteps(new KeyEditSteps.Store() {
            @NonNull @Override public KeyEdits read() {
                return mHost.storedEdits();
            }

            @Override public void write(@NonNull KeyEdits edits) {
                mHost.storeEdits(edits);
            }
        });
        mCard = new KeyCard(this);
    }

    @Nullable @Override public Thing hitTest(float x, float y) {
        if (!mKeysAnswer) return null;
        Keyboard2View keyboard = mHost.keyboard();
        if (keyboard == null) return null;
        int[] at = new int[2];
        keyboard.getLocationOnScreen(at);
        float localX = x - at[0];
        float localY = y - at[1];
        KeyboardData.Key key = keyboard.keyAt(localX, localY);
        String identity = KeyEdits.identityOf(key);
        if (identity == null) return null;
        Thing thing = thing(keyboard, identity, KeyEdits.shippedCentre(key), localX, localY);
        // Edit mode finds the thing by its id as it selects it (find), before the selection names it.
        mPending = thing;
        mPendingX = localX;
        mPendingY = localY;
        return thing;
    }

    @NonNull
    private Thing thing(@NonNull Keyboard2View keyboard, @NonNull String identity, @Nullable KeyValue shipped,
                        float localX, float localY) {
        String label = KeyLegend.name(keyboard.getContext(), shipped);
        return new Thing(PREFIX + identity, KIND, ThingIds.KEYBOARD, label, () -> {
            Keyboard2View shown = mHost.keyboard();
            RectF rect = new RectF();
            if (shown == null || !shown.drawnKeyRectAt(localX, localY, rect)) return null;
            int[] at = new int[2];
            shown.getLocationOnScreen(at);
            return new Thing.Box(Math.round(at[0] + rect.left), Math.round(at[1] + rect.top),
                Math.round(at[0] + rect.right), Math.round(at[1] + rect.bottom));
        });
    }

    @Override public void things(@NonNull List<Thing> out) {
        // Only the selected key is listed: the bar's path and its card find it; the list of
        // everything is not crowded with every key.
        if (mSelected != null) out.add(mSelected);
    }

    @Override public void selectionChanged(@NonNull Selection selection) {
        boolean keys = selection.contains(ThingIds.KEYBOARD);
        Thing selected = null;
        for (String id : selection.ids()) {
            if (!id.startsWith(PREFIX)) continue;
            keys = true;
            if (mPending != null && mPending.id.equals(id)) {
                selected = mPending;
                mPointX = mPendingX;
                mPointY = mPendingY;
            } else if (mSelected != null && mSelected.id.equals(id)) {
                selected = mSelected;
            }
        }
        mKeysAnswer = keys;
        mSelected = selected;
        mPending = null;
    }

    /** The key the last hit found, until the selection names it or another hit replaces it. */
    @Nullable private Thing mPending;
    private float mPendingX;
    private float mPendingY;

    @Nullable @Override public Thing find(@NonNull String id) {
        if (mSelected != null && mSelected.id.equals(id)) return mSelected;
        if (mPending != null && mPending.id.equals(id)) return mPending;
        return null;
    }

    @Nullable @Override public String backTo(@NonNull Thing thing) {
        return ThingIds.KEYBOARD;
    }

    @Nullable @Override public ThingCard card(@NonNull Thing thing) {
        return KIND.equals(thing.kind) ? mCard : null;
    }

    /** Edit mode's "read again", while it is open. */
    @Nullable private Runnable mChanged;

    @Override public void listen(@Nullable Runnable changed) {
        mChanged = changed;
    }

    @Override public void park() {
        mSteps.park();
    }

    @Override public void attach(@Nullable EditJournal journal) {
        mSteps.attach(journal);
        if (journal == null) {
            mSelected = null;
            mPending = null;
            mKeysAnswer = false;
        }
    }

    // ------------------------------------------------------------------ for the card

    /** The selected key's identity, or null. */
    @Nullable
    String selectedIdentity() {
        return mSelected == null ? null : mSelected.id.substring(PREFIX.length());
    }

    /** The selected key as the keyboard shows it now, or null when it is not on screen. */
    @Nullable
    KeyboardData.Key selectedKey() {
        Keyboard2View keyboard = mHost.keyboard();
        String identity = selectedIdentity();
        if (keyboard == null || identity == null) return null;
        KeyboardData.Key key = keyboard.keyAt(mPointX, mPointY);
        return identity.equals(KeyEdits.identityOf(key)) ? key : null;
    }

    @NonNull
    KeyEdits edits() {
        return mSteps.edits();
    }

    /** One step of the visit's history: the keys as {@code after} has them. */
    void change(@NonNull KeyEdits after) {
        mSteps.change(after);
        // Edit mode reads its bar (Undo) and the open card again.
        Runnable changed = mChanged;
        if (changed != null) changed.run();
    }
}
