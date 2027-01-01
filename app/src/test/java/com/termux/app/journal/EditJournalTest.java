package com.termux.app.journal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/** The one Undo journal, over fake domains: order, bound, Revert, skipped steps, the carry string. */
public class EditJournalTest {

    /** A domain whose steps are plain tokens; the log shows what the journal asked it. */
    private static class Fake implements EditJournal.Domain {
        final String id;
        final boolean survives;
        final EditJournal journal;
        final List<Long> steps = new ArrayList<>();
        final List<String> log;
        long next = 1;
        boolean refuseUndo;
        boolean revertKeepsStep;
        boolean refuseRevert;
        /** Nothing differs from how it opened, whatever its steps were. */
        boolean asOpened;
        /** Its revert leaves its own step list as it was (as EditSession's local stack does). */
        boolean revertKeepsHistory;

        Fake(String id, boolean survives, EditJournal journal, List<String> log) {
            this.id = id;
            this.survives = survives;
            this.journal = journal;
            this.log = log;
            journal.register(this);
        }

        long step() {
            long token = next++;
            steps.add(token);
            journal.recorded(this, token);
            return token;
        }

        @NonNull @Override public String id() { return id; }
        @Override public boolean hasStep(long token) { return steps.contains(token); }
        @Override public boolean undoLast() {
            if (refuseUndo || steps.isEmpty()) return false;
            log.add("undo " + id + steps.remove(steps.size() - 1));
            return true;
        }
        @Override public boolean revertAsStep() {
            log.add("revert " + id);
            if (refuseRevert) return false;
            if (!asOpened) step();
            return true;
        }
        @Override public boolean revertAll() {
            log.add("revert " + id);
            if (refuseRevert) return false;
            if (!revertKeepsHistory) steps.clear();
            if (revertKeepsStep) step();
            return true;
        }
        @Override public void forget(long token) {
            log.add("forget " + id + token);
            steps.remove(Long.valueOf(token));
        }
        @Override public boolean survivesRebuild() { return survives; }
    }

    private final List<String> log = new ArrayList<>();
    private final EditJournal journal = new EditJournal();

    /** Who shows the steps hears of each change, also of steps that went on their own. */
    @Test
    public void theListenerHearsEveryChangeOfTheSteps() {
        Fake looks = new Fake("looks", true, journal, log);
        Fake wallpaper = new Fake("wallpaper", false, journal, log);
        int[] heard = new int[1];
        journal.listen(() -> heard[0]++);

        looks.step();
        assertEquals("a step", 1, heard[0]);
        wallpaper.step();
        assertTrue(journal.undo());
        assertEquals("a step and its Undo", 3, heard[0]);
        wallpaper.refuseUndo = true;
        wallpaper.step();
        assertFalse(journal.undo());
        assertEquals("a refused Undo changes nothing", 4, heard[0]);
        wallpaper.steps.clear();
        journal.stepsWent();
        assertEquals("steps that went on their own", 5, heard[0]);
        assertEquals(EditJournal.RevertResult.DONE, journal.revertAsStep());
        int before = heard[0];
        assertTrue("a Revert", before > 5);
        assertEquals(EditJournal.RevertResult.DONE, journal.revert());
        assertTrue("leaving without keeping", heard[0] > before);
        before = heard[0];
        journal.unregister(looks);
        assertTrue("a domain that leaves", heard[0] > before);
        before = heard[0];
        wallpaper = new Fake("wallpaper", false, journal, log);
        assertTrue("one that comes in another's place, whose steps go", heard[0] > before);

        before = heard[0];
        journal.listen(null);
        wallpaper.step();
        assertEquals("nobody listens any more", before, heard[0]);
    }

    @Test
    public void undoWalksBackAcrossDomainsInTheOrderTheStepsWereMade() {
        Fake looks = new Fake("looks", true, journal, log);
        Fake widgets = new Fake("widgets", false, journal, log);
        Fake dock = new Fake("dock", false, journal, log);
        looks.step();
        widgets.step();
        dock.step();
        widgets.step();
        looks.step();

        assertEquals(5, journal.size());
        while (journal.undo()) { /* all of them */ }

        assertEquals("[undo looks2, undo widgets2, undo dock1, undo widgets1, undo looks1]", log.toString());
        assertFalse(journal.canUndo());
        assertFalse(journal.undo());
    }

