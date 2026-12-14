package com.termux.app.overview;

import static org.junit.Assert.assertEquals;

import android.app.Application;
import android.os.Build;
import android.view.View;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

/**
 * The panes under Overview can be seen unless the pages are fully hidden: the cover answer flips
 * on a full hide, and back the moment the pages show (part way in, or the Home exit starting), and
 * is told on change only.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class LayersUnderOverviewCoverTest {

    private final List<Boolean> mHeard = new ArrayList<>();

    private LayersUnderOverview under() {
        LayersUnderOverview under = new LayersUnderOverview();
        under.setCoverListener(mHeard::add);
        return under;
    }

    @Test
    public void fullyHiddenCoversAndRestoreUncovers() {
        View pages = new View(RuntimeEnvironment.getApplication());
        View chrome = new View(RuntimeEnvironment.getApplication());
        LayersUnderOverview under = under();
        under.hide(pages, chrome);
        under.hide(pages, chrome);
        assertEquals(1, mHeard.size());
        assertEquals(true, mHeard.get(0));
        under.restore();
        under.restore();
        assertEquals(2, mHeard.size());
        assertEquals(false, mHeard.get(1));
    }

    @Test
    public void partWayInDoesNotCover() {
        View pages = new View(RuntimeEnvironment.getApplication());
        View chrome = new View(RuntimeEnvironment.getApplication());
        LayersUnderOverview under = under();
        under.showUnder(pages, chrome, 0.5f);
        under.showUnder(pages, chrome, 0.2f);
        assertEquals(0, mHeard.size());
        under.hide(pages, chrome);
        under.showUnder(pages, chrome, 0.9f);
        assertEquals(2, mHeard.size());
        assertEquals(false, mHeard.get(1));
    }

    @Test
    public void theStackOverviewHidesChromeOnlyAndCoversNothing() {
        LayersUnderOverview under = under();
        under.hide(null, new View(RuntimeEnvironment.getApplication()));
        assertEquals(0, mHeard.size());
    }
}
