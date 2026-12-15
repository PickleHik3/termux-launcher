package com.termux.ai;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;

import com.termux.ai.LayeredMakeJob.Result;
import com.termux.ai.LayeredMakeJob.Step;
import com.termux.ai.LayeredMakeJob.SubjectResult;
import com.termux.ai.LayeredStore.Front;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

/** The making job end to end on fake ports and real files: what a caller sees is the steps, the files and the end. */
public class LayeredMakeJobTest {
    @Rule public final TemporaryFolder temp = new TemporaryFolder();

    private static final class Recorder implements LayeredMakeJob.Sink {
        final List<String> events = new ArrayList<>();
        final List<Step> steps = new ArrayList<>();
        final List<Integer> overall = new ArrayList<>();
        LayeredMakeJob.Summary done;
        String failedCode;
        String failedMessage;
        Step failedStep;
        boolean cancelled;

        @Override
        public void onStep(@NonNull Step step, int stepPercent, int overallPercent) {
            events.add(step.label + ":" + stepPercent);
            if (steps.isEmpty() || steps.get(steps.size() - 1) != step) steps.add(step);
            overall.add(overallPercent);
        }

        @Override
        public void onDone(@NonNull LayeredMakeJob.Summary summary) {
            done = summary;
        }

        @Override
        public void onFailed(@NonNull Step step, @NonNull String code, @NonNull String message) {
            failedStep = step;
            failedCode = code;
            failedMessage = message;
        }

        @Override
        public void onCancelled() {
            cancelled = true;
        }
    }

    private File root;
    private File photo;
    private final AtomicLong clock = new AtomicLong();

    @Before
    public void setUp() throws Exception {
        root = temp.newFolder("layered");
        photo = temp.newFile("holiday.JPG");
        Files.write(photo.toPath(), "pixels".getBytes("UTF-8"));
    }

    private File dir() {
        return new File(root, "l1");
    }

    private LayeredMakeJob job(LayeredFakePorts ports, Recorder sink, File source, float level) {
        return new LayeredMakeJob(dir(), source, true, level, ports, sink, () -> clock.addAndGet(5));
    }

    @Test
    public void reportsTheStepsInOrderWithAnOverallPercentThatOnlyGrows() {
        LayeredFakePorts ports = new LayeredFakePorts();
        Recorder sink = new Recorder();
        job(ports, sink, photo, Float.NaN).run();
        assertEquals(Arrays.asList(Step.DOWNLOAD, Step.DEPTH, Step.SUBJECT, Step.OBJECTS, Step.FILL, Step.SAVE),
            sink.steps);
        for (int i = 1; i < sink.overall.size(); i++) {
            assertTrue("overall fell at " + i, sink.overall.get(i) >= sink.overall.get(i - 1));
        }
        assertEquals(100, (int) sink.overall.get(sink.overall.size() - 1));
        assertTrue(sink.events.contains("download:60"));
        assertNotNull(sink.done);
        assertEquals(Arrays.asList("download", "depth", "subject", "harden", "objects", "fill"), ports.calls);
        for (int ms = 0; ms < sink.done.stepMs.length; ms++) assertTrue(sink.done.stepMs[ms] > 0L);
    }

    @Test
    public void aFallbackModelFetchedInTheSubjectStepShowsAsADownload() {
        LayeredFakePorts ports = new LayeredFakePorts();
        ports.subjectDownload = new int[] {0, 40, 100};
        Recorder sink = new Recorder();
        job(ports, sink, photo, Float.NaN).run();
        int subject = sink.events.indexOf("subject:0");
        int fetched = sink.events.lastIndexOf("download:40");
        assertTrue("the fallback's percent is reported", subject >= 0 && fetched > subject);
        assertTrue(sink.events.indexOf("subject:50") > fetched);
        for (int i = 1; i < sink.overall.size(); i++) {
            assertTrue("overall fell at " + i, sink.overall.get(i) >= sink.overall.get(i - 1));
        }
        assertNotNull(sink.done);
    }

