package com.termux.app.fragments.settings.termux;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.ai.TaiFeaturePlan;
import com.termux.ai.TaiFunction;
import com.termux.ai.TaiFunctionModels;
import com.termux.ai.TaiFunctionModels.ModelInfo;
import com.termux.ai.TaiModelSpec;
import com.termux.ai.TaiTierPolicy;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * What Settings › AI's rows and the Local model page's segments say, decided from the
 * policy, the resolver and each function's {@link TaiFeaturePlan} (tai-device-tiers spec §4.2): the
 * device header, where a function runs, how and why, "Used by" and the delete warning, the fit line and the
 * grouping of the catalogue. No Android types, so the wording rules are unit tested; the words
 * themselves come through {@link Labels}, which the fragment backs with string resources.
 */
final class TaiFunctionRows {
    private TaiFunctionRows() {}

    private static final long GIB = 1024L * 1024L * 1024L;
    private static final String VISION = "-vision";
    /** The features, in the order Settings › AI lists them. */
    static final List<TaiFunction> ROW_FUNCTIONS = Collections.unmodifiableList(Arrays.asList(
        TaiFunction.ASSISTANT, TaiFunction.VOICE_TYPING, TaiFunction.TIDY_DICTATION, TaiFunction.READ_ALOUD,
        TaiFunction.APP_CATEGORIES, TaiFunction.EMBEDDINGS));

    /** The sentences the rows are built from; the fragment maps each to a string resource. */
    enum Msg {
        /** "Automatic (%s)". */
        AUTOMATIC,
        /** "Automatic": the tier has no choice to name. */
        AUTOMATIC_BARE,
        RULES_ONLY, RAW_TEXT, OFF,
        /** "Not set · Add a model". */
        NOT_SET,
        /** "Online · %s". */
        REMOTE,
        GPU, CPU,
        /** Where a choice of a feature's "Runs on" list is: "Local", "Online". */
        LOCAL, ONLINE,
        /** Under "Raw text": "Your words go in as you said them". */
        RAW_TEXT_LINE,
        /** Under Automatic while nothing here can run the feature: "Needs a model", "Needs a voice". */
        NEEDS_MODEL, NEEDS_VOICE,
        /** "May close apps running in the background". */
        BACKGROUND_WARNING,
        FIT_FITS, FIT_ROOM, FIT_BIGGER,
        /** "Used by: %s". */
        USED_BY,
        /** "Turns on %s". */
        TURNS_ON,
        /** "If it can't load: %s". */
        CHAIN,
        /** "In use by %s. If you delete it:". */
        DELETE_IN_USE,
        /** "%1$s: %2$s". */
        DELETE_LINE,
        /** The feature load plan's line: "%1$s× faster". */
        PLAN_FASTER,
        /** Why the plan is what it is: "Your choice", "Measured on this phone", "Suggested for this phone", "Online · your service". */
        PLAN_REASON_PICK, PLAN_REASON_MEASURED, PLAN_REASON_DEFAULT, PLAN_REASON_REMOTE,
        /** The one-tap offer of a faster setup than the pick: "Use %1$s: %2$s× faster on this phone". */
        PLAN_OFFER
    }

    /** Words for the rows. {@code args} fill the {@code %s} slots of the message. */
    interface Labels {
        @NonNull String text(@NonNull Msg msg, @NonNull Object... args);

        /** "Assistant", "Dictation", .... */
        @NonNull String functionName(@NonNull TaiFunction function);

        /** The model's name as people read it; a {@code -vision} id and the file are the same name. */
        @NonNull String modelName(@NonNull String modelId);

        /** A model's own detail line when the tier's fit line does not describe it (the GPU speech model); null otherwise. */
        @Nullable
        default String modelDetail(@NonNull String modelId) {
            return null;
        }
    }

    // ---------------------------------------------------------------------------------- header

    /** "Tier 2 · 12 GB · Snapdragon 8+ Gen 1 · Android 16"; a part the phone does not know is left out. */
    @NonNull
    static String deviceLine(@NonNull String tier, @NonNull TaiTierPolicy.Env env, @Nullable String soc,
                             @Nullable String androidRelease) {
        List<String> parts = new ArrayList<>();
        parts.add(tier);
        if (env.ramClassBytes > 0L) parts.add(Math.round((double) env.ramClassBytes / GIB) + " GB");
        if (soc != null && !soc.trim().isEmpty()) parts.add(soc.trim());
        if (androidRelease != null && !androidRelease.trim().isEmpty()) parts.add("Android " + androidRelease.trim());
        return join(parts, " · ");
    }

    // ----------------------------------------------------------------------------- what a function uses

