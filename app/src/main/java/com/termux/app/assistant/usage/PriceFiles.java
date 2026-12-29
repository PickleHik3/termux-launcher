package com.termux.app.assistant.usage;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.function.Supplier;

/** The prices as they stand now: the app's list, and the user's file, read again once it has changed. */
public final class PriceFiles implements Supplier<ModelPrices> {
    /** A list of prices is short; anything longer is another file. */
    private static final long OWN_MOST = 1024 * 1024;

    private final Context app;
    private final File own;
    @Nullable private String listed;
    @Nullable private ModelPrices prices;
    private long ownStamp = -1;

    /** {@code own}: {@code {"model": {"input": 3, "output": 15, "cacheRead": 0.3, "cacheWrite": 3.75}}}, dollars a million. */
    public PriceFiles(@NonNull Context app, @NonNull File own) {
        this.app = app;
        this.own = own;
    }

    @NonNull
    @Override
    public synchronized ModelPrices get() {
        long stamp = own.isFile() && own.length() <= OWN_MOST ? own.lastModified() * 31 + own.length() : 0;
        ModelPrices known = prices;
        if (known != null && stamp == ownStamp) return known;
        if (listed == null) {
            try (InputStream in = app.getAssets().open("assistant/model-prices.json")) {
                listed = text(in);
            } catch (IOException e) {
                listed = "";
            }
        }
        String mine = null;
        if (stamp != 0) {
            try (InputStream in = new FileInputStream(own)) {
                mine = text(in);
            } catch (IOException e) {
                // Without it the app's list stands.
            }
        }
        ownStamp = stamp;
        return prices = new ModelPrices(listed, mine);
    }

    private static String text(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[16 * 1024];
        for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }
}