    @Test
    public void savesTheDepthSubjectBackgroundAndChoices() throws Exception {
        LayeredFakePorts ports = new LayeredFakePorts();
        Recorder sink = new Recorder();
        job(ports, sink, photo, Float.NaN).run();
        assertTrue(new File(dir(), "photo.jpg").isFile());
        assertTrue(new File(dir(), "depth.png").isFile());
        assertTrue(new File(dir(), "subject.png").isFile());
        assertTrue(new File(dir(), "background.png").isFile());
        LayeredStore.Choices choices = LayeredStore.readChoices(dir());
        assertNotNull(choices);
        assertTrue(choices.made);
        assertEquals(Front.SUBJECT, choices.front);
        assertEquals(TaiModelCatalog.ORMBG_ID, choices.model);
        assertFalse(choices.empty);
        assertTrue(LayeredStore.isMade(dir()));
        assertEquals(1, LayeredStore.listIn(root).size());
        LayeredStore.deleteIn(root, "l1");
        assertFalse(dir().exists());
    }

    @Test
    public void aPhoneWithNoSubjectModelCutsTheDepthMapAndRequestsOnlyTheDepthModel() {
        LayeredFakePorts ports = new LayeredFakePorts();
        ports.remembered = TaiSubjectChoice.Outcome.NONE;
        Recorder sink = new Recorder();
        job(ports, sink, photo, 0.4f).run();
        assertEquals(1, ports.sets.size());
        assertEquals(1, ports.sets.get(0).members.size());
        assertEquals(LayeredFakePorts.DEPTH_MODEL, ports.sets.get(0).members.get(0).modelId);
        assertEquals(0, ports.count("subject"));
        assertEquals(Arrays.asList(0.4f), ports.cutLevels);
        assertNotNull(sink.done);
        assertEquals(Front.DEPTH, sink.done.choices.front);
        assertEquals(0.4f, sink.done.choices.level, 0f);
        assertEquals("", sink.done.choices.model);
    }

    @Test
    public void aSubjectRunOutOfMemoryFallsBackToTheDepthCutAndSaysSo() {
        LayeredFakePorts ports = new LayeredFakePorts();
        ports.subjectResult = new SubjectResult(false, false, "insufficient_memory", "no", "u2net");
        Recorder sink = new Recorder();
        job(ports, sink, photo, Float.NaN).run();
        assertEquals(1, ports.count("subject"));
        assertEquals(1, ports.count("cut"));
        assertTrue(Float.isNaN(ports.cutLevels.get(0)));
        assertNotNull(sink.done);
        assertEquals(Front.DEPTH, sink.done.choices.front);
        assertEquals(0.5f, sink.done.choices.level, 0f);
        assertEquals(Front.DEPTH, LayeredStore.readChoices(dir()).front);
    }

    @Test
    public void theSubjectMaskIsHardenedBeforeTheFillAndTheChoicesSayHard() {
        LayeredFakePorts ports = new LayeredFakePorts();
        Recorder sink = new Recorder();
        job(ports, sink, photo, Float.NaN).run();
        assertTrue(ports.calls.indexOf("harden") > ports.calls.indexOf("subject"));
        assertTrue(ports.calls.indexOf("harden") < ports.calls.indexOf("fill"));
        assertTrue(LayeredStore.readChoices(dir()).hard);
    }

    @Test
    public void theDepthCutPathSavesAHardMaskToo() {
        LayeredFakePorts ports = new LayeredFakePorts();
        ports.remembered = TaiSubjectChoice.Outcome.NONE;
        Recorder sink = new Recorder();
        job(ports, sink, photo, 0.4f).run();
        assertEquals(1, ports.count("cut"));
        assertTrue(sink.done.choices.hard);
        assertTrue(LayeredStore.readChoices(dir()).hard);
    }

    @Test
    public void aPhotoMadeWithASoftMaskIsRemadeFromItsSavedPhoto() throws Exception {
        File dir = dir();
        assertTrue(dir.mkdirs());
        Files.write(new File(dir, "photo.jpg").toPath(), "pixels".getBytes("UTF-8"));
        Files.write(new File(dir, "depth.png").toPath(), "depth".getBytes("UTF-8"));
        Files.write(new File(dir, "subject.png").toPath(), "old".getBytes("UTF-8"));
        Files.write(new File(dir, "background.png").toPath(), "old".getBytes("UTF-8"));
        LayeredStore.writeChoices(dir, new LayeredStore.Choices(Front.SUBJECT, "ormbg", Float.NaN, false, true, 1L));
        assertFalse(LayeredStore.readChoices(dir).hard);
        LayeredFakePorts ports = new LayeredFakePorts();
        Recorder sink = new Recorder();
        job(ports, sink, null, Float.NaN).run();
        assertNotNull(sink.done);
        assertEquals(1, ports.count("subject"));
        assertEquals(1, ports.count("harden"));
        assertEquals(1, ports.count("fill"));
        assertEquals(0, ports.count("depth"));
        assertTrue(LayeredStore.readChoices(dir).hard);
        assertEquals("filled", new String(Files.readAllBytes(new File(dir, "background.png").toPath()), "UTF-8"));
    }

