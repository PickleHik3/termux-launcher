package com.termux.app.terminal;

import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;

import android.app.Application;
import android.content.Context;
import android.os.Build;

import com.termux.view.TerminalRenderer;
import com.termux.view.TerminalView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** The font of the panes that are already open. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class TerminalFontPanesTest {

    @Test
    public void anOpenPaneIsRedrawnForAReloadButNotForAChangeOfPane() throws Exception {
        Context context = FakeTerminalHost.testContext();
        FakeTerminalHost host = new FakeTerminalHost(context, FakeTerminalHost.testProperties());
        TerminalView pane = new TerminalView(context, null);
        pane.setTextSize(20);
        host.paneViews.add(pane);
        TermuxTerminalSessionActivityClient client =
            new TermuxTerminalSessionActivityClient(context, host);
        client.checkForFontAndColors();
        TerminalRenderer worn = pane.mRenderer;

        client.checkForFontAndColors();
        assertSame(worn, pane.mRenderer);

        client.onReloadActivityStyling();
        assertNotSame(worn, pane.mRenderer);
    }
}
