package com.termux.app.assistant;

import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.View;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.RecyclerView;

import com.termux.R;
import com.termux.app.assistant.face.BotDirector;
import com.termux.app.assistant.face.ChatFaceView;
import com.termux.app.assistant.face.DotSheetView;

/**
 * Where the face is. On the empty page it is the sheet's, large. In a chat it is small: on the row that keeps
 * room for it, or on the way back to the newest once that row is scrolled away. It goes from one of these to
 * the next and is never in two of them. On a row it stands on a bubble, with the words beside it, so both are read
 * over any wallpaper; that goes with it, under the rows.
 *
 * <p>Read before each frame, once everything is laid out and moved: it goes with its row whatever moves that.
 */
final class AssistantChatFace {

    /** What it finds its places in, all in the chat's px. */
    interface Chat {
        /** The sheet's face: its middle and pitch as {@link Place#stand}s; false on a page with no room for it. */
        boolean large(@NonNull Place out);

        /** The row that has the face, or null while that is not laid out. */
        @Nullable View row();

        /** The way back to the newest, or null while there is none. */
        @Nullable View jump();

        /** Where rows are seen. */
        void shown(@NonNull RectF out);
    }

    /** A place for the face; how far its bubble reaches from its middle, at the size the face has on a row, and how much of that is seen. */
    static final class Place {
        float x, y, cell, alpha, head;
        float left, top, right, bottom, ground;

        void reach(float left, float top, float right, float bottom) {
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
        }

        void stand(float x, float y, float cell, float alpha, float head) {
            ground = 0f;
            this.x = x;
            this.y = y;
            this.cell = cell;
            this.alpha = alpha;
            this.head = head;
        }

        private void set(@NonNull Place p) {
            stand(p.x, p.y, p.cell, p.alpha, p.head);
            reach(p.left, p.top, p.right, p.bottom);
            ground = p.ground;
        }

        private void between(@NonNull Place a, @NonNull Place b, float t) {
            stand(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t, a.cell + (b.cell - a.cell) * t,
                a.alpha + (b.alpha - a.alpha) * t, a.head + (b.head - a.head) * t);
            reach(a.left + (b.left - a.left) * t, a.top + (b.top - a.top) * t, a.right + (b.right - a.right) * t,
                a.bottom + (b.bottom - a.bottom) * t);
            ground = a.ground + (b.ground - a.ground) * t;
        }
    }

    private enum Spot { NONE, LARGE, ROW, JUMP }

    /** From the empty page into the chat, and from place to place in one. */
    static final long LARGE_MS = 320L, STEP_MS = 250L;
    /** Everything in the chat that goes somewhere goes like this: at once, and slowly to its end. */
    static final Interpolator CURVE = new PathInterpolator(.2f, 0f, 0f, 1f);
    /** How slow the phone is asked to move: what a time here is multiplied by. */
    static float pace() {
        return android.os.Build.VERSION.SDK_INT >= 33 ? Math.max(.01f, ValueAnimator.getDurationScale()) : 1f;
    }

    /** Its pitch on the way back to the newest, dp. */
    private static final float JUMP_CELL_DP = 1.7f;
    /** So much higher than the middle of its room it stands in the middle to the eye, dp. */
    private static final float FACE_UP_DP = 1.75f;

    private final AssistantChatView host;
    private final RecyclerView thread;
    private final Chat chat;
    private final DotSheetView sheet;
    private final ChatFaceView face;
    private final float density;
    private final Place from = new Place(), to = new Place(), now = new Place();
    private final RectF shown = new RectF();
    private final float[] at = new float[2];
    @Nullable private BotDirector director;
    private Spot spot = Spot.NONE;
    /** The row it stands on. */
    @Nullable private Object key;
    private long since, lasts;
    private boolean inChat, covered;
    /** The next place is taken without going there: another chat, or the page only just came. */
    private boolean jumps = true;
    /** The bubble, in the thread's px, and what it is drawn with. */
    private final RectF bubble = new RectF(), wasBubble = new RectF();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float round;
    /** How far from the face's middle the bubble ends. When the words in it change it goes to their end from there. */
    private float end, endFrom, endTo;
    private long endSince;
    /** What it goes round on the row that has the face, words and all; and that while it is not wholly uncovered. */
    @Nullable private View held, covers;

