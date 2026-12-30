package com.termux.privileged.phone;

import android.os.Looper;
import android.system.Os;

import androidx.annotation.Keep;

import java.io.BufferedReader;
import java.io.DataOutputStream;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/**
 * {@link ScreenDriver} as a program of its own, for a rooted phone without Shizuku: {@code app_process} runs it as the
 * shell's user. It takes a request a line and answers each with its length and its bytes, until its input ends.
 */
@Keep
public final class ScreenMain {
    private ScreenMain() {
    }

    @Keep
    public static void main(String[] args) throws Exception {
        // Android's own libraries print to the output now and then; the answers go where they cannot.
        FileDescriptor answers = Os.dup(FileDescriptor.out);
        Os.dup2(FileDescriptor.err, 1);
        Looper.prepareMainLooper();
        Thread serves = new Thread(() -> {
            try (BufferedReader in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
                 DataOutputStream out = new DataOutputStream(new FileOutputStream(answers))) {
                ScreenDriver driver = new ScreenDriver();
                for (String line; (line = in.readLine()) != null; ) {
                    byte[] answer = driver.ask(line);
                    out.writeInt(answer.length);
                    out.write(answer);
                    out.flush();
                }
            } catch (java.io.IOException e) {
                // The launcher is gone, and so is the reason to be here.
            }
            System.exit(0);
        }, "phone-serve");
        serves.start();
        Looper.loop();
    }
}
