package com.termux.app.assistant;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;

import com.termux.ai.TaiRemoteSettings;

/**
 * How far a new user of the Assistant is (ADR 0105): who is to answer, then what to try, then its button on the Dock. Each
 * is offered once, and nothing of it to who used the Assistant before.
 */
public final class AssistantFirstStart {
    enum Step { WHO, TRY, DOCK, DONE }

    private static final String STEP = "first_start";

    private final SharedPreferences store;

    @VisibleForTesting
    AssistantFirstStart(@NonNull SharedPreferences store) {
        this.store = store;
    }

    @NonNull
    static AssistantFirstStart of(@NonNull Context context) {
        return new AssistantFirstStart(context.getApplicationContext().getSharedPreferences(AssistantPageController.PREFS, Context.MODE_PRIVATE));
    }

    /** Whether the user meets the Assistant for the first time: nobody answers there yet, and they were not asked who. */
    @MainThread
    public static boolean isFirst(@NonNull Context context) {
        return begun(context).step() == Step.WHO;
    }

    /** As {@link #of}, with what was there before it looked at once. */
    @NonNull
    @MainThread
    static AssistantFirstStart begun(@NonNull Context context) {
        AssistantFirstStart its = of(context);
        if (its.store.contains(STEP) && its.step() != Step.WHO) return its;
        boolean answers = new TaiRemoteSettings(context).isConfigured() || new OtherAgentSettings(context).picked() != null;
        its.begin(!its.store.contains(STEP) && AssistantChatStore.getInstance(context.getApplicationContext()).wasUsed(), answers);
        return its;
    }

    /** {@code used}: there was a chat already. {@code answers}: who does was settled before, as in the launcher's own setup. */
    @VisibleForTesting
    void begin(boolean used, boolean answers) {
        if (!store.contains(STEP)) to(used ? Step.DONE : answers ? Step.TRY : Step.WHO);
        else if (answers && step() == Step.WHO) to(Step.TRY);
    }

    @NonNull
    Step step() {
        String name = store.getString(STEP, null);
        for (Step each : Step.values()) if (each.name().equals(name)) return each;
        return Step.DONE;
    }

    void to(@NonNull Step step) {
        store.edit().putString(STEP, step.name()).apply();
    }
}