    @Test
    public void aSubjectFailureThatIsNotMemoryFailsWithAPlainReason() {
        LayeredFakePorts ports = new LayeredFakePorts();
        ports.subjectResult = new SubjectResult(false, false, "photo_unreadable", "x", "");
        Recorder sink = new Recorder();
        job(ports, sink, photo, Float.NaN).run();
        assertEquals(Step.SUBJECT, sink.failedStep);
        assertEquals("photo_unreadable", sink.failedCode);
        assertEquals(MakeFailure.Cause.PHOTO, MakeFailure.of(sink.failedCode).cause);
        assertEquals(0, ports.count("cut"));
        assertFalse(new File(dir(), "subject.png").exists());
    }

    @Test
    public void aPhotoWithNoUsableFrontCompletesMarkedEmptyWithTheBackgroundTheSamePhoto() throws Exception {
        LayeredFakePorts ports = new LayeredFakePorts();
        ports.inspectResult = new LayeredMakeJob.MaskResult(true, "", "", true, Float.NaN);
        Recorder sink = new Recorder();
        job(ports, sink, photo, Float.NaN).run();
        assertNotNull(sink.done);
        assertTrue(sink.done.choices.empty);
        assertTrue(LayeredStore.readChoices(dir()).empty);
        assertTrue(ports.lastFillMaskNull);
        assertTrue(LayeredStore.isMade(dir()));
        assertEquals(Files.readAllBytes(photo.toPath()).length, new File(dir(), "background.png").length());
    }

    @Test
    public void aSubjectTheModelIsUnsureOfBecomesADepthCutThatStillTakesTaps() {
        LayeredFakePorts ports = new LayeredFakePorts();
        ports.inspectResult = new LayeredMakeJob.MaskResult(true, "", "", false, Float.NaN, true);
        Recorder sink = new Recorder();
        job(ports, sink, photo, Float.NaN).run();
        assertNotNull(sink.done);
        assertEquals("the depth map is cut instead", 1, ports.count("cut"));
        LayeredStore.Choices saved = LayeredStore.readChoices(dir());
        assertNotNull(saved);
        assertEquals(LayeredStore.Front.DEPTH, saved.front);
        assertEquals("no model's subject stands behind the cut", "", saved.model);
        assertFalse(saved.foundSubject());
        assertFalse(Float.isNaN(saved.level));
        assertEquals("the tap models are on the phone: the objects are found", 1, ports.count("objects"));
        assertTrue(LayeredStore.isMade(dir()));
    }

    @Test
    public void aFailedDownloadGivesAPlainReasonAndARetryCompletesSkippingWhatIsDone() {
        LayeredFakePorts ports = new LayeredFakePorts();
        ports.downloadResult = Result.failed("download_failed", "raw");
        Recorder first = new Recorder();
        job(ports, first, photo, Float.NaN).run();
        assertEquals(Step.DOWNLOAD, first.failedStep);
        assertEquals("download_failed", first.failedCode);
        assertEquals(MakeFailure.Cause.CONNECTION, MakeFailure.of(first.failedCode).cause);
        assertNull(first.done);
        assertTrue(dir().isDirectory());

        ports.downloadResult = Result.ok();
        Recorder retry = new Recorder();
        job(ports, retry, null, Float.NaN).run();
        assertNotNull(retry.done);
        assertTrue(LayeredStore.isMade(dir()));
    }

