package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;

import android.app.Application;

import com.termux.ai.FeatureRequest;
import com.termux.ai.TaiRemoteClient;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** A request that failed in passing and is sent again. */
@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class)
public class AssistantResendTest extends AgentHarness {
    @Test
    public void whatTheFailedRequestThoughtIsNotShownTwice() throws Exception {
        replies.add(calls("ls", "{}"));
        replies.get(0).thinks = "Look first. ";
        Reply lost = says("");
        lost.thinks = "Then answer. ";
        lost.error = FeatureRequest.Event.of(new JSONObject().put("error", new JSONObject().put("code", "server_error").put("message", "refused"))
            .put("tai", new JSONObject().put("remote", true).put("_statusCode", 502).put(TaiRemoteClient.PASSING, true)));
        lost.after = () -> { };
        replies.add(lost);
        Reply again = says("Done.");
        again.thinks = "Then answer. ";
        replies.add(again);

        engine.send(chat, "go");

        assertEquals("Done.", answer().text);
        assertEquals("Look first. \n\nThen answer. ", answer().thinking);
    }

    /** Seen on a phone: an answer that worked for three minutes had thought for three minutes. */
    @Test
    public void theTimeItThoughtLeavesOutItsStepsAndTheWaiting() throws Exception {
        Reply looks = calls("ls", "{}");
        looks.thinks = "Look first.";
        looks.thinksMs = 2000;
        // It writes the call.
        looks.after = () -> clock.addAndGet(5000);
        replies.add(looks);
        Reply done = says("Done.").during(() -> clock.addAndGet(3000));
        done.thinks = "Then answer.";
        done.thinksMs = 1000;
        replies.add(done);

        engine.send(chat, "go");

        assertEquals("Look first.\n\nThen answer.", answer().thinking);
        assertEquals(Long.valueOf(3000), answer().thinkingMs);
    }
}
