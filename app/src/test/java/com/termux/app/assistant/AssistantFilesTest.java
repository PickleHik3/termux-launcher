package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowPackageManager;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class AssistantFilesTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();
    private final Context context = ApplicationProvider.getApplicationContext();
    private File made, other;

    @Before
    public void files() throws Exception {
        made = new File(folder.newFolder("site"), "my page.html");
        Files.write(made.toPath(), "<p>".getBytes(StandardCharsets.UTF_8));
        other = folder.newFile("plan.md");
        Files.write(other.toPath(), "# Plan".getBytes(StandardCharsets.UTF_8));
    }

    private File named(String said, List<String> looked) {
        Collection<String> files = Collections.singletonList(made.getPath());
        return AssistantFiles.named(said, files, path -> {
            looked.add(path);
            return path.startsWith("/") ? new File(path) : new File(folder.getRoot(), path);
        });
    }

    @Test
    public void whatTheAnswerMadeIsFoundByAnyNameItGivesIt() {
        List<String> looked = new ArrayList<>();
        for (String said : new String[] {made.getPath(), "my page.html", "site/my page.html", "./site/my page.html", "my page.html:12", "my page.html:12:4",
            "my page.html#L12", "my page.html#L12-L20", "file://" + made.getPath().replace(" ", "%20")}) {
            assertEquals(said, made, named(said, looked));
        }
        assertTrue("without a look where the chat works", looked.isEmpty());
    }

    @Test
    public void anyOtherIsFoundWhereTheChatWorksWhenItReadsAsAFile() throws Exception {
        List<String> looked = new ArrayList<>();
        assertEquals(other, named("plan.md:3", looked));
        assertEquals(other, named(other.getPath(), looked));
        assertNull("not there", named("no/such.md", looked));
        assertNull("a folder", named("./site/", looked));
        looked.clear();
        folder.newFile("make");
        for (String said : new String[] {"make", "", "  ", "--flag.x", "a\nb.md"}) assertNull(said, named(said, looked));
        assertTrue(looked.toString(), looked.isEmpty());
    }

    /** Seen in a review: a path no app can be given was underlined, and a tap on it could only fail. */
    @Test
    public void onlyWhatAnAppCanBeGivenOpens() throws Exception {
        File home = new File(AssistantChatViewTest.home(), "a.md"), settings = new File(context.getFilesDir().getParentFile(), "shared_prefs/keys.xml");
        for (File each : new File[] {home, settings}) {
            each.getParentFile().mkdirs();
            Files.write(each.toPath(), "a".getBytes(StandardCharsets.UTF_8));
        }
        assertTrue(AssistantFiles.opens(context, home));
        assertFalse("the app's own", AssistantFiles.opens(context, settings));
        File signedIn = new File(context.getFilesDir(), "assistant/agents/sign-in");
        signedIn.getParentFile().mkdirs();
        Files.write(signedIn.toPath(), "a".getBytes(StandardCharsets.UTF_8));
        assertFalse("and the Assistant's", AssistantFiles.opens(context, signedIn));
        assertFalse("Android's", AssistantFiles.opens(context, other));
        assertFalse("not there", AssistantFiles.opens(context, new File(home.getParentFile(), "b.md")));
    }

    @Test
    public void whatIsTextOpensAsText() throws Exception {
        org.robolectric.Shadows.shadowOf(android.webkit.MimeTypeMap.getSingleton()).addExtensionMimeTypeMapping("html", "text/html");
        org.robolectric.Shadows.shadowOf(android.webkit.MimeTypeMap.getSingleton()).addExtensionMimeTypeMapping("json", "application/json");
        org.robolectric.Shadows.shadowOf(android.webkit.MimeTypeMap.getSingleton()).addExtensionMimeTypeMapping("png", "image/png");
        assertEquals("text/html", AssistantFiles.type(made));
        assertEquals("text/plain", AssistantFiles.type(other));
        File json = folder.newFile("a.json"), png = folder.newFile("a.png"), odd = folder.newFile("odd");
        Files.write(json.toPath(), "{}".getBytes(StandardCharsets.UTF_8));
        Files.write(png.toPath(), new byte[] {(byte) 0x89, 'P', 0, 0});
        Files.write(odd.toPath(), new byte[] {0, 1});
        org.robolectric.Shadows.shadowOf(android.webkit.MimeTypeMap.getSingleton()).addExtensionMimeTypeMapping("pdf", "application/pdf");
        File pdf = folder.newFile("a.pdf");
        Files.write(pdf.toPath(), "%PDF-1.4 begins with letters alone".getBytes(StandardCharsets.UTF_8));
        assertEquals("application/pdf", AssistantFiles.type(pdf));
        assertEquals("text/plain", AssistantFiles.type(json));
        assertEquals("image/png", AssistantFiles.type(png));
        assertEquals("application/octet-stream", AssistantFiles.type(odd));
    }

    private void takesText(String app) throws Exception {
        ShadowPackageManager packages = Shadows.shadowOf(context.getPackageManager());
        ComponentName name = new ComponentName(app, app + ".View");
        packages.addActivityIfNotPresent(name);
        IntentFilter filter = new IntentFilter(Intent.ACTION_VIEW);
        filter.addCategory(Intent.CATEGORY_DEFAULT);
        filter.addDataScheme("content");
        filter.addDataType("text/plain");
        packages.addIntentFilterForActivity(name, filter);
    }

    /** This app takes every file itself, to save it: that is no way to open one. */
    @Test
    public void itOpensInAnotherApp() throws Exception {
        File file = new File(AssistantChatViewTest.home(), "notes.md");
        Files.write(file.toPath(), "a".getBytes(StandardCharsets.UTF_8));
        AssistantFiles.open(context, file);
        assertNull(Shadows.shadowOf((Application) context).getNextStartedActivity());
        takesText("org.editor");
        AssistantFiles.open(context, file);
        Intent opens = Shadows.shadowOf((Application) context).getNextStartedActivity();
        assertEquals("org.editor", opens.getComponent().getPackageName());
        assertEquals("text/plain", opens.getType());
        assertTrue((opens.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0 && (opens.getFlags() & Intent.FLAG_GRANT_WRITE_URI_PERMISSION) != 0);
        // A step's picture is the chat's: to look at only.
        File seen = new File(context.getFilesDir(), "assistant/images/4/a.txt");
        seen.getParentFile().mkdirs();
        Files.write(seen.toPath(), "a".getBytes(StandardCharsets.UTF_8));
        AssistantFiles.open(context, seen);
        opens = Shadows.shadowOf((Application) context).getNextStartedActivity();
        assertTrue((opens.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0 && (opens.getFlags() & Intent.FLAG_GRANT_WRITE_URI_PERMISSION) == 0);
        takesText("org.viewer");
        AssistantFiles.open(context, file);
        opens = Shadows.shadowOf((Application) context).getNextStartedActivity();
        assertEquals("with none chosen for good the user is asked", Intent.ACTION_CHOOSER, opens.getAction());
        android.os.Parcelable[] without = opens.getParcelableArrayExtra(Intent.EXTRA_EXCLUDE_COMPONENTS);
        assertTrue(without.length > 0);
        for (android.os.Parcelable each : without) assertEquals(context.getPackageName(), ((ComponentName) each).getPackageName());
    }
}