    @Test
    public void aDomainThatDeclinesKeepsItsEntry() {
        Fake looks = new Fake("looks", true, journal, log);
        looks.step();
        looks.refuseUndo = true;

        assertFalse(journal.undo());
        assertEquals(1, journal.size());
        looks.refuseUndo = false;
        assertTrue(journal.undo());
        assertEquals(0, journal.size());
    }

    @Test
    public void aDomainUndoneThroughItsOwnButtonLeavesNothingToSkipOver() {
        Fake looks = new Fake("looks", true, journal, log);
        Fake dock = new Fake("dock", false, journal, log);
        looks.step();
        dock.step();
        dock.undoLast();
        log.clear();

        assertEquals(1, journal.size());
        assertTrue(journal.undo());
        assertEquals("[undo looks1]", log.toString());
    }

    @Test
    public void aStepSetFromOutsideInTheMiddleIsSkipped() {
        Fake looks = new Fake("looks", true, journal, log);
        Fake dock = new Fake("dock", false, journal, log);
        long first = looks.step();
        dock.step();
        looks.step();
        looks.steps.remove(Long.valueOf(first));   // the outside overrode what step 1 changed

        assertEquals(2, journal.size());
        assertTrue(journal.undo());
        assertTrue(journal.undo());
        assertFalse(journal.undo());
        assertEquals("[undo looks2, undo dock1]", log.toString());
    }

    @Test
    public void theJournalIsBoundedAndTheOldestStepIsForgotten() {
        Fake looks = new Fake("looks", true, journal, log);
        Fake dock = new Fake("dock", false, journal, log);
        for (int i = 0; i < EditJournal.MAX_ENTRIES; i++) (i % 2 == 0 ? looks : dock).step();
        assertEquals(EditJournal.MAX_ENTRIES, journal.size());
        assertTrue(log.isEmpty());

        dock.step();

        assertEquals(EditJournal.MAX_ENTRIES, journal.size());
        assertEquals("[forget looks1]", log.toString());
        assertFalse(looks.steps.contains(1L));
        int undone = 0;
        while (journal.undo()) undone++;
        assertEquals(EditJournal.MAX_ENTRIES, undone);
    }

    @Test
    public void revertAsksEveryDomainThatHasStepsAndEmptiesTheHistory() {
        Fake looks = new Fake("looks", true, journal, log);
        Fake widgets = new Fake("widgets", false, journal, log);
        Fake dock = new Fake("dock", false, journal, log);
        widgets.step();
        looks.step();
        widgets.step();

        assertEquals(EditJournal.RevertResult.DONE, journal.revert());

        assertEquals("[revert widgets, revert looks]", log.toString());
        assertFalse(journal.canUndo());
        assertEquals(EditJournal.RevertResult.NOTHING, journal.revert());
        assertTrue(dock.steps.isEmpty());
    }

    @Test
    public void aRevertKeptAsAStepCanBeUndoneRightAfter() {
        Fake looks = new Fake("looks", true, journal, log);
        Fake widgets = new Fake("widgets", false, journal, log);
        looks.revertKeepsStep = true;
        looks.step();
        widgets.step();

        journal.revert();
        assertEquals(1, journal.size());
        log.clear();
        assertTrue(journal.undo());
        assertEquals("[undo looks2]", log.toString());
    }

    @Test
    public void theRevertButtonIsOneStepOnTopOfTheOthers() {
        Fake looks = new Fake("looks", true, journal, log);
        Fake wallpaper = new Fake(EditJournal.DOMAIN_WALLPAPER, false, journal, log);
        wallpaper.step();
        looks.step();
        assertEquals(2, journal.changes());

        assertEquals(EditJournal.RevertResult.DONE, journal.revertAsStep());
        assertEquals("nothing left that Done would keep", 0, journal.changes());
        assertTrue(journal.canUndo());

        log.clear();
        assertTrue(journal.undo());
        assertEquals("one Undo brings it all back, the wallpaper last",
            "[undo looks2, undo wallpaper2]", log.toString());
        assertEquals("and the steps before it are there again", 2, journal.changes());
        assertTrue(journal.undo());
        assertEquals("[undo looks2, undo wallpaper2, undo looks1]", log.toString());
    }

