package com.termux.app.settings;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.look.StoredTrmxLookStore;
import com.termux.app.look.TrmxLookIds;
import com.termux.app.look.TrmxLookStore;
import com.termux.app.look.TrmxLooks;
import com.termux.app.look.TrmxProperty;
import com.termux.app.look.TrmxSurface;
import com.termux.shared.termux.settings.preferences.GlassMaterial;
import com.termux.shared.termux.settings.registry.SettingAdapter;
import com.termux.shared.termux.settings.registry.SettingDeclaration;
import com.termux.shared.termux.settings.registry.SettingRefresh;
import com.termux.shared.termux.settings.registry.SettingsRegistry;

import java.util.ArrayList;
import java.util.List;

/**
 * Trmx's look model as registry ids (ADR 0041), over {@link TrmxLookStore}: {@code look} (the
 * Look), {@code look.corners}, {@code look.tint}, {@code look.film_grain} (which can {@code follow}
 * Blur), {@code look.edge_width}, {@code look.custom.<property>}, {@code look.custom.tint} and the
 * own value of each surface that may hold one ({@code look.control-bar.opacity}, {@code
 * look.keyboard.blur}, {@code look.windows.*}), which can {@code follow} Global. A write lands in the store, whose
 * listeners the screen and an edit mode session already watch, so it shows at once and an open
 * session sees it as written from outside; the edge width is kept outside it and asks for the redraw.
 *
 * <p>It stands in front of the older look grid's adapter ({@link LookSettingsAdapter}), whose
 * {@code look.corners} and {@code look.tint} these ids shadow.
 */
public final class TrmxLookSettingsAdapter implements SettingAdapter {

    @NonNull private final TrmxLookStore mStore;
    @NonNull private final Runnable mRedress;

    /** @param redress draws the surfaces again, for the one value kept where no look store watches */
    public TrmxLookSettingsAdapter(@NonNull TrmxLookStore store, @NonNull Runnable redress) {
        mStore = store;
        mRedress = redress;
    }

    /** Whether {@code id} is one this adapter answers for (a shape check, no I/O). */
    public static boolean claims(@NonNull String id) {
        return TrmxLookIds.LOOK.equals(id) || TrmxLookIds.CORNERS.equals(id)
            || TrmxLookIds.TINT.equals(id) || TrmxLookIds.CUSTOM_TINT.equals(id)
            || TrmxLookIds.FILM_GRAIN.equals(id) || TrmxLookIds.EDGE_WIDTH.equals(id)
            || TrmxLookIds.parseCustom(id) != null
            || TrmxLookIds.parseOwn(id) != null;
    }

