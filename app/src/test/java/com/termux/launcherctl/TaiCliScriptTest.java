package com.termux.launcherctl;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Assume;
import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * resources/bin/tai and the script LauncherCtlApiServer installs are two copies of one program.
 * Other parts of the two have drifted (runtime tiers, logs); the speak command must not.
 */
public class TaiCliScriptTest {

    private static final String PREFIX = "/data/data/com.termux/files/usr";

    private static String resourceScript() throws Exception {
        String[] candidates = {
            "../resources/bin/tai",
            "resources/bin/tai",
            System.getProperty("user.dir") + "/../resources/bin/tai",
            System.getProperty("user.dir") + "/resources/bin/tai",
        };
        for (String path : candidates) {
            File file = new File(path);
            if (file.isFile()) return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
        }
        Assume.assumeTrue("resources/bin/tai not found from " + System.getProperty("user.dir"), false);
        return "";
    }

    /** The text from the line starting with {@code from} up to, not including, the line starting with {@code to}. */
    private static String section(String script, String from, String to) {
        int a = script.indexOf("\n" + from);
        int b = script.indexOf("\n" + to, a + 1);
        assertTrue("missing section " + from.trim(), a >= 0 && b > a);
        return script.substring(a, b);
    }

    @Test
    public void shebangUsesTheGivenBinPrefix() {
        assertTrue(LauncherCtlApiServer.taiCliScript(PREFIX).startsWith("#!" + PREFIX + "/sh\n"));
    }

    @Test
    public void speakCommandMatchesResourceCopy() throws Exception {
        String file = resourceScript();
        String java = LauncherCtlApiServer.taiCliScript(PREFIX);
        assertEquals(section(file, "  speak)", "  image)"), section(java, "  speak)", "  image)"));
    }

    @Test
    public void subjectCommandMatchesResourceCopyAndTakesModelAndAuto() throws Exception {
        String file = section(resourceScript(), "  subject)", "  doctor)");
        String java = section(LauncherCtlApiServer.taiCliScript(PREFIX), "  subject)", "  doctor)");
        assertEquals(file, java);
        assertTrue(java.contains("--model) shift;"));
        assertTrue(java.contains("cpu|gpu|auto"));
        assertTrue(java.contains("ormbg|u2net|sam2-encoder"));
        assertFalse(java.contains("birefnet"));
        assertFalse(java.contains("dis-isnet"));
        // No accelerator is sent unless one is given: the phone's own choice follows.
        assertTrue(java.contains("accel=\"\"\n"));
        assertTrue(java.contains("[ -z \"$accel\" ] || body="));
        assertTrue(java.contains("\"$model\" = \"sam2-encoder\""));
        assertTrue(java.contains("\"timed \"*)"));
        assertTrue(java.contains("--floor-mb) shift;"));
        assertTrue(java.contains("floorMb"));
        for (String script : new String[] {resourceScript(), LauncherCtlApiServer.taiCliScript(PREFIX)}) {
            assertTrue(script.contains("(for measuring: lowers the free-memory floor for this run)"));
        }
    }

    @Test
    public void layeredCommandMatchesResourceCopyAndHasItsVerbs() throws Exception {
        String file = section(resourceScript(), "  layered)", "  doctor)");
        String java = section(LauncherCtlApiServer.taiCliScript(PREFIX), "  layered)", "  doctor)");
        assertEquals(file, java);
        assertTrue(java.contains("status) get_json /v1/ai/layered ;;"));
        assertTrue(java.contains("cancel) post_json /v1/ai/layered/cancel"));
        assertTrue(java.contains("delete) post_json /v1/ai/layered/delete"));
        assertTrue(java.contains("/v1/ai/layered/download"));
        // Mobile data is allowed for this verb, as for tai subject.
        assertTrue(java.contains("\"allowMetered\":true"));
        assertTrue(java.contains("\"size \"*)"));
        assertTrue(java.contains("\"download \"*)"));
        for (String script : new String[] {resourceScript(), LauncherCtlApiServer.taiCliScript(PREFIX)}) {
            assertTrue(script.contains("  tai layered [status]\n"));
            assertTrue(script.contains("  tai layered download\n"));
            assertTrue(script.contains("  tai layered delete\n"));
        }
    }

    @Test
    public void layeredMakeListAndRemoveAreInBothCopiesAndAskForMobileData() throws Exception {
        for (String script : new String[] {resourceScript(), LauncherCtlApiServer.taiCliScript(PREFIX)}) {
            String layered = section(script, "  layered)", "  doctor)");
            assertTrue(layered.contains("      make)\n"));
            assertTrue(layered.contains("--image) shift;"));
            assertTrue(layered.contains("--level) shift;"));
            assertTrue(layered.contains("--stop) post_json /v1/ai/layered/make/cancel"));
            assertTrue(layered.contains("\"$BASE/v1/ai/layered/make\""));
            assertTrue(layered.contains("\"step \"*)"));
            assertTrue(layered.contains("\"done \"*)"));
            assertTrue(layered.contains("list) get_json /v1/ai/layered/photos ;;"));
            assertTrue(layered.contains("remove)\n"));
            assertTrue(layered.contains("/v1/ai/layered/remove"));
            // A Ctrl-C stops the make, not only the client.
            assertTrue(layered.contains("trap 'post_json /v1/ai/layered/make/cancel"));
            assertTrue(script.contains("  tai layered make --image PHOTO [--level 0-1] [--id ID]\n"));
            assertTrue(script.contains("  tai layered make --stop\n"));
            assertTrue(script.contains("  tai layered list\n"));
            assertTrue(script.contains("  tai layered remove ID\n"));
        }
    }

    @Test
    public void layeredTapIsInBothCopiesAndPostsOneTap() throws Exception {
        for (String script : new String[] {resourceScript(), LauncherCtlApiServer.taiCliScript(PREFIX)}) {
            String layered = section(script, "  layered)", "  doctor)");
            assertTrue(layered.contains("      tap)\n"));
            assertTrue(layered.contains("make|remove|apply|tap) ;;"));
            assertTrue(layered.contains("--remove) tap_add=false ;;"));
            assertTrue(layered.contains("--out) shift;"));
            assertTrue(layered.contains("--remake) shift;"));
            // The encoder may run first, so the tap takes the long timeout.
            assertTrue(layered.contains("post_json_long /v1/ai/layered/tap \"$body}\""));
            assertTrue(script.contains("  tai layered tap ID X Y [--remove] [--out MASK.png] [--remake cpu|gpu]\n"));
        }
    }

    @Test
    public void bothCopiesDocumentPipingInTheirHelp() throws Exception {
        for (String script : new String[] {resourceScript(), LauncherCtlApiServer.taiCliScript(PREFIX)}) {
            assertTrue(script.contains("  agent | tai speak [--whole|--stream]\n"));
            assertTrue(script.contains("speaks piped text sentence by sentence as the lines arrive"));
        }
    }
}