    @Test
    public void theRevertButtonPutsTheOtherDomainsBackWhenOneRefuses() {
        Fake looks = new Fake("looks", true, journal, log);
        Fake dock = new Fake("dock", true, journal, log);
        looks.step();
        dock.step();
        dock.refuseRevert = true;

        assertEquals(EditJournal.RevertResult.REFUSED, journal.revertAsStep());

        assertEquals("[revert dock, revert looks]", log.toString());
        assertEquals(3, journal.size());
        assertEquals("what the Dock still holds is a change to keep or drop", 1, journal.changes());
        dock.refuseRevert = false;
        assertEquals(EditJournal.RevertResult.DONE, journal.revertAsStep());
        assertEquals(0, journal.changes());
    }

    /** A Workspace that stays open asks before it closes: once, not again for the widgets' sake. */
    @Test
    public void pagesThatRefuseForThemselvesAreAskedOnce() {
        Fake pages = new Fake(EditJournal.DOMAIN_PAGES, true, journal, log);
        Fake widgets = new Fake(EditJournal.DOMAIN_WIDGETS, true, journal, log);
        pages.step();
        widgets.step();
        pages.refuseRevert = true;

        assertEquals(EditJournal.RevertResult.REFUSED, journal.revertAsStep());

        assertEquals("[revert widgets, revert pages, revert widgets]", log.toString());
    }

    /** An app's widget landed while the window was rebuilt: its step comes before the pages have joined. */
    @Test
    public void aStepRecordedWhileTheOthersStillJoinKeepsTheirs() {
        EditJournal rebuilt = new EditJournal();
        rebuilt.restore("pages:1");
        rebuilt.joining(() -> {
            new Fake(EditJournal.DOMAIN_WIDGETS, true, rebuilt, log).step();
            assertEquals("asked for the count meanwhile", 2, rebuilt.size());
            Fake pages = new Fake(EditJournal.DOMAIN_PAGES, true, rebuilt, log);
            pages.steps.add(1L);
        });

        assertEquals(2, rebuilt.changes());
        assertTrue(rebuilt.undo());
        assertTrue(rebuilt.undo());
        assertEquals("[undo widgets1, undo pages1]", log.toString());
    }

    /** Leaving asks the widgets again after the pages: refused then, their edits are still counted. */
    @Test
    public void leavingKeepsTheStepsOfADomainThatRefusesOnItsSecondTurn() {
        Fake pages = new Fake(EditJournal.DOMAIN_PAGES, true, journal, log);
        int[] asked = {0};
        Fake widgets = new Fake(EditJournal.DOMAIN_WIDGETS, true, journal, log) {
            @Override public boolean revertAll() {
                return ++asked[0] < 2;
            }
        };
        pages.step();
        widgets.step();

        assertEquals(EditJournal.RevertResult.REFUSED, journal.revert());

        assertEquals("only what refused is left", 1, journal.changes());
        assertTrue("and Undo still has it", journal.undo());
    }

    @Test
    public void theRevertButtonDropsStepsThatCancelledOut() {
        Fake looks = new Fake("looks", true, journal, log);
        Fake dock = new Fake("dock", true, journal, log);
        looks.step();
        dock.step();
        dock.step();
        dock.asOpened = true;

        assertEquals(EditJournal.RevertResult.DONE, journal.revertAsStep());
        assertEquals(0, journal.changes());
        assertTrue("the Dock let its steps go", dock.steps.isEmpty());

        assertTrue(journal.undo());
        assertEquals("only the look's step is back", 1, journal.changes());
    }

