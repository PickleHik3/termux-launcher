package com.termux.app.setup;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.AppEdition;
import com.termux.app.setup.FirstTimeSetupPlan.Ai;

import org.junit.Test;

import java.util.Arrays;

public class FirstTimeSetupPlanTest {

    private static final String MODEL = "gemma-4-e2b-it";

    private static FirstTimeSetupPlan.Facts fresh() {
        FirstTimeSetupPlan.Facts facts = new FirstTimeSetupPlan.Facts();
        facts.assistantModel = MODEL;
        return facts;
    }

    private static FlowPicks seeded(FirstTimeSetupPlan.Facts facts) {
        FlowPicks picks = new FlowPicks();
        FirstTimeSetupPlan.seed(picks, facts);
        return picks;
    }

    @Test
    public void nothingIsAddedUntilThePersonPicksIt() {
        FirstTimeSetupPlan.Facts facts = fresh();
        FlowPicks picks = seeded(facts);
        assertEquals(Ai.NOT_NOW, picks.ai);
        FirstTimeSetupPlan.Jobs jobs = FirstTimeSetupPlan.jobs(picks, facts);
        assertEquals("a new install starts on the fast engine", "ghostty", jobs.engine);
        assertFalse(jobs.isWork());
        assertNull(jobs.provider);
    }

    @Test
    public void aRepeatedSetupKeepsTheStoredEngine() {
        FirstTimeSetupPlan.Facts facts = fresh();
        facts.updater = true;
        facts.storedFast = false;
        assertNull(FirstTimeSetupPlan.jobs(seeded(facts), facts).engine);
        facts.storedFast = true;
        assertNull(FirstTimeSetupPlan.jobs(seeded(facts), facts).engine);
    }

    @Test
    public void aPhoneWithoutTheFastEngineIsLeftOnItsOwn() {
        FirstTimeSetupPlan.Facts facts = fresh();
        facts.ghosttyAvailable = false;
        assertNull(FirstTimeSetupPlan.jobs(seeded(facts), facts).engine);
    }

    @Test
    public void aPhoneThatCannotRunTheTerminalQueuesNothingThatWaitsForIt() {
        FirstTimeSetupPlan.Facts facts = fresh();
        FlowPicks picks = seeded(facts);
        picks.guiApps = true;
        picks.ai = Ai.PHONE;
        facts.noTerminal = true;
        FirstTimeSetupPlan.Jobs jobs = FirstTimeSetupPlan.jobs(picks, facts);
        assertFalse(jobs.linuxApps);
        assertEquals("AI needs no terminal", MODEL, jobs.model);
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
        facts.edition = AppEdition.NIX;
        assertFalse("Nix has none", FirstTimeSetupPlan.jobs(picks, facts).linuxApps);
    }

    /** Setup has no fields for a full Linux's account: the last page says so rather than dropping the pick. */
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
    public void aiOnThisPhoneDownloadsItsModelOnce() {
        FirstTimeSetupPlan.Facts facts = fresh();
        FlowPicks picks = seeded(facts);
        picks.ai = Ai.PHONE;
        assertEquals(MODEL, FirstTimeSetupPlan.jobs(picks, facts).model);
        facts.onTheWay.add(MODEL);
        assertNull("on its way", FirstTimeSetupPlan.jobs(picks, facts).model);
        facts.onTheWay.clear();
        facts.installedModels.add(MODEL);
        assertNull("here already", FirstTimeSetupPlan.jobs(picks, facts).model);
    }

    /** The way that suits the phone is named first, and one it cannot run downloads nothing. */
    @Test
    public void aPhoneThatCannotRunAiIsOfferedAKeyFirst() {
        FirstTimeSetupPlan.Facts facts = fresh();
        assertEquals(Arrays.asList(Ai.PHONE, Ai.KEY, Ai.NOT_NOW), FirstTimeSetupPlan.ways(facts));
        facts.localAssistantFirst = false;
        assertEquals("it can, slowly", Ai.KEY, FirstTimeSetupPlan.ways(facts).get(0));
        assertTrue(FirstTimeSetupPlan.phoneRunsAi(facts));

        facts.localAssistantFirst = true;
        facts.lowMemory = true;
        FlowPicks picks = seeded(facts);
        picks.ai = Ai.PHONE;
        assertFalse(FirstTimeSetupPlan.phoneRunsAi(facts));
        assertEquals(Ai.KEY, FirstTimeSetupPlan.ways(facts).get(0));
        assertNull(FirstTimeSetupPlan.jobs(picks, facts).model);
        facts.installedModels.add(MODEL);
        assertTrue("one put there before runs", FirstTimeSetupPlan.phoneRunsAi(facts));

        facts.modelsSupported = false;
        assertFalse(FirstTimeSetupPlan.phoneRunsAi(facts));
    }

    @Test
    public void aKeyIsStoredOnlyWhenItWasPastedAndIsTheWayPicked() {
        FirstTimeSetupPlan.Facts facts = fresh();
        FlowPicks picks = seeded(facts);
        assertFalse(FirstTimeSetupPlan.lacksKey(picks));
        picks.ai = Ai.KEY;
        assertTrue(FirstTimeSetupPlan.lacksKey(picks));
        assertNull(FirstTimeSetupPlan.jobs(picks, facts).provider);
        picks.assistantKey = "  gsk_abc  ";
        FirstTimeSetupPlan.Jobs jobs = FirstTimeSetupPlan.jobs(picks, facts);
        assertFalse(FirstTimeSetupPlan.lacksKey(picks));
        assertEquals("groq", jobs.provider);
        assertEquals("gsk_abc", jobs.key);
        assertNull(jobs.model);
        picks.ai = Ai.NOT_NOW;
        assertNull("changed their mind", FirstTimeSetupPlan.jobs(picks, facts).provider);
    }

    /** Setup opened again said "Not now" of an Assistant that has answered for months. */
    @Test
    public void aSetupOpenedAgainStartsOnTheAiThatIsThere() {
        FirstTimeSetupPlan.Facts facts = fresh();
        facts.installedModels.add(MODEL);
        assertEquals(Ai.PHONE, seeded(facts).ai);

        facts.service = "Google";
        facts.serviceId = "google";
        FlowPicks picks = seeded(facts);
        assertEquals(Ai.KEY, picks.ai);
        assertFalse("its key is stored", FirstTimeSetupPlan.lacksKey(picks));
        assertNull("and stays as it is", FirstTimeSetupPlan.jobs(picks, facts).provider);
        picks.assistantProvider = "groq";
        assertTrue("another service has none yet", FirstTimeSetupPlan.lacksKey(picks));
    }

    @Test
    public void oneRunStartsItsPicksOnce() {
        // Two activities can hold one run; the second Finish must not install everything again.
        FlowPicks picks = seeded(fresh());
        assertTrue(FirstLaunchJobs.claim(picks));
        assertFalse(FirstLaunchJobs.claim(picks));
    }
}