    /**
     * Each function's {@link TaiFeaturePlan} over a set of picks: the live plans in the fragment
     * ({@code TaiFeaturePlans::plan}), plans without evidence in tests.
     */
    interface Planner {
        @NonNull TaiFeaturePlan plan(@NonNull TaiFunction function, @NonNull TaiFunctionModels models);
    }

    /** Where a feature's answers come from, in one word at the end of its row. */
    enum RunsOn {
        LOCAL, ONLINE,
        /** No model, but the feature still does its part by rules. */
        RULES,
        OFF, NOT_SET
    }

    @NonNull
    static RunsOn runsOn(@NonNull TaiFeaturePlan plan) {
        if (plan.isRemote()) return RunsOn.ONLINE;
        if (plan.where == TaiFeaturePlan.Where.ON_DEVICE && plan.requestModel() != null) return RunsOn.LOCAL;
        switch (plan.without) {
            case RULES_ONLY: return RunsOn.RULES;
            case RAW_TEXT:
            case OFF: return RunsOn.OFF;
            default: return RunsOn.NOT_SET;
        }
    }

    /**
     * The word at the end of a feature's row on Settings › AI. {@link #OFF} is only ever a choice (the
     * user's, or a feature that stays off until asked for); a feature that is wanted and has nothing to
     * run on says what it needs.
     */
    enum State { ONLINE, LOCAL, ANDROID, RULES, RAW_TEXT, OFF, NEEDS_MODEL, NEEDS_VOICE }

    /**
     * @param switchedOff the feature's own switch is off
     * @param android     Android's speech service does it, with no model of the launcher's
     */
    @NonNull
    static State state(@NonNull TaiFunctionModels models, @NonNull TaiFeaturePlan plan, boolean switchedOff,
                       boolean android) {
        if (switchedOff) return State.OFF;
        if (android) return State.ANDROID;
        switch (runsOn(plan)) {
            case ONLINE: return State.ONLINE;
            case LOCAL: return State.LOCAL;
            case RULES: return State.RULES;
            default: break;
        }
        if (plan.without == TaiTierPolicy.WithoutModel.OFF) return State.OFF;
        // Tidy dictation without a model passes the text on as it was said, and dictation works. The row
        // says so in the words its page has for that choice, whoever made it: it never asks for a model,
        // and one is the user's to pick on its page (decided 2026-12-29: no choice is pressed on them).
        if (plan.without == TaiTierPolicy.WithoutModel.RAW_TEXT) return State.RAW_TEXT;
        return plan.feature == TaiFunction.READ_ALOUD ? State.NEEDS_VOICE : State.NEEDS_MODEL;
    }

    /** How many models Settings › AI lists by name before the rest go behind "All models". */
    static final int HUB_MODELS = 5;

    /** One model on Settings › AI: its name, and where it is, its size and what uses it. */
    static final class ModelLine {
        @NonNull final String key;
        @NonNull final String title;
        @NonNull final String summary;
        final boolean inUse;

        ModelLine(@NonNull String key, @NonNull String title, @NonNull String summary, boolean inUse) {
            this.key = key;
            this.title = title;
            this.summary = summary;
            this.inUse = inUse;
        }
    }

    /** "Local · 99 MB · Dictation": where the model is, its size when known, what uses it when anything does. */
    @NonNull
    static String modelSummary(@NonNull String where, @NonNull String size, @NonNull Collection<String> usedFor) {
        StringBuilder out = new StringBuilder(where);
        if (!size.isEmpty()) out.append(" · ").append(size);
        if (!usedFor.isEmpty()) out.append(" · ").append(join(usedFor, ", "));
        return out.toString();
    }

    /**
     * The models Settings › AI lists by name: all of them up to {@link #HUB_MODELS}. With more, the ones
     * something uses come first and the list stops at five; the rest are behind "All models".
     */
    @NonNull
    static List<ModelLine> hubModels(@NonNull List<ModelLine> all) {
        if (all.size() <= HUB_MODELS) return all;
        List<ModelLine> out = new ArrayList<>();
        for (ModelLine line : all) if (line.inUse) out.add(line);
        for (ModelLine line : all) if (!line.inUse) out.add(line);
        return new ArrayList<>(out.subList(0, HUB_MODELS));
    }

    /**
     * Whether "Use first" decides anything: some feature the online model may run also has a model on
     * this phone that can. With an online model and only a speech model here, Local would change nothing.
     */
    static boolean bothCanAnswer(@NonNull TaiFunctionModels models) {
        for (TaiFunction feature : ROW_FUNCTIONS) {
            if (TaiFunctionModels.automaticGoesOnline(feature) && models.remoteModelFor(feature) != null
                && !models.candidates(feature).isEmpty()) return true;
        }
        return false;
    }

