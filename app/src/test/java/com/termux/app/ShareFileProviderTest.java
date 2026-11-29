package com.termux.app;

import static org.junit.Assert.assertEquals;

import android.app.Application;
import android.content.Context;
import android.net.Uri;
import android.os.Build;

import androidx.core.content.FileProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.File;

/**
 * The launcher's own share provider serves Termux AI's diagnostics, which the removed image
 * cropper's provider used to: the authority the code names is the one the manifest declares, and
 * it covers {@code files/tai/}.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class ShareFileProviderTest {

    @Test
    public void theDiagnosticsFileHasAShareableLink() {
        Context context = RuntimeEnvironment.getApplication();
        File diagnostics = new File(new File(context.getFilesDir(), "tai"), "diagnostics.txt");
        Uri uri = FileProvider.getUriForFile(context, ShareFileProvider.AUTHORITY, diagnostics);
        assertEquals("content", uri.getScheme());
        assertEquals(ShareFileProvider.AUTHORITY, uri.getAuthority());
        assertEquals("/tai/diagnostics.txt", uri.getPath());
    }
}
