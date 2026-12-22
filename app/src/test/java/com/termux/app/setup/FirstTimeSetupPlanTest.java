package com.termux.app.setup;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.AppEdition;

import org.junit.Test;

import java.util.Arrays;

public class FirstTimeSetupPlanTest {

    private static FirstTimeSetupPlan.Facts fresh() {
        FirstTimeSetupPlan.Facts facts = new FirstTimeSetupPlan.Facts();
        facts.assistantModel = "gemma-4-e2b-it";
        return facts;
    }

    private static FlowPicks seeded(FirstTimeSetupPlan.Facts facts) {
        FlowPicks picks = new FlowPicks();
        FirstTimeSetupPlan.seed(picks, facts);
        return picks;
    }

    @Test
    public void noExtraIsPickedUntilThePersonPicksIt() {
        FirstTimeSetupPlan.Facts facts = fresh();
        FlowPicks picks = seeded(facts);
        assertTrue(picks.fastEngine);
        assertFalse(picks.guiApps || picks.androidIntegration || picks.voiceDictate || picks.readAloud
            || picks.codingAgents || picks.assistant || picks.fastfetch);
        assertEquals("groq", picks.assistantProvider);
        FirstTimeSetupPlan.Jobs jobs = FirstTimeSetupPlan.jobs(picks, facts);
        assertEquals("ghostty", jobs.engine);
        assertFalse(jobs.linuxApps);
        assertTrue(jobs.storeItems.isEmpty() && jobs.models.isEmpty());
        assertNull(jobs.provider);
    }

    @Test
    public void updaterStartsEverythingOffAndKeepsTheStoredEngine() {
        FirstTimeSetupPlan.Facts facts = fresh();
        facts.updater = true;
        facts.storedFast = false;
        FlowPicks picks = seeded(facts);
        assertFalse(picks.fastEngine);
        assertFalse(picks.guiApps);
        assertFalse(picks.androidIntegration);
        FirstTimeSetupPlan.Jobs jobs = FirstTimeSetupPlan.jobs(picks, facts);
        assertTrue(jobs.isEmpty());
    }

    @Test
    public void linuxAppsInstallOnceAndOnlyWhenPicked() {
        FirstTimeSetupPlan.Facts facts = fresh();
        FlowPicks picks = seeded(facts);
        picks.guiApps = true;
        assertTrue(FirstTimeSetupPlan.jobs(picks, facts).linuxApps);
        facts.linuxOnTheWay = true;
        assertFalse("on its way", FirstTimeSetupPlan.jobs(picks, facts).linuxApps);
        facts.linuxOnTheWay = false;
        facts.linuxDone = true;
        assertFalse("set up before", FirstTimeSetupPlan.jobs(picks, facts).linuxApps);
        facts.linuxDone = false;
        picks.skipped = true;
        assertFalse("card skipped", FirstTimeSetupPlan.jobs(picks, facts).linuxApps);
    }

    /** Setup has no fields for a full Linux's account: Review says so rather than dropping the pick. */
    @Test
    public void aFullLinuxWaitsForItsAccountInTheGuide() {
        FirstTimeSetupPlan.Facts facts = fresh();
        facts.linuxNeedsAccount = true;
        FlowPicks picks = seeded(facts);
        assertFalse(FirstTimeSetupPlan.linuxLacksAccount(picks, facts));
        picks.guiApps = true;
        assertFalse(FirstTimeSetupPlan.jobs(picks, facts).linuxApps);
        assertTrue(FirstTimeSetupPlan.linuxLacksAccount(picks, facts));
        facts.linuxOnTheWay = true;
        assertFalse("the guide started it", FirstTimeSetupPlan.linuxLacksAccount(picks, facts));
    }

    @Test
    public void nixEditionGreysGuiAppsAndStartsNoGraphics() {
        FirstTimeSetupPlan.Facts facts = fresh();
        facts.edition = AppEdition.NIX;
        assertEquals(FirstTimeSetupPlan.Unavailable.EDITION,
            FirstTimeSetupPlan.unavailable(FirstTimeSetupPlan.RowId.GUI_APPS, facts));
        FlowPicks picks = seeded(facts);
        picks.guiApps = true;
        FirstTimeSetupPlan.Jobs jobs = FirstTimeSetupPlan.jobs(picks, facts);
        assertFalse(jobs.linuxApps);
    }

