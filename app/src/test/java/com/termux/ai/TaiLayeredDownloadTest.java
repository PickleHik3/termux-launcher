package com.termux.ai;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.termux.ai.TaiLayeredDownload.State;
import com.termux.ai.TaiLayeredDownload.Transfer;
import com.termux.ai.TaiSubjectChoice.Outcome;

/** The set download at its seam: a fake downloader answers each poll from a script. */
public class TaiLayeredDownloadTest {
    private static final String DA3 = TaiModelCatalog.DEPTH_ANYTHING_3_SMALL_ID;
    private static final String ORMBG = TaiModelCatalog.ORMBG_ID;
    private static final String ENC = TaiModelCatalog.SAM2_TINY_ENCODER_ID;
    private static final String DEC = TaiModelCatalog.SAM2_TINY_DECODER_ID;
    private static final long DA3_BYTES = 55_035_456L;
    private static final long ORMBG_BYTES = 176_240_148L;

    private static class FakePort implements TaiLayeredDownload.Port {
        final Set<String> installed = new HashSet<>();
        final Map<String, Deque<Transfer>> script = new HashMap<>();
        final Map<String, Transfer> last = new HashMap<>();
        final List<String> started = new ArrayList<>();
        final List<String> resumed = new ArrayList<>();
        final List<String> cancelled = new ArrayList<>();
        final Set<String> startFails = new HashSet<>();
        int pauses;

        FakePort script(String id, Transfer... transfers) {
            script.put(id, new ArrayDeque<>(Arrays.asList(transfers)));
            return this;
        }

        @Override public boolean installed(String modelId) { return installed.contains(modelId); }

        @Override public boolean start(String modelId) {
            started.add(modelId);
            return !startFails.contains(modelId);
        }

        @Override public Transfer transfer(String modelId) {
            Deque<Transfer> queue = script.get(modelId);
            if (queue != null && !queue.isEmpty()) last.put(modelId, queue.poll());
            Transfer transfer = last.get(modelId);
            if (transfer != null && transfer.state == State.INSTALLED) installed.add(modelId);
            return transfer;
        }

        @Override public void resume(String modelId) { resumed.add(modelId); }

        @Override public void cancel(String modelId) { cancelled.add(modelId); }

        @Override public void pause() { pauses++; }
    }

    private static final class Heard implements TaiLayeredDownload.Listener {
        long startBytes = -1L;
        long startSet = -1L;
        int starts;
        final List<Long> done = new ArrayList<>();

        @Override public void onStart(long bytesToFetch, long setBytes) {
            starts++;
            startBytes = bytesToFetch;
            startSet = setBytes;
        }

        @Override public void onProgress(long doneBytes, long bytesToFetch) { done.add(doneBytes); }
    }

    private static Transfer running(long read, long total) {
        return new Transfer(State.RUNNING, read, total, "", false);
    }

    private static Transfer installedAt(long bytes) {
        return new Transfer(State.INSTALLED, bytes, bytes, "", false);
    }

    private static Transfer failed(String error, boolean noSpace) {
        return new Transfer(State.FAILED, 0L, 0L, error, noSpace);
    }

    private static TaiLayeredSet depthAndOrmbg() {
        return TaiLayeredSet.of(DA3, Outcome.UNKNOWN);
    }

    @Test
    public void aCompleteSetStartsNothingAndSaysSo() {
        FakePort port = new FakePort();
        TaiLayeredSet set = depthAndOrmbg();
        for (TaiLayeredSet.Member member : set.members) port.installed.add(member.modelId);
        Heard heard = new Heard();
        TaiLayeredDownload.Result result = new TaiLayeredDownload(port).run(set, false, heard, () -> false);
        assertTrue(result.ok);
        assertTrue(port.started.isEmpty());
        assertEquals(0L, heard.startBytes);
        assertEquals(set.totalBytes, heard.startSet);
    }

