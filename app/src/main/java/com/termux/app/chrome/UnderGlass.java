package com.termux.app.chrome;

import android.view.View;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/**
 * Whether a sheet of glass (Overview, the palette, a card) stands over the page. Glass draws what
 * is behind it again on every frame it moves, so what is dear to draw there and stands still, a
 * pane's screen effect, holds its finished picture until the last sheet is gone. Main thread.
 */
public final class UnderGlass {

    private static final Set<Object> OVER = Collections.newSetFromMap(new IdentityHashMap<>());
    private static final List<Runnable> WAITING = new ArrayList<>();

    private UnderGlass() {}

    /** {@code glass} stands over the page until {@link #gone}. */
    public static void over(@NonNull Object glass) {
        OVER.add(glass);
    }

    public static void gone(@NonNull Object glass) {
        if (!OVER.remove(glass) || !OVER.isEmpty() || WAITING.isEmpty()) return;
        List<Runnable> waiting = new ArrayList<>(WAITING);
        WAITING.clear();
        for (Runnable each : waiting) each.run();
    }

    /** {@code glass} stands over the page for as long as it is in a window. */
    public static void whileAttached(@NonNull View glass) {
        if (glass.isAttachedToWindow()) over(glass);
        glass.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(@NonNull View v) {
                over(v);
            }

            @Override public void onViewDetachedFromWindow(@NonNull View v) {
                gone(v);
            }
        });
    }

    public static boolean any() {
        return !OVER.isEmpty();
    }

    /** Runs {@code then} once, when the last sheet is gone. */
    public static void whenClear(@NonNull Runnable then) {
        WAITING.add(then);
    }
}
