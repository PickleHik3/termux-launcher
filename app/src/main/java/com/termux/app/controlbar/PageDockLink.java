package com.termux.app.controlbar;

import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.page.PageDock;
import com.termux.app.page.PlaceLine;

/**
 * A page's hold on its Dock. The page may be there before the bar is, and the bar before the page: what either
 * says is kept and given to the other when it comes.
 */
public final class PageDockLink implements PageDock {

    @Nullable private ControlBar bar;
    @Nullable private DockFieldHolder holder;
    @Nullable private View field;
    @Nullable private Seat seat;
    /** Where the field is now; null before it was put anywhere. */
    @Nullable private Boolean docked;
    /** No button of the Dock is under it. */
    private boolean alone;
    @NonNull private DockModel model = DockModel.UNKNOWN;
    /** What the field carries while it stands free; null on the Dock's plate. */
    @Nullable private Free free;
    /** The bar's, 0 before it had any. */
    private int ink;
    private int accent;

    /** The bar is there, standing in {@code host}. */
    public void attach(@NonNull ControlBar bar, @NonNull ViewGroup host) {
        DockFieldHolder holder = new DockFieldHolder(host.getContext(), bar.barView(), bar::fieldSized);
        if (!holder.standIn(host)) return;
        this.bar = bar;
        this.holder = holder;
        DockFieldHolder over = new DockFieldHolder(host.getContext(), bar.barView(), bar::fieldSized);
        if (over.standIn(host)) {
            line.holder = over;
            bar.setPlaceLine(over, line::sync);
        }
        bar.setField(holder, this::sync, this::setAlone);
        bar.setFreeField(free -> {
            this.free = free;
            if (seat != null) seat.free(free);
        });
        bar.barView().setFieldInks((ink, accent) -> {
            this.ink = ink;
            this.accent = accent;
            bar.barView().invalidate();
            if (seat != null) seat.wear(ink, accent);
            if (line.seat != null) line.seat.wear(ink, accent);
        });
        bar.setDockModel(model);
        bar.foldField(folded);
        sync();
        line.sync();
    }

    @NonNull private final Line line = new Line();

    /** What the Dock says of the Assistant in every other place. */
    @NonNull
    public PlaceLine placeLine() {
        return line;
    }

    /** The line's hold on the Dock, as {@link PageDockLink} is the page's. */
    private final class Line implements PlaceLine {
        @Nullable private DockFieldHolder holder;
        @Nullable private View view;
        @Nullable private Seat seat;
        @Nullable private Boolean told;
        private boolean whole;

        @Override
        public void setLine(@Nullable View next, boolean all) {
            if (view == next && whole == all) return;
            view = next;
            whole = all;
            sync();
        }

        @Override
        public void setSeat(@NonNull Seat next) {
            seat = next;
            told = null;
            if (ink != 0) next.wear(ink, accent);
            sync();
        }

        private void sync() {
            boolean inDock = holder != null && bar != null && bar.takesField();
            if (seat != null && (told == null || told != inDock)) {
                told = inDock;
                seat.stands(inDock);
            }
            if (holder == null || bar == null) return;
            View now = inDock ? view : null;
            // Before the view is changed: the card goes from one height to the next once.
            bar.lineTakesRows(now != null && whole);
            if (holder.getChildCount() == 0 ? now == null : holder.getChildAt(0) == now) return;
            holder.removeAllViews();
            if (now != null) {
                holder.addView(now, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                // Also when it is as tall as what stood there.
                com.termux.app.window.AtOnce.post(holder, bar::fieldSized);
            }
            // Its height comes with its layout; with none it is gone now.
            else bar.fieldSized();
        }
    }

    @Override
    public void setField(@NonNull View field, @NonNull Seat seat) {
        this.field = field;
        this.seat = seat;
        docked = null;
        if (ink != 0) seat.wear(ink, accent);
        sync();
    }

    private boolean lent;

    @Override
    public void lendField(boolean lent) {
        if (this.lent == lent) return;
        this.lent = lent;
        sync();
        // Nothing of the page's Dock is there: the field has what that would.
        if (seat != null) seat.alone(lent || alone);
    }

    /** Also of a side Dock, which goes while the keyboard is up. */
    private void setAlone(boolean alone) {
        this.alone = alone;
        if (seat != null) seat.alone(lent || alone);
    }

    @Override
    public void removeField(@NonNull View field) {
        if (field != this.field) return;
        if (holder != null) holder.removeAllViews();
        this.field = null;
        seat = null;
        fold(false);
        docked = null;
        if (bar != null) bar.fieldSized();
    }

    /** Puts the field where this form of the Dock has it: in a row's card, or at the foot of its page. */
    private void sync() {
        View field = this.field;
        Seat seat = this.seat;
        if (field == null || seat == null) return;
        boolean inDock = !lent && holder != null && bar != null && bar.takesField();
        if (docked != null && docked == inDock) return;
        docked = inDock;
        seat.move(() -> {
            if (inDock) {
                seat.giveUp(field);
                holder.addView(field, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            } else {
                if (holder != null) holder.removeAllViews();
                seat.take(field);
            }
        });
        seat.alone(lent || alone);
        seat.free(free);
        if (bar != null) bar.fieldSized();
    }

    @Override
    @Nullable
    public android.graphics.drawable.Drawable plate() {
        if (bar == null) return null;
        if (field != null) bar.barView().followCase(field);
        return new Plate(bar.barView());
    }

    /** The bar's plate where the bar is not under it. */
    private static final class Plate extends android.graphics.drawable.Drawable {
        @NonNull private final ControlBarView view;

        Plate(@NonNull ControlBarView view) {
            this.view = view;
        }

        @Override
        public void draw(@NonNull android.graphics.Canvas canvas) {
            Rect at = getBounds();
            int saved = canvas.save();
            canvas.translate(at.left, at.top);
            view.drawFieldPlate(canvas, at.width(), at.height());
            canvas.restoreToCount(saved);
        }

        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(@Nullable android.graphics.ColorFilter filter) { }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    @Override
    public void setModel(@NonNull String name, @NonNull String level, @NonNull Model state, int percent) {
        model = new DockModel(name, level, state, percent);
        if (bar != null) bar.setDockModel(model);
    }

    @Override
    public void fold(boolean folded) {
        this.folded = folded;
        if (bar != null) bar.foldField(folded);
    }

    private boolean folded;

    @Override
    public boolean inWindow(@NonNull String action, @NonNull Rect out) {
        return bar != null && bar.actionInWindow(action, out);
    }
}
