package com.termux.app.assistant.usage;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import org.json.JSONObject;
import org.junit.Test;

public class TokenUsageTest {
    private static void is(String usage, int input, int read, int write, int output, int reasoning) throws Exception {
        TokenUsage u = TokenUsage.read(new JSONObject(usage));
        assertNotNull(usage, u);
        assertEquals(usage, input + " " + read + " " + write + " " + output + " " + reasoning,
            u.input + " " + u.cacheRead + " " + u.cacheWrite + " " + u.output + " " + u.reasoning);
    }

    @Test
    public void eachServicesWayOfTellingIsReadIntoPartsThatDoNotOverlap() throws Exception {
        is("{\"prompt_tokens\":100,\"completion_tokens\":20}", 100, 0, 0, 20, 0);
        is("{\"prompt_tokens\":100,\"completion_tokens\":20,\"total_tokens\":120,\"prompt_tokens_details\":{\"cached_tokens\":60,\"cache_write_tokens\":30},"
            + "\"completion_tokens_details\":{\"reasoning_tokens\":15}}", 10, 60, 30, 20, 15);
        // DeepSeek; and one that counts the thinking beside the answer.
        is("{\"prompt_tokens\":100,\"completion_tokens\":20,\"prompt_cache_hit_tokens\":64}", 36, 64, 0, 20, 0);
        is("{\"prompt_tokens\":100,\"completion_tokens\":20,\"total_tokens\":150,\"completion_tokens_details\":{\"reasoning_tokens\":30}}", 100, 0, 0, 50, 30);
        assertNull(TokenUsage.read(null));
        assertNull(TokenUsage.read(new JSONObject("{\"prompt_tokens\":0}")));
        assertEquals(0.5, TokenUsage.read(new JSONObject("{\"prompt_tokens\":1,\"cost\":0.5}")).reportedCost, 0);
        assertNull(TokenUsage.read(new JSONObject("{\"prompt_tokens\":1,\"cost\":null}")).reportedCost);
    }

    private static final String LISTED = "{\"services\":{\"a.com\":{\"m-1\":[2,10,0.5,3],\"m-2\":[1,4,0,0,[1000,2,8,0,0]],\"m-3-2026-01-02\":[7,7,7,7]},"
        + "\"b.com\":{\"m-1\":[4,20,1,6]}}}";

    @Test
    public void aPriceIsTheServicesOwnAndAnUnknownOneIsNotNought() {
        ModelPrices prices = new ModelPrices(LISTED, null);
        TokenUsage usage = new TokenUsage(1_000_000, 1_000_000, 1_000_000, 1_000_000, 0, false, null);
        assertEquals(15.5, prices.of("https://a.com/v1", "M-1").of(usage), 1e-9);
        assertEquals(31, prices.of("https://b.com/v1", "m-1").of(usage), 1e-9);
        assertNull(prices.of("https://c.com/v1", "m-1"));
        assertNull(prices.of("", "m-1"));
        // Another model, however alike its name is.
        assertNull(prices.of("https://a.com/v1", "m-1-pro"));
        assertNotNull(prices.of("https://a.com/v1", "m-1-20260101"));
        assertNotNull(prices.of("https://a.com/v1", "m-3"));
        assertNull(new ModelPrices("nonsense", "nonsense").of("https://a.com", "m-1"));
    }

    @Test
    public void aLongRequestPaysTheDearerPriceForAllOfItAndKeptTokensAreNeverFree() {
        ModelPrices.Price price = new ModelPrices(LISTED, null).of("https://a.com", "m-2");
        assertEquals((1000 + 4 * 100) / 1e6, price.of(new TokenUsage(500, 500, 0, 100, 0, false, null)), 1e-12);
        assertEquals((2 * 1001 + 8 * 100) / 1e6, price.of(new TokenUsage(501, 500, 0, 100, 0, false, null)), 1e-12);
    }

    @Test
    public void theUsersOwnPriceComesFirst() {
        ModelPrices prices = new ModelPrices(LISTED, "{\"m-1\":{\"input\":1,\"output\":0},\"m-2\":{\"input\":\"dear\"}}");
        assertEquals(1, prices.of("https://a.com", "m-1").of(new TokenUsage(1_000_000, 0, 0, 5, 0, false, null)), 1e-9);
        assertNotNull(prices.of("http://192.168.1.5:8080/v1", "m-1"));
        assertEquals("what cannot be read does not hide the list", 4, prices.of("https://a.com", "m-2").output, 0);
    }

    @Test
    public void aNoughtTheUserWroteForKeptTokensIsFree() {
        ModelPrices prices = new ModelPrices(LISTED, "{\"m\":{\"input\":3,\"output\":15,\"cacheRead\":0,\"cacheWrite\":0}}");
        assertEquals(0, prices.of("https://a.com", "m").of(new TokenUsage(0, 1_000_000, 1_000_000, 0, 0, false, null)), 1e-12);
    }
}
