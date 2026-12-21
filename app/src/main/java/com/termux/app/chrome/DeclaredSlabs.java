package com.termux.app.chrome;

import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.glass.GlassEntry;
import com.termux.app.glass.GlassKind;
import com.termux.app.glass.GlassSeat;
import com.termux.app.glass.GlassHandle;
import com.termux.app.glass.GlassService;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The slabs of one page kind that wear Live glass, declared to the glass service through that
 * page. A slab asks for its picture with {@link #wear} and gives it back with {@link #drop}; each
 * change asks the page registry to declare again, so the service's set follows the slabs.
 */
public final class DeclaredSlabs {
    /** One slab's place in the service and the redress the service calls. */
    private static final class Surface {
        @NonNull final GlassHandle place;
        @NonNull final GlassSeat seat;
        @Nullable final GlassService.Redress redress;
        /** The blur it last asked for, in px: how far past its edges it reads what is beneath. */
        float blurPx;
        Surface(@NonNull GlassHandle place, @NonNull GlassSeat seat,
                @Nullable GlassService.Redress redress) {
            this.place = place;
            this.seat = seat;
            this.redress = redress;
        }
    }

    /** One slab that wears glass, for its owner's routes. */
    public interface Slab {
        void accept(@NonNull View slab, @NonNull GlassHandle place, @NonNull GlassSeat seat, int blurPx);
    }

    @NonNull private final GlassService mGlass;
    @NonNull private final Runnable mRedeclare;
    @NonNull private final Map<View, Surface> mSurfaces = new LinkedHashMap<>();

    /** {@code redeclare} makes the page registry declare every page's glass again. */
    public DeclaredSlabs(@NonNull GlassService glass, @NonNull Runnable redeclare) {
        mGlass = glass;
        mRedeclare = redeclare;
    }

    /**
     * {@code slab}'s live picture at {@code blurDp}, sitting at {@code seat} (a widget's or a
     * Float's); null while the glass service grants another kind. {@code redress} runs when that
     * kind moves; a slab already worn keeps its first seat and redress.
     */
    @Nullable
    public LivePicture wear(@NonNull GlassSeat seat, @NonNull View slab, int blurDp,
                            @Nullable Runnable redress) {
        Surface surface = mSurfaces.get(slab);
        if (surface == null) {
            surface = new Surface(mGlass.join(slab, seat), seat, redress == null ? null : k -> redress.run());
            mSurfaces.put(slab, surface);
            // Only a new slab changes what the page declares; a repeat wear only asks for the picture.
            mRedeclare.run();
        }
        surface.blurPx = blurDp * slab.getResources().getDisplayMetrics().density;
        return surface.place.livePicture(surface.blurPx, LivePicture.class);
    }

    /** The slab gave its glass back: the next declaration leaves it out and the service lets go. */
    public void drop(@NonNull View slab) {
        if (mSurfaces.remove(slab) != null) mRedeclare.run();
    }

    /** Every slab that wears glass, with its place, in the order they were first worn. */
    public void each(@NonNull java.util.function.BiConsumer<View, GlassHandle> out) {
        for (Map.Entry<View, Surface> held : mSurfaces.entrySet()) out.accept(held.getKey(), held.getValue().place);
    }

    /** Every slab that wears glass, with its place, seat and blur, in the order they were first worn. */
    public void each(@NonNull Slab out) {
        for (Map.Entry<View, Surface> held : mSurfaces.entrySet()) {
            Surface surface = held.getValue();
            out.accept(held.getKey(), surface.place, surface.seat, Math.round(surface.blurPx));
        }
    }

    /** Adds one Live entry per slab that wears glass, at the place the service gave it. */
    public void declare(@NonNull List<GlassEntry> out) {
        for (Surface surface : mSurfaces.values()) out.add(surface.place.entry(GlassKind.LIVE, surface.redress));
    }
}