    @Test
    public void aPhoneWithoutModelsGreysThemAndDownloadsNone() {
        FirstTimeSetupPlan.Facts facts = fresh();
        facts.modelsSupported = false;
        facts.assistantModel = null;
        FlowPicks picks = seeded(facts);
        picks.voiceDictate = true;
        picks.readAloud = true;
        picks.assistant = true;
        assertEquals(FirstTimeSetupPlan.Unavailable.MODELS,
            FirstTimeSetupPlan.unavailable(FirstTimeSetupPlan.RowId.VOICE, facts));
        assertFalse(picks.assistantLocal);
        assertTrue(FirstTimeSetupPlan.jobs(picks, facts).models.isEmpty());
    }

    @Test
    public void modelsPickedAreDownloadedUnlessInstalled() {
        FirstTimeSetupPlan.Facts facts = fresh();
        facts.english = true;
        facts.voiceSize = "small";
        FlowPicks picks = seeded(facts);
        picks.voiceDictate = true;
        picks.readAloud = true;
        picks.assistant = true;
        FirstTimeSetupPlan.Jobs jobs = FirstTimeSetupPlan.jobs(picks, facts);
        assertEquals(Arrays.asList("whisper-acft-small-en", FirstTimeSetupPlan.READ_ALOUD_MODEL,
            "gemma-4-e2b-it"), jobs.models);
        facts.installedModels.add("whisper-acft-small-en");
        facts.installedModels.add(FirstTimeSetupPlan.READ_ALOUD_MODEL);
        facts.installedModels.add("gemma-4-e2b-it");
        assertTrue(FirstTimeSetupPlan.jobs(picks, facts).models.isEmpty());
    }

    @Test
    public void voiceModelFollowsTheLanguagePick() {
        FirstTimeSetupPlan.Facts facts = fresh();
        facts.voiceSize = "base";
        FlowPicks picks = seeded(facts);
        picks.voiceDictate = true;
        picks.voiceEnglishOnly = false;
        assertEquals(Arrays.asList("whisper-acft-base"), FirstTimeSetupPlan.jobs(picks, facts).models);
    }

    @Test
    public void switchingAgentsOnPicksOpenCodeAndOffClears() {
        FlowPicks picks = new FlowPicks();
        FirstTimeSetupPlan.setAgentsOn(picks, true);
        assertEquals(Arrays.asList(FirstTimeSetupPlan.ITEM_OPENCODE),
            Arrays.asList(picks.agents.toArray()));
        picks.agents.add(FirstTimeSetupPlan.ITEM_CODEX);
        FirstTimeSetupPlan.setAgentsOn(picks, false);
        assertTrue(picks.agents.isEmpty());
    }

    @Test
    public void agentsInstallOnlyThePickedMissingOnes() {
        FirstTimeSetupPlan.Facts facts = fresh();
        FlowPicks picks = seeded(facts);
        picks.guiApps = false;
        picks.androidIntegration = false;
        FirstTimeSetupPlan.setAgentsOn(picks, true);
        picks.agents.add(FirstTimeSetupPlan.ITEM_CLAUDE);
        facts.installedItems.add(FirstTimeSetupPlan.ITEM_CLAUDE);
        assertEquals(Arrays.asList(FirstTimeSetupPlan.ITEM_OPENCODE),
            FirstTimeSetupPlan.jobs(picks, facts).storeItems);
    }

    @Test
    public void installedToolsShowDoneAndAreNeverInstalledAgain() {
        FirstTimeSetupPlan.Facts facts = fresh();
        facts.installedItems.add(FirstTimeSetupPlan.ITEM_FASTFETCH);
        facts.installedItems.add(FirstTimeSetupPlan.ITEM_ANDROID);
        FlowPicks picks = seeded(facts);
        picks.fastfetch = true;
        assertTrue(FirstTimeSetupPlan.done(FirstTimeSetupPlan.RowId.ANDROID, facts, picks));
        assertFalse(picks.androidIntegration);
        assertTrue(FirstTimeSetupPlan.jobs(picks, facts).storeItems.isEmpty());
    }

    /** The picks of a flow that showed the terminal step and skipped the rest. */
    private static FlowPicks shellPick(FirstTimeSetupPlan.Facts facts) {
        FlowPicks picks = seeded(facts);
        facts.storedFast = picks.fastEngine;
        picks.trmxShell = FirstTimeSetupPlan.startsOnTrmxShell(facts);
        picks.shellSeeded = true;
        picks.skipped = true;
        return picks;
    }

