package com.termux.app.sound;

import androidx.annotation.NonNull;

/**
 * When a PulseAudio the user has just installed may be started. Its file lands in the prefix well
 * before the package manager has put down the libraries it needs, and a server started then only
 * fails. So its appearance begins a bounded run of looks, and the server starts at the first one
 * that finds it able to run. One thread only, the host's.
 */
final class ServerArrival {

    interface Host {
        /** Whether the installed server runs at all, its libraries included. */
        boolean ready();

        /** Runs {@code task} on the host's thread after {@code delayMs}. */
        void later(long delayMs, @NonNull Runnable task);

        /** Start the server, able to run or not: the looks are over. */
        void arrived();
    }

    /** The wait before the first look: PulseAudio alone, its libraries already there. */
    private static final long FIRST_LOOK_MS = 1_000;
    /**
     * Between looks. Short, since a sound played after the install and before the next look
     * brings up the stock server, which the launcher's then cuts off.
     */
    private static final long LOOK_EVERY_MS = 5_000;
    /** Ten minutes of looks: a desktop's packages take minutes to unpack on a slow phone. */
    private static final int LOOKS = 120;

    @NonNull private final Host host;
    private boolean looking;
    /** Tells a look put off before {@link #cancel} from one of a later run. */
    private int run;

    ServerArrival(@NonNull Host host) {
        this.host = host;
    }

    /** The server's file is there. A no-op while a run of looks is on. */
    void appeared() {
        if (looking) return;
        looking = true;
        lookLater(++run, 1);
    }

    /** The server was started some other way, or is not wanted. */
    void cancel() {
        looking = false;
    }

    private void lookLater(int ofRun, int look) {
        host.later(look == 1 ? FIRST_LOOK_MS : LOOK_EVERY_MS, () -> {
            if (!looking || ofRun != run) return;
            // After the last look it is started as it is, so a broken install is reported as a
            // server that kept stopping and not as nothing at all.
            if (!host.ready() && look < LOOKS) {
                lookLater(ofRun, look + 1);
                return;
            }
            looking = false;
            host.arrived();
        });
    }
}
