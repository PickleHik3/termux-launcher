package com.termux.app.chrome;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.WeakHashMap;
import java.util.function.Supplier;

/**
 * One bend program per surface, kept across its dresses: a new one compiles a RuntimeShader
 * (about 10 ms of the main thread on pong, {@link SharedFrameReuse}), and a policy event dresses
 * every Live glass again inside one frame. A surface dressed again at the same density gets the
 * program it had; one let go of is forgotten with its view (weakly held). The pictures that share
 * it are the same surface's, one replacing the other, so the uniforms each sets are the ones it
 * draws with. Main thread only.
 *
 * @param <P> the program; a type parameter so a test can count what is made
 */
final class KeptPrograms<P> {

    private static final class Held<P> {
        final float density;
        @Nullable final P program;

        Held(float density, @Nullable P program) {
            this.density = density;
            this.program = program;
        }
    }

    @NonNull private final WeakHashMap<Object, Held<P>> mHeld = new WeakHashMap<>();

    /**
     * The program {@code surface} holds at {@code density}, made by {@code make} the first time and
     * whenever the density moved. A program that could not be made (null) is remembered too, so a
     * phone that runs none is not asked again on every dress.
     */
    @Nullable
    P programFor(@NonNull Object surface, float density, @NonNull Supplier<P> make) {
        Held<P> held = mHeld.get(surface);
        if (held != null && held.density == density) return held.program;
        P program = make.get();
        mHeld.put(surface, new Held<>(density, program));
        return program;
    }
}
