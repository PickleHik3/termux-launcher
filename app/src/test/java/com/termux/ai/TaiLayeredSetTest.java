package com.termux.ai;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import com.termux.ai.TaiSubjectChoice.Outcome;

public class TaiLayeredSetTest {
    private static final String DA3 = TaiModelCatalog.DEPTH_ANYTHING_3_SMALL_ID;
    private static final String DAV2 = TaiModelCatalog.DEPTH_ANYTHING_V2_SMALL_ID;

    private static List<String> ids(TaiLayeredSet set) {
        List<String> ids = new ArrayList<>();
        for (TaiLayeredSet.Member member : set.members) ids.add(member.modelId);
        return ids;
    }

    @Test
    public void aPhoneNotYetTriedGetsDepthOrmbgAndBothTapToChooseModels() {
        TaiLayeredSet set = TaiLayeredSet.of(DA3, Outcome.UNKNOWN);
        assertEquals(Arrays.asList(DA3, TaiModelCatalog.ORMBG_ID, TaiModelCatalog.SAM2_TINY_ENCODER_ID,
            TaiModelCatalog.SAM2_TINY_DECODER_ID), ids(set));
        assertEquals(ids(set), ids(TaiLayeredSet.of(DA3, Outcome.ORMBG)));
        // About 328 MB.
        assertTrue(set.totalBytes + "", set.totalBytes >= 328_000_000L && set.totalBytes < 329_000_000L);
        assertEquals(55_035_456L + 176_240_148L + 80_278_528L + 16_968_160L, set.totalBytes);
    }

    @Test
    public void aU2NetPhoneHoldsDepthU2NetAndTheTapToChooseModels() {
        TaiLayeredSet set = TaiLayeredSet.of(DA3, Outcome.U2NET);
        assertEquals(Arrays.asList(DA3, TaiModelCatalog.U2NET_SUBJECT_ID, TaiModelCatalog.SAM2_TINY_ENCODER_ID,
            TaiModelCatalog.SAM2_TINY_DECODER_ID), ids(set));
        // About 240 MB.
        assertTrue(set.totalBytes + "", set.totalBytes >= 240_000_000L && set.totalBytes < 241_000_000L);
        assertFalse(set.contains(TaiModelCatalog.ORMBG_ID));
    }

    @Test
    public void aPhoneWithNoSubjectModelKeepsOnlyTheDepthModel() {
        TaiLayeredSet set = TaiLayeredSet.of(DA3, Outcome.NONE);
        assertEquals(Collections.singletonList(DA3), ids(set));
        assertEquals(55_035_456L, set.totalBytes);
    }

    @Test
    public void theDepthModelIsTheOneThePhoneGets() {
        assertEquals(DAV2, TaiLayeredSet.of(DAV2, Outcome.UNKNOWN).members.get(0).modelId);
        assertEquals(TaiLayeredSet.Role.DEPTH, TaiLayeredSet.of(DAV2, Outcome.UNKNOWN).members.get(0).role);
        assertEquals(27_733_680L + 176_240_148L + 80_278_528L + 16_968_160L,
            TaiLayeredSet.of(DAV2, Outcome.ORMBG).totalBytes);
    }

    @Test
    public void rolesAreDepthSubjectAndTapToChoose() {
        List<TaiLayeredSet.Member> members = TaiLayeredSet.of(DA3, Outcome.UNKNOWN).members;
        assertEquals(TaiLayeredSet.Role.DEPTH, members.get(0).role);
        assertEquals(TaiLayeredSet.Role.SUBJECT, members.get(1).role);
        assertEquals(TaiLayeredSet.Role.TAP_TO_CHOOSE, members.get(2).role);
        assertEquals(TaiLayeredSet.Role.TAP_TO_CHOOSE, members.get(3).role);
    }

    @Test
    public void missingIsWhatIsNotInstalledAndItsBytes() {
        TaiLayeredSet set = TaiLayeredSet.of(DA3, Outcome.UNKNOWN);
        assertEquals(set.totalBytes, set.missingBytes(Collections.<String>emptyList()));
        assertEquals(0L, set.missingBytes(ids(set)));
        assertEquals(176_240_148L, set.missingBytes(Arrays.asList(DA3, TaiModelCatalog.SAM2_TINY_ENCODER_ID,
            TaiModelCatalog.SAM2_TINY_DECODER_ID)));
        assertEquals(1, set.missing(Arrays.asList(DA3, TaiModelCatalog.SAM2_TINY_ENCODER_ID,
            TaiModelCatalog.SAM2_TINY_DECODER_ID)).size());
    }

    @Test
    public void afterTheFallbackOrmbgIsStaleAndWithNoModelEverythingButDepthIs() {
        List<String> everything = Arrays.asList(DA3, TaiModelCatalog.ORMBG_ID, TaiModelCatalog.U2NET_SUBJECT_ID,
            TaiModelCatalog.SAM2_TINY_ENCODER_ID, TaiModelCatalog.SAM2_TINY_DECODER_ID);
        assertEquals(Collections.singletonList(TaiModelCatalog.ORMBG_ID),
            TaiLayeredSet.of(DA3, Outcome.U2NET).staleIds(everything).subList(0, 1));
        assertEquals(Arrays.asList(TaiModelCatalog.ORMBG_ID, TaiModelCatalog.SAM2_TINY_ENCODER_ID,
            TaiModelCatalog.SAM2_TINY_DECODER_ID).size() + 1, TaiLayeredSet.of(DA3, Outcome.NONE).staleIds(everything).size());
        assertFalse(TaiLayeredSet.of(DA3, Outcome.NONE).staleIds(everything).contains(DA3));
        assertTrue(TaiLayeredSet.of(DA3, Outcome.UNKNOWN).staleIds(Arrays.asList(DA3, TaiModelCatalog.ORMBG_ID)).isEmpty());
    }

    @Test
    public void theLayeredOnlyIdsNeverIncludeADepthModel() {
        assertFalse(TaiLayeredSet.LAYERED_ONLY_IDS.contains(DA3));
        assertFalse(TaiLayeredSet.LAYERED_ONLY_IDS.contains(DAV2));
        assertEquals(4, TaiLayeredSet.LAYERED_ONLY_IDS.size());
    }
}
