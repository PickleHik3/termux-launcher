package com.termux.app.fragments.settings.termux;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import android.app.Application;
import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class TaiLoadedModelTest {

    /** Idle models leave memory while the page is out of sight. */
    @Test
    public void theCardGoesWhenItsModelLeftWhileThePageWasAway() {
        Context context = ApplicationProvider.getApplicationContext();
        TaiLoadedModel loaded = new TaiLoadedModel(() -> true, () -> {});
        loaded.show(new TaiLoadedModel.Card("gemma", "Model loaded", false, true));
        loaded.stop();
        assertNotNull(loaded.card());
        loaded.follow(context, null);
        assertNull(loaded.card());
        loaded.shutdown();
    }
}
