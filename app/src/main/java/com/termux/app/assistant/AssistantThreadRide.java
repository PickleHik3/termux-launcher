package com.termux.app.assistant;

import android.animation.ValueAnimator;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import com.termux.R;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntSupplier;

/**
 * How the chat moves when something in it changes. The rows are laid out where they belong at once; what is seen of
 * them goes there from where it was. So the end holds and what stands over it rides up, what is new fades in at its
 * own place as the room opens, and what goes fades out while the rest closes over it.
 *
 * <p>What moves is a piece: a bubble, a card, a line of buttons, each under a name of its own ({@link #name}) that it
 * keeps from row to row. {@link #before} remembers where they are, and {@link #frame}, once the change is laid out and
 * before that is drawn, sends them on.
 */
final class AssistantThreadRide extends RecyclerView.ItemDecoration {
    /** The chat's own pace; what goes away is gone sooner. */
    static final long MS = 250L;
    private static final long FADE_OUT_MS = 130L;
    /** Everything in the chat that goes somewhere goes like this: at once, and slowly to its end. */
    static final android.view.animation.Interpolator CURVE = new android.view.animation.PathInterpolator(.2f, 0f, 0f, 1f);

    /** How slow the phone is asked to move: what a time here is multiplied by. */
    static float pace() {
        return android.os.Build.VERSION.SDK_INT >= 33 ? Math.max(.01f, android.animation.ValueAnimator.getDurationScale()) : 1f;
    }

    /** What is new is seen from when this much of the way is gone, and wholly from there on: what it would stand on has left by then. */
    private static final float FADES_FROM = .6f, FADES_TO = .97f, RISES_FROM = .4f, RISES_TO = .85f;

    /** A piece as it was last seen: px from the top of the page, which the thread may be moved over. */
    private static final class Seen {
        final float top, bottom;

        Seen(float top, float bottom) {
            this.top = top;
            this.bottom = bottom;
        }
    }

    /**
     * A piece on its way: how far off it is, how much of its lower end is not there yet, and whether it is new. Both go to
     * nothing as a spring does that does not swing: sent on again while it moves, by the next words of an answer say, it
     * keeps its speed.
     */
    private static final class Ride {
        /** Per ms. With this all but a hundredth of the way is done in {@link #MS}. */
        private static final float PULL = .0275f;
        /** How far from its place it is drawn, and how much of its lower end is not; below 0 for as much more than it has. */
        float off, cut;
        private float offSpeed, cutSpeed;
        boolean fades, rises;
        /** When it set out, and when it was first there: being sent on again it does not begin to fade in anew. */
        long since, born;

        /** Goes on from {@code last} with the speed that has now. */
        void takeSpeed(@NonNull Ride last, long time) {
            float t = last.ran(time);
            offSpeed = speed(last.off, last.offSpeed, t);
            cutSpeed = speed(last.cut, last.cutSpeed, t);
        }

        float off(long time) {
            return at(off, offSpeed, ran(time));
        }

        float cut(long time) {
            float now = at(cut, cutSpeed, ran(time));
            return cut < 0f ? Math.min(0f, now) : Math.max(0f, now);
        }

        boolean done(long time) {
            return ran(time) >= MS * 1.2f;
        }

        float alpha(long time) {
            float gone = CURVE.getInterpolation(Math.min(1f, (time - born) / (MS * pace())));
            return fades ? between(gone, FADES_FROM, FADES_TO) : rises ? between(gone, RISES_FROM, RISES_TO) : 1f;
        }

        private float ran(long time) {
            return (time - since) / pace();
        }

        private static float at(float from, float speed, float t) {
            return (from + (speed + PULL * from) * t) * (float) Math.exp(-PULL * t);
        }

        private static float speed(float from, float speed, float t) {
            return (speed - PULL * (speed + PULL * from) * t) * (float) Math.exp(-PULL * t);
        }
    }

    /** A piece that is no more: what of it is still seen, in the picture of the thread as it was. */
    private static final class Ghost {
        final Rect at;
        final int top, offPicture;

        /** @param offPicture how far down the picture from {@code at} it is, px */
        Ghost(@NonNull Rect at, int offPicture) {
            this.at = at;
            this.offPicture = offPicture;
            top = at.top;
        }
    }