    AssistantChatFace(@NonNull AssistantChatView host, @NonNull RecyclerView thread, @NonNull DotSheetView sheet, @NonNull Chat chat) {
        this.host = host;
        this.thread = thread;
        this.chat = chat;
        this.sheet = sheet;
        density = host.getResources().getDisplayMetrics().density;
        face = new ChatFaceView(host.getContext());
        face.setAlpha(0f);
        host.getOverlay().add(face);
        int any = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
        face.measure(any, any);
        face.layout(0, 0, face.getMeasuredWidth(), face.getMeasuredHeight());
        thread.addItemDecoration(new RecyclerView.ItemDecoration() {
            @Override public void onDraw(@NonNull Canvas canvas, @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
                if (bubble.isEmpty()) return;
                float corner = Math.min(round, bubble.height() / 2f);
                canvas.drawRoundRect(bubble, corner, corner, paint);
            }
        });
    }

    void setColors(int plain, int accent, int ground) {
        face.setColors(plain, accent);
        paint.setColor(ColorUtils.setAlphaComponent(ground, paint.getAlpha()));
        thread.invalidate();
    }

    void bind(@Nullable BotDirector d) {
        sheet.bind(null);
        face.bind(null);
        director = d;
        give();
    }

    /** One of the two draws what the director says. */
    private void give() {
        boolean large = spot == Spot.LARGE && since == 0L || spot == Spot.NONE && !inChat;
        if (large) {
            face.bind(null);
            sheet.bind(director);
        } else {
            sheet.bind(null);
            face.bind(director);
        }
        if (director != null) director.setBrows(large);
        sheet.lightFace(large && !covered, 0L);
        if (large) face.setAlpha(0f);
    }

    /** Whether a chat is read, or the empty page is. */
    void setInChat(boolean is) {
        if (inChat == is) return;
        inChat = is;
        host.invalidate();
    }

    /** What is shown next has nothing to do with what was: it goes nowhere. */
    void startOver() {
        jumps = true;
    }

    /** The Chats list slides over the page, or away: the sheet lies under both. */
    void setCovered(boolean is, long ms) {
        covered = is;
        if (spot == Spot.LARGE && since == 0L || spot == Spot.NONE && !inChat) sheet.lightFace(!is, ms);
    }

    /** Before every frame, with everything laid out and moved. */
    void frame(long time) {
        if (!host.isShown()) {
            jumps = true;
            return;
        }
        boolean stays = jumps || !ValueAnimator.areAnimatorsEnabled();
        place(time);
        ground(time, stays);
    }

    /** The bubble round the face as that is drawn now; {@code stays}: it ends where its words do at once. */
    private void ground(long time, boolean stays) {
        int seen = 0;
        if (spot == Spot.NONE || spot == Spot.LARGE && since == 0L) {
            end = endTo = to.right;
        } else {
            // On its way it holds the face alone, and opens once it is there.
            float goal = held != null && since != 0L ? AssistantThreadAdapter.FACE_ROOM_WIDE_DP / 2f * density : to.right;
            if (Math.abs(goal - endTo) >= 1f) {
                endFrom = end;
                endTo = goal;
                endSince = stays ? 0L : Math.max(1L, time);
            }
            float t = endSince == 0L ? 1f : Math.min(1f, (time - endSince) / (STEP_MS * pace()));
            if (t < 1f) host.postInvalidateOnAnimation();
            else endSince = 0L;
            end = endFrom + (endTo - endFrom) * CURVE.getInterpolation(t);
            middleOf(thread);
            float x = now.x - at[0] + thread.getWidth() / 2f, y = now.y - at[1] + thread.getHeight() / 2f;
            // As large as the face is.
            float size = now.cell / (ChatFaceView.CELL_DP * density);
            bubble.set(x + now.left * size, y + now.top * size, x + end * size, y + now.bottom * size);
            round = AssistantThreadAdapter.BUBBLE_DP * density * size;
            seen = Math.round(255f * now.ground);
        }
        if (seen == 0) bubble.setEmpty();
        // The words are seen as it gets to them.
        View going = spot == Spot.ROW && end < to.right - 1f ? held : null;
        if (covers != null && covers != going) covers.setClipBounds(null);
        covers = going;
        if (going != null) going.setClipBounds(new Rect(0, 0, Math.round(end - to.left), going.getHeight()));
        if (bubble.equals(wasBubble) && seen == paint.getAlpha()) return;
        paint.setAlpha(seen);
        wasBubble.set(bubble);
        thread.invalidate();
    }

