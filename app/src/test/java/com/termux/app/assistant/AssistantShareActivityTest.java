package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowToast;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;

/** What another app shares with the Assistant, on its way to the launcher. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class AssistantShareActivityTest {
    private static final Uri ONE = Uri.parse("content://photos/1"), TWO = Uri.parse("content://photos/2");

    private static Intent passedOn(Intent shared, Bundle state) {
        ActivityController<AssistantShareActivity> controller = Robolectric.buildActivity(AssistantShareActivity.class, shared).create(state);
        assertTrue("it shows nothing", controller.get().isFinishing());
        return shadowOf(controller.get()).getNextStartedActivity();
    }

    @Test
    public void wordsAndFilesReachTheLauncherWithTheRightToReadThem() {
        Intent shared = new Intent(Intent.ACTION_SEND_MULTIPLE).setType("image/*").putExtra(Intent.EXTRA_TEXT, " look ")
            .putParcelableArrayListExtra(Intent.EXTRA_STREAM, new ArrayList<>(Arrays.asList(ONE, TWO)));
        Intent on = passedOn(shared, null);
        assertEquals("com.termux.app.TermuxActivity", on.getComponent().getClassName());
        assertEquals(AssistantEntry.ACTION_OPEN_ASSISTANT, on.getAction());
        assertNotEquals(0, on.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION);
        AssistantEntry.Shared read = AssistantEntry.takeShared(on);
        assertNotNull(read);
        assertEquals("look", read.text);
        assertEquals(Arrays.asList(ONE, TWO), read.files);
        assertNull("it is there once", AssistantEntry.takeShared(on));
    }

    @Test
    public void aLinkAloneOrAFileAloneIsEnoughAndNothingIsNothing() {
        AssistantEntry.Shared link = AssistantEntry.takeShared(passedOn(
            new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "https://example.org"), null));
        assertEquals("https://example.org", link.text);
        assertTrue(link.files.isEmpty());
        AssistantEntry.Shared file = AssistantEntry.takeShared(passedOn(
            new Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, ONE), null));
        assertEquals("", file.text);
        assertEquals(Collections.singletonList(ONE), file.files);
        assertNull(passedOn(new Intent(Intent.ACTION_SEND).setType("text/plain"), null));
        assertNull("not one that is no file address", passedOn(
            new Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, "content://photos/1"), null));
    }

    /** Android builds it again with the intent it began with, which was passed on then. */
    @Test
    public void whatWasPassedOnIsNotPassedOnAgain() {
        assertNull(passedOn(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "a"), new Bundle()));
    }

    /** As Android does with an address the app that shares it may not pass on. */
    public static class Refused extends AssistantShareActivity {
        @Override
        public void startActivity(Intent intent) {
            if (intent.getClipData() != null) throw new SecurityException("no right to it");
            super.startActivity(intent);
        }
    }

    @Test
    public void aFileNobodyMayReadIsToldAndTheWordsGoOnWithoutIt() {
        Intent shared = new Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, ONE);
        AssistantShareActivity alone = Robolectric.buildActivity(Refused.class, shared).create().get();
        assertNull(shadowOf(alone).getNextStartedActivity());
        assertEquals("A file could not be read", ShadowToast.getTextOfLatestToast());
        ShadowToast.reset();
        AssistantShareActivity withWords = Robolectric.buildActivity(Refused.class, shared.putExtra(Intent.EXTRA_TEXT, "look")).create().get();
        AssistantEntry.Shared read = AssistantEntry.takeShared(shadowOf(withWords).getNextStartedActivity());
        assertEquals("look", read.text);
        assertTrue(read.files.isEmpty());
        assertEquals("A file could not be read", ShadowToast.getTextOfLatestToast());
        assertTrue(withWords.isFinishing());
    }

    /** As Android 9 to 12 do at the first look at extras that hold a class only the sharing app has. */
    public static class Unreadable extends AssistantShareActivity {
        @Override
        public Intent getIntent() {
            return new Intent(super.getIntent()) {
                @Override
                public CharSequence getCharSequenceExtra(String name) {
                    throw new android.os.BadParcelableException("no such class here");
                }
            };
        }
    }

    @Test
    public void aShareThatCannotBeUnpackedIsToldAndNothingFalls() {
        AssistantShareActivity it = Robolectric.buildActivity(Unreadable.class,
            new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "look")).create().get();
        assertTrue(it.isFinishing());
        assertNull(shadowOf(it).getNextStartedActivity());
        assertEquals("A file could not be read", ShadowToast.getTextOfLatestToast());
    }

    /** A chat opened from a notification carries nothing shared. */
    @Test
    public void openingAChatSharesNothing() {
        assertNull(AssistantEntry.takeShared(AssistantEntry.chat(RuntimeEnvironment.getApplication(), 4)));
    }
}