    /** The terminal, which its command's card opens on. */
    static final String OPENS = "terminal";

    private final RecyclerView thread;
    private final Map<String, Seen> before = new HashMap<>();
    private final Map<String, Ride> rides = new HashMap<>();
    private final List<View> pieces = new ArrayList<>();
    private final List<Ghost> ghosts = new ArrayList<>();
    /** Where something was seen that is no more. */
    private final List<Seen> leftOver = new ArrayList<>();
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Rect from = new Rect();
    @Nullable private Bitmap picture;
    private long ghostsSince;
    /** The last frame: what was seen before a change was seen then. */
    private long shownAt;
    private boolean armed, rests = true, startsOver = true;
    private int width;
    /** Where the thread's end is seen, in its px: the field stands there. */
    @NonNull private final IntSupplier foot;
    /** How far the thread was moved as {@link #picture} was taken, px. */
    private float pictureAt;
    /** What the name of the piece begins with that stands for what the field asked about, once it is here. */
    @Nullable private String answered;
    /** What moves set out in the last frame, from rest; and how long all late frames held it up, ms. */
    private boolean setOut;
    private long heldUp, drawnAt;
    /** A frame that comes later than this after the one that set out is late, and what of that is not counted at most. */
    private static final long LATE_MS = 24L, HELD_UP_MOST_MS = 80L;

    AssistantThreadRide(@NonNull RecyclerView thread, @NonNull IntSupplier foot) {
        this.thread = thread;
        this.foot = foot;
        thread.setClipChildren(false);
        thread.addOnChildAttachStateChangeListener(new RecyclerView.OnChildAttachStateChangeListener() {
            @Override public void onChildViewAttachedToWindow(@NonNull View row) { }

            // It may come back as it is, or as another row, when nothing moves any more.
            @Override public void onChildViewDetachedFromWindow(@NonNull View row) {
                rest(row);
            }
        });
    }

