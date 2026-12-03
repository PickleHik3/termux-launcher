package com.termux.app.assistant.face;

import static com.termux.app.assistant.face.FaceMorph.clamp;
import static com.termux.app.assistant.face.FaceMorph.ease;
import static com.termux.app.assistant.face.FaceMorph.window;

/**
 * What the face does over time: the looping states, the gestures and the timed moves between
 * poses (the generator's {@code state_at}, {@code utterance}, {@code gaze}, {@code blink},
 * {@code make_beats} and {@code timeline}). Each method fills a caller-owned {@link FaceParams}
 * for a time in seconds. An instance holds two scratch parameter sets for the moves that blend, so
 * keep one per director and do not share it between threads.
 *
 * <p>The phrase scores (seed 47017 and the seeds derived from it) were produced once by the
 * generator's {@code random.Random}; the numbers are baked in below so Java needs no Mersenne
 * Twister. Loops are periodic: any t, including negative, is wrapped.
 */
public final class FaceTimeline {
    public static final int FPS = 60;
    private static final double TAU = 2 * Math.PI;

    /** Cyclic phrase score rows: start, length, stress, focus. */
    private static final double[][] BEATS_LISTENING = {
        {0.035, 0.2514172043879388, 0.5887012413917112, -0.3810454666298435},
        {0.28641720438793883, 0.212378211683159, 0.784841533973737, -0.973301194342052},
        {0.49879541607109784, 0.23797822121898887, 0.8224178784856876, 0.8351714477092922},
        {0.7367736372900867, 0.21633032517671014, 0.7412076958985426, -0.26036612965112105},
        {0.9531039624667969, 0.2343946710278885, 0.3716363663694251, 0.5698353207141937},
        {1.1874986334946853, 0.2529917666910922, 0.2339345790458029, 0.7428175985117567},
        {1.4404904001857775, 0.3246594288091987, 0.3735685475174163, -0.49895220012456076},
        {1.765149828994976, 0.300350122929714, 0.6500875553171209, 0.3371858786250268},
        {2.06549995192469, 0.24172865368405466, 0.7327600994639525, -0.03358179633760816},
        {2.3072286056087448, 0.2655342412623088, 0.8909413896906413, 0.5096964572981986},
        {2.5727628468710537, 0.29768677147426253, 0.7236584126651285, -0.40475338740789946},
        {2.870449618345316, 0.21390832569701645, 0.39883058572580915, 0.05099113111199327},
        {3.0843579440423325, 0.2626476931509594, 0.3340500498281199, -0.024337537053389147},
        {3.347005637193292, 0.28799436280670754, 0.3156185060201885, -0.5978948379652438},
    };
    private static final double[][] BEATS_ANSWERING = {
        {0.035, 0.19155252019814611, 0.7369634177808921, -0.4019705578430304},
        {0.22655252019814612, 0.2607324566907601, 0.8522166476424892, -0.6392651329681047},
        {0.48728497688890626, 0.24793499015074888, 0.8924189089543647, -0.41089864291684375},
        {0.7352199670396551, 0.24234374141103296, 0.40946645642871793, -0.4402921918389797},
        {0.9775637084506881, 0.2705531325983902, 0.29752764679419474, -0.27381877229425133},
        {1.2481168410490784, 0.19692972277243634, 0.41451371720954555, -0.32838544525543867},
        {1.4450465638215146, 0.1763102612539864, 0.5459367448709413, -0.7544624899019501},
        {1.621356825075501, 0.25148549799371495, 0.8480835625420022, 0.5883144099867594},
        {1.872842323069216, 0.2687786643121698, 0.8812954750739318, -0.25200963999036263},
        {2.1416209873813856, 0.2523428817517318, 0.44347482509334296, -0.26592197059671197},
        {2.3939638691331173, 0.22946844967744284, 0.33775604132762393, 0.5347366219910363},
        {2.6234323188105604, 0.2115676811894393, 0.43652542197073374, -0.09628814686927356},
    };
    /** Phase offsets for the drifts, the breath, the spark and its twinkle. */
    static final double[] PHASE = {
        3.8900535124331435, 2.1780908911196044, 4.4852138286352385, 0.44002360245177075,
        0.1141148738641862, 6.25198599427514, 2.289995803459632, 0.25993350459224607,
    };
    private static final double[] NOMINAL_BARS = {1, 3, 2, 5, 3, 4, 1};

    private final FaceParams restScratch = new FaceParams();
    private final FaceParams peakScratch = new FaceParams();
    private final double[] pair = new double[2];

    static double mod(double x, double m) {
        double r = x % m;
        return r < 0 ? r + m : r;
    }

    private static double pulse(double age, double attack, double release) {
        if (age < attack) return ease(age / attack);
        return 1 - ease((age - attack) / release);
    }

    /** Fills the answering jaw into {@code out.jaw} or the listening meter into {@code out.bars}. */
    private static void utterance(FaceState state, double t, FaceParams out) {
        double period = FacePoses.period(state);
        t += state == FaceState.ANSWERING ? .13 : .17;
        if (state == FaceState.ANSWERING) {
            double jaw = .07;
            for (double[] beat : BEATS_ANSWERING) {
                double age = mod(t - beat[0], period);
                jaw += (.28 + .91 * beat[2]) * pulse(age, .27 * beat[1], .72 * beat[1]);
            }
            out.jaw = Math.min(1.16, jaw);
            return;
        }
        for (int i = 0; i < FaceParams.BAR_COUNT; i++) {
            double band = (i - 3) / 3.;
            double envelope = 0;
            for (double[] beat : BEATS_LISTENING) {
                double focus = beat[3];
                double age = mod(t - beat[0] - .013 * Math.abs(band - focus), period);
                double z = (band - focus) / .8;
                double weight = .42 + .74 * Math.exp(-z * z);
                envelope += beat[2] * weight * pulse(age, beat[1] * .18, beat[1] * 1.1);
            }
            out.bars[i] = .74 + (NOMINAL_BARS[i] - .50) * (.15 + 1.12 * envelope);
        }
    }