    @Test
    public void aFreshInstallGetsFishFirstUnlessBashIsPickedOrTheStepSkipped() {
        FirstTimeSetupPlan.Facts facts = fresh();
        FlowPicks picks = shellPick(facts);
        assertEquals(Arrays.asList(FirstTimeSetupPlan.ITEM_FISH), FirstTimeSetupPlan.jobs(picks, facts).storeItems);
        picks.skipped = false;
        assertEquals(FirstTimeSetupPlan.ITEM_FISH, FirstTimeSetupPlan.jobs(picks, facts).storeItems.get(0));

        picks.skipped = true;
        picks.trmxShell = false;
        assertTrue(FirstTimeSetupPlan.jobs(picks, facts).isEmpty());
        picks.trmxShell = true;
        picks.shellSkipped = true;
        assertTrue(FirstTimeSetupPlan.jobs(picks, facts).isEmpty());
    }

    @Test
    public void aRepeatedSetupLeavesTheShellAloneUntilAnotherIsPicked() {
        FirstTimeSetupPlan.Facts facts = fresh();
        facts.updater = true;
        for (String shell : new String[] {"bash", "zsh", "fish"}) {
            facts.loginShell = shell;
            assertTrue(shell, FirstTimeSetupPlan.jobs(shellPick(facts), facts).isEmpty());
        }
        facts.trmxShell = true;
        FlowPicks picks = shellPick(facts);
        assertTrue(picks.trmxShell);
        assertTrue(FirstTimeSetupPlan.jobs(picks, facts).isEmpty());
        picks.trmxShell = false;
        assertTrue(FirstTimeSetupPlan.jobs(picks, facts).stockShell);
    }

    @Test
    public void theNixEditionKeepsItsOwnShell() {
        FirstTimeSetupPlan.Facts facts = fresh();
        facts.edition = AppEdition.NIX;
        FlowPicks picks = shellPick(facts);
        assertFalse(picks.trmxShell);
        picks.trmxShell = true;
        assertTrue(FirstTimeSetupPlan.jobs(picks, facts).isEmpty());
    }

    @Test
    public void nixAndThirtyTwoBitGreyTheAgents() {
        FirstTimeSetupPlan.Facts facts = fresh();
        facts.is64Bit = false;
        assertEquals(FirstTimeSetupPlan.Unavailable.SIXTY_FOUR_BIT,
            FirstTimeSetupPlan.unavailable(FirstTimeSetupPlan.RowId.AGENTS, facts));
        FlowPicks picks = seeded(facts);
        picks.androidIntegration = true;
        FirstTimeSetupPlan.setAgentsOn(picks, true);
        assertTrue(FirstTimeSetupPlan.jobs(picks, facts).storeItems.contains(FirstTimeSetupPlan.ITEM_ANDROID));
        assertFalse(FirstTimeSetupPlan.jobs(picks, facts).storeItems.contains(FirstTimeSetupPlan.ITEM_OPENCODE));
    }

    @Test
    public void externalAssistantNeedsAKeyAndStartsOnGroq() {
        FirstTimeSetupPlan.Facts facts = fresh();
        FlowPicks picks = seeded(facts);
        picks.guiApps = false;
        picks.androidIntegration = false;
        picks.assistant = true;
        picks.assistantLocal = false;
        assertNull(FirstTimeSetupPlan.jobs(picks, facts).provider);
        picks.assistantKey = "  gsk_abc  ";
        FirstTimeSetupPlan.Jobs jobs = FirstTimeSetupPlan.jobs(picks, facts);
        assertEquals("groq", jobs.provider);
        assertEquals("gsk_abc", jobs.key);
        assertTrue(jobs.models.isEmpty());
    }

    @Test
    public void aSlowPhoneStartsOnTheExternalAssistant() {
        FirstTimeSetupPlan.Facts facts = fresh();
        facts.localAssistantFirst = false;
        assertFalse(seeded(facts).assistantLocal);
    }

    @Test
    public void engineIsWrittenOnlyWhenItDiffersFromWhatIsStored() {
        FirstTimeSetupPlan.Facts facts = fresh();
        facts.storedFast = true;
        assertNull(FirstTimeSetupPlan.jobs(seeded(facts), facts).engine);
        facts.ghosttyAvailable = false;
        FlowPicks picks = seeded(facts);
        assertFalse(picks.fastEngine);
        assertNull(FirstTimeSetupPlan.jobs(picks, facts).engine);
    }

