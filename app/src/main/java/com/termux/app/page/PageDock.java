package com.termux.app.page;

import android.graphics.Rect;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/** What a page puts in its Dock: a view over the rows, and what the items about the page say. */
public interface PageDock {

    /** How far on the model is ({@link #setModel}). */
    enum Model { READY, BUSY, IDLE, NONE }

    /**
     * The page's field: the Dock stands it over its rows, as tall as it asks to be, whenever the page is in
     * front. {@code seat} takes the view while the Dock is a side one, which has no room for it.
     */
    void setField(@NonNull View field, @NonNull Seat seat);

    /** The page is open in another place's Dock: it keeps its field with it until it is back. */
    default void lendField(boolean lent) { }

    /** The page is gone for good: its field leaves the Dock. */
    void removeField(@NonNull View field);

    /**
     * The model item's words: its readable name, how hard it is told to think ("" for its own choice) and its state. {@code percent}: how much of its window the open
     * chat takes, {@link ModelMark#NO_RING} where that is not known.
     */
    void setModel(@NonNull String name, @NonNull String level, @NonNull Model state, int percent);

    /**
     * The plate the Dock would stand the field on, for one at the page's own foot; null while the Dock draws
     * none ({@link Seat#wear} comes again when that changes).
     */
    @Nullable
    default android.graphics.drawable.Drawable plate() {
        return null;
    }

    /** The page is read on, and wants the room: the Dock's rows under the field go, and come back once it is not. */
    default void fold(boolean folded) { }

    /** Where the item or button of {@code action} stands in the window; false when the Dock shows none. */
    boolean inWindow(@NonNull String action, @NonNull Rect out);

    /** A button the user gave the page's Dock. */
    interface Own {
        /** Its icon; null for one that is its {@link #words}. */
        @Nullable android.graphics.drawable.Drawable icon();
        /** Whether the icon takes the colour of what stands beside it. */
        boolean takesInk();
        @NonNull CharSequence words();
        /** As it is spoken. */
        @NonNull CharSequence name();
        void tap();
        /** Whether a swipe up does something of its own. */
        boolean hasUp();
        void up();
    }

    /** What a field that stands free has of its Dock: the way to the chats, how many of them wait, and the user's own buttons. */
    final class Free {
        public final boolean chats;
        public final int waiting;
        @NonNull public final java.util.List<Own> own;

        public Free(boolean chats, int waiting, @NonNull java.util.List<Own> own) {
            this.chats = chats;
            this.waiting = waiting;
            this.own = own;
        }
    }

    /** Where the page keeps its field while no Dock holds it. */
    interface Seat {
        /** The Dock gave the field back: the page stands it at its foot. */
        void take(@NonNull View field);
        /** The Dock takes it: the page lets go of it. */
        void giveUp(@NonNull View field);
        /** The Dock's ink and accent, which the field wears while it stands there. */
        default void wear(int ink, int accent) { }
        /** Whether the Dock shows no button beside the field, as while typing. */
        default void alone(boolean alone) { }
        /**
         * The Dock is not drawn round the field, which stands free on its page with what the Dock would have; null: it
         * stands on the Dock's plate.
         */
        default void free(@Nullable Free carried) { }
        /** Runs {@code reparent}, which moves the field between the two; the page keeps its focus through it. */
        default void move(@NonNull Runnable reparent) {
            reparent.run();
        }
    }
}
