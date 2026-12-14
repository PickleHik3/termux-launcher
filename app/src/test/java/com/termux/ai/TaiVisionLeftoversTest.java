package com.termux.ai;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * The retired wallpaper vision models: which leftovers the one-time cleanup deletes, and that
 * a leftover is still a tool model, never chat, and still never evicts or idles in the resident set.
 */
public class TaiVisionLeftoversTest {
    private static final long MB = 1024L * 1024L;
    private static final long NOW = 10_000_000L;

    private static TaiModelSpec spec(String id, String capability) {
        return new TaiModelSpec(id, id, "role", "downloaded", "/models/" + id + "/graph.tflite", "Apache-2.0",
            55L * MB, new LinkedHashSet<>(Collections.singletonList(capability)));
    }

    @Test
    public void theU2NetSubjectEntryIsKeptWhileTheRetiredU2NetIdIsStillDeleted() {
        TaiModelSpec current = spec(TaiModelCatalog.U2NET_SUBJECT_ID, TaiModelSpec.CAPABILITY_SUBJECT_SEGMENTATION);
        TaiModelSpec retired = spec("u2net", TaiModelSpec.CAPABILITY_SUBJECT_SEGMENTATION);
        TaiModelSpec ormbg = spec(TaiModelCatalog.ORMBG_ID, TaiModelSpec.CAPABILITY_SUBJECT_SEGMENTATION);
        assertEquals(Collections.singleton("u2net"),
            TaiVisionLeftovers.idsToDelete(Arrays.asList(current, ormbg, retired),
                Arrays.asList(TaiModelCatalog.U2NET_SUBJECT_ID, TaiModelCatalog.ORMBG_ID, "u2net")));
    }

    @Test
    public void sceneAndCutOutModelsAreDeletedAndDepthAndChatAreKept() {
        TaiModelSpec depth = spec("depth-anything-3-small", TaiModelSpec.CAPABILITY_DEPTH_ESTIMATION);
        TaiModelSpec depthImport = spec("some-depth-import", TaiModelSpec.CAPABILITY_DEPTH_ESTIMATION);
        TaiModelSpec scene = spec("some-scene-import", TaiModelSpec.CAPABILITY_SCENE_SEGMENTATION);
        TaiModelSpec chat = spec("gemma-4-e2b-it", TaiModelSpec.CAPABILITY_TEXT_CHAT);
        Set<String> ids = TaiVisionLeftovers.idsToDelete(Arrays.asList(depth, depthImport, scene, chat),
            Arrays.asList("u2net", "depth-anything-v2-small", "gemma-4-e2b-it", ""));
        assertEquals(new LinkedHashSet<>(Arrays.asList("some-scene-import", "u2net")), ids);
    }

    @Test
    public void aDepthSpecKnownOnlyByIdIsKeptAndALegacySceneSpecIsDeleted() {
        TaiModelSpec bareDepth = spec("depth-anything-v2-small", TaiModelSpec.CAPABILITY_TEXT_CHAT);
        TaiModelSpec bareScene = spec("segformer-b0-ade20k", TaiModelSpec.CAPABILITY_TEXT_CHAT);
        assertEquals(Collections.singleton("segformer-b0-ade20k"),
            TaiVisionLeftovers.idsToDelete(Arrays.asList(bareDepth, bareScene), Collections.<String>emptyList()));
    }

    @Test
    public void theLayeredPhotoModelsAreKeptAndTheRetiredOnesStillDeleted() {
        TaiModelSpec subject = spec(TaiModelCatalog.ORMBG_ID, TaiModelSpec.CAPABILITY_SUBJECT_SEGMENTATION);
        TaiModelSpec encoder = spec(TaiModelCatalog.SAM2_TINY_ENCODER_ID, TaiModelSpec.CAPABILITY_PROMPTED_SEGMENTATION);
        TaiModelSpec decoder = spec(TaiModelCatalog.SAM2_TINY_DECODER_ID, TaiModelSpec.CAPABILITY_PROMPTED_SEGMENTATION);
        TaiModelSpec u2net = spec("u2net", TaiModelSpec.CAPABILITY_SUBJECT_SEGMENTATION);
        TaiModelSpec scene = spec("segformer-b0-ade20k", TaiModelSpec.CAPABILITY_SCENE_SEGMENTATION);
        Set<String> ids = TaiVisionLeftovers.idsToDelete(Arrays.asList(subject, encoder, decoder, u2net, scene),
            Arrays.asList(TaiModelCatalog.ORMBG_ID, "u2net"));
        assertEquals(new LinkedHashSet<>(Arrays.asList("u2net", "segformer-b0-ade20k")), ids);
    }

    private static List<TaiModelSpec> keptModels() {
        return Arrays.asList(
            spec(TaiModelCatalog.DEPTH_ANYTHING_3_SMALL_ID, TaiModelSpec.CAPABILITY_DEPTH_ESTIMATION),
            spec(TaiModelCatalog.DEPTH_ANYTHING_V2_SMALL_ID, TaiModelSpec.CAPABILITY_DEPTH_ESTIMATION),
            spec(TaiModelCatalog.ORMBG_ID, TaiModelSpec.CAPABILITY_SUBJECT_SEGMENTATION),
            spec(TaiModelCatalog.U2NET_SUBJECT_ID, TaiModelSpec.CAPABILITY_SUBJECT_SEGMENTATION),
            spec(TaiModelCatalog.SAM2_TINY_ENCODER_ID, TaiModelSpec.CAPABILITY_PROMPTED_SEGMENTATION),
            spec(TaiModelCatalog.SAM2_TINY_DECODER_ID, TaiModelSpec.CAPABILITY_PROMPTED_SEGMENTATION));
    }

