package com.termux.app.setup;

import android.content.Context;
import android.os.Build;

import androidx.annotation.NonNull;

import com.termux.ai.TaiDeviceTier;
import com.termux.ai.TaiTierPolicy;
import com.termux.ai.TaiDownloadHub;
import com.termux.ai.TaiDownloadQueue;
import com.termux.app.AppEdition;
import com.termux.app.install.InstallJob;
import com.termux.app.install.InstallRun;
import com.termux.app.x11.GuiAppsSetupGuide;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import java.io.File;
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
        facts.is64Bit = Build.SUPPORTED_64_BIT_ABIS != null && Build.SUPPORTED_64_BIT_ABIS.length > 0;
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context);
        if (prefs != null) facts.storedFast = "ghostty".equals(prefs.getTerminalEngine());
        android.content.SharedPreferences guide = GuiAppsSetupGuide.preferences(context);
        facts.linuxDone = facts.edition != AppEdition.NIX && GuiAppsSetupGuide.finished(guide, facts.edition);
        facts.linuxNeedsAccount = facts.edition != AppEdition.NIX && GuiAppsSetupGuide.needsAccount(guide, facts.edition);
        facts.linuxOnTheWay = InstallRun.get(context).holdsKind(InstallJob.Kind.LINUX_APPS);
        try {
            TaiTierPolicy.Env env = TaiTierPolicy.Env.forDevice(context);
            facts.modelsSupported = env.localModelsSupported();
            facts.english = env.english;
            facts.voiceSize = env.tier == TaiDeviceTier.TIER_1 ? "base" : "small";
            facts.localAssistantFirst = env.tier != TaiDeviceTier.TIER_1 && !env.noGpu();
            facts.installedModels.addAll(AiModelDownloads.installedIds(context));
            List<AiModelRows.Row> rows = AiModelRows.rows(env, facts.installedModels,
                AiModelDownloads.catalogSizes());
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
        for (InstallJob job : InstallRun.get(context).held(InstallJob.Kind.FIRST_SETUP))
            facts.onTheWay.addAll(FirstTimeSetupPlan.jobItems(job.key));
        for (TaiDownloadHub.Snapshot download : TaiDownloadHub.get(context).snapshot())
            if (download.isLive() || TaiDownloadQueue.continuesByItself(download.record))
                facts.onTheWay.add(download.modelId);
        String bin = TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH;
        String local = TermuxConstants.TERMUX_HOME_DIR_PATH + "/.local/bin";
        add(facts, FirstTimeSetupPlan.ITEM_ANDROID, local + "/termux-toast");
        add(facts, FirstTimeSetupPlan.ITEM_CLAUDE, bin + "/claude", local + "/claude");
        add(facts, FirstTimeSetupPlan.ITEM_CODEX, bin + "/codex", local + "/codex");
        add(facts, FirstTimeSetupPlan.ITEM_OPENCODE, bin + "/opencode", local + "/opencode");
        add(facts, FirstTimeSetupPlan.ITEM_FASTFETCH, bin + "/fastfetch", local + "/fastfetch");
        File home = new File(TermuxConstants.TERMUX_HOME_DIR_PATH);
        facts.loginShell = LoginShell.name(home);
        facts.trmxShell = LoginShell.isTrmx(home);
        facts.ownFishConfig = !facts.trmxShell && new File(home, ".config/fish/config.fish").exists();
        return facts;
    }

    private static void add(@NonNull FirstTimeSetupPlan.Facts facts, @NonNull String item,
                            @NonNull String... paths) {
        for (String path : paths) {
            if (new File(path).exists()) {
                facts.installedItems.add(item);
                return;
            }
        }
    }
}