    @Test
    public void oneSizeIsStatedBeforeAnythingStartsAndOneFigureGrowsToIt() {
        FakePort port = new FakePort()
            .script(DA3, running(0, DA3_BYTES), running(DA3_BYTES / 2, DA3_BYTES), installedAt(DA3_BYTES))
            .script(ORMBG, running(ORMBG_BYTES / 4, ORMBG_BYTES), running(ORMBG_BYTES / 2, ORMBG_BYTES),
                installedAt(ORMBG_BYTES))
            .script(ENC, running(0, 80_278_528L), installedAt(80_278_528L))
            .script(DEC, installedAt(16_968_160L));
        TaiLayeredSet set = depthAndOrmbg();
        Heard heard = new Heard();
        TaiLayeredDownload.Result result = new TaiLayeredDownload(port).run(set, false, heard, () -> false);
        assertTrue(result.code, result.ok);
        assertEquals(1, heard.starts);
        assertEquals(set.totalBytes, heard.startBytes);
        assertEquals(set.totalBytes, heard.startSet);
        // Everything was queued before the first poll.
        assertEquals(Arrays.asList(DA3, ORMBG, ENC, DEC), port.started);
        // The figure only grows and ends at the whole.
        long previous = -1L;
        for (long value : heard.done) {
            assertTrue(value > previous);
            previous = value;
        }
        assertEquals(set.totalBytes, (long) heard.done.get(heard.done.size() - 1));
        assertEquals(set.totalBytes, result.doneBytes);
        // The first figure sums the models' bytes so far: 0 + 1/4 of ormbg + 0 + all of the decoder.
        assertEquals(ORMBG_BYTES / 4 + 16_968_160L, (long) heard.done.get(0));
    }

    @Test
    public void aFigureNeverMovesBackwardWhenATransferRestarts() {
        FakePort port = new FakePort()
            .script(DA3, running(DA3_BYTES / 2, DA3_BYTES), running(DA3_BYTES / 10, DA3_BYTES), installedAt(DA3_BYTES));
        TaiLayeredSet set = TaiLayeredSet.of(DA3, Outcome.NONE);
        Heard heard = new Heard();
        assertTrue(new TaiLayeredDownload(port).run(set, false, heard, () -> false).ok);
        long previous = -1L;
        for (long value : heard.done) {
            assertTrue(value > previous);
            previous = value;
        }
    }

    @Test
    public void onlyWhatIsMissingIsStatedAndFetched() {
        FakePort port = new FakePort().script(ORMBG, installedAt(ORMBG_BYTES));
        port.installed.addAll(Arrays.asList(DA3, ENC, DEC));
        TaiLayeredSet set = depthAndOrmbg();
        Heard heard = new Heard();
        assertTrue(new TaiLayeredDownload(port).run(set, false, heard, () -> false).ok);
        assertEquals(ORMBG_BYTES, heard.startBytes);
        assertEquals(set.totalBytes, heard.startSet);
        assertEquals(Arrays.asList(ORMBG), port.started);
    }

    @Test
    public void aFailedHashIsReportedPlainlyAndTheOthersAreLeftToFinish() {
        FakePort port = new FakePort()
            .script(DA3, installedAt(DA3_BYTES))
            .script(ORMBG, running(10, ORMBG_BYTES), failed("Downloaded model failed SHA-256 verification.", false))
            .script(ENC, running(5, 80_278_528L))
            .script(DEC, running(5, 16_968_160L));
        TaiLayeredDownload.Result result = new TaiLayeredDownload(port).run(depthAndOrmbg(), true, new Heard(), () -> false);
        assertFalse(result.ok);
        assertEquals("hash_mismatch", result.code);
        assertEquals(ORMBG, result.modelId);
        assertTrue(result.message, result.message.contains("did not pass its check"));
        assertTrue(port.cancelled.isEmpty());
    }

    @Test
    public void anyOtherFailureIsADownloadFailureThatAnotherRunContinues() {
        FakePort port = new FakePort().script(DA3, failed("connection reset", false));
        TaiLayeredDownload.Result result = new TaiLayeredDownload(port).run(TaiLayeredSet.of(DA3, Outcome.NONE), true,
            new Heard(), () -> false);
        assertEquals("download_failed", result.code);
        assertTrue(result.message, result.message.contains("Download again"));
    }

    @Test
    public void aFullDiskIsReportedAsNoSpace() {
        FakePort port = new FakePort().script(DA3, failed("", true));
        assertEquals("no_space", new TaiLayeredDownload(port).run(TaiLayeredSet.of(DA3, Outcome.NONE), true,
            new Heard(), () -> false).code);
        FakePort paused = new FakePort().script(DA3, new Transfer(State.PAUSED_WAITING, 1, 2, "", true));
        assertEquals("no_space", new TaiLayeredDownload(paused).run(TaiLayeredSet.of(DA3, Outcome.NONE), true,
            new Heard(), () -> false).code);
    }

    @Test
    public void aDownloadThatCannotBeQueuedFailsBeforeAnyPoll() {
        FakePort port = new FakePort();
        port.startFails.add(ORMBG);
        TaiLayeredDownload.Result result = new TaiLayeredDownload(port).run(depthAndOrmbg(), true, new Heard(), () -> false);
        assertEquals("download_start_failed", result.code);
        assertEquals(ORMBG, result.modelId);
        assertEquals(0, port.pauses);
    }

