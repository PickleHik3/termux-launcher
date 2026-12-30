package com.termux.app.assistant.phone;

import android.content.Context;
import android.os.ParcelFileDescriptor;
import android.os.RemoteException;

import androidx.annotation.NonNull;

import com.termux.privileged.lane.IPrivilegedLane;
import com.termux.privileged.lane.PrivilegedLaneBinding;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/** {@code ScreenDriver} as the launcher reaches it: through Shizuku, or root where there is none. */
final class PhoneLane implements PhoneControl.Screens {
    private static final long BIND_MS = 15_000L;

    private final Context app;

    PhoneLane(@NonNull Context app) {
        this.app = app;
    }

    @NonNull @Override
    public Answer ask(@NonNull JSONObject request) throws IOException {
        PrivilegedLaneBinding binding = PrivilegedLaneBinding.getInstance();
        binding.start(app);
        try {
            IPrivilegedLane lane = binding.acquire(BIND_MS);
            byte[] all;
            ParcelFileDescriptor from = lane.phone(request.toString());
            if (from == null) throw new IOException("The phone's screen cannot be reached: restart Shizuku.");
            try (InputStream in = new ParcelFileDescriptor.AutoCloseInputStream(from)) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buffer = new byte[64 * 1024];
                for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
                all = out.toByteArray();
            }
            int line = 0;
            while (line < all.length && all[line] != '\n') line++;
            if (line == all.length) throw new IOException("The phone's screen could not be read.");
            return new Answer(new JSONObject(new String(all, 0, line, StandardCharsets.UTF_8)), java.util.Arrays.copyOfRange(all, line + 1, all.length));
        } catch (PrivilegedLaneBinding.Unavailable e) {
            throw new IOException("The phone's screen cannot be reached: " + e.getMessage() + ".", e);
        } catch (RemoteException | RuntimeException e) {
            throw new IOException("The phone's screen cannot be reached: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()) + ".", e);
        } catch (JSONException e) {
            throw new IOException("The phone's screen could not be read.", e);
        }
    }
}