    @Test
    public void aRevertIsStillOneStepInARebuiltWindow() {
        Fake looks = new Fake("looks", true, journal, log);
        Fake dock = new Fake("dock", true, journal, log);
        looks.step();
        dock.step();
        journal.revertAsStep();
        looks.step();

        EditJournal rebuilt = new EditJournal();
        rebuilt.restore(journal.save());
        Fake looksAgain = new Fake("looks", true, rebuilt, log);
        looksAgain.steps.addAll(looks.steps);
        Fake dockAgain = new Fake("dock", true, rebuilt, log);
        dockAgain.steps.addAll(dock.steps);

        assertEquals("only the step after the Revert", 1, rebuilt.changes());
        assertTrue(rebuilt.undo());
        assertEquals(0, rebuilt.changes());
        assertTrue(rebuilt.undo());
        assertEquals("the Revert went back whole", 2, rebuilt.changes());
    }

    @Test
    public void theCarryKeepsTheOrderOfTheDomainsThatSurviveARebuild() {
        Fake looks = new Fake("looks", true, journal, log);
        Fake pages = new Fake("pages", true, journal, log);
        Fake widgets = new Fake("widgets", false, journal, log);
        looks.step();
        widgets.step();
        pages.step();
        looks.step();

        String carried = journal.save();
        assertEquals("looks:1,pages:1,looks:2", carried);

        // The rebuilt window: a new journal and new domains that still hold the carried steps.
        EditJournal rebuilt = new EditJournal();
        List<String> log2 = new ArrayList<>();
        rebuilt.restore(carried);
        Fake looks2 = new Fake("looks", true, rebuilt, log2);
        Fake pages2 = new Fake("pages", true, rebuilt, log2);
        looks2.steps.add(1L);
        looks2.steps.add(2L);
        pages2.steps.add(1L);

        assertEquals(3, rebuilt.size());
        while (rebuilt.undo()) { /* all */ }
        assertEquals("[undo looks2, undo pages1, undo looks1]", log2.toString());
    }

    @Test
    public void aCarriedEntryTheNewDomainDoesNotHoldIsDropped() {
        EditJournal rebuilt = new EditJournal();
        rebuilt.restore("looks:1,looks:2");
        Fake looks = new Fake("looks", true, rebuilt, log);
        looks.steps.add(1L);

        assertEquals(1, rebuilt.size());
    }

    @Test
    public void aCarriedEntryWhoseDomainNeverComesBackIsDropped() {
        EditJournal rebuilt = new EditJournal();
        rebuilt.restore("looks:1,wallpaper:1");
        Fake looks = new Fake("looks", true, rebuilt, log);
        looks.steps.add(1L);

        assertEquals(1, rebuilt.size());
        assertEquals("looks:1", rebuilt.save());
    }

    @Test
    public void stepsAfterARestoreSitOnTopOfTheCarriedOnes() {
        EditJournal rebuilt = new EditJournal();
        rebuilt.restore("looks:1");
        Fake looks = new Fake("looks", true, rebuilt, log);
        looks.steps.add(1L);
        looks.next = 2;
        looks.step();

        assertEquals("looks:1,looks:2", rebuilt.save());
    }

    @Test
    public void malformedCarryLeavesTheJournalEmpty() {
        journal.restore("looks");
        assertEquals(0, journal.size());
        journal.restore("looks:x");
        assertEquals(0, journal.size());
        journal.restore(null);
        assertEquals("", journal.save());
    }

    @Test
    public void aReRegisteredDomainKeepsItsOwnEntries() {
        Fake dock = new Fake("dock", false, journal, log);
        dock.step();
        journal.register(dock);

        assertTrue(journal.undo());
        assertEquals("[undo dock1]", log.toString());
    }

    @Test
    public void rejectedDockRevertKeepsUndo() {
        Fake looks = new Fake("looks", true, journal, log);
        Fake dock = new Fake("dock", false, journal, log);
        looks.step();
        dock.step();
        dock.refuseRevert = true;

        assertEquals(EditJournal.RevertResult.REFUSED, journal.revert());

        // The Dock still holds its edit and Undo still reaches it; looks went back.
        assertEquals(1, journal.size());
        assertEquals(1, dock.steps.size());
        assertTrue(journal.undo());
        assertEquals("[revert dock, revert looks, undo dock1]", log.toString());
        // A later Revert tries the refused domain again.
        dock.step();
        dock.refuseRevert = false;
        assertEquals(EditJournal.RevertResult.DONE, journal.revert());
    }