    /**
     * What a plan reads as: "Automatic (Gemma 4 E2B) · GPU", "Gemma 4 E4B · CPU · 1.6× faster" for a
     * pick, "Online · gpt-x", "Rules only", "Raw text", "Off", or "Not set · Add a model" when nothing
     * is usable. Where it runs is said for the chat functions; the others always run on the CPU.
     */
    @NonNull
    static String summary(@NonNull TaiFeaturePlan plan, @NonNull Labels labels) {
        String id = plan.requestModel();
        if (plan.isRemote() && id != null) {
            return labels.text(Msg.REMOTE, id.substring(TaiFunctionModels.REMOTE_PREFIX.length()));
        }
        if (plan.where != TaiFeaturePlan.Where.ON_DEVICE || id == null) {
            switch (plan.without) {
                case RULES_ONLY: return labels.text(Msg.RULES_ONLY);
                case RAW_TEXT: return labels.text(Msg.RAW_TEXT);
                case OFF: return labels.text(Msg.OFF);
                default: return labels.text(Msg.NOT_SET);
            }
        }
        String name = labels.modelName(id);
        List<String> parts = new ArrayList<>();
        parts.add(plan.modelReason == TaiFeaturePlan.Reason.PICK ? name : labels.text(Msg.AUTOMATIC, name));
        if (plan.feature.usesChatModel()) {
            if (TaiTierPolicy.ACCEL_GPU.equals(plan.accelerator)) parts.add(labels.text(Msg.GPU));
            else if (TaiTierPolicy.ACCEL_CPU.equals(plan.accelerator)) parts.add(labels.text(Msg.CPU));
        }
        if (plan.speedup > 0.0) parts.add(labels.text(Msg.PLAN_FASTER, ratio(plan.speedup)));
        return join(parts, " · ");
    }

    /**
     * Why the plan is what it is (decision 10): the user's pick ("Your choice"), a measurement on this
     * phone, the phone's default ("Suggested for this phone"), or the remote routing. Empty while
     * nothing serves the feature: there is no choice to explain.
     */
    @NonNull
    static String reason(@NonNull TaiFeaturePlan plan, @NonNull Labels labels) {
        if (runsOn(plan) == RunsOn.NOT_SET) return "";
        Msg reason;
        if (plan.isRemote()) {
            reason = plan.whereReason == TaiFeaturePlan.Reason.PICK ? Msg.PLAN_REASON_PICK : Msg.PLAN_REASON_REMOTE;
        } else if (plan.acceleratorReason == TaiFeaturePlan.Reason.PICK) {
            reason = Msg.PLAN_REASON_PICK;
        } else if (plan.isMeasured()) {
            reason = Msg.PLAN_REASON_MEASURED;
        } else if (plan.modelReason == TaiFeaturePlan.Reason.PICK) {
            reason = Msg.PLAN_REASON_PICK;
        } else {
            reason = Msg.PLAN_REASON_DEFAULT;
        }
        return labels.text(reason);
    }

    /** "1.6": one decimal, as a speed-up reads. */
    @NonNull
    static String ratio(double ratio) {
        return String.format(Locale.getDefault(), "%.1f", ratio);
    }

    // ------------------------------------------------------------------------------ fit and use

    /** How a model sits on this phone, the line under it in the picker and in Get models. */
    enum Fit { FITS, ROOM, BIGGER, NONE }

    /**
     * Spec §3 and §4.2: ticked or suggested models "fit this phone"; one whose file is a quarter of the
     * RAM or more fits "when the phone has room"; a listed one is "made for bigger phones"; one the
     * policy does not name (imported, SegFormer) has no line.
     */
    @NonNull
    static Fit fit(@NonNull TaiTierPolicy.Env env, @NonNull String modelId, long sizeBytes) {
        switch (TaiTierPolicy.offer(env, stripVision(modelId))) {
            case PRESELECTED:
                return Fit.FITS;
            case SUGGESTED:
                return TaiTierPolicy.warnsBackground(env, sizeBytes) ? Fit.ROOM : Fit.FITS;
            case LISTED:
                return Fit.BIGGER;
            default:
                return Fit.NONE;
        }
    }

    @NonNull
    static String fitLine(@NonNull Fit fit, @NonNull Labels labels) {
        switch (fit) {
            case FITS: return labels.text(Msg.FIT_FITS);
            case ROOM: return labels.text(Msg.FIT_ROOM);
            case BIGGER: return labels.text(Msg.FIT_BIGGER);
            default: return "";
        }
    }

