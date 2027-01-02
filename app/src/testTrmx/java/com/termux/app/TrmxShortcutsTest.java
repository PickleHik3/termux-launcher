package com.termux.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.os.Build;

import com.termux.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.xmlpull.v1.XmlPullParser;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/** The launcher's shortcuts are made from the Termux edition's: each has to open this app, and none may be missing. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class TrmxShortcutsTest {

    private static final String ANDROID = "http://schemas.android.com/apk/res/android";

    @Test public void everyShortcutOpensThisApp() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        String listed = new String(Files.readAllBytes(Paths.get("src/main/res/xml/shortcuts.xml")), StandardCharsets.UTF_8);
        XmlPullParser xml = context.getResources().getXml(R.xml.shortcuts);
        int shortcuts = 0;
        boolean failsafe = false;
        for (int event = xml.getEventType(); event != XmlPullParser.END_DOCUMENT; event = xml.next()) {
            if (event != XmlPullParser.START_TAG) continue;
            if (xml.getName().equals("shortcut")) shortcuts++;
            if (xml.getName().equals("intent"))
                assertEquals("io.trmx.tl", xml.getAttributeValue(ANDROID, "targetPackage"));
            if (xml.getName().equals("extra"))
                failsafe |= "io.trmx.tl.app.failsafe_session".equals(xml.getAttributeValue(ANDROID, "name"));
        }
        assertEquals(listed.split("<shortcut\\b(?!s)", -1).length - 1, shortcuts);
        assertTrue(failsafe);
    }
}