    private static double blink(double t, double onset, double duration, double delay) {
        double age = (t - onset - delay) / duration;
        return window(age, 0., .21) * (1 - window(age, .54, 1.));
    }

    /** Writes the state's gaze at loop time t into {@code pair}, around the rest gaze. */
    private void gaze(FaceState state, double t, double restX, double restY) {
        double period = FacePoses.period(state);
        double u = mod(t, period) / period;
        double start;
        double end;
        double amount;
        switch (state) {
            case LISTENING: start = .83; amount = .51; end = start + .38; break;
            case THINKING: start = 1.34; amount = -.65; end = start + .67; break;
            default: start = 1.45; amount = -.38; end = start + .38; break;
        }
        double glance = window(u * period, start, start + .052) - window(u * period, end, end + .060);
        double drift = .04 * Math.sin(TAU * 2 * u + PHASE[0]) + .018 * Math.sin(TAU * 5 * u + PHASE[1]);
        pair[0] = restX + amount * glance + drift;
        pair[1] = restY + .18 * glance + .038 * Math.sin(TAU * 3 * u + PHASE[2]);
    }

    /**
     * The looping state at time {@code t}; {@code epoch} is when the loop was at its frame zero
     * (a morph into the state passes the morph's length so the loop starts in phase).
     */
    public void stateAt(FaceState state, double t, double epoch, int width, FaceParams out) {
        FacePoses.fill(state, width, out);
        double period = FacePoses.period(state);
        if (period == 0) return;
        double local = mod(t - epoch, period);
        if (state == FaceState.ASLEEP) {
            out.sleepEpoch = epoch;
            return;
        }
        double restX = out.gazeX;
        double restY = out.gazeY;
        gaze(state, local, restX, restY);
        out.gazeX = pair[0];
        out.gazeY = pair[1];
        gaze(state, local - .047, restX, restY);
        out.followX = pair[0];
        out.followY = pair[1];
        out.energy += .019 * Math.sin(TAU * local / period + PHASE[3]);
        if (state == FaceState.THINKING) {
            out.sparkEpoch = epoch;
        } else {
            utterance(state, local, out);
        }
    }

    public void stateAt(FaceState state, double t, int width, FaceParams out) {
        stateAt(state, t, 0., width, out);
    }

    /** A gesture from the ready face, {@code t} seconds in. */
    public void gesture(FaceGesture gesture, double t, int width, FaceParams out) {
        stateAt(FaceState.READY, t, 0., width, out);
        switch (gesture) {
            case BLINK:
                out.lidL = blink(t, .024, .190, 0.);
                out.lidR = blink(t, .024, .190, .008);
                break;
            case DOUBLE_BLINK:
                out.lidL = blink(t, .024, .165, 0.) + .92 * blink(t, .271, .149, 0.);
                out.lidR = blink(t, .024, .165, .008) + .92 * blink(t, .271, .149, .8 * .008);
                break;
            case GLANCE:
                look(t);
                out.gazeX = pair[0];
                out.gazeY = pair[1];
                look(t - .047);
                out.followX = pair[0];
                out.followY = pair[1];
                break;
        }
    }

    private void look(double clock) {
        double hold = window(clock, .078, .130) - window(clock, .635, .695);
        pair[0] = hold * (1.33 + .047 * Math.sin(10 * clock));
        pair[1] = hold * (-.23 + .032 * Math.sin(13 * clock));
    }

    /**
     * A brief reaction from the ready face: lift into {@code PLEASED} or {@code UNSURE}, hold,
     * return. {@code duration} is 1.67 s for pleased and 1.85 s for unsure.
     */
    public void reaction(FaceState peakState, double t, double duration, int width, FaceParams out) {
        FaceParams ready = restScratch;
        FaceParams peak = peakScratch;
        stateAt(FaceState.READY, t, 0., width, ready);
        stateAt(peakState, t, 0., width, peak);
        if (t < .50) {
            FaceMorph.morph(ready, peak, t, .50, out);
            return;
        }
        double release = duration * .56;
        if (peakState == FaceState.UNSURE) {
            double s = Math.sin(Math.PI * clamp((t - .50) / (release - .50)));
            peak.brow = 1 - .074 * s * s;
        }
        if (t < release) {
            out.set(peak);
            return;
        }
        FaceMorph.morph(peak, ready, t - release, duration - release, out);
    }

    /**
     * A timed move from one looping state into another. The source loop runs from time 0, the
     * destination loop is at its frame zero when the move ends ({@code epoch = duration}).
     */
    public void change(FaceState from, FaceState to, double t, double duration, int width, FaceParams out) {
        FaceParams source = restScratch;
        FaceParams target = peakScratch;
        stateAt(from, t, 0., width, source);
        stateAt(to, t, duration, width, target);
        FaceMorph.morph(source, target, t, duration, out);
    }
}
