package com.termux.app.controlbar;

/** The control bar's type, pure: sizes in sp and weights, each once. */
public final class BarType {

    private BarType() {}

    /** The place badge's label and the Workspace's number. */
    public static final float LABEL_SP = 15.5f;
    public static final int LABEL_WEIGHT = 600;
    /** The status capsule's text, the temperature among it. */
    public static final float READING_SP = 14.5f;
    public static final int READING_WEIGHT = 500;
    /** The Home pages' numbers. */
    public static final float SEGMENT_SP = 12.5f;
    public static final int SEGMENT_WEIGHT = 600;

    /** {@code sp} in pixels at {@code density} and the user's {@code fontScale}. */
    public static float px(float sp, float fontScale, float density) {
        return sp * fontScale * density;
    }
}