    /** True for a model the policy suggests on this phone. Never for a chat model on Tier 1 (spec §3). */
    static boolean suggested(@NonNull TaiTierPolicy.Env env, @NonNull String modelId, boolean chatModel) {
        if (chatModel && env.tier == com.termux.ai.TaiDeviceTier.TIER_1) return false;
        TaiTierPolicy.Offer offer = TaiTierPolicy.offer(env, stripVision(modelId));
        return offer == TaiTierPolicy.Offer.PRESELECTED || offer == TaiTierPolicy.Offer.SUGGESTED;
    }

    @NonNull
    static String stripVision(@NonNull String modelId) {
        return modelId.endsWith(VISION) ? modelId.substring(0, modelId.length() - VISION.length()) : modelId;
    }

    /** "Used by: Assistant, Tidy dictation", or empty when no function uses the model. */
    @NonNull
    static String usedByLine(@NonNull List<TaiFunction> functions, @NonNull Labels labels) {
        Set<String> names = functionNames(functions, labels);
        return names.isEmpty() ? "" : labels.text(Msg.USED_BY, join(names, ", "));
    }

    /**
     * The functions a model can serve on this phone, for "For:" and the Use for... chooser.
     */
    @NonNull
    static List<TaiFunction> servedBy(@NonNull TaiTierPolicy.Env env, @NonNull ModelInfo info) {
        List<TaiFunction> out = new ArrayList<>();
        for (TaiFunction function : TaiFunction.values()) {
            if (function.sharesAnotherPick()) continue; // picked through the feature it shares
            if (TaiTierPolicy.platformAllows(env, function) && TaiFunctionModels.canServe(function, info)) out.add(function);
        }
        return out;
    }

    /** "Turns on Assistant, Tidy dictation": what a catalogue model can serve; empty for none. */
    @NonNull
    static String forLine(@NonNull TaiTierPolicy.Env env, @NonNull ModelInfo info, @NonNull Labels labels) {
        Set<String> names = functionNames(servedBy(env, info), labels);
        return names.isEmpty() ? "" : labels.text(Msg.TURNS_ON, join(names, ", "));
    }

    @NonNull
    static Set<String> functionNames(@NonNull Collection<TaiFunction> functions, @NonNull Labels labels) {
        Set<String> names = new LinkedHashSet<>();
        for (TaiFunction function : functions) names.add(labels.functionName(function));
        return names;
    }

    // ------------------------------------------------------------------------------ delete warning

    /**
     * What deleting {@code modelId} costs: the functions that use it and how each would then run, by its
     * plan over the picks {@link TaiFunctionModels#without} the model. Empty when no function uses it,
     * and the plain confirmation stands.
     */
    @NonNull
    static String deleteWarning(@NonNull TaiFunctionModels models, @NonNull Planner planner, @NonNull String modelId,
                                @NonNull Labels labels) {
        List<TaiFunction> users = models.usedBy(modelId);
        if (users.isEmpty()) return "";
        TaiFunctionModels after = models.without(modelId);
        StringBuilder text = new StringBuilder(labels.text(Msg.DELETE_IN_USE, join(functionNames(users, labels), ", ")));
        for (TaiFunction function : users) {
            text.append('\n').append(labels.text(Msg.DELETE_LINE, labels.functionName(function),
                summary(planner.plan(function, after), labels)));
        }
        return text.toString();
    }

    // ---------------------------------------------------------------------------------- Get models

    /** The catalogue groups of the Get models segment, in display order. Image generation has none. */
    enum Group { ASSISTANTS, SPEECH, VOICE_OUTPUT, SEARCH }

    /** A catalogue entry as the grouping reads it; built from a {@code CatalogEntry} by the fragment. */
    static final class CatalogItem {
        @NonNull final ModelInfo info;

        CatalogItem(@NonNull ModelInfo info) {
            this.info = info;
        }
    }

    /** One Get models row. */
    static final class GetEntry {
        @NonNull final Group group;
        @NonNull final CatalogItem item;
        @NonNull final Fit fit;
        final boolean suggested;

        GetEntry(@NonNull Group group, @NonNull CatalogItem item, @NonNull Fit fit, boolean suggested) {
            this.group = group;
            this.item = item;
            this.fit = fit;
            this.suggested = suggested;
        }
    }

