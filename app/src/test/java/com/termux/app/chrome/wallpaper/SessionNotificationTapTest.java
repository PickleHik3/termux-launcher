package com.termux.app.chrome.wallpaper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

import androidx.test.core.app.ApplicationProvider;

import com.termux.app.TermuxService;
import com.termux.app.editmode.EditModeDoor;
import com.termux.app.things.ThingIds;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;

/**
 * A tap on the session notification opens the launcher as it is, whatever wallpaper notices were
 * posted meanwhile. Android treats two PendingIntents with the same request code and target as
 * one, so a notice that rewrote its extras used to send the session tap into edit mode's Depth
 * effects card, with the finished make brought back.
 */
@RunWith(RobolectricTestRunner.class)
public class SessionNotificationTapTest {

    @Test public void wallpaperNoticesLeaveTheSessionTapPlain() {
        Context app = ApplicationProvider.getApplicationContext();
        PendingIntent session = TermuxService.tapIntent(app);

        LayeredPhotoNotice.editModeMake("edit-made");
        PendingIntent depth = LayeredPhotoNotice.tapIntent(app, "edit-made");
        PhotoShaderNotification.editorIntent(app, "shader-1", true);
        PhotoShaderNotification.editorIntent(app, "shader-1", false);
        // The service rebuilds its notification on every session change.
        session = TermuxService.tapIntent(app);

        Intent opened = Shadows.shadowOf(session).getSavedIntent();
        assertNull(opened.getExtras());
        // The Depth notice still leads to its card.
        assertEquals(ThingIds.DEPTH,
            Shadows.shadowOf(depth).getSavedIntent().getStringExtra(EditModeDoor.EXTRA_CARD));
    }
}
