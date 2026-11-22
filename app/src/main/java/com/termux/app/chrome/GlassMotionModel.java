package com.termux.app.chrome;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.terminal.DebugChoice;
import com.termux.terminal.DebugSwitch;

/**
 * Experiment: how a moving glass slab answers its motion, picked by {@code debug.tl.glass_motion}
 * so the three can be compared on a phone without a rebuild. Unset is {@link #SPRING}, the look
 * the launcher has shipped.
 *
 * <ul>
 * <li>{@link #SPRING} ({@code spring}): the bend trails the slab on {@link GlassMotionLight}'s
 * spring and rocks back on a stop; the key light is fixed to the slab.</li>
 * <li>{@link #RIGID} ({@code rigid}): no lag at all, the bend is the slab's own; the key light
 * stands in the room ({@link #roomKeyLight}), so the rim's gathered light slides round the
 * outline as the slab crosses the screen.</li>
 * <li>{@link #SETTLE} ({@code settle}): {@code rigid}, with a small stiff spring that a moving
 * slab keeps within a few dp and that shows mostly as a short settle when it stops.</li>
 * </ul>
 *
 * <p>Pure apart from {@link #current}, which reads the property at most once per
 * {@link DebugSwitch#REREAD_MS} and otherwise is a field read.</p>
 */
public enum GlassMotionModel {

    SPRING(GlassMotionLight.LAG_HZ, GlassMotionLight.DAMPING, GlassMotionLight.LAG_MAX_DP,
        GlassMotionLight.LAG_REST_DP, false),
    RIGID(0f, 0f, 0f, 0f, true),
    SETTLE(8f, 0.8f, 4f, 0.25f, true);

    /** The system property that picks the model: {@code spring}, {@code rigid} or {@code settle}. */
    public static final String PROP = "debug.tl.glass_motion";

    /**
     * How far the room's key light stands from the middle of the window, dp, in the plane of the
     * glass, along {@link GlassRefraction#KEY_LIGHT_X}, {@link GlassRefraction#KEY_LIGHT_Y} (up and
     * to the left): a slab centred in the window sees exactly the shipped key light, one a page
     * width further right sees it from higher up.
     */
    static final float ROOM_LIGHT_DP = 480f;

    private static final DebugChoice CHOICE =
        new DebugChoice(PROP, "spring", DebugSwitch.SYSTEM_PROPERTIES);

    /** The lag spring's natural frequency, Hz; 0 with no spring. */
    public final float hz;
    /** The lag spring's damping ratio, under 1. */
    public final float damping;
    /** The most the bend may lag, dp; 0 with no spring. */
    public final float maxLagDp;
    /** Lag under this, dp, slow enough, is none. */
    public final float restDp;
    /** Whether the key light stands in the room ({@link #roomKeyLight}) rather than on the slab. */
    public final boolean roomLight;

    GlassMotionModel(float hz, float damping, float maxLagDp, float restDp, boolean roomLight) {
        this.hz = hz;
        this.damping = damping;
        this.maxLagDp = maxLagDp;
        this.restDp = restDp;
        this.roomLight = roomLight;
    }

    /** Whether the bend lags at all. */
    public boolean hasSpring() {
        return hz > 0f && maxLagDp > 0f;
    }

    /** The model a property value names; anything else is {@link #SPRING}. */
    @NonNull
    public static GlassMotionModel parse(@Nullable String value) {
        if ("rigid".equals(value)) return RIGID;
        if ("settle".equals(value)) return SETTLE;
        return SPRING;
    }

    /** The model {@code debug.tl.glass_motion} picks now. */
    @NonNull
    public static GlassMotionModel current(long nowMs) {
        return parse(CHOICE.get(nowMs));
    }

    /**
     * The key light a slab centred at {@code (cxPx, cyPx)} in a {@code windowWPx} x
     * {@code windowHPx} window sees from a light standing in the room ({@link #ROOM_LIGHT_DP} from
     * the window's middle, up and to the left), as a unit vector in the slab's px axes, into
     * {@code out}. The shipped key light (to float precision) at the window's middle; it turns as the slab
     * moves, so the highlight it gathers slides round the rim while the slab itself stays rigid.
     */
    public static void roomKeyLight(float cxPx, float cyPx, float windowWPx, float windowHPx,
                                    float density, @NonNull float[] out) {
        float reach = ROOM_LIGHT_DP * Math.max(density, 1e-3f);
        float dx = windowWPx * 0.5f + GlassRefraction.KEY_LIGHT_X * reach - cxPx;
        float dy = windowHPx * 0.5f + GlassRefraction.KEY_LIGHT_Y * reach - cyPx;
        float length = (float) Math.hypot(dx, dy);
        if (!(length > 1e-3f)) {
            out[0] = GlassRefraction.KEY_LIGHT_X;
            out[1] = GlassRefraction.KEY_LIGHT_Y;
            return;
        }
        out[0] = dx / length;
        out[1] = dy / length;
    }
}
