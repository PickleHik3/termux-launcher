package com.termux.ai;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;


import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** What a feature needs the first time it is used. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class FirstUseTest {

    private static final long GIB = 1024L * 1024L * 1024L;
    private static final String SPEECH = TinyAsrPacks.MODEL_ID;

    private Context context;

    @Before
    public void setUp() {
        TaiDownloadHub.resetForTesting();
        context = ApplicationProvider.getApplicationContext();
    }

    @Test
    public void aFeatureAsksUntilItsDownloadIsOnTheWayAndAgainOnceThatFailed() throws Exception {
        FirstUse.Need first = need(TaiDeviceTier.TIER_2, true, TaiFunction.VOICE_TYPING);
        assertEquals(FirstUse.Stand.ASK, first.stand);
        assertEquals(SPEECH, first.modelId);

        record(TaiModelStore.STATE_DOWNLOADING, "", 30, 120);
        FirstUse.Need coming = need(TaiDeviceTier.TIER_2, true, TaiFunction.VOICE_TYPING);
        assertEquals(FirstUse.Stand.COMING, coming.stand);
        assertEquals(25, coming.percent);

        // Waiting for the network goes on by itself; a pause by hand and a failure do not.
        record(TaiModelStore.STATE_PAUSED, TaiModelStore.PAUSED_NETWORK, 30, 120);
        assertEquals(FirstUse.Stand.COMING, need(TaiDeviceTier.TIER_2, true, TaiFunction.VOICE_TYPING).stand);
        record(TaiModelStore.STATE_PAUSED, TaiModelStore.PAUSED_USER, 30, 120);
        assertEquals(FirstUse.Stand.ASK, need(TaiDeviceTier.TIER_2, true, TaiFunction.VOICE_TYPING).stand);
        record(TaiModelStore.STATE_FAILED, "", 30, 120);
        assertEquals(FirstUse.Stand.ASK, need(TaiDeviceTier.TIER_2, true, TaiFunction.VOICE_TYPING).stand);
    }

    @Test
    public void nothingIsOfferedThatThePhoneCannotRun() {
        assertEquals(FirstUse.Stand.NEVER, need(TaiDeviceTier.TIER_2, false, TaiFunction.READ_ALOUD).stand);
        // Little memory: the voices are small enough, a model that sorts apps is not.
        assertEquals(FirstUse.Stand.ASK, need(TaiDeviceTier.TIER_1, true, TaiFunction.READ_ALOUD).stand);
        assertEquals(FirstUse.Stand.NEVER, need(TaiDeviceTier.TIER_1, true, TaiFunction.APP_CATEGORIES).stand);
    }

    @Test
    public void onlyTinyAsrAsksForLanguages() {
        assertTrue(FirstUse.asksLanguages(need(TaiDeviceTier.TIER_1, true, TaiFunction.VOICE_TYPING)));
        assertFalse(FirstUse.asksLanguages(need(TaiDeviceTier.TIER_1, true, TaiFunction.READ_ALOUD)));
        assertFalse(FirstUse.asksLanguages(need(TaiDeviceTier.TIER_1, false, TaiFunction.VOICE_TYPING)));
        // A phone set to a language TinyASR does not hear downloads Whisper, which hears them all.
        FirstUse.Need whisper = FirstUse.need(new TaiTierPolicy.Env(TaiDeviceTier.TIER_2, 8 * GIB, 34, true, true,
            TaiPlatformCaps.GpuPath.YES, false).withTinyAsr(false), TaiFunction.VOICE_TYPING,
            TaiDownloadHub.get(context).snapshot(), id -> 97L << 20);
        assertEquals(TaiTierPolicy.WHISPER_SMALL, whisper.modelId);
        assertFalse(FirstUse.asksLanguages(whisper));
    }

    private FirstUse.Need need(TaiDeviceTier tier, boolean runsModels, TaiFunction function) {
        return FirstUse.need(new TaiTierPolicy.Env(tier, 8 * GIB, 34, runsModels, runsModels,
            TaiPlatformCaps.GpuPath.YES, true), function, TaiDownloadHub.get(context).snapshot(), id -> 97L << 20);
    }

    private void record(String status, String reason, long read, long total) throws Exception {
        new TaiModelStore(context).upsertDownload(new JSONObject().put("id", "download-" + SPEECH)
            .put("modelId", SPEECH).put("status", status).put("pausedReason", reason)
            .put("bytesRead", read).put("totalBytes", total));
    }
}
