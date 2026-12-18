package com.termux.app.look;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.HashSet;
import java.util.Set;

/**
 * The wallpaper blur levels the glass can ask for under the worn Look, shown or not: what the
 * wallpaper blur cache keeps when it lets go of the levels a Look the person tried and left still
 * held ({@code WallpaperBlurCache#releaseUnwanted}).
 *
 * <p>Every surface's Blur as {@link TrmxGlass} resolves it (the bars, the keyboard, the windows,
 * the sheets and the Home widgets), a Float's, the drawer's and edit mode's floored Blur, and the
 * Look's own; the surfaces still read outside the Trmx store hand theirs in. Level 0, the
 * wallpaper itself, is always wanted. A level missing here is only baked again when it is next
 * asked for, so the set errs toward keeping. Pure.</p>
 */
public final class GlassRadii {

    private GlassRadii() {}

    /**
     * The levels wanted under {@code look} (null: no Trmx Look worn) and the {@code extra} levels
     * the caller's other surfaces wear; negative values are ignored.
     */
    @NonNull
    public static Set<Integer> wanted(@Nullable TrmxLookStore look, @NonNull int... extra) {
        Set<Integer> out = new HashSet<>();
        out.add(0);
        if (look != null) {
            for (TrmxSurface surface : TrmxSurface.values())
                for (TrmxGlass.Stand stand : TrmxGlass.Stand.values())
                    out.add(TrmxGlass.resolve(surface, stand, look).blurDp);
            out.add(TrmxGlass.resolveFloored(look).blurDp);
            out.add(TrmxGlass.resolveEditor(look).blurDp);
            out.add(TrmxGlass.global(look).blurDp);
        }
        for (int level : extra) if (level >= 0) out.add(level);
        return out;
    }
}
