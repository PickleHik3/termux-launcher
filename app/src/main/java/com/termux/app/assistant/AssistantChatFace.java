package com.termux.app.assistant;

import android.animation.ValueAnimator;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.face.BotDirector;
import com.termux.app.assistant.face.DotSheetView;
import com.termux.app.assistant.face.FieldFaceView;

/**
 * Where the face is: the sheet's, large, on the empty page; and at the start of the text field in a chat, and wherever
 * the page has no room for the large one. It goes from one to the other and is never in both.
 *
 * <p>Read before each frame, once everything is laid out and moved: the field may stand in the Dock, and move with it.
 */
final class AssistantChatFace {

    /** A place for the face in the window's px: its middle, and how large a cell of it is. */
    static final class Place {
        float x, y, cell;

        void stand(float x, float y, float cell) {
            this.x = x;
            this.y = y;
            this.cell = cell;
        }
    }

    /** From the empty page into the chat, and back. */
    static final long MS = 320L;
    /** Everything in the chat that goes somewhere goes like this: at once, and slowly to its end. */
    static final Interpolator CURVE = new PathInterpolator(.2f, 0f, 0f, 1f);
    /** How slow the phone is asked to move: what a time here is multiplied by. */
    static float pace() {
        return android.os.Build.VERSION.SDK_INT >= 33 ? Math.max(.01f, ValueAnimator.getDurationScale()) : 1f;
    }

    private final AssistantChatView host;
    private final AssistantComposer composer;
    private final DotSheetView sheet;
    /** It is this one on the way. */
    private final FieldFaceView between;
    /** What that is drawn over while it is; null at rest. */
    @Nullable private ViewGroup over;
    private final Place from = new Place(), to = new Place(), field = new Place();
    private final int[] at = new int[2];
    @Nullable private BotDirector director;
    private long since;
    private boolean inChat, covered, inField;
    /** The next place is taken without going there: another chat, or the page only just came. */
    private boolean jumps = true;

    AssistantChatFace(@NonNull AssistantChatView host, @NonNull AssistantComposer composer, @NonNull DotSheetView sheet) {
        this.host = host;
        this.composer = composer;
        this.sheet = sheet;
        between = new FieldFaceView(host.getContext());
    }

    void setColour(int accent) {
        between.setColour(accent);
    }

    void bind(@Nullable BotDirector d) {
        letGo();
        director = d;
        give();
    }

    private void letGo() {
        sheet.bind(null);
        between.bind(null);
        composer.face().bind(null);
    }

    /** One of the three draws what the director says. */
    private void give() {
        letGo();
        boolean large = since == 0L && !inField;
        if (large) sheet.bind(director);
        else if (since != 0L) between.bind(director);
        else composer.face().bind(director);
        // As small as in the field, brows run into the eyes.
        if (director != null) director.setBrows(large);
        sheet.lightFace(large && !covered, 0L);
        composer.face().setAlpha(since == 0L ? 1f : 0f);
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
        if (since == 0L && !inField) sheet.lightFace(!is, ms);
    }

    /** Before every frame, with everything laid out and moved. */
    void frame(long time) {
        if (!host.isShown()) {
            jumps = true;
            land();
            return;
        }
        boolean small = inChat || !large(to);
        if (small != inField) {
            boolean goes = !jumps && ValueAnimator.areAnimatorsEnabled();
            if (goes && since != 0L) from.stand(between.getX() + between.getWidth() / 2f, between.getY() + between.getHeight() / 2f, between.cell());
            else if (goes && small) goes = large(from);
            else if (goes && (goes = inField())) from.stand(field.x, field.y, field.cell);
            inField = small;
            composer.setFace(small);
            if (goes) setOut(time);
            else land();
            give();
        }
        jumps = false;
        if (since == 0L) return;
        if (inField) {
            inField();
            to.stand(field.x, field.y, field.cell);
        }
        float t = Math.min(1f, (time - since) / (MS * pace())), gone = CURVE.getInterpolation(t);
        between.stand(from.x + (to.x - from.x) * gone, from.y + (to.y - from.y) * gone, from.cell + (to.cell - from.cell) * gone);
        if (t >= 1f) {
            land();
            give();
        } else {
            host.postInvalidateOnAnimation();
        }
    }

    private void setOut(long time) {
        since = Math.max(1L, time);
        View root = host.getRootView();
        if (over != null || !(root instanceof ViewGroup)) return;
        over = (ViewGroup) root;
        // The field may stand in the Dock: over all of it.
        over.getOverlay().add(between);
        int any = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
        between.measure(any, any);
        between.layout(0, 0, between.getMeasuredWidth(), between.getMeasuredHeight());
    }

    private void land() {
        since = 0L;
        if (over != null) over.getOverlay().remove(between);
        over = null;
    }

    /** The sheet's face, in {@code out}; false on a page with no room for it. */
    private boolean large(@NonNull Place out) {
        if (sheet.cellPx() == 0f) return false;
        host.getLocationInWindow(at);
        out.stand(at[0] + host.getWidth() / 2f, at[1] + sheet.faceY() + FieldFaceView.UNDER * sheet.cellPx(), sheet.cellPx());
        return true;
    }

    /** The field's face, in {@link #field}: where it was last while it is not laid out. */
    private boolean inField() {
        FieldFaceView face = composer.face();
        if (!face.isShown() || face.getWidth() == 0) return field.cell > 0f;
        face.getLocationInWindow(at);
        field.stand(at[0] + face.getWidth() / 2f, at[1] + face.getHeight() / 2f, face.cell());
        return true;
    }

    /** Where it has to look to see the point {@code (x, y)} of {@code view}, a part of the chat: cells right and down of straight ahead. */
    void lookTo(@NonNull View view, float x, float y, @NonNull float[] out) {
        Place now = field;
        if (inField) inField();
        else if (large(to)) now = to;
        view.getLocationInWindow(at);
        out[0] = turn((at[0] + x - now.x) / host.getResources().getDisplayMetrics().density / 82f);
        out[1] = turn((at[1] + y - now.y) / host.getResources().getDisplayMetrics().density / 52f);
    }

    private static float turn(float cells) {
        return Math.max(-2.7f, Math.min(2.7f, cells));
    }

    @androidx.annotation.VisibleForTesting
    @NonNull FieldFaceView between() { return between; }

    @androidx.annotation.VisibleForTesting
    boolean isInField() { return inField; }

    @androidx.annotation.VisibleForTesting
    boolean isOnItsWay() { return since != 0L; }
}
