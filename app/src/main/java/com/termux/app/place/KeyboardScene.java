package com.termux.app.place;

import androidx.annotation.NonNull;

/**
 * Where the docked keyboard and its container are drawn on one frame, as a pure function of the
 * crossing's two ends, its progress and its travel ({@link #at}): the container's translation and
 * clip, the keyboard's own clip and its ride with a page, and the cut that ends the flat body
 * surface at the front page's room. {@code KeyboardRenderer} is the only code that writes it to
 * the views. Progress 0 is the leaving page's rest and 1 the arriving one's, so a landing writes
 * nothing.
 */
public final class KeyboardScene {

    private KeyboardScene() {}

    /** The views a frame places ({@link Frame#clipped}). */
    public static final int V_CONTAINER = 0;
    public static final int V_KEYBOARD = 1;
    /** The flat body surface drawn on every page: its clip alone ({@link #bodyCutPx}). */
    public static final int V_BODY = 2;
    public static final int V_COUNT = 3;

    /** What moves the container on this frame. Mutable and reused. */
    public static final class Motion {
        /** The container drawn this much lower: the hidden part of the keyboard. */
        public float travelPx;
        /** The system keyboard's lift, subtracted from the travel. */
        public float imeLiftPx;
        /** Which way the leaving page slides out ({@link KeyboardRide#LEAVES_LEFT} and its kin). */
        public int leavesDirection;
    }

    /** The two pages of a crossing, or one page twice at rest. Mutable and reused. */
    public static final class Ends {
        public boolean fromHome;
        public boolean toHome;
        /** Whether each end's page has its keyboard up at rest. */
        public boolean fromUp;
        public boolean toUp;
        /** How far above the window's bottom each end's page leaves off ({@link PageRoom}). */
        public int fromRoomPx;
        public int toRoomPx;
        /** 0 at the leaving page's rest, 1 at the arriving one's. */
        public float progress;
    }

    /** The views as they are about to be laid out. Mutable and reused. */
    public static final class Geometry {
        public int displayWidthPx;
        public int displayHeightPx;
        public int containerWidthPx;
        /** The height the container is about to be laid out at. */
        public int containerHeightPx;
        /** Whether the keyboard is laid out, and whether it stands in the container. */
        public boolean keyboardPresent;
        public boolean keyboardDocked;
        public int keyboardWidthPx;
        /** The height the keyboard is about to have, and the foot below its keys in it. */
        public int keyboardHeightPx;
        public int keyboardFootPx;
        /** The body surface about to be laid out, and the room its layout leaves under it. */
        public int bodyWidthPx;
        public int bodyHeightPx;
        public int bodyLaidOutRoomPx;

        /** The keys of a docked keyboard; 0 while none is laid out there. */
        public int dockedKeysPx() {
            return keyboardPresent && keyboardDocked
                ? BottomInsets.keyboardKeysPx(keyboardHeightPx, keyboardFootPx) : 0;
        }
    }

    /** One frame. Mutable and reused. */
    public static final class Frame {
        public float containerTyPx;
        /** How far across the keyboard is drawn while it rides with its page. */
        public float keyboardTxPx;
        /** How far a docked keyboard that rides is held up against the container's travel. */
        public float keyboardHoldPx;
        /** Whether each view is clipped, and the clip in its own pixels. */
        public final boolean[] clipped = new boolean[V_COUNT];
        public final int[] clipLeft = new int[V_COUNT];
        public final int[] clipTop = new int[V_COUNT];
        public final int[] clipRight = new int[V_COUNT];
        public final int[] clipBottom = new int[V_COUNT];
    }

    /**
     * How far down the keyboard is drawn from where it is laid out, the one number the rest and
     * the crossing both read: {@code (1 - reveal) * laidOutPx}. The keyboard stays laid out while it
     * is down, so a down keyboard (reveal 0) is this translation at rest, a crossing's frame is it
     * at the seam's reveal, and the crossing's end equals the rest it lands on.
     */
    public static float keyboardTranslationPx(float keyboardReveal, int laidOutPx) {
        return Math.max(0, laidOutPx) * (1f - clamp01(keyboardReveal));
    }