    @Nullable
    @Override
    public SettingDeclaration declaration(@NonNull String id) {
        if (!claims(id)) return null;
        if (TrmxLookIds.LOOK.equals(id)) {
            List<String> looks = mStore.lookIds();
            String first = looks.contains(TrmxLooks.FROSTED) ? TrmxLooks.FROSTED : looks.get(0);
            return SettingDeclaration.choice(id, SettingDeclaration.Store.APP_PREFERENCES, id, looks,
                looks, first, false, SettingRefresh.LISTENER).described("Look",
                "The Look every surface wears unless it holds its own value. Wearing one clears the own values.")
                // The Assistant's Undo writes one id back, not the own values this clears.
                .notOffered();
        }
        if (TrmxLookIds.CORNERS.equals(id)) {
            return SettingDeclaration.integer(id, SettingDeclaration.Store.APP_PREFERENCES, id, 0,
                StoredTrmxLookStore.MAX_CORNER_DP, SettingDeclaration.visibleStep(0, StoredTrmxLookStore.MAX_CORNER_DP),
                StoredTrmxLookStore.DEFAULT_CORNER_DP,
                SettingRefresh.LISTENER).described("Corners",
                "How round every surface's corners are, in dp.");
        }
        if (TrmxLookIds.TINT.equals(id)) {
            return SettingDeclaration.choice(id, SettingDeclaration.Store.APP_PREFERENCES, id,
                TrmxLookStore.TINTS, TrmxLookStore.TINTS, TrmxLookStore.TINT_AUTO, false,
                SettingRefresh.LISTENER).described("Tint colour",
                "Which of the wallpaper's colours tints the glass, or none.");
        }
        if (TrmxLookIds.CUSTOM_TINT.equals(id)) {
            return SettingDeclaration.integer(id, SettingDeclaration.Store.APP_PREFERENCES, id, 0,
                TrmxLookStore.MAX_CUSTOM_TINT, SettingDeclaration.visibleStep(0, TrmxLookStore.MAX_CUSTOM_TINT), 0,
                SettingRefresh.LISTENER).described("Custom tint",
                "How much of the tint colour every surface mixes in while Custom is the Look, in percent.")
                .notOffered();
        }
        if (TrmxLookIds.FILM_GRAIN.equals(id)) {
            int last = com.termux.app.look.TrmxBlurStops.COUNT - 1;
            return SettingDeclaration.integer(id, SettingDeclaration.Store.APP_PREFERENCES, id, 0, last,
                SettingDeclaration.visibleStep(0, last), 0, SettingRefresh.LISTENER).described("Grain",
                "How much film grain sits on the glass, as one of Blur's stops; until you set it, it follows Blur.");
        }
        if (TrmxLookIds.EDGE_WIDTH.equals(id)) {
            return SettingDeclaration.integer(id, SettingDeclaration.Store.APP_PREFERENCES, id,
                GlassMaterial.EDGE_WIDTH_MIN, GlassMaterial.EDGE_WIDTH_MAX,
                SettingDeclaration.visibleStep(GlassMaterial.EDGE_WIDTH_MIN, GlassMaterial.EDGE_WIDTH_MAX),
                GlassMaterial.EDGE_WIDTH_DEFAULT, SettingRefresh.LISTENER).described("Edge width",
                "How wide the band at the glass's edge is that bends the wallpaper, in percent.");
        }
        TrmxProperty custom = TrmxLookIds.parseCustom(id);
        if (custom != null) {
            return range(id, custom).described("Custom " + custom.slug,
                "The " + custom.slug + " Custom gives every surface while it is the Look."
                    + stopsNote(custom)).notOffered();
        }
        TrmxLookStore.OwnValue own = TrmxLookIds.parseOwn(id);
        if (own == null) return null;
        String surface = own.surface == TrmxSurface.CONTROL_BAR ? "Dock"
            : own.surface == TrmxSurface.KEYBOARD ? "Keyboard" : "Workspace";
        return range(id, own.property).described(surface + " " + own.property.slug,
            "The " + surface.toLowerCase(java.util.Locale.ROOT) + "'s own " + own.property.slug
                + "; until you set one it follows the Look." + stopsNote(own.property));
    }

    /** Blur keeps the nearest of its eight stops (#498); a number between them is not kept. */
    @NonNull
    private static String stopsNote(@NonNull TrmxProperty property) {
        if (property != TrmxProperty.BLUR) return "";
        StringBuilder stops = new StringBuilder();
        for (int stop = 0; stop < com.termux.app.look.TrmxBlurStops.COUNT; stop++) {
            if (stop > 0) stops.append(", ");
            stops.append(com.termux.app.look.TrmxBlurStops.blurDpOf(stop));
        }
        return " It keeps the nearest of its eight stops: " + stops + ".";
    }

    @NonNull
    private SettingDeclaration range(@NonNull String id, @NonNull TrmxProperty property) {
        return SettingDeclaration.integer(id, SettingDeclaration.Store.APP_PREFERENCES, id,
            property.min, property.max, SettingDeclaration.visibleStep(property.min, property.max),
            property == TrmxProperty.OPACITY ? 60 : property.min, SettingRefresh.LISTENER);
    }

