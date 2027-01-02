package com.termux.app.assistant;

import android.graphics.Bitmap;

import com.termux.app.assistant.agent.Risk;
import com.termux.app.assistant.agent.ToolContext;
import com.termux.app.assistant.agent.ToolResult;
import com.termux.app.sight.PlaceSight;
import com.termux.app.sight.SightPlace;

import org.json.JSONObject;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.io.File;
import java.io.FileOutputStream;
import java.util.HashSet;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** What a model gets of a look at the launcher, and what the chat keeps of it. */
@RunWith(RobolectricTestRunner.class)
public class AssistantLookToolTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();
    private PlaceSight.Seen seen;
    private SightPlace asked;
    private boolean sees = true;
    private AssistantLookTool tool;
    private ToolContext context;
    private File images;

    @Before
    public void setUp() throws Exception {
        tool = new AssistantLookTool((place, mayRead, done) -> {
            asked = place;
            done.accept(seen);
        }, () -> sees, place -> "Looked at " + place.kind + place.number);
        File work = folder.newFolder();
        images = folder.newFolder();
        context = new ToolContext(1, 2, work, work, () -> false, said -> { }, new HashSet<>()).keepingImagesIn(images);
    }

    private static JSONObject at(String place) throws Exception {
        return place == null ? new JSONObject() : new JSONObject().put("place", place);
    }

    private File picture() throws Exception {
        File file = folder.newFile("taken.png");
        try (FileOutputStream out = new FileOutputStream(file)) {
            Bitmap.createBitmap(30, 60, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, out);
        }
        return file;
    }

    @Test
    public void thePictureGoesToTheModelAndStaysWithTheChat() throws Exception {
        File taken = picture();
        seen = new PlaceSight.Seen(taken, 30, 60, true, "");
        ToolResult result = tool.run(at("home:2"), context);
        assertEquals(SightPlace.Kind.HOME + " " + 2, asked.kind + " " + asked.number);
        assertFalse(result.text, result.error);
        assertEquals("The picture is 30 wide and 60 high. What a pane in it shows is left out.", result.text);
        assertEquals(1, result.images.size());
        assertEquals("a copy of the chat's own, which goes with it", images, new File(result.images.get(0).path).getParentFile());
        assertFalse("the launcher's is not left lying", taken.exists());
    }

    @Test
    public void whyThereIsNoneIsTold() throws Exception {
        seen = PlaceSight.Seen.none("There is no such place now.");
        ToolResult result = tool.run(at("workspace:9"), context);
        assertTrue(result.error);
        assertEquals("There is no such place now.", result.text);
    }

    @Test
    public void itOnlyLooksAndIsThereForAModelThatSees() throws Exception {
        assertEquals(Risk.READ, tool.risk(at(null), context));
        assertNull(tool.refusal(at(null), context));
        assertNotNull(tool.refusal(at("kitchen"), context));
        assertEquals("Looked at FRONT0", tool.summary(at(null), context));
        assertTrue(tool.switchedOn());
        sees = false;
        assertFalse(tool.switchedOn());
    }

    @Test
    public void theStepKeepsThePictureAndCountsAsNoChange() {
        AssistantJob job = AssistantJob.NONE.with("Looked at Home", AssistantJob.State.RUNNING, null, 0, false, AssistantJob.Kind.SIGHT, Risk.READ, 0, false)
            .in(0, "/images/a.png").lastBecame(AssistantJob.State.DONE, null, "");
        assertTrue(job.changes().isEmpty());
        AssistantJob back = AssistantJob.fromJson(job.toJson());
        assertEquals("/images/a.png", back.last().path);
        assertEquals(AssistantJob.Kind.SIGHT, back.last().kind);
    }
}