    /** The group a model belongs to, or {@code null} for one that never shows (image generation, vision tools). */
    @Nullable
    static Group groupOf(@NonNull ModelInfo info) {
        Set<String> caps = info.capabilities;
        if (caps.contains(TaiModelSpec.CAPABILITY_IMAGE_GENERATION) || TaiModelSpec.BACKEND_MNN_DIFFUSION.equals(info.backend)) return null;
        if (caps.contains(TaiModelSpec.CAPABILITY_SPEECH_TO_TEXT)) return Group.SPEECH;
        if (caps.contains(TaiModelSpec.CAPABILITY_TEXT_TO_SPEECH)) return Group.VOICE_OUTPUT;
        if (TaiModelSpec.isVisionTool(caps)) return null;
        if (caps.contains(TaiModelSpec.CAPABILITY_TEXT_EMBEDDINGS) && !caps.contains(TaiModelSpec.CAPABILITY_TEXT_CHAT)) return Group.SEARCH;
        return caps.contains(TaiModelSpec.CAPABILITY_TEXT_CHAT) ? Group.ASSISTANTS : null;
    }

    /**
     * The catalogue for the Get models segment: grouped, in the catalogue's order inside a group,
     * without what is installed or on its way ({@code skip}), without image generation, the
     * speech models no longer offered and a voice this phone can't run. Empty groups are absent.
     */
    @NonNull
    static Map<Group, List<GetEntry>> getModels(@NonNull TaiTierPolicy.Env env, @NonNull Collection<CatalogItem> catalogue,
                                                @NonNull Set<String> skip) {
        Map<Group, List<GetEntry>> out = new EnumMap<>(Group.class);
        if (!env.localModelsSupported()) return out;
        for (CatalogItem item : catalogue) {
            ModelInfo info = item.info;
            Group group = groupOf(info);
            if (group == null || skip.contains(info.id)) continue;
            // A speech model a better one has replaced is still in the catalogue, for the phones that have it;
            // a voice may need a processor this phone lacks.
            if ((group == Group.SPEECH || group == Group.VOICE_OUTPUT) && TaiTierPolicy.offer(env, info.id) == TaiTierPolicy.Offer.HIDDEN) continue;
            boolean chat = group == Group.ASSISTANTS;
            GetEntry entry = new GetEntry(group, item, fit(env, info.id, info.sizeBytes), suggested(env, info.id, chat));
            List<GetEntry> list = out.get(group);
            if (list == null) {
                list = new ArrayList<>();
                out.put(group, list);
            }
            list.add(entry);
        }
        return out;
    }

    /** Add a model's two lists of the catalogue. */
    enum Shelf { SUGGESTED, ALSO }

    /**
     * {@link #getModels} as Add a model shows it: what the policy suggests on this phone, then
     * everything else, each in the groups' order. Both are always there; either may be empty.
     */
    @NonNull
    static Map<Shelf, List<GetEntry>> shelves(@NonNull Map<Group, List<GetEntry>> groups) {
        Map<Shelf, List<GetEntry>> out = new EnumMap<>(Shelf.class);
        out.put(Shelf.SUGGESTED, new ArrayList<>());
        out.put(Shelf.ALSO, new ArrayList<>());
        for (List<GetEntry> group : groups.values()) {
            for (GetEntry entry : group) out.get(entry.suggested ? Shelf.SUGGESTED : Shelf.ALSO).add(entry);
        }
        return out;
    }

    // --------------------------------------------------------------------------------- the chain

    /**
     * "If it can't load: Gemma 4 E2B → rules only", or empty when the function has no chain.
     *
     * @param onlineFirst the online model stands in before the rest (Tidy dictation, where that was kept)
     */
    @NonNull
    static String chainLine(@NonNull List<TaiTierPolicy.Choice> chain, @NonNull Labels labels, boolean onlineFirst) {
        List<String> links = new ArrayList<>();
        if (onlineFirst) links.add(lower(labels.text(Msg.ONLINE)));
        for (TaiTierPolicy.Choice link : chain) {
            if (link.isModel()) {
                links.add(labels.modelName(link.modelId));
                continue;
            }
            switch (link.without) {
                case RULES_ONLY: links.add(lower(labels.text(Msg.RULES_ONLY))); break;
                case RAW_TEXT: links.add(lower(labels.text(Msg.RAW_TEXT))); break;
                case OFF: links.add(lower(labels.text(Msg.OFF))); break;
                default: break;
            }
        }
        return links.isEmpty() ? "" : labels.text(Msg.CHAIN, join(links, " → "));
    }

    @NonNull
    private static String lower(@NonNull String text) {
        return text.toLowerCase(Locale.getDefault());
    }

    @NonNull
    static String join(@NonNull Collection<String> parts, @NonNull String separator) {
        StringBuilder out = new StringBuilder();
        for (String part : parts) {
            if (out.length() > 0) out.append(separator);
            out.append(part);
        }
        return out.toString();
    }
}