    @Test
    public void theToolScriptWaitsForTlstoreAndInstallsEachItem() {
        String script = FirstTimeSetupPlan.storeCommand(Arrays.asList("fish-shell", "fastfetch"));
        assertTrue(script.contains("command -v tlstore"));
        assertTrue(script.contains("tlstore install fish-shell || rc=1"));
        assertTrue(script.contains("tlstore install fastfetch || rc=1"));
    }

    @Test
    public void aSkippedCardStartsNothing() {
        // Rows switched on before the Skip must not install.
        FirstTimeSetupPlan.Facts facts = fresh();
        FlowPicks picks = seeded(facts);
        facts.storedFast = picks.fastEngine;
        picks.androidIntegration = true;
        picks.skipped = true;
        assertTrue(FirstTimeSetupPlan.jobs(picks, facts).isEmpty());
        picks.skipped = false;
        assertFalse(FirstTimeSetupPlan.jobs(picks, facts).isEmpty());
    }

    @Test
    public void skippingTheDownloadsStillGivesAFreshInstallTheFastEngine() {
        FirstTimeSetupPlan.Facts facts = fresh();
        facts.ghosttyAvailable = true;
        FlowPicks picks = seeded(facts);
        picks.skipped = true;
        assertEquals("ghostty", FirstTimeSetupPlan.jobs(picks, facts).engine);
    }

    @Test
    public void oneRunStartsItsPicksOnce() {
        // Two activities can hold one run; the second Finish must not install everything again.
        FlowPicks picks = seeded(fresh());
        assertTrue(FirstLaunchJobs.claim(picks));
        assertFalse(FirstLaunchJobs.claim(picks));
    }

    /** Setup run again while the first run's installs still go. */
    @Test
    public void whatIsOnItsWayIsNotAskedForAgainAndWhatIsNewStillIs() {
        FirstTimeSetupPlan.Facts facts = fresh();
        FlowPicks picks = seeded(facts);
        picks.voiceDictate = true;
        picks.readAloud = true;
        FirstTimeSetupPlan.Jobs first = FirstTimeSetupPlan.jobs(picks, facts);
        facts.onTheWay.addAll(FirstTimeSetupPlan.jobItems(FirstTimeSetupPlan.jobKey(first.storeItems)));
        facts.onTheWay.add(FirstTimeSetupPlan.READ_ALOUD_MODEL);
        facts.linuxOnTheWay = true;
        picks.fastfetch = true;
        facts.updater = true;
        facts.onTheWay.add(FirstTimeSetupPlan.ITEM_FISH);
        assertTrue("Fish on its way is what the terminal step shows", FirstTimeSetupPlan.startsOnTrmxShell(facts));

        FirstTimeSetupPlan.Jobs second = FirstTimeSetupPlan.jobs(picks, facts);
        assertEquals(Arrays.asList(FirstTimeSetupPlan.ITEM_FASTFETCH), second.storeItems);
        assertEquals(Arrays.asList(FirstTimeSetupPlan.voiceModel(facts, true)), second.models);
        assertFalse(second.linuxApps);
        assertFalse("another set is another job", FirstTimeSetupPlan.jobKey(first.storeItems)
            .equals(FirstTimeSetupPlan.jobKey(second.storeItems)));
    }

    @Test
    public void aLaterSetupPutsAwayAFailedOneOnlyWhenNothingOfItIsLeft() {
        FirstTimeSetupPlan.Facts facts = fresh();
        com.termux.app.install.InstallJob failed = FirstLaunchJobs.tools(
            java.util.Arrays.asList(FirstTimeSetupPlan.ITEM_FISH, FirstTimeSetupPlan.ITEM_ANDROID), facts);
        facts.trmxShell = true;
        assertTrue(FirstLaunchJobs.tools(
            java.util.Collections.singletonList(FirstTimeSetupPlan.ITEM_ANDROID), facts).settles(failed));
        assertFalse("Android tools are still missing", FirstLaunchJobs.tools(
            java.util.Collections.singletonList(FirstTimeSetupPlan.ITEM_CLAUDE), facts).settles(failed));
    }
}
