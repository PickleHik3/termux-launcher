package com.termux.app.setup;

import android.content.Context;

import androidx.annotation.NonNull;

import com.termux.ai.AiModelDownloads;
import com.termux.ai.ModelSize;
import com.termux.ai.TaiDeviceTier;
import com.termux.ai.TaiTierPolicy;
import com.termux.ai.TaiDownloadHub;
import com.termux.ai.TaiDownloadQueue;
import com.termux.ai.FreeAssistantProviders;
import com.termux.ai.TaiRemotePresets;
import com.termux.ai.TaiRemoteSettings;
import com.termux.app.AppEdition;
import com.termux.app.install.InstallJob;
import com.termux.app.install.InstallRun;
import com.termux.app.x11.GuiAppsSetupGuide;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import java.util.List;

/** Reads what this phone and install already are, for {@link FirstTimeSetupPlan}. */
final class FirstTimeSetupFacts {

    private FirstTimeSetupFacts() {}

    /** The facts now. Cheap file and preference reads, safe on the main thread; never throws. */
    @NonNull
    static FirstTimeSetupPlan.Facts read(@NonNull Context context, boolean updater) {
        FirstTimeSetupPlan.Facts facts = new FirstTimeSetupPlan.Facts();
        facts.updater = updater;
        facts.edition = AppEdition.of(context.getPackageName());
        try {
            facts.ghosttyAvailable = com.termux.terminal.TerminalEngine.isAvailable();
        } catch (Throwable e) {
            facts.ghosttyAvailable = false;
        }
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context);
        if (prefs != null) facts.storedFast = "ghostty".equals(prefs.getTerminalEngine());
        android.content.SharedPreferences guide = GuiAppsSetupGuide.preferences(context);
        facts.linuxDone = facts.edition != AppEdition.NIX && GuiAppsSetupGuide.finished(guide, facts.edition);
        facts.linuxNeedsAccount = facts.edition != AppEdition.NIX && GuiAppsSetupGuide.needsAccount(guide, facts.edition);
        facts.linuxOnTheWay = InstallRun.get(context).holdsKind(InstallJob.Kind.LINUX_APPS);
        try {
            TaiTierPolicy.Env env = TaiTierPolicy.Env.forDevice(context);
            facts.modelsSupported = env.localModelsSupported();
            facts.lowMemory = env.tier == TaiDeviceTier.TIER_1;
            facts.localAssistantFirst = env.tier != TaiDeviceTier.TIER_1 && !env.noGpu();
            facts.installedModels.addAll(AiModelDownloads.installedIds(context));
            List<AiModelRows.Row> rows = AiModelRows.rows(env, facts.installedModels,
                ModelSize.catalog());
            for (AiModelRows.Row row : rows) {
                if ("e4b_assistant".equals(row.id) && !row.modelIds.isEmpty())
                    facts.assistantModel = row.modelIds.get(0);
                else if ("assistant".equals(row.id) && facts.assistantModel == null
                    && env.tier != TaiDeviceTier.TIER_3 && !row.modelIds.isEmpty())
                    facts.assistantModel = row.modelIds.get(0);
            }
        } catch (RuntimeException e) {
            facts.modelsSupported = false;
        }
        TaiRemoteSettings remote = new TaiRemoteSettings(context);
        if (remote.isConfigured() && (remote.prefersRemote() || !FirstTimeSetupPlan.assistantHere(facts))) {
            FreeAssistantProviders.Provider service =
                FreeAssistantProviders.current(FreeAssistantProviders.load(context), remote);
            TaiRemotePresets.Preset preset = service == null ? remote.preset() : null;
            String host = android.net.Uri.parse(remote.baseUrl()).getHost();
            facts.serviceId = service == null ? "" : service.id;
            facts.service = service != null ? AiSection.shortName(service)
                : preset != null && !preset.isCustom() ? preset.displayName : host != null ? host : remote.baseUrl();
        }
        for (TaiDownloadHub.Snapshot download : TaiDownloadHub.get(context).snapshot())
            if (download.isLive() || TaiDownloadQueue.continuesByItself(download.record))
                facts.onTheWay.add(download.modelId);
        return facts;
    }
}
