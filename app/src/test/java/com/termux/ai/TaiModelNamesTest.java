package com.termux.ai;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Iterator;

@RunWith(RobolectricTestRunner.class)
public class TaiModelNamesTest {

    @Test
    public void aModelIsCalledByItsNameAndVersion() {
        String[][] cases = {
            {"claude-fable-5.2", "Fable 5.2"},
            {"claude-fable-5-2", "Fable 5.2"},
            {"claude-sonnet-5", "Sonnet 5"},
            {"claude-haiku-4-5-20251001", "Haiku 4.5"},
            {"claude-3-5-sonnet-20241022", "Sonnet 3.5"},
            {"claude-3-opus-latest", "Opus 3"},
            {"claude-opus-5.6-batch", "Opus 5.6 Batch"},
            {"anthropic/claude-opus-5.6", "Opus 5.6"},
            {"us.anthropic.claude-opus-4-1-20250805-v1:0", "Opus 4.1"},
            {"anthropic.claude-opus-4-6-v1", "Opus 4.6"},
            {"gpt-5.6-codex", "GPT-5.6 Codex"},
            {"gpt-4o-2024-08-06", "GPT-4o"},
            {"gpt-oss-120b", "GPT-OSS 120B"},
            {"openai/gpt-oss-20b:free", "GPT-OSS 20B Free"},
            {"o4-mini", "o4-mini"},
            {"glm-5.2", "GLM-5.2"},
            {"deepseek-v4", "DeepSeek V4"},
            {"deepseek-v4p1-flash-us-spot", "DeepSeek V4.1 Flash US Spot"},
            {"deepseek-chat-v3", "DeepSeek Chat V3"},
            {"kimi-k3-thinking", "Kimi K3 Thinking"},
            {"gemini-3.1-pro-preview", "Gemini 3.1 Pro Preview"},
            {"google.gemma-4-e2b", "Gemma 4 E2B"},
            {"qwen3-coder-30b-a3b-instruct", "Qwen3 Coder 30B A3B Instruct"},
            {"accounts/fireworks/models/llama-4-scout", "Llama 4 Scout"},
            {"llama3.2:latest", "Llama3.2"},
            {"qwen3:8b", "Qwen3 8B"},
            {"mistral-large-latest", "Mistral Large"},
        };
        for (String[] one : cases) assertEquals(one[0], one[1], TaiModelNames.of(one[0]));
    }

    @Test
    public void twoModelsOfAListAreNotCalledTheSame() {
        assertEquals(Arrays.asList("claude-haiku-4-5", "claude-haiku-4-5-20251001", "Fable 5.2"),
            TaiModelNames.of(Arrays.asList("claude-haiku-4-5", "claude-haiku-4-5-20251001", "claude-fable-5.2")));
    }

    @Test
    public void everyModelTheAppKnowsHasAName() throws Exception {
        JSONObject windows = new JSONObject(new String(Files.readAllBytes(new File("src/main/assets/assistant/model-windows.json").toPath()),
            StandardCharsets.UTF_8)).getJSONObject("windows");
        for (Iterator<String> ids = windows.keys(); ids.hasNext(); ) {
            String id = ids.next(), name = TaiModelNames.of(id);
            assertFalse(id, name.trim().isEmpty() || name.contains("  ") || name.contains("Claude") || name.contains("Anthropic"));
        }
    }

    @Test
    public void aModelNamedByItsFileHasTheNameWithoutTheEnding() {
        assertEquals("Mistral 7B Instruct", TaiModelNames.of("mistral-7b-instruct.gguf"));
        assertEquals("Gemma 3 4B IT", TaiModelNames.of("/models/gemma-3-4b-it-Q4_K_M.gguf"));
        assertEquals("Llama 3 Instruct", TaiModelNames.of("Llama-3-Instruct.Q4_K_M.gguf"));
        assertEquals("Qwen3 8B", TaiModelNames.of("qwen3-8b-f16.gguf"));
        assertEquals(Arrays.asList("qwen3-8b-q4_0.gguf", "qwen3-8b-q8_0.gguf"),
            TaiModelNames.of(Arrays.asList("qwen3-8b-q4_0.gguf", "qwen3-8b-q8_0.gguf")));
    }

    @Test
    public void whatIsNoNameStaysAsItIs() {
        assertEquals("", TaiModelNames.of(""));
        assertEquals("-", TaiModelNames.of("-"));
        assertEquals("Latest", TaiModelNames.of("latest"));
    }
}
