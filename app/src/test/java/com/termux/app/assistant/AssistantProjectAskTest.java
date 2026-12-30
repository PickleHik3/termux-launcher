package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.test.core.app.ApplicationProvider;

import com.termux.app.assistant.agent.knowledge.AgentKnowledge;
import com.termux.app.assistant.agent.knowledge.AgentMemory;
import com.termux.app.assistant.agent.knowledge.ProjectTrust;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/** Whether what a project's folder says may be followed is asked once, about the right folder, and never about home. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class AssistantProjectAskTest {
    @Rule public final TemporaryFolder disk = new TemporaryFolder();
    private final Map<String, Boolean> said = new HashMap<>();
    private File home, site;
    private AgentKnowledge knowledge;
    private int changes;

    @Before
    public void setUp() throws Exception {
        home = disk.newFolder("home").getCanonicalFile();
        site = new File(home, "site");
        assertTrue(new File(site, ".git").mkdirs());
        knowledge = new AgentKnowledge(home, new ProjectTrust(new ProjectTrust.Store() {
            @Nullable @Override public Boolean projectTrust(@NonNull String folder) { return said.get(folder); }

            @Override public void setProjectTrust(@NonNull String folder, @Nullable Boolean trusted) {
                if (trusted == null) said.remove(folder);
                else said.put(folder, trusted);
            }

            @NonNull @Override public java.util.Map<String, Boolean> projectTrusts() { return said; }
        }), new AgentMemory(home, () -> true));
    }

    private static void file(File dir, String name, String text) throws Exception {
        File file = new File(dir, name);
        file.getParentFile().mkdirs();
        Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
    }

    private AssistantProjectAsk ask() {
        Context context = ApplicationProvider.getApplicationContext();
        return new AssistantProjectAsk(context, () -> knowledge, home, (work, then) -> {
            work.run();
            then.run();
        }, () -> changes++);
    }

    @Test
    public void aProjectWithNothingToSayIsNotAskedAbout() {
        AssistantProjectAsk ask = ask();
        ask.folder(site.getPath());
        assertNull(ask.content());
    }

    @Test
    public void aYesHoldsForTheWholeProjectAndIsNotAskedAgain() throws Exception {
        file(site, "AGENTS.md", "Use tabs.");
        file(site, ".agents/skills/deploy/SKILL.md", "---\nname: deploy\ndescription: Deploys.\n---\nRun it.");
        File docs = new File(site, "docs");
        assertTrue(docs.mkdirs());
        AssistantProjectAsk.Found found = AssistantProjectAsk.find(knowledge, docs, home);
        assertNotNull(found);
        assertEquals("the project, not the folder in it", site, found.folder);
        assertEquals(Arrays.asList(AssistantProjectAsk.SKILLS, "AGENTS.md"), found.names);

        AssistantProjectAsk ask = ask();
        ask.folder(docs.getPath());
        assertTrue(ask.content().title.contains("~/site"));
        assertTrue("nothing is read before the word", knowledge.load(docs).context.isEmpty());
        ask.content().primary.run();
        assertNull(ask.content());
        assertEquals("Use tabs.", knowledge.load(docs).context.get(0).content);
        AssistantProjectAsk later = ask();
        later.folder(docs.getPath());
        assertNull(later.content());
    }

    /** Settings › AI › Assistant › Projects, while the chat that works in the folder stays open. */
    @Test
    public void anAnswerTakenBackInSettingsIsAskedForInTheOpenChat() throws Exception {
        file(site, "AGENTS.md", "Use tabs.");
        AssistantProjectAsk ask = ask();
        ask.folder(site.getPath());
        ask.content().primary.run();
        assertNull(ask.content());
        knowledge.trust().change(site.getPath(), ProjectTrust.Trust.ASKS);
        ask.folder(site.getPath());
        ask.look();
        assertNotNull(ask.content());
        // And one given there takes the question away.
        knowledge.trust().change(site.getPath(), ProjectTrust.Trust.TRUSTED);
        ask.look();
        assertNull(ask.content());
    }

    @Test
    public void aNoIsKeptToo() throws Exception {
        file(site, "AGENTS.md", "Use tabs.");
        AssistantProjectAsk ask = ask();
        ask.folder(site.getPath());
        ask.content().secondary.run();
        assertNull(ask.content());
        assertEquals(Boolean.FALSE, said.get(site.getPath()));
        assertTrue(knowledge.load(site).context.isEmpty());
    }

    /** A yes to home would be one to every project in it. */
    @Test
    public void homeAndWhatLiesAboveItIsNeverAskedAbout() throws Exception {
        file(home, "AGENTS.md", "Home's.");
        file(home.getParentFile(), "AGENTS.md", "Above.");
        assertNull(AssistantProjectAsk.find(knowledge, site, home));
        assertNull(AssistantProjectAsk.find(knowledge, home, home));
        file(site, "AGENTS.md", "Site's.");
        AssistantProjectAsk.Found found = AssistantProjectAsk.find(knowledge, site, home);
        assertEquals(site, found.folder);
        assertEquals(Arrays.asList("AGENTS.md"), found.names);
    }

    @Test
    public void aFolderAboveTheProjectIsAskedAboutAfterIt() throws Exception {
        File work = new File(home, "work"), app = new File(work, "app");
        assertTrue(new File(app, ".git").mkdirs());
        file(work, "AGENTS.md", "Work's.");
        file(app, "AGENTS.md", "App's.");
        AssistantProjectAsk ask = ask();
        ask.folder(app.getPath());
        assertTrue(ask.content().title.contains("~/work/app"));
        ask.content().primary.run();
        assertTrue(ask.content().title.endsWith("~/work?"));
        ask.content().secondary.run();
        assertNull(ask.content());
        assertEquals("the no above does not undo the yes", 1, knowledge.load(app).context.size());
    }

    /** What a no was said of is the folder above, not the project that nobody has asked about. */
    @Test
    public void aNoToTheFolderAboveLeavesEveryProjectInItToBeAskedAbout() throws Exception {
        File work = new File(home, "work"), blog = new File(work, "blog");
        assertTrue(new File(blog, ".git").mkdirs());
        file(work, "AGENTS.md", "Work's.");
        file(blog, "AGENTS.md", "Blog's.");
        said.put(work.getPath(), false);
        AssistantProjectAsk ask = ask();
        ask.folder(blog.getPath());
        assertTrue(ask.content().title.endsWith("~/work/blog?"));
        ask.content().secondary.run();
        assertNull("each no is asked for once", ask.content());
        assertTrue(knowledge.load(blog).context.isEmpty());
        said.remove(blog.getPath());
        ask = ask();
        ask.folder(blog.getPath());
        ask.content().primary.run();
        assertNull(ask.content());
        assertEquals("Blog's.", knowledge.load(blog).context.get(0).content);
    }

    @Test
    public void aYesToAFolderThatMayHoldProjectsSaysThatItIsOneToThemAll() throws Exception {
        String inside = ApplicationProvider.<Context>getApplicationContext().getString(com.termux.R.string.assistant_project_ask_inside);
        File work = new File(home, "work"), app = new File(work, "app");
        assertTrue(new File(app, ".git").mkdirs());
        file(work, "AGENTS.md", "Work's.");
        file(app, "AGENTS.md", "App's.");
        AssistantProjectAsk ask = ask();
        ask.folder(app.getPath());
        assertFalse(ask.content().body.contains(inside));
        ask.content().primary.run();
        assertTrue(ask.content().body.contains(inside));
        assertTrue("a repository above the project holds it too", new File(work, ".git").mkdirs());
        ask = ask();
        ask.folder(app.getPath());
        assertTrue(ask.content().body.contains(inside));
    }

    /** The shared storage is reached through a link in home. */
    @Test
    public void aNoHoldsForAFolderReachedThroughALink() throws Exception {
        File shared = disk.newFolder("shared").getCanonicalFile(), project = new File(shared, "proj"), sub = new File(project, "sub");
        assertTrue(new File(project, ".git").mkdirs() && sub.mkdirs());
        file(project, "AGENTS.md", "Project's.");
        file(sub, "AGENTS.md", "Sub's.");
        Files.createSymbolicLink(new File(home, "storage").toPath(), shared.toPath());
        AssistantProjectAsk ask = ask();
        ask.folder(new File(home, "storage/proj/sub").getPath());
        assertTrue(ask.content().title, ask.content().title.contains("/proj?"));
        ask.content().secondary.run();
        assertNull(ask.content());
        assertEquals(Boolean.FALSE, said.get(project.getPath()));
    }

    @Test
    public void anotherChatsFolderTakesTheQuestionAway() throws Exception {
        file(site, "AGENTS.md", "Use tabs.");
        AssistantProjectAsk ask = ask();
        ask.folder(site.getPath());
        assertNotNull(ask.content());
        int before = changes;
        ask.folder(null);
        assertNull(ask.content());
        assertEquals(before + 1, changes);
        ask.folder(null);
        assertEquals("nothing new, nothing told", before + 1, changes);
    }
}