    @Test
    public void aTransferPausedForTheNetworkIsResumedOnlyWhenMobileDataIsAllowed() {
        Transfer paused = new Transfer(State.PAUSED_AUTO, 100, ORMBG_BYTES, "", false);
        FakePort allowed = new FakePort().script(DA3, paused, installedAt(DA3_BYTES));
        TaiLayeredDownload.Result result = new TaiLayeredDownload(allowed).run(TaiLayeredSet.of(DA3, Outcome.NONE), true,
            new Heard(), () -> false);
        assertTrue(result.ok);
        assertEquals(Arrays.asList(DA3), allowed.resumed);

        FakePort refused = new FakePort().script(DA3, paused, installedAt(DA3_BYTES));
        TaiLayeredDownload.Result waiting = new TaiLayeredDownload(refused).run(TaiLayeredSet.of(DA3, Outcome.NONE),
            false, new Heard(), () -> false);
        assertEquals("download_paused", waiting.code);
        assertTrue(refused.resumed.isEmpty());
    }

    @Test
    public void aTransferThePersonPausedIsNotResumedForThem() {
        FakePort port = new FakePort().script(DA3, new Transfer(State.PAUSED_WAITING, 1, 2, "", false));
        TaiLayeredDownload.Result result = new TaiLayeredDownload(port).run(TaiLayeredSet.of(DA3, Outcome.NONE), true,
            new Heard(), () -> false);
        assertEquals("download_paused", result.code);
        assertTrue(port.resumed.isEmpty());
    }

    @Test
    public void anInterruptedDownloadContinuesWhereItStoppedOnTheNextRun() {
        // First run: the depth model lands, ormbg fails part-way.
        FakePort port = new FakePort()
            .script(DA3, installedAt(DA3_BYTES))
            .script(ORMBG, running(100, ORMBG_BYTES), failed("connection reset", false))
            .script(ENC, installedAt(80_278_528L))
            .script(DEC, installedAt(16_968_160L));
        TaiLayeredSet set = depthAndOrmbg();
        assertEquals("download_failed", new TaiLayeredDownload(port).run(set, true, new Heard(), () -> false).code);
        // Second run: only ormbg is missing; it is queued again (the downloader continues its partial file).
        port.started.clear();
        port.script(ORMBG, running(ORMBG_BYTES / 2, ORMBG_BYTES), installedAt(ORMBG_BYTES));
        port.last.remove(ORMBG);
        Heard heard = new Heard();
        TaiLayeredDownload.Result result = new TaiLayeredDownload(port).run(set, true, heard, () -> false);
        assertTrue(result.code, result.ok);
        assertEquals(Arrays.asList(ORMBG), port.started);
        assertEquals(ORMBG_BYTES, heard.startBytes);
        assertEquals(ORMBG_BYTES, (long) heard.done.get(heard.done.size() - 1));
    }

    @Test
    public void aCancelStopsEveryTransferThatIsNotInstalledAndReportsCancelled() {
        FakePort port = new FakePort()
            .script(DA3, installedAt(DA3_BYTES))
            .script(ORMBG, running(10, ORMBG_BYTES))
            .script(ENC, running(10, 80_278_528L))
            .script(DEC, running(10, 16_968_160L));
        int[] polls = {0};
        TaiLayeredDownload.Result result = new TaiLayeredDownload(port).run(depthAndOrmbg(), true, new Heard(),
            () -> ++polls[0] > 1);
        assertTrue(result.cancelled);
        assertFalse(result.ok);
        assertEquals("cancelled", result.code);
        assertEquals(Arrays.asList(ORMBG, ENC, DEC), port.cancelled);
    }

    @Test
    public void aRecordThatVanishesAfterBeingSeenFailsButOneThatNeverAppearedDoesNot() {
        // After the one scripted poll the record is gone.
        FakePort gone = new FakePort() {
            int calls;

            @Override public Transfer transfer(String modelId) {
                return calls++ == 0 ? running(1, 2) : null;
            }
        };
        assertEquals("download_failed", new TaiLayeredDownload(gone).run(TaiLayeredSet.of(DA3, Outcome.NONE), true,
            new Heard(), () -> false).code);
        // A record that has not appeared yet is waited for.
        FakePort late = new FakePort() {
            int calls;

            @Override public Transfer transfer(String modelId) {
                return calls++ < 2 ? null : installedAt(DA3_BYTES);
            }
        };
        assertTrue(new TaiLayeredDownload(late).run(TaiLayeredSet.of(DA3, Outcome.NONE), true, new Heard(), () -> false).ok);
    }
}
