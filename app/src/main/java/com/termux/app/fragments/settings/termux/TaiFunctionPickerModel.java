package com.termux.app.fragments.settings.termux;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.ai.TaiEvidence;
import com.termux.ai.TaiFeaturePlan;
import com.termux.ai.TaiFunction;
import com.termux.ai.TaiFunctionModels;
import com.termux.ai.TaiFunctionModels.ModelInfo;
import com.termux.ai.TaiFunctionModels.Resolution;
import com.termux.ai.TaiModelSpec;
import com.termux.ai.TaiResidency;
import com.termux.ai.TaiTierPolicy;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What a function can run on (tai-device-tiers spec §4.3): Automatic, the models on the phone,
 * Remote and the without-a-model choice, with the current choice marked, the GPU or CPU choice for
 * the chat functions, the fallback chain, and how the function runs now: its {@link TaiFeaturePlan}
 * in one line, with why. Pure: a feature's page draws it as its "Runs on" list
 * ({@link TaiRunsOnLines}), and a tap writes the entry's {@link Entry#value}. Models that are not
 * here yet are on Add a model.
 */
final class TaiFunctionPickerModel {
    private TaiFunctionPickerModel() {}

    /**
     * Where a GPU or CPU tap is stored. The plan reads the function's pick only when the model itself
     * was picked; with Automatic it reads the model file's Parameters value, so that is where the tap goes.
     * {@link #modelId} is {@code null} for the function pick.
     */
    static final class AcceleratorWrite {
        @Nullable final String modelId;
        /** The value to store: the pick as is, or the Parameters option that backend names the choice. */
        @NonNull final String value;

        AcceleratorWrite(@Nullable String modelId, @NonNull String value) {
            this.modelId = modelId;
            this.value = value;
        }
    }

    @NonNull
    static AcceleratorWrite acceleratorWrite(@NonNull Resolution resolution, @NonNull String accelerator) {
        if (resolution.source == TaiFunctionModels.Source.PICK || resolution.modelId == null || resolution.info == null) {
            return new AcceleratorWrite(null, accelerator);
        }
        boolean gpu = TaiTierPolicy.ACCEL_GPU.equals(accelerator);
        // MNN's option names its GPU OpenCL; LiteRT-LM's is GPU. Both name the CPU CPU.
        String value = !gpu ? "CPU" : TaiModelSpec.BACKEND_MNN_LLM.equals(resolution.info.backend) ? "OpenCL" : "GPU";
        return new AcceleratorWrite(resolution.modelId, value);
    }

    /** The four kinds of choice, in order. */
    enum Section { AUTOMATIC, ON_PHONE, REMOTE, WITHOUT }

    /** One tappable line. */
    static final class Entry {
        @NonNull final Section section;
        /**
         * What a tap writes with {@link TaiFunctionModels#set}: {@code ""}, a model id, {@code remote/<id>}
         * or {@code off}.
         */
        @NonNull final String value;
        @NonNull final String title;
        /** The fit line ("Fits this phone"), a note, or for Automatic what it would load now; may be empty. */
        @NonNull final String detail;
        final boolean selected;
        /** "May close apps running in the background" belongs beside this model. */
        final boolean warnBackground;

        Entry(@NonNull Section section, @NonNull String value, @NonNull String title, @NonNull String detail,
              boolean selected, boolean warnBackground) {
            this.section = section;
            this.value = value;
            this.title = title;
            this.detail = detail;
            this.selected = selected;
            this.warnBackground = warnBackground;
        }
    }

    /** The GPU or CPU choice of a chat function that runs a local model. */
    static final class Accelerator {
        /** False when the phone has no GPU path at all: only the CPU shows. */
        final boolean gpuOffered;
        final boolean gpuSelected;
        /** "Not confirmed on this GPU yet", "Often fails on this GPU", or null. */
        @Nullable final String note;

