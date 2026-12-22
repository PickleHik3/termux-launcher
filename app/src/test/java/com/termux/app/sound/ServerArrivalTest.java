package com.termux.app.sound;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;

import org.junit.Test;

import java.util.ArrayDeque;

public class ServerArrivalTest {

    private static final class Host implements ServerArrival.Host {
        final ArrayDeque<Runnable> tasks = new ArrayDeque<>();
        boolean ready;
        int started;

        @Override public boolean ready() {
            return ready;
        }

        @Override public void later(long delayMs, @NonNull Runnable task) {
            tasks.add(task);
        }

        @Override public void arrived() {
            started++;
        }

        void runNext() {
            tasks.remove().run();
        }
    }

    private final Host host = new Host();
    private final ServerArrival arrival = new ServerArrival(host);

    @Test
    public void aHalfInstalledServerIsStartedOnceItsLibrariesAreThere() {
        arrival.appeared();
        arrival.appeared(); // the package manager touches the file more than once
        host.runNext();
        host.runNext();
        assertEquals(0, host.started);
        host.ready = true;
        host.runNext();
        assertEquals(1, host.started);
        assertTrue(host.tasks.isEmpty());
    }

    @Test
    public void aServerThatNeverRunsIsStartedInTheEndSoItsFailureShows() {
        arrival.appeared();
        for (int i = 0; i < 10_000 && !host.tasks.isEmpty(); i++) host.runNext();
        assertTrue(host.tasks.isEmpty());
        assertEquals(1, host.started);
    }

    @Test
    public void aCancelledRunStartsNothingEvenBesideANewOne() {
        host.ready = true;
        arrival.appeared();
        arrival.cancel();
        arrival.appeared();
        host.runNext();
        assertEquals(0, host.started);
        host.runNext();
        assertEquals(1, host.started);
    }

    @Test
    public void onlyAVersionSaysTheServerRuns() {
        assertTrue(SoundFiles.saysVersion("pulseaudio 17.0\n"));
        assertTrue(SoundFiles.saysVersion("WARNING: linker: x\npulseaudio 17.0-dirty"));
        assertFalse(SoundFiles.saysVersion("CANNOT LINK EXECUTABLE \"pulseaudio\": library \"libsndfile.so\" not found"));
        assertFalse(SoundFiles.saysVersion(null));
    }
}
