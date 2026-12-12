package com.termux.app.wayland;

import static org.junit.Assert.assertEquals;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

public class LinuxRefreshVoteTest {

    private long now;
    private Runnable pending;
    private long pendingAt;
    private final List<Boolean> asks = new ArrayList<>();

    private final LinuxRefreshVote vote = new LinuxRefreshVote(asks::add, new LinuxRefreshVote.Clock() {
        @Override public long nowMs() { return now; }
        @Override public void postDelayed(@NonNull Runnable r, long delayMs) { pending = r; pendingAt = now + delayMs; }
        @Override public void cancel(@NonNull Runnable r) { if (pending == r) pending = null; }
    });

    private void advance(long ms) {
        long until = now + ms;
        while (pending != null && pendingAt <= until) {
            now = pendingAt;
            Runnable r = pending;
            pending = null;
            r.run();
        }
        now = until;
    }

    @Test
    public void framesAskOnceAndTheAskEndsAfterTheyStop() {
        for (int i = 0; i < 30; i++) {
            vote.onFrame();
            advance(11);
        }
        assertEquals(List.of(true), asks);
        advance(LinuxRefreshVote.IDLE_MS);
        assertEquals(List.of(true, false), asks);
        advance(5000);
        assertEquals("nothing runs at rest", null, pending);
    }

    private void animate() {
        vote.onFrame();
        advance(8);
        vote.onFrame();
    }

    @Test
    public void isolatedFramesDoNotAsk() {
        for (int i = 0; i < 10; i++) {
            vote.onFrame();
            advance(500);
        }
        assertEquals(List.of(), asks);
        assertEquals("nothing runs for a blinking cursor", null, pending);
    }

    @Test
    public void aShortPauseKeepsTheAsk() {
        animate();
        advance(LinuxRefreshVote.IDLE_MS - 100);
        vote.onFrame();
        advance(LinuxRefreshVote.IDLE_MS - 1);
        assertEquals(List.of(true), asks);
        advance(1);
        assertEquals(List.of(true, false), asks);
    }

    @Test
    public void stopEndsTheAskAtOnce() {
        animate();
        vote.stop();
        assertEquals(List.of(true, false), asks);
        assertEquals(null, pending);
        vote.stop();
        assertEquals(2, asks.size());
    }
}