        Accelerator(boolean gpuOffered, boolean gpuSelected, @Nullable String note) {
            this.gpuOffered = gpuOffered;
            this.gpuSelected = gpuSelected;
            this.note = note;
        }
    }

    /**
     * The feature load plan in one line (decision 10): "Gemma 4 E2B · GPU · 1.6× faster" and why,
     * plus the one-tap offer of a setup measured faster than the user's pick.
     */
    static final class PlanLine {
        @NonNull final String line;
        /** "Your choice", "Measured on this phone", "Suggested for this phone" or "Online · your service". */
        @NonNull final String reason;
        /** "Use GPU: 2.5× faster on this phone", or null when nothing measured faster than the pick. */
        @Nullable final String offer;
        /** The accelerator the offer sets ({@code gpu} or {@code cpu}); null without an offer. */
        @Nullable final String offerAccelerator;

        PlanLine(@NonNull String line, @NonNull String reason, @Nullable String offer, @Nullable String offerAccelerator) {
            this.line = line;
            this.reason = reason;
            this.offer = offer;
            this.offerAccelerator = offerAccelerator;
        }
    }

    /** Everything about what one function can run on. */
    static final class Model {
        @NonNull final TaiFunction function;
        @NonNull final Map<Section, List<Entry>> sections;
        /** Null unless the current pick is a local chat model. */
        @Nullable final Accelerator accelerator;
        /** "If it can't load: Gemma 4 E2B → rules only", or empty. */
        @NonNull final String chainLine;
        /** How the function runs now, from its feature load plan. */
        @NonNull final PlanLine plan;

        Model(@NonNull TaiFunction function, @NonNull Map<Section, List<Entry>> sections,
              @Nullable Accelerator accelerator, @NonNull String chainLine, @NonNull PlanLine plan) {
            this.function = function;
            this.sections = sections;
            this.accelerator = accelerator;
            this.chainLine = chainLine;
            this.plan = plan;
        }

        @NonNull
        List<Entry> entries(@NonNull Section section) {
            List<Entry> list = sections.get(section);
            return list == null ? new ArrayList<Entry>() : list;
        }
    }

    /** What {@code function} can run on, with a plan made from the picks alone. */
    @NonNull
    static Model build(@NonNull TaiFunction function, @NonNull TaiFunctionModels models,
                       @NonNull TaiFunctionModels.Remote remote, @NonNull TaiFunctionRows.Labels labels) {
        TaiFeaturePlan plan = TaiFeaturePlan.of(function, models, TaiEvidence.NONE,
            Collections.<TaiResidency.Entry>emptyList(), 0L, false);
        return build(function, models, remote, labels, plan);
    }

