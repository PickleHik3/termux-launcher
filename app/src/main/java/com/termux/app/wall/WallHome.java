package com.termux.app.wall;

/**
 * What the wall asks of Home: how many Home pages there are, which is in front, turning to one,
 * the page a Home press lands on and how far Home's own swipe has moved its page. Main thread
 * only.
 */
public interface WallHome {

    /** How many Home pages there are; at least 1. */
    int count();

    /** Which Home page is in front, counting from 0. */
    int index();

    /** Turn Home to its {@code index}-th page at once. */
    void show(int index);

    /**
     * Turn Home to its {@code index}-th page with a swipe's slide: the page comes in from the side
     * a swipe would bring it from (at once where motion is off).
     */
    default void turn(int index) {
        show(index);
    }

    /** The Home page the Home press lands on, counting from 0. */
    int pressPage();

    /**
     * How far Home's page in front stands off its rest while Home's own swipe turns it, as a
     * fraction of a page width, positive to the right. Read on every frame the wallpaper pans; it
     * must not allocate.
     */
    float shiftFraction();

    /** A Home with one page, for a wall whose host has none. */
    WallHome NONE = new WallHome() {
        @Override public int count() { return 1; }
        @Override public int index() { return 0; }
        @Override public void show(int index) { }
        @Override public int pressPage() { return 0; }
        @Override public float shiftFraction() { return 0f; }
    };
}