    @Test
    public void aRetryAfterAFailedStepSkipsTheStepsWhoseFilesAreThere() {
        LayeredFakePorts ports = new LayeredFakePorts();
        ports.subjectResult = new SubjectResult(false, false, "run_failed", "The run failed.", "");
        Recorder first = new Recorder();
        job(ports, first, photo, Float.NaN).run();
        assertEquals(Step.SUBJECT, first.failedStep);
        assertEquals("run_failed", first.failedCode);
        assertEquals(1, ports.count("depth"));

        ports.subjectResult = new SubjectResult(true, false, "", "", TaiModelCatalog.U2NET_SUBJECT_ID);
        Recorder retry = new Recorder();
        job(ports, retry, null, Float.NaN).run();
        assertNotNull(retry.done);
        assertEquals(1, ports.count("depth"));
        assertEquals(2, ports.count("subject"));
        assertEquals(2, ports.count("download"));
        assertEquals(TaiModelCatalog.U2NET_SUBJECT_ID, retry.done.choices.model);
        assertEquals(Arrays.asList(Step.SUBJECT, Step.OBJECTS, Step.FILL, Step.SAVE),
            retry.steps.subList(retry.steps.size() - 4, retry.steps.size()));
    }

    @Test
    public void aCrashInTheJobNamesTheExceptionAndWhereItWasThrown() {
        String detail = LayeredMakeJob.crashDetail(new IllegalStateException("bad"));
        assertTrue(detail, detail.startsWith("IllegalStateException: bad at "));
        assertTrue(detail, detail.contains("LayeredMakeJobTest"));
    }

    @Test
    public void aFailedFillRetriesAndOnlyFillsAgain() {
        LayeredFakePorts ports = new LayeredFakePorts();
        ports.fillResult = Result.failed("out_of_memory", "");
        Recorder first = new Recorder();
        job(ports, first, photo, Float.NaN).run();
        assertEquals(Step.FILL, first.failedStep);
        assertEquals(MakeFailure.Cause.MEMORY, MakeFailure.of(first.failedCode).cause);
        assertFalse(new File(dir(), "background.png").exists());
        ports.fillResult = Result.ok();
        Recorder retry = new Recorder();
        job(ports, retry, null, Float.NaN).run();
        assertNotNull(retry.done);
        assertEquals(1, ports.count("depth"));
        assertEquals(1, ports.count("subject"));
        assertEquals(1, ports.count("download"));
        assertEquals(2, ports.count("fill"));
    }

    @Test
    public void cancelAtAnyStepLeavesNoFolderBehind() {
        for (Step step : new Step[] {Step.DOWNLOAD, Step.DEPTH, Step.SUBJECT, Step.OBJECTS, Step.FILL}) {
            File sub = new File(root, "c" + step.ordinal());
            LayeredFakePorts ports = new LayeredFakePorts();
            Recorder sink = new Recorder();
            LayeredMakeJob[] holder = new LayeredMakeJob[1];
            Runnable cancel = () -> holder[0].cancel();
            switch (step) {
                case DOWNLOAD: ports.inDownload = cancel; break;
                case DEPTH: ports.inDepth = cancel; break;
                case SUBJECT: ports.inSubject = cancel; break;
                case OBJECTS: ports.inObjects = cancel; break;
                default: ports.inFill = cancel; break;
            }
            holder[0] = new LayeredMakeJob(sub, photo, true, Float.NaN, ports, sink, () -> 1L);
            holder[0].run();
            assertTrue("cancelled at " + step, sink.cancelled);
            assertNull(sink.done);
            assertNull(sink.failedCode);
            assertFalse("folder left after cancel at " + step, sub.exists());
            assertEquals(Arrays.asList(step), ports.cancelled);
        }
    }

    @Test
    public void cancelBeforeItStartsLeavesNothingAndNeverCallsAPort() {
        LayeredFakePorts ports = new LayeredFakePorts();
        ports.forbidden = true;
        Recorder sink = new Recorder();
        LayeredMakeJob job = job(ports, sink, photo, Float.NaN);
        job.cancel();
        job.run();
        assertTrue(sink.cancelled);
        assertFalse(dir().exists());
    }

    @Test
    public void aStepThatReportsCancelledEndsTheMakeCancelled() {
        LayeredFakePorts ports = new LayeredFakePorts();
        ports.depthResult = Result.cancelled();
        Recorder sink = new Recorder();
        job(ports, sink, photo, Float.NaN).run();
        assertTrue(sink.cancelled);
        assertFalse(dir().exists());
    }

    @Test
    public void aMadePhotoOpensWithoutRunningAnyPort() {
        LayeredFakePorts ports = new LayeredFakePorts();
        job(ports, new Recorder(), photo, Float.NaN).run();
        assertTrue(LayeredStore.isMade(dir()));

        LayeredFakePorts none = new LayeredFakePorts();
        none.forbidden = true;
        Recorder sink = new Recorder();
        job(none, sink, null, Float.NaN).run();
        assertNotNull(sink.done);
        assertTrue(sink.done.choices.made);
        assertTrue(none.calls.isEmpty());
    }