    /** As above, with the function's feature load plan as this phone's evidence has it. */
    @NonNull
    static Model build(@NonNull TaiFunction function, @NonNull TaiFunctionModels models,
                       @NonNull TaiFunctionModels.Remote remote, @NonNull TaiFunctionRows.Labels labels,
                       @NonNull TaiFeaturePlan plan) {
        TaiTierPolicy.Env env = models.env();
        Resolution resolution = models.resolve(function);
        boolean pickIsRemote = resolution.modelId != null && TaiFunctionModels.isRemote(resolution.modelId)
            && resolution.source == TaiFunctionModels.Source.PICK;
        boolean pickIsOff = TaiFunctionModels.VALUE_OFF.equals(models.pick(function)) && resolution.modelId == null
            && resolution.source == TaiFunctionModels.Source.PICK;
        boolean pickIsLocal = resolution.modelId != null && !TaiFunctionModels.isRemote(resolution.modelId)
            && resolution.source == TaiFunctionModels.Source.PICK;
        String pickedBase = pickIsLocal ? TaiFunctionRows.stripVision(resolution.modelId) : "";
        boolean automaticSelected = !pickIsRemote && !pickIsOff && !pickIsLocal;

        Map<Section, List<Entry>> sections = new EnumMap<>(Section.class);
        boolean remoteUsable = remote.configured() && !remote.modelId().isEmpty();

        // 1. Automatic, with the tier's choice named.
        Resolution automatic = models.resolveAutomatic(function);
        sections.put(Section.AUTOMATIC, single(new Entry(Section.AUTOMATIC, "", automaticTitle(automatic, labels),
            automaticChoice(automatic, labels), automaticSelected, false)));

        // 2. On this phone: what is installed and can serve the function.
        List<Entry> onPhone = new ArrayList<>();
        Set<String> here = new HashSet<>();
        for (ModelInfo info : models.candidates(function)) {
            String base = TaiFunctionRows.stripVision(info.id);
            here.add(base);
            TaiFunctionRows.Fit fit = TaiFunctionRows.fit(env, base, info.sizeBytes);
            onPhone.add(new Entry(Section.ON_PHONE, base, labels.modelName(base), detail(base, fit, labels),
                base.equals(pickedBase), TaiTierPolicy.warnsBackground(env, info.sizeBytes)));
        }
        sections.put(Section.ON_PHONE, onPhone);

        // 3. Remote: one entry once it is set up (and able); none for the local-only functions. Setting
        // one up is Add a model's first row.
        List<Entry> remoteEntries = new ArrayList<>();
        if (remoteUsable && TaiFunctionModels.remoteAllowed(function, remote.understandsImages())) {
            remoteEntries.add(new Entry(Section.REMOTE, TaiFunctionModels.REMOTE_PREFIX + remote.modelId(),
                labels.text(TaiFunctionRows.Msg.REMOTE, remote.modelId()), "", pickIsRemote, false));
        }
        sections.put(Section.REMOTE, remoteEntries);

        // 4. Without a model, where the function has one.
        List<Entry> without = new ArrayList<>();
        TaiFunctionRows.Msg withoutMsg = withoutMessage(function.withoutModel);
        if (withoutMsg != null) {
            without.add(new Entry(Section.WITHOUT, TaiFunctionModels.VALUE_OFF, labels.text(withoutMsg), "",
                pickIsOff, false));
        }
        sections.put(Section.WITHOUT, without);

        Accelerator accelerator = null;
        if (function.usesChatModel() && pickIsLocal) {
            boolean gpuOffered = TaiTierPolicy.gpuOffered(env);
            // The control shows what a load uses: the plan's accelerator (the pick, a Parameters value,
            // a measurement or the GPU verdict), not the tier's default.
            boolean gpu = gpuOffered && TaiTierPolicy.ACCEL_GPU.equals(plan.accelerator);
            accelerator = new Accelerator(gpuOffered, gpu, gpuOffered ? TaiTierPolicy.gpuNote(env) : null);
        }
        return new Model(function, sections, accelerator, TaiFunctionRows.chainLine(reachable(resolution, here), labels),
            planLine(plan, labels));
    }

    /**
     * The links of the fallback chain a failed load can still reach: the models on this phone, but not
     * the one in use, and the without-model choices. A model that is not here is no fallback.
     */
    @NonNull
    private static List<TaiTierPolicy.Choice> reachable(@NonNull Resolution resolution, @NonNull Set<String> here) {
        String inUse = resolution.modelId == null ? "" : TaiFunctionRows.stripVision(resolution.modelId);
        List<TaiTierPolicy.Choice> out = new ArrayList<>();
        for (TaiTierPolicy.Choice link : resolution.chain) {
            if (link.isModel()) {
                String base = TaiFunctionRows.stripVision(link.modelId);
                if (!here.contains(base) || base.equals(inUse)) continue;
            }
            out.add(link);
        }
        return out;
    }

    /** The model's own detail where it has one, else the tier's fit line. */
    @NonNull
    private static String detail(@NonNull String modelId, @NonNull TaiFunctionRows.Fit fit,
                                 @NonNull TaiFunctionRows.Labels labels) {
        String own = labels.modelDetail(modelId);
        return own != null ? own : TaiFunctionRows.fitLine(fit, labels);
    }