    private static List<String> keptIds() {
        List<String> ids = new ArrayList<>();
        for (TaiModelSpec spec : keptModels()) ids.add(spec.id);
        return ids;
    }

    @Test
    public void theSecondPassDeletesTheRetiredSubjectModelsFromSpecsRecordsAndFolders() {
        TaiModelSpec birefnet = spec("birefnet-lite", TaiModelSpec.CAPABILITY_SUBJECT_SEGMENTATION);
        List<TaiModelSpec> specs = new ArrayList<>(keptModels());
        specs.add(birefnet);
        Set<String> ids = TaiVisionLeftovers.retiredSubjectIdsToDelete(specs, Arrays.asList("dis-isnet", "gemma"),
            Arrays.asList("birefnet-lite", "somewhere-else"));
        assertEquals(new LinkedHashSet<>(Arrays.asList("birefnet-lite", "dis-isnet")), ids);
    }

    @Test
    public void theSecondPassHasNothingToDeleteOnAPhoneWithoutThem() {
        assertEquals(Collections.emptySet(), TaiVisionLeftovers.retiredSubjectIdsToDelete(
            keptModels(), keptIds(), keptIds()));
    }

    @Test
    public void theKeptModelsSurviveBothPasses() {
        List<TaiModelSpec> kept = keptModels();
        assertEquals(Collections.emptySet(), TaiVisionLeftovers.idsToDelete(kept, keptIds()));
        assertEquals(Collections.emptySet(), TaiVisionLeftovers.retiredSubjectIdsToDelete(kept, keptIds(), keptIds()));
        // The pre-existing first pass would delete the retired ids if it ran for the first time now,
        // so a phone that never ran it loses them there; a phone that did loses them in the second.
        TaiModelSpec dis = spec("dis-isnet", TaiModelSpec.CAPABILITY_SUBJECT_SEGMENTATION);
        assertEquals(Collections.singleton("dis-isnet"),
            TaiVisionLeftovers.idsToDelete(Arrays.asList(dis), Collections.<String>emptyList()));
    }

    @Test
    public void thePassesAreKeyedSeparately() {
        org.junit.Assert.assertNotEquals(TaiVisionLeftovers.KEY_DONE, TaiVisionLeftovers.KEY_RETIRED_SUBJECTS_DONE);
        assertEquals("tai_vision_leftovers_cleaned_v1", TaiVisionLeftovers.KEY_DONE);
    }

    @Test
    public void aVisionModelIsToolOnlyAndNeverChat() {
        String[][] cases = {
            {"depth-anything-3-small", TaiModelSpec.CAPABILITY_DEPTH_ESTIMATION},
            {"depth-anything-v2-small", TaiModelSpec.CAPABILITY_DEPTH_ESTIMATION},
            {"segformer-b0-ade20k", TaiModelSpec.CAPABILITY_SCENE_SEGMENTATION},
            {"u2net", TaiModelSpec.CAPABILITY_SUBJECT_SEGMENTATION},
            {TaiModelCatalog.SAM2_TINY_ENCODER_ID, TaiModelSpec.CAPABILITY_PROMPTED_SEGMENTATION},
        };
        for (String[] c : cases) {
            LinkedHashSet<String> source = new LinkedHashSet<>(Arrays.asList(c[1], TaiModelSpec.CAPABILITY_TEXT_CHAT));
            LinkedHashSet<String> endpoint = TaiModelSpec.endpointCapabilitiesFor(c[0],
                TaiModelSpec.BACKEND_LITERT_LM, TaiModelSpec.FORMAT_LITERTLM, source, "/models/" + c[0] + "/graph.tflite");
            assertEquals(c[0], Collections.singleton(c[1]), endpoint);
            assertTrue(TaiModelSpec.isVisionTool(endpoint));
        }
        assertFalse(TaiModelSpec.isVisionTool(Collections.singleton(TaiModelSpec.CAPABILITY_TEXT_CHAT)));
        assertFalse(TaiModelSpec.isVisionTool(Collections.singleton(TaiModelSpec.CAPABILITY_TEXT_TO_SPEECH)));
        assertTrue(spec("u2net", TaiModelSpec.CAPABILITY_SUBJECT_SEGMENTATION).isVisionTool());
    }

    @Test
    public void aVisionResidentIsNeverAnEvictionCandidateNorIdle() {
        TaiResidency.Entry graph = new TaiResidency.Entry("u2net", TaiResidency.Kind.VISION,
            TaiModelSpec.BACKEND_LITERT_LM, "cpu", 0, 180L * MB, null, NOW - 3_600_000L, false);
        TaiResidency.Entry embedding = new TaiResidency.Entry("embeddinggemma", TaiResidency.Kind.EMBEDDING,
            TaiModelSpec.BACKEND_LITERT_LM, "cpu", 0, 200L * MB, null, NOW - 1_000L, false);
        List<TaiResidency.Entry> residents = Arrays.asList(graph, embedding);
        assertEquals(Collections.singletonList(embedding),
            TaiResidency.evictionCandidates(residents, TaiResidency.Kind.VISION, TaiModelSpec.BACKEND_LITERT_LM));
        assertEquals(Collections.singletonList(embedding), TaiPressureWatch.idleInEvictionOrder(residents, true));
        assertEquals(0L, TaiPressureWatch.idleLimitMs(TaiResidency.Kind.VISION));
        assertTrue(TaiPressureWatch.idleExpired(residents, NOW + 10L * 3_600_000L).stream()
            .noneMatch(e -> e.kind == TaiResidency.Kind.VISION));
    }
}
