package com.termux.app.chrome;




/** What the floating keyboard and the dictation pill share to be moved by a finger. */
public final class GrabHandle {

    private GrabHandle() {}

    /**
     * One drag of a handle: where the card goes is where it was when the finger came down, moved by
     * however far the finger has gone since, in raw screen coordinates — the card moves under the
     * finger, so view-local deltas would feed back into themselves. Clamping is the caller's, since
     * only it knows the room the card may travel in.
     */
    public static final class Drag {
        private float mDownRawX;
        private float mDownRawY;
        private int mStartX;
        private int mStartY;
        private boolean mActive;

        public void begin(float rawX, float rawY, int startX, int startY) {
            mDownRawX = rawX;
            mDownRawY = rawY;
            mStartX = startX;
            mStartY = startY;
            mActive = true;
        }

        public boolean isActive() {
            return mActive;
        }

        public void end() {
            mActive = false;
        }

        /** Where the card's leading edge goes for the finger at {@code rawX}. */
        public int x(float rawX) {
            return mStartX + Math.round(rawX - mDownRawX);
        }

        /** Where the card's top edge goes for the finger at {@code rawY}. */
        public int y(float rawY) {
            return mStartY + Math.round(rawY - mDownRawY);
        }

        /** Whether the finger has gone further than {@code slopPx} from where it came down. */
        public boolean isPast(float rawX, float rawY, float slopPx) {
            return Math.hypot(rawX - mDownRawX, rawY - mDownRawY) > slopPx;
        }
    }
}