    /**
     * The plan as one line and its reason (decision 10): the model, where it runs and the speed-up when
     * measured; "Online · gpt-x"; or what the function does without a model.
     */
    @NonNull
    static PlanLine planLine(@NonNull TaiFeaturePlan plan, @NonNull TaiFunctionRows.Labels labels) {
        List<String> parts = new ArrayList<>();
        String model = plan.requestModel();
        if (plan.isRemote() && model != null) {
            parts.add(labels.text(TaiFunctionRows.Msg.REMOTE, model.substring(TaiFunctionModels.REMOTE_PREFIX.length())));
        } else if (plan.where == TaiFeaturePlan.Where.ON_DEVICE && model != null) {
            parts.add(labels.modelName(model));
            if (TaiTierPolicy.ACCEL_GPU.equals(plan.accelerator)) parts.add(labels.text(TaiFunctionRows.Msg.GPU));
            else if (TaiTierPolicy.ACCEL_CPU.equals(plan.accelerator)) parts.add(labels.text(TaiFunctionRows.Msg.CPU));
            if (plan.speedup > 0.0) {
                parts.add(labels.text(TaiFunctionRows.Msg.PLAN_FASTER, TaiFunctionRows.ratio(plan.speedup)));
            }
        } else {
            TaiFunctionRows.Msg without = withoutMessage(plan.without);
            parts.add(labels.text(without == null ? TaiFunctionRows.Msg.NOT_SET : without));
        }

        String offer = null;
        String offerAccelerator = null;
        if (plan.faster != null) {
            offerAccelerator = plan.faster.accelerator;
            String where = labels.text(TaiTierPolicy.ACCEL_GPU.equals(offerAccelerator)
                ? TaiFunctionRows.Msg.GPU : TaiFunctionRows.Msg.CPU);
            offer = labels.text(TaiFunctionRows.Msg.PLAN_OFFER, where, TaiFunctionRows.ratio(plan.faster.ratio));
        }
        return new PlanLine(TaiFunctionRows.join(parts, " · "), TaiFunctionRows.reason(plan, labels), offer, offerAccelerator);
    }

    /** Automatic, with what it would load now named: a model on this phone, the remote model, or the without-model choice. */
    @NonNull
    private static String automaticTitle(@NonNull Resolution automatic, @NonNull TaiFunctionRows.Labels labels) {
        String choice = automaticChoice(automatic, labels);
        return choice.isEmpty() ? labels.text(TaiFunctionRows.Msg.AUTOMATIC_BARE)
            : labels.text(TaiFunctionRows.Msg.AUTOMATIC, choice);
    }

    /** What Automatic would load now, by itself: the Automatic entry's detail. Empty when the tier names nothing. */
    @NonNull
    private static String automaticChoice(@NonNull Resolution automatic, @NonNull TaiFunctionRows.Labels labels) {
        if (automatic.isRemote() && automatic.modelId != null) {
            return labels.text(TaiFunctionRows.Msg.REMOTE,
                automatic.modelId.substring(TaiFunctionModels.REMOTE_PREFIX.length()));
        }
        if (automatic.modelId != null) return labels.modelName(TaiFunctionRows.stripVision(automatic.modelId));
        TaiFunctionRows.Msg without = withoutMessage(automatic.without);
        return without == null ? "" : labels.text(without);
    }

    @Nullable
    private static TaiFunctionRows.Msg withoutMessage(@NonNull TaiTierPolicy.WithoutModel without) {
        switch (without) {
            case RULES_ONLY: return TaiFunctionRows.Msg.RULES_ONLY;
            case RAW_TEXT: return TaiFunctionRows.Msg.RAW_TEXT;
            case OFF: return TaiFunctionRows.Msg.OFF;
            default: return null;
        }
    }

    @NonNull
    private static List<Entry> single(@NonNull Entry entry) {
        List<Entry> list = new ArrayList<>();
        list.add(entry);
        return list;
    }
}