    private void place(long time) {
        Object was = key;
        Spot next = find();
        if (next != spot || next == Spot.ROW && !key.equals(was)) {
            boolean goes = !jumps && spot != Spot.NONE && next != Spot.NONE && ValueAnimator.areAnimatorsEnabled();
            if (goes) {
                from.set(now);
                lasts = spot == Spot.LARGE || next == Spot.LARGE ? LARGE_MS : STEP_MS;
                since = Math.max(1L, time);
            } else {
                since = 0L;
            }
            spot = next;
            give();
        }
        jumps = false;
        if (since != 0L) {
            float t = Math.min(1f, (time - since) / (lasts * pace()));
            now.between(from, to, CURVE.getInterpolation(t));
            if (t < 1f) {
                host.postInvalidateOnAnimation();
            } else {
                since = 0L;
                if (spot == Spot.LARGE) give();
            }
        } else {
            now.set(to);
        }
        if (spot == Spot.LARGE && since == 0L) return;
        face.setAlpha(spot == Spot.NONE ? 0f : now.alpha);
        if (spot != Spot.NONE) face.stand(now.x, now.y, now.cell, now.head);
    }

    /** Where it belongs now, in {@link #to}. */
    @NonNull
    private Spot find() {
        held = null;
        float wide = AssistantThreadAdapter.FACE_ROOM_WIDE_DP / 2f * density, up = FACE_UP_DP * density,
            high = (AssistantThreadAdapter.FACE_ROOM_HIGH_DP / 2f - AssistantThreadAdapter.FACE_GROUND_IN_DP) * density;
        to.reach(-wide, up - high, wide, up + high);
        if (!inChat) return chat.large(to) ? Spot.LARGE : Spot.NONE;
        View row = chat.row(), room = row == null ? null : row.findViewById(R.id.assistant_face_room);
        if (room != null && room.getHeight() > 0) {
            middleOf(room);
            chat.shown(shown);
            float half = room.getHeight() / 2f, seen = Math.min(shown.bottom - at[1], at[1] - shown.top) / half;
            // Its bubble is seen as long as any of the row is.
            if (seen > -1f) {
                key = row.getTag(R.id.assistant_face_room);
                if (key == null) key = row;
                // Its eyes and mouth hang a little under the middle of its cells.
                to.stand(at[0], at[1] - FACE_UP_DP * density, ChatFaceView.CELL_DP * density, Math.max(0f, Math.min(1f, seen)), 0f);
                held = row.findViewById(R.id.assistant_face_ground);
                to.ground = 1f;
                if (held == null) return Spot.ROW;
                middleOf(held);
                // While the row opens or closes, its lower end is not where it is laid out.
                Rect cut = row.getClipBounds();
                float gone = cut == null ? 0f : Math.max(0f, row.getHeight() - cut.bottom);
                to.right = at[0] + held.getWidth() / 2f - to.x;
                to.bottom = at[1] + held.getHeight() / 2f - AssistantThreadAdapter.FACE_GROUND_IN_DP * density - gone - to.y;
                return Spot.ROW;
            }
        }
        View jump = chat.jump();
        if (jump == null || jump.getHeight() == 0) return Spot.NONE;
        middleOf(jump);
        to.stand(at[0], at[1] - 4f * density, JUMP_CELL_DP * density, 1f, 0f);
        return Spot.JUMP;
    }

    /** The middle of {@code view} as it is drawn, in the chat's px. */
    private void middleOf(@NonNull View view) {
        at[0] = view.getWidth() / 2f;
        at[1] = view.getHeight() / 2f;
        for (View v = view; v != host; v = (View) v.getParent()) {
            at[0] += v.getX();
            at[1] += v.getY();
            if (!(v.getParent() instanceof View)) return;
        }
    }

    /** Where it has to look to see the point {@code (x, y)} of {@code view}, a part of the chat: cells right and down of straight ahead. */
    void lookTo(@NonNull View view, float x, float y, @NonNull float[] out) {
        middleOf(view);
        out[0] = turn((at[0] - view.getWidth() / 2f + x - now.x) / density / 82f);
        out[1] = turn((at[1] - view.getHeight() / 2f + y - now.y) / density / 52f);
    }

    private static float turn(float cells) {
        return Math.max(-2.7f, Math.min(2.7f, cells));
    }

    @androidx.annotation.VisibleForTesting
    @NonNull ChatFaceView view() { return face; }

    /** The bubble it stands on, in the thread's px; empty for none. */
    @androidx.annotation.VisibleForTesting
    @NonNull RectF bubble() { return bubble; }
}
