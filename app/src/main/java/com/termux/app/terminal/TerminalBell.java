package com.termux.app.terminal;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.SoundPool;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.shared.logger.Logger;
import com.termux.shared.termux.settings.properties.TermuxSharedProperties;
import com.termux.shared.termux.settings.properties.TermuxPropertyConstants;
import com.termux.shared.termux.terminal.io.BellHandler;

/** The bell of one activity's terminals: a buzz, a beep or nothing, as the user set it. */
final class TerminalBell {

    private static final String LOG_TAG = "TerminalBell";

    @NonNull private final Context mContext;
    @Nullable private SoundPool mPool;
    private int mSound;

    TerminalBell(@NonNull Context context) {
        mContext = context;
    }

    /**
     * Loads the beep, or the first one might not sound: it may not be loaded quickly enough before
     * the call to play(). https://stackoverflow.com/questions/35435625
     */
    void load() {
        if (mPool != null) return;
        mPool = new SoundPool.Builder().setMaxStreams(1).setAudioAttributes(new AudioAttributes.Builder()
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).build()).build();
        try {
            mSound = mPool.load(mContext, com.termux.shared.R.raw.bell, 1);
        } catch (Exception e) {
            // Seen as Resources$NotFoundException: File res/raw/bell.ogg from drawable resource ID.
            Logger.logStackTraceWithMessage(LOG_TAG, "Failed to load bell sound pool", e);
        }
    }

    /**
     * Lets the beep go while the activity is out of sight, where it does not ring, or its finalizer
     * may time out. https://stackoverflow.com/a/28708351/14686958
     */
    void release() {
        if (mPool != null) mPool.release();
        mPool = null;
    }

    void ring(@NonNull TermuxSharedProperties properties) {
        switch (properties.getBellBehaviour()) {
            case TermuxPropertyConstants.IVALUE_BELL_BEHAVIOUR_VIBRATE:
                BellHandler.getInstance(mContext).doBell();
                break;
            case TermuxPropertyConstants.IVALUE_BELL_BEHAVIOUR_BEEP:
                load();
                mPool.play(mSound, 1.f, 1.f, 1, 0, 1.f);
                break;
            default:
                break;
        }
    }
}
