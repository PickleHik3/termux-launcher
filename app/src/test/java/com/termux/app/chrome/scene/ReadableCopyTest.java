package com.termux.app.chrome.scene;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import org.junit.Test;

/** The software copy a software canvas draws of the live frame ({@link ReadableCopy}). */
public class ReadableCopyTest {

    private int mCopies;

    private String copier(String frame) {
        mCopies++;
        return frame + "-soft";
    }

    @Test
    public void aSoftwareFrameIsItsOwnCopy() {
        ReadableCopy<Object, String> copy = new ReadableCopy<>();
        assertSame("frame", copy.get(new Object(), "frame", false, this::copier));
        assertEquals(0, mCopies);
    }

    @Test
    public void aHardwareFrameIsCopiedOnceHoweverOftenAskedFor() {
        // A window switch draws the departure card and its slabs from the same frame: one readback.
        ReadableCopy<Object, String> copy = new ReadableCopy<>();
        Object frame = new Object();
        assertEquals("a-soft", copy.get(frame, "a", true, this::copier));
        assertEquals("a-soft", copy.get(frame, "a", true, this::copier));
        assertEquals(1, mCopies);
    }

    @Test
    public void aNewFrameIsCopiedAgain() {
        // The card then shows the moving picture as it is now, not as it was at the first switch.
        ReadableCopy<Object, String> copy = new ReadableCopy<>();
        copy.get(new Object(), "a", true, this::copier);
        assertEquals("b-soft", copy.get(new Object(), "b", true, this::copier));
        assertEquals(2, mCopies);
    }

    @Test
    public void aFailedCopyGivesNothingAndIsTriedAgain() {
        ReadableCopy<Object, String> copy = new ReadableCopy<>();
        Object frame = new Object();
        assertNull(copy.get(frame, "a", true, f -> null));
        assertEquals("a-soft", copy.get(frame, "a", true, this::copier));
    }

    @Test
    public void droppedCopiesAreMadeAnew() {
        ReadableCopy<Object, String> copy = new ReadableCopy<>();
        Object frame = new Object();
        copy.get(frame, "a", true, this::copier);
        copy.drop();
        copy.get(frame, "a", true, this::copier);
        assertEquals(2, mCopies);
    }
}