    /** Blur keeps only its stops: a step is the next stop, not a dp. */
    @Nullable
    @Override
    public String nextStep(@NonNull SettingDeclaration declaration, @NonNull String current, boolean up) {
        TrmxProperty custom = TrmxLookIds.parseCustom(declaration.id);
        TrmxLookStore.OwnValue own = custom == null ? TrmxLookIds.parseOwn(declaration.id) : null;
        TrmxProperty property = custom != null ? custom : own != null ? own.property : null;
        if (property != TrmxProperty.BLUR) return null;
        int dp;
        try {
            dp = Integer.parseInt(current.trim());
        } catch (NumberFormatException e) {
            return null;
        }
        int stop = com.termux.app.look.TrmxBlurStops.stopOf(dp) + (up ? 1 : -1);
        stop = Math.max(0, Math.min(com.termux.app.look.TrmxBlurStops.COUNT - 1, stop));
        return String.valueOf(com.termux.app.look.TrmxBlurStops.blurDpOf(stop));
    }

    @NonNull
    @Override
    public List<SettingDeclaration> declarations() {
        List<String> ids = new ArrayList<>();
        ids.add(TrmxLookIds.LOOK);
        ids.add(TrmxLookIds.CORNERS);
        ids.add(TrmxLookIds.TINT);
        ids.add(TrmxLookIds.FILM_GRAIN);
        ids.add(TrmxLookIds.EDGE_WIDTH);
        for (TrmxProperty property : TrmxProperty.values()) ids.add(TrmxLookIds.ofCustom(property));
        ids.add(TrmxLookIds.CUSTOM_TINT);
        for (TrmxSurface surface : TrmxSurface.values()) {
            if (!surface.acceptsOwn) continue;
            for (TrmxProperty property : TrmxProperty.values()) ids.add(TrmxLookIds.of(surface, property));
        }
        List<SettingDeclaration> all = new ArrayList<>();
        for (String id : ids) {
            SettingDeclaration declaration = declaration(id);
            if (declaration != null) all.add(declaration);
        }
        return all;
    }

    @NonNull
    @Override
    public String get(@NonNull SettingDeclaration declaration) {
        String id = declaration.id;
        if (TrmxLookIds.LOOK.equals(id)) return mStore.look();
        if (TrmxLookIds.CORNERS.equals(id)) return String.valueOf(mStore.cornerRadiusDp());
        if (TrmxLookIds.TINT.equals(id)) return mStore.tint();
        if (TrmxLookIds.CUSTOM_TINT.equals(id)) return String.valueOf(mStore.customTint());
        if (TrmxLookIds.FILM_GRAIN.equals(id)) return String.valueOf(mStore.grainStop());
        if (TrmxLookIds.EDGE_WIDTH.equals(id)) return String.valueOf(mStore.edgeWidth());
        TrmxProperty custom = TrmxLookIds.parseCustom(id);
        if (custom != null) return String.valueOf(mStore.customValue(custom));
        TrmxLookStore.OwnValue own = TrmxLookIds.parseOwn(id);
        return own == null ? "" : String.valueOf(mStore.value(own.surface, own.property));
    }

    /** A surface's own value, or the grain, is an override only while one is set; everything else always is. */
    @Override
    public boolean overrides(@NonNull SettingDeclaration declaration) {
        if (TrmxLookIds.FILM_GRAIN.equals(declaration.id)) return mStore.grainSet();
        TrmxLookStore.OwnValue own = TrmxLookIds.parseOwn(declaration.id);
        return own == null || mStore.holdsOwn(own.surface, own.property);
    }

    @Override
    public boolean canFollow(@NonNull SettingDeclaration declaration) {
        return TrmxLookIds.FILM_GRAIN.equals(declaration.id) || TrmxLookIds.parseOwn(declaration.id) != null;
    }