    /** The container's height: what the pass gave it, and the keyboard laid out while it is down. */
    public static int containerHeightPx(int passHeightPx, int keyboardDownLaidOutPx) {
        return Math.max(0, passHeightPx) + Math.max(0, keyboardDownLaidOutPx);
    }

    /**
     * How far down the laid-out keyboard is drawn at a rest whose page carries its own keyboard
     * ({@link PlaceKeyboard#PAGE_UP}, {@link PlaceKeyboard#PAGE_DOWN}): a Home page landed on by a
     * Home to Home crossing, before the keyboard's show or hide has been laid out. Up: 0, where the
     * keyboard rode in. Down: its keys' height ({@code keysPx}), off the screen where it rode out.
     * Otherwise the laid-out down keyboard's own share ({@code downLaidOutPx}). Once laid out, both
     * agree, so the landing and the pass after it draw one keyboard.
     */
    public static float restKeyboardDownPx(int pageKeyboard, int downLaidOutPx, int keysPx) {
        if (pageKeyboard == PlaceKeyboard.PAGE_UP) return 0f;
        if (pageKeyboard == PlaceKeyboard.PAGE_DOWN)
            return keyboardTranslationPx(0f, downLaidOutPx > 0 ? downLaidOutPx : Math.max(0, keysPx));
        return keyboardTranslationPx(0f, downLaidOutPx);
    }

    /**
     * Whether a page's own keyboard at a rest is laid out as the page has it, so the rest answers
     * again ({@link #restKeyboardDownPx}): up with no down share, down with one, or no keyboard laid
     * out to draw.
     */
    public static boolean pageKeyboardLaidOut(int pageKeyboard, int downLaidOutPx, int keysPx) {
        if (pageKeyboard == PlaceKeyboard.PAGE_UP) return downLaidOutPx == 0;
        if (pageKeyboard == PlaceKeyboard.PAGE_DOWN) return downLaidOutPx > 0 || keysPx <= 0;
        return true;
    }

    /** The frame {@code ends} draw, moved by {@code motion}, over the views as {@code live} has them. */
    public static void at(@NonNull Ends ends, @NonNull Motion motion, @NonNull Geometry live,
                          @NonNull Frame out) {
        container(motion, live, out);
        keyboard(motion, live, out);
        ride(ends, motion, live, out);
        body(ends, live, out);
    }

    /** The travel less the system keyboard's lift, cut where it slides past the container's bottom. */
    private static void container(@NonNull Motion m, @NonNull Geometry g, @NonNull Frame out) {
        out.containerTyPx = m.travelPx - m.imeLiftPx;
        int hidden = Math.round(Math.max(0f, m.travelPx));
        out.clipped[V_CONTAINER] = false;
        if (hidden > 0)
            bottomCut(out, V_CONTAINER, g.containerWidthPx, g.containerHeightPx, g.displayHeightPx, hidden);
    }

    /**
     * A docked keyboard cut by what the travel hides of it, its foot going under the pill with the
     * keys. All the way down it is cut whole, so every page's rest cuts it alike.
     */
    private static void keyboard(@NonNull Motion m, @NonNull Geometry g, @NonNull Frame out) {
        out.clipped[V_KEYBOARD] = false;
        if (!g.keyboardPresent || !g.keyboardDocked) return;
        int keysPx = g.dockedKeysPx();
        int hidden = g.keyboardHeightPx > 0 && m.travelPx >= keysPx ? g.keyboardHeightPx
            : BottomInsets.keyboardHiddenPx(m.travelPx, g.keyboardFootPx, keysPx);
        if (hidden > 0) cutKeyboard(g, hidden, out);
    }

