package com.termux.app.assistant.face;

/**
 * The seven start poses (the generator's {@code REST}) and the loop periods ({@code PERIOD}).
 * Energy, mood and attention follow REPORT.md's table. Pleased is two upturned arcs with cheeks;
 * see {@link FaceRaster}.
 */
public final class FacePoses {
    private FacePoses() {
    }

    /** Loop length in seconds for the states that loop, else 0. */
    public static double period(FaceState s) {
        switch (s) {
            case LISTENING: return 3.6;
            case THINKING: return 4.2;
            case ANSWERING: return 2.8;
            case ASLEEP: return 4.8;
            default: return 0;
        }
    }

    /** Fills {@code out} with the state's rest pose at the given grid width. */
    public static void fill(FaceState s, int width, FaceParams out) {
        out.reset();
        out.width = width;
        switch (s) {
            case READY:
                break;
            case LISTENING:
                out.energy = .9; out.mood = .2; out.meter = 1;
                break;
            case THINKING:
                out.energy = .75; out.mood = .15; out.gazeX = 1; out.gazeY = -1;
                out.followX = 1; out.followY = -1; out.mouthWidth = 2.2; out.mouthX = 9; out.spark = 1;
                break;
            case ANSWERING:
                out.energy = .85; out.mood = .5; out.voice = 1; out.jaw = 1;
                break;
            case PLEASED:
                out.mood = 1; out.happy = 1; out.cheek = 1;
                break;
            case UNSURE:
                out.energy = .7; out.mood = -.15; out.gazeX = -1; out.followX = -1;
                out.brow = 1; out.skew = .9; out.mouthWidth = 3.2;
                break;
            case ASLEEP:
                out.energy = 0; out.mood = 0; out.mouthWidth = 1.2; out.sleep = 1;
                break;
        }
    }
}
