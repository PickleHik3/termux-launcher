package com.termux.app.assistant;

import android.app.Activity;
import android.os.Bundle;

import androidx.annotation.Nullable;

import com.termux.shared.logger.Logger;

/**
 * What Android's assistant gesture starts once the user chose the launcher as the phone's assistant app: the
 * Assistant is called over the launcher's place in front. It shows nothing itself.
 */
public class AssistantCallActivity extends Activity {
    @Override
    protected void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        // Android builds it again with the same intent, as after its process went: that was passed on already.
        if (state == null) {
            try {
                startActivity(AssistantEntry.call(this));
            } catch (RuntimeException e) {
                Logger.logStackTraceWithMessage("AssistantCall", "Not passed on", e);
            }
        }
        finish();
    }
}