    @Test
    public void revertRestoresWidgetAfterUndoEviction() {
        Fake widgets = new Fake("widgets", false, journal, log);
        Fake looks = new Fake("looks", true, journal, log);
        widgets.step();
        for (int i = 0; i < EditJournal.MAX_ENTRIES; i++) looks.step();
        // The widget move was evicted from the window and the widgets were told.
        assertEquals("[forget widgets1]", log.toString());
        log.clear();

        assertEquals(EditJournal.RevertResult.DONE, journal.revert());

        assertEquals("[revert looks, revert widgets]", log.toString());
    }

    @Test
    public void localDockUndosDoNotEvictLiveLookStep() {
        Fake looks = new Fake("looks", true, journal, log);
        Fake dock = new Fake("dock", false, journal, log);
        looks.step();
        for (int i = 0; i < EditJournal.MAX_ENTRIES - 1; i++) dock.step();
        // The Dock's own Undo button took 10 steps; their entries are dead.
        for (int i = 0; i < 10; i++) dock.steps.remove(dock.steps.size() - 1);

        dock.step();
        dock.step();

        assertTrue(log.isEmpty());
        assertTrue(looks.steps.contains(1L));
        assertEquals(EditJournal.MAX_ENTRIES - 10 + 2, journal.size());
    }

    @Test
    public void unregisterDropsTheDomainAndItsEntries() {
        Fake looks = new Fake("looks", true, journal, log);
        Fake dock = new Fake("dock", false, journal, log);
        looks.step();
        dock.step();

        journal.unregister(dock);

        assertEquals(1, journal.size());
        assertTrue(journal.undo());
        assertEquals("[undo looks1]", log.toString());
        assertEquals(EditJournal.RevertResult.DONE, journal.revert());
    }

    @Test
    public void aNewInstanceOfADomainDoesNotTakeTheOldOnesLiveEntries() {
        Fake first = new Fake("dock", false, journal, log);
        first.step();
        Fake second = new Fake("dock", false, journal, log);
        second.steps.add(1L);

        assertEquals("the old instance's token means nothing to the new one", 0, journal.size());
        assertFalse(journal.undo());
        assertTrue(log.isEmpty());
    }

    @Test
    public void aTouchedDomainIsStillAskedToRevertAfterARebuild() {
        Fake looks = new Fake("looks", true, journal, log);
        looks.step();
        // Its only step was undone through its own button: no entry left, the domain still touched.
        looks.steps.clear();
        String saved = journal.save();

        EditJournal rebuilt = new EditJournal();
        rebuilt.restore(saved);
        Fake again = new Fake("looks", true, rebuilt, log);

        assertEquals(EditJournal.RevertResult.DONE, rebuilt.revert());
        assertEquals("[revert looks]", log.toString());
    }

    @Test
    public void aTouchedDomainRegisteredBeforeTheRestoreIsAskedToo() {
        Fake looks = new Fake("looks", true, journal, log);
        looks.step();
        looks.steps.clear();
        String saved = journal.save();

        EditJournal rebuilt = new EditJournal();
        Fake again = new Fake("looks", true, rebuilt, log);
        rebuilt.restore(saved);

        assertEquals(EditJournal.RevertResult.DONE, rebuilt.revert());
        assertEquals("[revert looks]", log.toString());
    }

    @Test
    public void aSuccessfulRevertLetsTheDomainForgetItsSteps() {
        Fake looks = new Fake("looks", true, journal, log);
        looks.step();
        looks.step();
        looks.revertKeepsHistory = true;

        assertEquals(EditJournal.RevertResult.DONE, journal.revert());

        assertEquals("[revert looks, forget looks1, forget looks2]", log.toString());
        assertTrue(looks.steps.isEmpty());
        assertEquals(0, journal.size());
    }