    /** Every piece in {@code view} stands in its place, whole. */
    private static void rest(@NonNull View view) {
        if (view.getTag(R.id.assistant_piece) != null) {
            show(view, 0f, 0, 0, 1f);
        } else if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) rest(group.getChildAt(i));
        }
    }

    /** Names a piece; its parents let it be drawn outside of them. */
    static void name(@NonNull View piece, @NonNull String name) {
        piece.setTag(R.id.assistant_piece, name);
    }

    /** What comes next is another chat: it stands there. */
    void startOver() {
        startsOver = true;
        armed = false;
    }

    /** The first message of a chat was just sent. */
    void begin() {
        startsOver = false;
    }

    /** The piece whose name begins with {@code name} will stand for what the field asks about now, if it does not yet. */
    void setAsked(@NonNull String name) {
        answered = name;
    }

    /**
     * The chat's own time at {@code now}. The first frame of a move is the one that lays out and draws what is new, and
     * often late: the way is not gone meanwhile, unseen.
     */
    long clock(long now) {
        long since = now - drawnAt;
        if (setOut && since > LATE_MS) heldUp += Math.min(since - LATE_MS / 2, HELD_UP_MOST_MS);
        setOut = false;
        drawnAt = now;
        return now - heldUp;
    }

    /** Something is about to change; {@code goes}: some of what is seen may go away with it. */
    void before(boolean goes) {
        if (armed || startsOver || !thread.isShown() || thread.getHeight() == 0 || !ValueAnimator.areAnimatorsEnabled()
            || thread.getScrollState() != RecyclerView.SCROLL_STATE_IDLE || thread.hasPendingAdapterUpdates()) return;
        armed = true;
        width = thread.getWidth();
        before.clear();
        collect();
        for (View piece : pieces) {
            float top = topOf(piece) + piece.getTranslationY() + thread.getTranslationY();
            Rect clip = piece.getClipBounds();
            before.put(nameOf(piece), new Seen(top, top + (clip == null ? piece.getHeight() : clip.bottom)));
        }
        if (!goes || pieces.isEmpty()) return;
        ghosts.clear();
        picture = Bitmap.createBitmap(width, thread.getHeight(), Bitmap.Config.ARGB_8888);
        pictureAt = thread.getTranslationY();
        Canvas canvas = new Canvas(picture);
        for (int i = 0; i < thread.getChildCount(); i++) {
            View row = thread.getChildAt(i);
            int save = canvas.save();
            canvas.translate(row.getLeft(), row.getTop());
            // A picture somebody sent may be one only the screen can draw.
            try {
                row.draw(canvas);
            } catch (IllegalArgumentException | IllegalStateException e) {
                com.termux.shared.logger.Logger.logDebug("AssistantThreadRide", "A row stays out of the picture: " + e.getMessage());
            }
            canvas.restoreToCount(save);
        }
    }

    /** Whether what is laid out has to reach past the thread's ends: what goes out of it, or comes in, is seen on its way. */
    boolean reaches() {
        return armed || !rides.isEmpty();
    }

    /** Everything is laid out, and about to be drawn. */
    void frame(long time) {
        if (armed) {
            armed = false;
            collect();
            // The page was laid out at another width meanwhile: where a row was says nothing now.
            if (before.isEmpty() || width == thread.getWidth()) sendOn(time);
            else forgetPicture();
            before.clear();
        }
        if (startsOver && thread.getChildCount() > 0) {
            startsOver = false;
            rides.clear();
            forgetPicture();
        }
        shownAt = time;
        if (rides.isEmpty() && rests && picture == null) return;
        rests = rides.isEmpty();
        collect();
        // What is out of view over the top is covered by nothing.
        float above = Float.NEGATIVE_INFINITY;
        for (View piece : pieces) {
            Ride ride = rides.get(nameOf(piece));
            if (ride != null && ride.done(time)) ride = null;
            float off = ride == null ? 0f : ride.off(time), top = topOf(piece) + off;
            int cut = ride == null ? 0 : Math.round(ride.cut(time));
            // What is new stands at its place already: it is uncovered as the piece over it moves off. What was there
            // before is seen all the way, also past a new one.
            float covered = ride == null || ride.fades ? above - top : 0f;
            show(piece, off, Math.round(Math.max(0f, covered)), cut, ride == null ? 1f : ride.alpha(time));
            if (ride == null || !ride.rises) above = Math.max(above, top + piece.getHeight() - cut);
        }
        rides.values().removeIf(ride -> ride.done(time));
        if (picture != null) {
            float alpha = 1f - (time - ghostsSince) / (FADE_OUT_MS * pace());
            if (alpha <= 0f) {
                forgetPicture();
            } else {
                paint.setAlpha(Math.round(255f * alpha));
                closeOver(time);
            }
            thread.invalidate();
        }
        if (!rides.isEmpty() || picture != null || !rests) thread.postInvalidateOnAnimation();
    }

    /** What stood over a piece that is gone comes down over it, and wipes it away. */
    private void closeOver(long time) {
        for (Ghost ghost : ghosts) {
            for (View piece : pieces) {
                Ride ride = rides.get(nameOf(piece));
                if (ride != null && ride.fades) continue;
                float top = topOf(piece);
                if (top + (ride == null ? 0f : ride.off) >= ghost.top) continue;
                ghost.at.top = Math.max(ghost.at.top, Math.round(top + piece.getTranslationY()) + piece.getHeight());
            }
        }
    }

    private static float between(float at, float from, float to) {
        return Math.max(0f, Math.min(1f, (at - from) / (to - from)));
    }

    private void forgetPicture() {
        picture = null;
        ghosts.clear();
    }

    private void sendOn(long time) {
        setOut = rides.isEmpty() && picture == null;
        float moved = thread.getTranslationY();
        // What came into view from over the top goes with the first that was seen before.
        Float above = null;
        for (View piece : pieces) {
            Seen was = before.get(nameOf(piece));
            if (was == null) continue;
            above = was.top - moved - topOf(piece);
            break;
        }
        boolean over = above != null;
        for (View piece : pieces) {
            String name = nameOf(piece);
            Seen was = before.remove(name);
            Ride ride = rides.get(name);
            float top = topOf(piece), off, cut = 0f;
            boolean fades = false, rise = false;
            if (was != null) {
                over = false;
                off = was.top - moved - top;
                cut = was.top + piece.getHeight() - was.bottom;
                if (cut < 0f && !(piece instanceof AssistantWorkView && ((AssistantWorkView) piece).rolls())) {
                    // It closed: what stood at its lower end goes as a piece does that is gone.
                    if (picture != null && cut <= -1f) leftOver.add(new Seen(was.bottom + cut, was.bottom));
                    cut = 0f;
                }
            } else if (over) {
                off = above;
            } else if (name.startsWith("u")) {
                // It leaves the field, which is under the thread.
                off = Math.max(0f, foot.getAsInt() - top);
                rise = true;
            } else {
                off = 0f;
                // The card opens, or what the field asked about goes on here: seen from the first as far as there is room.
                boolean asked = answered != null && name.startsWith(answered);
                fades = !name.equals(OPENS) && !asked;
                if (asked) answered = null;
            }
            if (was != null && ride != null) {
                // Nothing changed for it: it goes on as it was.
                if (Math.abs(ride.off(shownAt) - off) < 1f && Math.abs(ride.cut(shownAt) - cut) < 2f) continue;
                float seen = ride.alpha(time);
                fades = ride.fades && seen < 1f;
                rise = ride.rises && seen < 1f;
                // Not seen yet, it has no place to come from.
                if (fades && seen == 0f) {
                    off = 0f;
                    cut = 0f;
                }
            }
            if (Math.abs(off) < 1f && Math.abs(cut) < 1f && !fades) {
                rides.remove(name);
                continue;
            }
            Ride next = new Ride();
            next.off = off;
            next.cut = cut;
            next.fades = fades;
            next.rises = rise;
            next.since = time;
            if (was != null && ride != null && !(fades && off == 0f)) {
                // It moves on in this frame too: with words in every one it would never get anywhere else.
                next.takeSpeed(ride, shownAt);
                next.since = shownAt;
            }
            next.born = was != null && ride != null ? ride.born : time;
            rides.put(name, next);
        }
        rests = false;
        leftOver.addAll(before.values());
        if (picture == null) {
            leftOver.clear();
            return;
        }
        for (Seen gone : leftOver) {
            Rect at = new Rect(0, Math.max(0, Math.round(gone.top - pictureAt)), picture.getWidth(),
                Math.min(picture.getHeight(), Math.round(gone.bottom - pictureAt)));
            at.offset(0, Math.round(pictureAt - moved));
            if (at.height() > 0) ghosts.add(new Ghost(at, Math.round(moved - pictureAt)));
        }
        leftOver.clear();
        ghostsSince = time;
        if (ghosts.isEmpty()) forgetPicture();
    }

    private static void show(@NonNull View piece, float off, int over, int cut, float alpha) {
        piece.setTranslationY(off);
        piece.setAlpha(alpha);
        if (piece.getBackground() instanceof AssistantGround) ((AssistantGround) piece.getBackground()).setCut(cut);
        Rect clip = piece.getClipBounds();
        if (cut == 0 && over == 0) {
            if (clip != null) piece.setClipBounds(null);
        } else {
            piece.setClipBounds(new Rect(0, Math.min(over, piece.getHeight()), piece.getWidth(), Math.max(0, piece.getHeight() - cut)));
        }
    }

    /** Under the rows, what is no more. */
    @Override
    public void onDraw(@NonNull Canvas canvas, @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
        if (picture == null) return;
        for (Ghost ghost : ghosts) {
            if (ghost.at.height() <= 0) continue;
            from.set(ghost.at);
            from.offset(0, ghost.offPicture);
            canvas.drawBitmap(picture, from, ghost.at, paint);
        }
    }

    // ---- the pieces, from the top down

    private void collect() {
        pieces.clear();
        for (int i = 0; i < thread.getChildCount(); i++) collect(thread.getChildAt(i));
        pieces.sort((a, b) -> Integer.compare(topOf(a), topOf(b)));
    }

    private void collect(@NonNull View view) {
        if (view.getVisibility() != View.VISIBLE) return;
        if (view.getTag(R.id.assistant_piece) != null) {
            pieces.add(view);
            return;
        }
        if (!(view instanceof ViewGroup)) return;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) collect(group.getChildAt(i));
    }

    @NonNull
    private static String nameOf(@NonNull View piece) {
        return (String) piece.getTag(R.id.assistant_piece);
    }

    /** Where it is laid out, wherever it is drawn. */
    private int topOf(@NonNull View piece) {
        int top = 0;
        for (View v = piece; v != thread && v.getParent() instanceof View; v = (View) v.getParent()) top += v.getTop();
        return top;
    }
}
