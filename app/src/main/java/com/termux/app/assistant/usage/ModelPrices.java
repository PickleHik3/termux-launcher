package com.termux.app.assistant.usage;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.net.URI;
import java.util.Iterator;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * What a model costs, in dollars for a million tokens. The same model has another price at another service, so a price is
 * looked up by both, in a list taken from pi's catalog ({@code model-prices.json}, written by
 * {@code scripts/update-model-windows.py}). What the user wrote in their own list comes first. A model neither knows has
 * no price: it is said to be unknown, never free.
 */
public final class ModelPrices {
    /** One model's price. */
    public static final class Price {
        final double input, output, cacheRead, cacheWrite;
        /** Dearer prices for a request longer than so many tokens: {@code {above, input, output, cacheRead, cacheWrite}}. */
        private final double[][] tiers;

        Price(double input, double output, double cacheRead, double cacheWrite, double[][] tiers) {
            this.input = input;
            this.output = output;
            this.cacheRead = kept(cacheRead, input);
            this.cacheWrite = kept(cacheWrite, input);
            this.tiers = tiers;
            for (double[] tier : tiers) for (int i = 3; i < 5; i++) tier[i] = kept(tier[i], tier[1]);
        }

        /** A service with no price of its own for what it keeps is taken to charge it as any other. */
        private static double kept(double price, double input) {
            return price > 0 ? price : input;
        }

        /** What {@code usage} comes to, in dollars. A request past a tier's length pays that tier's price for all of it. */
        public double of(@NonNull TokenUsage usage) {
            double[] now = {-1, input, output, cacheRead, cacheWrite};
            for (double[] tier : tiers) if (usage.prompt() > tier[0] && tier[0] > now[0]) now = tier;
            return (usage.input * now[1] + usage.output * now[2] + usage.cacheRead * now[3] + usage.cacheWrite * now[4]) / 1_000_000d;
        }
    }

    /** What a name may end with and still be the same model at the same price: a date, or that it is the latest. */
    private static final Pattern DATED = Pattern.compile("(-\\d{8}|-\\d{4}-\\d{2}-\\d{2}|-latest|@\\d{8})$");

    private final JSONObject services;
    private final JSONObject own;

    /** {@code listed}: the app's list. {@code own}: the user's, or null. What cannot be read is an empty list. */
    public ModelPrices(@NonNull String listed, @Nullable String own) {
        JSONObject services = object(listed).optJSONObject("services");
        this.services = services == null ? new JSONObject() : services;
        this.own = object(own);
    }

    private static JSONObject object(@Nullable String json) {
        try {
            return json == null || json.trim().isEmpty() ? new JSONObject() : new JSONObject(json);
        } catch (JSONException e) {
            return new JSONObject();
        }
    }

    /** The price of {@code model} at {@code address} (its base URL); null when nobody knows it. */
    @Nullable
    public Price of(@NonNull String address, @NonNull String model) {
        Object mine = named(own, model);
        if (mine instanceof JSONObject) {
            Price price = written((JSONObject) mine);
            if (price != null) return price;
        }
        JSONObject service = services.optJSONObject(host(address));
        Object listed = service == null ? null : named(service, model);
        return listed instanceof JSONArray ? listed((JSONArray) listed) : null;
    }

    @Nullable
    private static Object named(JSONObject list, String model) {
        String name = model.trim().toLowerCase(Locale.ROOT);
        String undated = DATED.matcher(name).replaceFirst("");
        Object dated = null;
        for (Iterator<String> names = list.keys(); names.hasNext(); ) {
            String each = names.next();
            String lower = each.toLowerCase(Locale.ROOT);
            if (lower.equals(name)) return list.opt(each);
            if (DATED.matcher(lower).replaceFirst("").equals(undated)) dated = list.opt(each);
        }
        return dated;
    }

    /** {@code {"input": 3, "output": 15}}; what is kept costs what is read, unless it says so. */
    @Nullable
    private static Price written(JSONObject price) {
        double input = price.optDouble("input", Double.NaN), output = price.optDouble("output", Double.NaN);
        if (!(input >= 0) || !(output >= 0)) return null;
        return new Price(input, output, price.optDouble("cacheRead", input), price.optDouble("cacheWrite", input), new double[0][]);
    }

    /** {@code [input, output, cacheRead, cacheWrite, [above, input, output, cacheRead, cacheWrite]…]}. */
    @Nullable
    private static Price listed(JSONArray price) {
        if (price.length() < 4) return null;
        double[][] tiers = new double[price.length() - 4][5];
        for (int i = 0; i < tiers.length; i++) {
            JSONArray tier = price.optJSONArray(i + 4);
            if (tier == null) return null;
            for (int j = 0; j < 5; j++) tiers[i][j] = tier.optDouble(j, 0);
        }
        return new Price(price.optDouble(0), price.optDouble(1), price.optDouble(2), price.optDouble(3), tiers);
    }

    @NonNull
    static String host(@NonNull String address) {
        try {
            String host = new URI(address.trim()).getHost();
            return host == null ? "" : host.toLowerCase(Locale.ROOT);
        } catch (Exception e) {
            return "";
        }
    }
}
