package com.termux.app.statusbar;

import androidx.annotation.NonNull;

import java.util.Locale;

/** A kernel thread's name as the process list says it. */
public final class KernelProcessName {

    private KernelProcessName() {}

    /** {@code rawName} in words: "[kworker/u16:3-events]" is "Kernel · events". */
    @NonNull
    public static String friendly(@NonNull String rawName) {
        String name = rawName.replace("[", "").replace("]", "");
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.contains("memlat")) return "Kernel · memory latency";
        if (lower.startsWith("kworker")) {
            int dash = name.lastIndexOf('-');
            String queue = dash >= 0 && dash + 1 < name.length()
                ? name.substring(dash + 1).replace('_', ' ') : "worker";
            return "Kernel · " + queue;
        }
        if (lower.startsWith("irq/")) return "Kernel · IRQ " + name.substring(4);
        if (lower.startsWith("ksoftirqd")) return "Kernel · soft IRQ";
        if (lower.startsWith("migration")) return "Kernel · migration";
        if (lower.startsWith("rcu")) return "Kernel · RCU";
        if (lower.endsWith("events") || lower.endsWith("events unbound")) {
            return "Kernel · events";
        }
        return "Kernel · " + name.replace('_', ' ');
    }
}