    @NonNull
    @Override
    public SettingsRegistry.Outcome follow(@NonNull SettingDeclaration declaration) {
        TrmxLookStore.OwnValue own = TrmxLookIds.parseOwn(declaration.id);
        boolean grain = TrmxLookIds.FILM_GRAIN.equals(declaration.id);
        if (own == null && !grain) {
            return new SettingsRegistry.Refusal(declaration.id + " has no Look to follow", null);
        }
        String old = get(declaration);
        if (grain) mStore.clearGrain();
        else mStore.followGlobal(own.surface, own.property);
        return new SettingsRegistry.Change(declaration, old, get(declaration));
    }

    /** {@code default} on an own value is following; the others go to their shipped value. */
    @NonNull
    @Override
    public SettingsRegistry.Outcome reset(@NonNull SettingDeclaration declaration) {
        return canFollow(declaration) ? follow(declaration)
            : set(declaration, declaration.defaultValue());
    }

    @Nullable
    @Override
    public SettingsRegistry.Refusal checkReset(@NonNull SettingDeclaration declaration) {
        return canFollow(declaration) ? null : check(declaration, declaration.defaultValue());
    }

    @Nullable
    @Override
    public SettingsRegistry.Refusal check(@NonNull SettingDeclaration declaration,
                                          @NonNull String value) {
        String text = value.trim();
        if (declaration.kind == SettingDeclaration.Kind.INTEGER) {
            int number;
            try {
                number = Integer.parseInt(text);
            } catch (NumberFormatException e) {
                return new SettingsRegistry.Refusal(declaration.id + " is " + declaration.allowed(),
                    declaration.allowed());
            }
            if (number < declaration.min || number > declaration.max) {
                return new SettingsRegistry.Refusal(declaration.id + " is " + declaration.allowed(),
                    declaration.allowed());
            }
            return null;
        }
        // Liquid's id from an older file reads as Clear, which wears what Liquid wore.
        if (TrmxLookIds.LOOK.equals(declaration.id) && TrmxLooks.RETIRED_LIQUID.equals(text)) return null;
        if (!declaration.choices.contains(text)) {
            return new SettingsRegistry.Refusal(declaration.id + " is " + declaration.allowed(),
                declaration.allowed());
        }
        return null;
    }

    @NonNull
    @Override
    public SettingsRegistry.Outcome set(@NonNull SettingDeclaration declaration,
                                        @NonNull String value) {
        SettingsRegistry.Refusal refusal = check(declaration, value);
        if (refusal != null) return refusal;
        String old = get(declaration);
        String text = value.trim();
        String id = declaration.id;
        if (TrmxLookIds.LOOK.equals(id)) {
            // Writing the Look is wearing it: the own values it clears go, as a pick in edit mode does.
            mStore.pick(TrmxLooks.RETIRED_LIQUID.equals(text) ? TrmxLooks.CLEAR : text, true);
        } else if (TrmxLookIds.CORNERS.equals(id)) {
            mStore.setCornerRadiusDp(Integer.parseInt(text));
        } else if (TrmxLookIds.TINT.equals(id)) {
            mStore.setTint(text);
        } else if (TrmxLookIds.CUSTOM_TINT.equals(id)) {
            mStore.setCustomTint(Integer.parseInt(text));
        } else if (TrmxLookIds.FILM_GRAIN.equals(id)) {
            mStore.setGrainStop(Integer.parseInt(text));
        } else if (TrmxLookIds.EDGE_WIDTH.equals(id)) {
            mStore.setEdgeWidth(Integer.parseInt(text));
            mRedress.run();
        } else {
            TrmxProperty custom = TrmxLookIds.parseCustom(id);
            if (custom != null) {
                mStore.setCustomValue(custom, Integer.parseInt(text));
            } else {
                TrmxLookStore.OwnValue own = TrmxLookIds.parseOwn(id);
                if (own == null) return SettingsRegistry.unknown(id);
                mStore.setOwn(own.surface, own.property, Integer.parseInt(text));
            }
        }
        return new SettingsRegistry.Change(declaration, old, get(declaration));
    }
}
