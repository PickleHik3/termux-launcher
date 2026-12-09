package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.os.Build;
import android.os.Looper;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class DockNotesFeedTest {

    /** A change that comes while a read runs is not lost: one more read follows, and its notes are the last told. */
    @Test
    public void aRefreshDuringARunningReadReadsAgain() throws Exception {
        CountDownLatch firstStarted = new CountDownLatch(1);
        CountDownLatch letFirstGo = new CountDownLatch(1);
        AtomicInteger reads = new AtomicInteger();
        List<DockNotes> made = Collections.synchronizedList(new ArrayList<>());
        List<DockNotes> told = new ArrayList<>();
        DockNotesFeed feed = new DockNotesFeed(ApplicationProvider.getApplicationContext(), told::add, px -> {
            int n = reads.incrementAndGet();
            if (n == 1) {
                firstStarted.countDown();
                try {
                    letFirstGo.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
            }
            DockNotes notes = new DockNotes(Collections.emptyList(), Collections.emptyMap());
            made.add(notes);
            return notes;
        }, () -> true);

        feed.refresh(24);
        assertTrue(firstStarted.await(5, TimeUnit.SECONDS));
        feed.refresh(24);
        feed.refresh(24);
        letFirstGo.countDown();

        long until = System.currentTimeMillis() + 5000;
        while (System.currentTimeMillis() < until && (reads.get() < 2 || told.size() < 2)) {
            shadowOf(Looper.getMainLooper()).idle();
            Thread.sleep(10);
        }
        assertEquals("one read for the change that came meanwhile, not one per change", 2, reads.get());
        assertEquals(2, told.size());
        assertSame(made.get(1), told.get(told.size() - 1));
    }

    /** A read that throws (out of memory drawing an icon) still ends, so the next change reads again. */
    @Test
    public void aReadThatThrowsDoesNotStopTheFeed() throws Exception {
        AtomicInteger reads = new AtomicInteger();
        List<DockNotes> told = new ArrayList<>();
        DockNotesFeed feed = new DockNotesFeed(ApplicationProvider.getApplicationContext(), told::add, px -> {
            if (reads.incrementAndGet() == 1) throw new OutOfMemoryError("icon");
            return DockNotes.EMPTY;
        }, () -> true);

        feed.refresh(24);
        long until = System.currentTimeMillis() + 5000;
        while (System.currentTimeMillis() < until && told.isEmpty()) {
            shadowOf(Looper.getMainLooper()).idle();
            Thread.sleep(10);
        }
        feed.refresh(24);
        until = System.currentTimeMillis() + 5000;
        while (System.currentTimeMillis() < until && told.size() < 2) {
            shadowOf(Looper.getMainLooper()).idle();
            Thread.sleep(10);
        }
        assertEquals(2, reads.get());
    }
}
