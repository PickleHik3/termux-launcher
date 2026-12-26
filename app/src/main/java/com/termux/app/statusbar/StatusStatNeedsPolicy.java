package com.termux.app.statusbar;

import androidx.annotation.NonNull;

import com.termux.privileged.PrivilegedChoice;

/**
 * Whether a system reading needs Shizuku or root: only where this phone refuses the app's own
 * read, the CPU where {@code /proc/stat} is refused, the GPU where its sysfs nodes are.
 */
public final class StatusStatNeedsPolicy {

    private StatusStatNeedsPolicy() {}

    /** Whether the app can read the stat itself. */
    public enum Access {
        /** It reads now. */
        DIRECT,
        /** The phone refuses the app's own read; a backend could fill it. */
        NEEDS_BACKEND,
        /** Not yet tried. */
        UNKNOWN,
        /** Nothing to read on this phone, even for root. */
        ABSENT
    }

    /**
     * Whether the GPU can only be read through a backend that is not up: the phone refuses the
     * app's own read and neither Shizuku nor root runs. Unknown and absent answer false.
     */
    public static boolean gpuNeedsBackend(@NonNull Access access, @NonNull PrivilegedChoice.Status status) {
        return access == Access.NEEDS_BACKEND && !backendUp(status);
    }

    private static boolean backendUp(@NonNull PrivilegedChoice.Status status) {
        return status == PrivilegedChoice.Status.USING_SHIZUKU
            || status == PrivilegedChoice.Status.USING_ROOT;
    }

}