    @Test
    public void theObjectsStepSavesTheTapFeaturesOnlyForASubjectModelFront() {
        LayeredFakePorts ports = new LayeredFakePorts();
        job(ports, new Recorder(), photo, Float.NaN).run();
        assertTrue(new File(dir(), SamEmbedding.FILE).isFile());
        assertTrue(ports.calls.indexOf("objects") > ports.calls.indexOf("harden"));
        assertTrue(ports.calls.indexOf("objects") < ports.calls.indexOf("fill"));

        LayeredFakePorts depthCut = new LayeredFakePorts();
        depthCut.remembered = TaiSubjectChoice.Outcome.NONE;
        Recorder sink = new Recorder();
        new LayeredMakeJob(new File(root, "cut"), photo, true, Float.NaN, depthCut, sink, () -> clock.addAndGet(5)).run();
        assertNotNull(sink.done);
        assertEquals(0, depthCut.count("objects"));
        assertFalse(sink.steps.contains(Step.OBJECTS));
        assertFalse(new File(new File(root, "cut"), SamEmbedding.FILE).exists());
    }

    @Test
    public void aFailedObjectsStepStillMakesThePhotoAndLeavesNoFeatures() {
        LayeredFakePorts ports = new LayeredFakePorts();
        ports.objectsResult = Result.failed("insufficient_memory", "");
        Recorder sink = new Recorder();
        job(ports, sink, photo, Float.NaN).run();
        assertNotNull("the tap tool runs the encoder on its first tap instead", sink.done);
        assertNull(sink.failedCode);
        assertTrue(LayeredStore.isMade(dir()));
        assertFalse(new File(dir(), SamEmbedding.FILE).exists());
    }

    @Test
    public void aMadePhotoWithSavedTapsReopensAsItWasWithoutRunningAnyPort() throws Exception {
        LayeredFakePorts ports = new LayeredFakePorts();
        job(ports, new Recorder(), photo, Float.NaN).run();
        LayeredStore.Choices made = LayeredStore.readChoices(dir());
        List<LayeredTaps.Tap> taps = Arrays.asList(new LayeredTaps.Tap(1, 0.2f, 0.3f, true),
            new LayeredTaps.Tap(2, 0.6f, 0.4f, false));
        LayeredStore.writeChoices(dir(), made.withTaps(taps, false));

        LayeredFakePorts none = new LayeredFakePorts();
        none.forbidden = true;
        Recorder sink = new Recorder();
        job(none, sink, null, Float.NaN).run();
        assertNotNull(sink.done);
        assertEquals(taps, sink.done.choices.taps);
        assertTrue(none.calls.isEmpty());
    }

    @Test
    public void aRemakeOfASoftMaskStartsWithNoTaps() throws Exception {
        LayeredFakePorts ports = new LayeredFakePorts();
        job(ports, new Recorder(), photo, Float.NaN).run();
        LayeredStore.Choices made = LayeredStore.readChoices(dir());
        LayeredStore.writeChoices(dir(), new LayeredStore.Choices(made.front, made.model, made.level, made.empty,
            true, made.createdAtMs, false, made.clock, false, true, Arrays.asList(new LayeredTaps.Tap(1, 0.5f, 0.5f, true))));
        Recorder sink = new Recorder();
        job(new LayeredFakePorts(), sink, null, Float.NaN).run();
        assertNotNull(sink.done);
        assertTrue("a new subject mask has no taps on it", sink.done.choices.taps.isEmpty());
    }

    @Test
    public void noPhotoIsABadRequest() {
        LayeredFakePorts ports = new LayeredFakePorts();
        Recorder sink = new Recorder();
        job(ports, sink, null, Float.NaN).run();
        assertEquals("bad_request", sink.failedCode);
    }

    @Test
    public void aSecondCancelOrAnEventAfterTheEndIsIgnored() {
        LayeredFakePorts ports = new LayeredFakePorts();
        Recorder sink = new Recorder();
        LayeredMakeJob job = job(ports, sink, photo, Float.NaN);
        job.run();
        int before = sink.events.size();
        job.cancel();
        job.run();
        assertEquals(before, sink.events.size());
        assertTrue(LayeredStore.isMade(dir()));
    }
}