    @Test
    public void aKeptRevertStepAtTheBoundNeverEvictsARefusedDomainsStep() {
        Fake dock = new Fake("dock", false, journal, log);
        Fake looks = new Fake("looks", true, journal, log);
        dock.step();
        for (int i = 0; i < EditJournal.MAX_ENTRIES - 1; i++) looks.step();
        dock.refuseRevert = true;
        looks.revertKeepsStep = true;

        assertEquals(EditJournal.RevertResult.REFUSED, journal.revert());

        assertTrue("the refused domain's step stays", dock.steps.contains(1L));
        assertFalse(log.contains("forget dock1"));
        assertEquals(2, journal.size());
    }

    @Test
    public void aDomainRegisteredAfterTheRestoreIsStillAskedOnceItsCarriedStepsAreUndone() {
        Fake pages = new Fake("pages", true, journal, log);
        pages.step();
        String saved = journal.save();

        EditJournal rebuilt = new EditJournal();
        rebuilt.restore(saved);
        Fake again = new Fake("pages", true, rebuilt, log);
        again.steps.add(1L);
        assertTrue(rebuilt.undo());

        assertEquals(EditJournal.RevertResult.DONE, rebuilt.revert());
        assertTrue(log.contains("revert pages"));
    }

    @Test
    public void aRevertWithARefusedDomainOwningEveryEntryKeepsAllOfThem() {
        Fake dock = new Fake("dock", false, journal, log);
        Fake looks = new Fake("looks", true, journal, log);
        looks.step();
        for (int i = 0; i < EditJournal.MAX_ENTRIES; i++) dock.step();
        log.clear();
        dock.refuseRevert = true;
        looks.revertKeepsStep = true;

        assertEquals(EditJournal.RevertResult.REFUSED, journal.revert());

        assertEquals("the refused domain keeps every step; the bound lets the kept revert step go",
            EditJournal.MAX_ENTRIES, journal.size());
        for (String line : log) assertFalse(line, line.startsWith("forget dock"));
    }

    @Test
    public void whatTwoDomainsRecordInAGroupIsOneStepForUndo() {
        Fake looks = new Fake("looks", true, journal, log);
        Fake widgets = new Fake("widgets", true, journal, log);
        widgets.step();
        journal.grouped(() -> {
            looks.step();
            widgets.step();
        });
        assertEquals("three entries, two Undo presses", 3, journal.size());
        log.clear();

        assertTrue(journal.undo());
        assertEquals("both parts back at once, newest first",
            java.util.Arrays.asList("undo widgets2", "undo looks1"), log);
        assertEquals(1, journal.size());
        assertTrue("the step before the group is its own", journal.undo());
        assertEquals(0, journal.size());
    }

    @Test
    public void aGroupThatRecordedOneStepIsAnOrdinaryStepAndDoesNotJoinTheOneBefore() {
        Fake looks = new Fake("looks", true, journal, log);
        Fake widgets = new Fake("widgets", true, journal, log);
        looks.step();
        journal.grouped(widgets::step);
        log.clear();

        assertTrue(journal.undo());
        assertEquals(java.util.Collections.singletonList("undo widgets1"), log);
        assertEquals(1, journal.size());
    }

    @Test
    public void aGroupStaysOneStepAcrossARebuild() {
        Fake looks = new Fake("looks", true, journal, log);
        Fake widgets = new Fake("widgets", true, journal, log);
        journal.grouped(() -> {
            looks.step();
            widgets.step();
        });
        String saved = journal.save();

        EditJournal rebuilt = new EditJournal();
        rebuilt.restore(saved);
        Fake looksAgain = new Fake("looks", true, rebuilt, log);
        Fake widgetsAgain = new Fake("widgets", true, rebuilt, log);
        looksAgain.steps.add(1L);
        widgetsAgain.steps.add(1L);
        log.clear();

        assertTrue(rebuilt.undo());
        assertEquals(0, rebuilt.size());
        assertEquals(2, log.size());
    }

    @Test
    public void aPartnerThatDeclinesStaysAsTheNextUndo() {
        Fake looks = new Fake("looks", true, journal, log);
        Fake widgets = new Fake("widgets", true, journal, log);
        journal.grouped(() -> {
            looks.step();
            widgets.step();
        });
        looks.refuseUndo = true;

        assertTrue(journal.undo());
        assertEquals(1, journal.size());
    }
}
