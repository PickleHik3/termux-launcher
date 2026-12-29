package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.ai.ModelAvailability;

import org.junit.Test;

public class AssistantModelPresenterTest {
    private static AssistantModelStatus.Snapshot remote(boolean ready) {
        return AssistantModelStatus.compute(new AssistantModelStatus.Source() {
            @NonNull @Override public String defaultModelId() { return AssistantModelStatus.MODEL_E2B; }
            @NonNull @Override public ModelAvailability.State stateOf(@NonNull String id) {
                return ModelAvailability.State.MISSING;
            }
            @Nullable @Override public AssistantModelStatus.Download download(@NonNull String id) { return null; }
            @Nullable @Override public AssistantModelStatus.RemotePick remote() {
                return new AssistantModelStatus.RemotePick("remote/qwen3-32b", ready);
            }
        });
    }

    @Test
    public void remoteReadyCanAnswerAndShowsAReadyChip() {
        AssistantModelStatus.Snapshot s = remote(true);
        assertTrue(AssistantModelPresenter.canAnswer(s));
        assertEquals(AssistantModelPresenter.Chip.READY, AssistantModelPresenter.chip(s));
    }

    @Test
    public void remoteNotSetUpCannotAnswerAndShowsNoModel() {
        AssistantModelStatus.Snapshot s = remote(false);
        assertFalse(AssistantModelPresenter.canAnswer(s));
        assertEquals(AssistantModelPresenter.Chip.NO_MODEL, AssistantModelPresenter.chip(s));
    }

    @Test
    public void aRemoteModelIsCalledByItsName() {
        assertTrue(AssistantModelPresenter.isRemote(remote(true).defaultModel.modelId));
        assertEquals("Qwen3 32B", AssistantModelPresenter.remoteName(remote(true).defaultModel.modelId));
        assertFalse(AssistantModelPresenter.isRemote(AssistantModelStatus.MODEL_E2B));
    }
}
