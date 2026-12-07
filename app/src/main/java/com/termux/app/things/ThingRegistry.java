package com.termux.app.things;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The providers edit mode asks about things: which thing a finger is on, where a thing is, its
 * path for the bar and everything for the list. Pure (providers answer from what they hold).
 */
public final class ThingRegistry {

    /** What a first press landed on: a handle of a selected thing, or a thing. */
    public static final class Hit {
        @NonNull public final ThingProvider provider;
        @NonNull public final Thing thing;
        /** The handle under the finger, or null when the press is on the thing itself. */
        @Nullable public final ThingProvider.Handle handle;

        public Hit(@NonNull ThingProvider provider, @NonNull Thing thing, @Nullable ThingProvider.Handle handle) {
            this.provider = provider;
            this.thing = thing;
            this.handle = handle;
        }
    }

    /** How deep a path goes before it is cut: a parent loop in a provider never hangs the bar. */
    static final int MAX_DEPTH = 8;

    @NonNull private final ArrayList<ThingProvider> mProviders = new ArrayList<>();

    /** Adds {@code provider}; the same one twice is kept once. */
    public void register(@NonNull ThingProvider provider) {
        if (!mProviders.contains(provider)) mProviders.add(provider);
    }

    public void unregister(@NonNull ThingProvider provider) {
        mProviders.remove(provider);
    }

    @NonNull
    public List<ThingProvider> providers() {
        return new ArrayList<>(mProviders);
    }

    /**
     * What a first press at ({@code x}, {@code y}) lands on: a handle of a selected thing first,
     * else the smallest thing any provider answers (by its box on screen; a thing with no box loses
     * to one with a box). Null when no provider answers: the touch is not edit mode's.
     */
    @Nullable
    public Hit hitTest(float x, float y, @NonNull Selection selection) {
        for (ThingProvider provider : mProviders) {
            ThingProvider.Handle handle = provider.handleAt(x, y, selection);
            if (handle == null) continue;
            Thing owner = provider.find(handle.thingId);
            if (owner != null) return new Hit(provider, owner, handle);
        }
        Hit best = null;
        long bestArea = Long.MAX_VALUE;
        for (ThingProvider provider : mProviders) {
            Thing thing = provider.hitTest(x, y);
            if (thing == null) continue;
            Thing.Box box = thing.onScreen();
            long area = box == null ? Long.MAX_VALUE : box.area();
            if (best == null || area < bestArea) {
                best = new Hit(provider, thing, null);
                bestArea = area;
            }
        }
        return best;
    }

    /** The thing {@code id}, or null when no provider has it. */
    @Nullable
    public Thing find(@Nullable String id) {
        if (id == null) return null;
        for (ThingProvider provider : mProviders) {
            Thing thing = provider.find(id);
            if (thing != null) return thing;
        }
        return null;
    }

    /** The provider that has thing {@code id}, or null. */
    @Nullable
    public ThingProvider providerOf(@Nullable String id) {
        if (id == null) return null;
        for (ThingProvider provider : mProviders) {
            if (provider.find(id) != null) return provider;
        }
        return null;
    }

    /**
     * {@code id}'s path from the top down to it ({@code Home › Clock}); a parent no provider has
     * ends the path there. Empty when {@code id} is unknown.
     */
    @NonNull
    public List<Thing> path(@Nullable String id) {
        ArrayList<Thing> path = new ArrayList<>();
        Thing at = find(id);
        while (at != null && path.size() < MAX_DEPTH) {
            path.add(0, at);
            if (at.parentId == null || at.parentId.equals(at.id)) break;
            at = find(at.parentId);
        }
        return path;
    }

    /** Every thing every provider has, in provider order. */
    @NonNull
    public List<Thing> all() {
        ArrayList<Thing> all = new ArrayList<>();
        for (ThingProvider provider : mProviders) provider.things(all);
        return all;
    }
}