    /** Cuts the docked keyboard {@code hiddenPx} up from its bottom. */
    public static void cutKeyboard(@NonNull Geometry g, int hiddenPx, @NonNull Frame out) {
        bottomCut(out, V_KEYBOARD, Math.max(g.keyboardWidthPx, g.displayWidthPx), g.keyboardHeightPx,
            g.displayHeightPx, hiddenPx);
    }

    /**
     * The keyboard riding with the one page that has it up, sideways at its rest height. At progress
     * 0 and 1 the frame is the rest's; just inside, the page that has it down holds it a whole wall
     * off, so nothing shows the switch. A docked one is held up by the travel that sinks its
     * container and never cut; a floating one stands in a host the travel does not move.
     */
    private static void ride(@NonNull Ends e, @NonNull Motion m, @NonNull Geometry g,
                             @NonNull Frame out) {
        out.keyboardTxPx = 0f;
        out.keyboardHoldPx = 0f;
        if (!KeyboardRide.rides(e.fromUp, e.toUp) || e.progress <= 0f || e.progress >= 1f) return;
        int direction = KeyboardRide.leavesDirection(m.leavesDirection, e.fromHome, e.toHome);
        if (direction == KeyboardRide.LEAVES_UNKNOWN) return;
        out.keyboardTxPx = KeyboardRide.txPx(e.fromUp, e.toUp, direction, e.progress,
            g.containerWidthPx);
        if (!g.keyboardPresent || !g.keyboardDocked) return;
        out.keyboardHoldPx = -Math.max(0f, m.travelPx);
        out.clipped[V_KEYBOARD] = false;
    }

    /**
     * How far the body surface is cut up from the bottom it is laid out at, at progress {@code p}
     * from a page whose room is {@code fromRoomPx} to one whose room is {@code toRoomPx}: the
     * blended room less {@code laidOutRoomPx}, the smallest room any page has, so the surface is
     * laid out once and every rest's own bottom is a cut.
     */
    public static int bodyCutPx(int fromRoomPx, int toRoomPx, float p, int laidOutRoomPx) {
        float room = fromRoomPx + (toRoomPx - fromRoomPx) * clamp01(p);
        return Math.max(0, Math.round(room) - Math.max(0, laidOutRoomPx));
    }

    private static void body(@NonNull Ends e, @NonNull Geometry g, @NonNull Frame out) {
        out.clipped[V_BODY] = false;
        if (g.bodyHeightPx <= 0) return;
        int cut = bodyCutPx(e.fromRoomPx, e.toRoomPx, e.progress, g.bodyLaidOutRoomPx);
        if (cut > 0) bottomCut(out, V_BODY, g.bodyWidthPx, g.bodyHeightPx, g.displayHeightPx, cut);
    }

    /**
     * Home's share of the frame: 1 at Home's rest, 0 at any other page's, the look's curve between.
     * What only Home's rest does to the container (it stands under the system keyboard) blends by it.
     */
    public static float homeShare(@NonNull Ends e) {
        if (e.fromHome == e.toHome) return e.fromHome ? 1f : 0f;
        float share = SeamFade.share(clamp01(e.progress));
        return e.toHome ? share : 1f - share;
    }

    /** A clip that cuts only the bottom, {@code hidden} up from {@code height}, generous elsewhere. */
    private static void bottomCut(@NonNull Frame out, int v, int widthPx, int height,
                                  int displayHeightPx, int hidden) {
        int w = Math.max(1, widthPx);
        int h = Math.max(0, height);
        out.clipped[v] = true;
        out.clipLeft[v] = -w;
        out.clipTop[v] = -Math.max(h, displayHeightPx);
        out.clipRight[v] = 2 * w;
        out.clipBottom[v] = Math.max(0, h - hidden);
    }

    private static float clamp01(float value) {
        return value < 0f ? 0f : value > 1f ? 1f : value;
    }
}
