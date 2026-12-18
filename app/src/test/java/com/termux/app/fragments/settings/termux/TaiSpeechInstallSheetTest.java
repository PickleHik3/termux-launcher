package com.termux.app.fragments.settings.termux;

import static org.junit.Assert.assertEquals;

import com.termux.ai.TaiModelCatalog;
import com.termux.ai.TaiTierPolicy;

import org.junit.Test;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** The Whisper install sheet's button: a model already on the phone is offered for use, not downloaded again. */
public class TaiSpeechInstallSheetTest {
    @Test
    public void aChoiceOnThePhoneIsUsedNotInstalled() {
        Set<String> installed = new HashSet<>(Arrays.asList(TaiTierPolicy.WHISPER_SMALL, TaiModelCatalog.WHISPER_BASE_GPU_ID));
        String active = TaiModelCatalog.WHISPER_BASE_GPU_ID;
        assertEquals(TaiSpeechInstallSheet.Action.INSTALL, TaiSpeechInstallSheet.action(TaiTierPolicy.WHISPER_BASE, installed, active));
        assertEquals(TaiSpeechInstallSheet.Action.USE, TaiSpeechInstallSheet.action(TaiTierPolicy.WHISPER_SMALL, installed, active));
        assertEquals(TaiSpeechInstallSheet.Action.IN_USE, TaiSpeechInstallSheet.action(active, installed, active));
    }
}
