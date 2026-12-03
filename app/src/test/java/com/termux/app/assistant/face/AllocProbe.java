package com.termux.app.assistant.face;

import java.lang.reflect.Method;

/**
 * Bytes the current thread has allocated, read through the JDK's extension bean. Reflection only:
 * the unit-test classpath compiles against android.jar, which has no java.lang.management.
 */
final class AllocProbe {
    private static Object bean;
    private static Method method;

    private AllocProbe() {
    }

    static long bytes() {
        try {
            if (method == null) {
                bean = Class.forName("java.lang.management.ManagementFactory")
                        .getMethod("getThreadMXBean").invoke(null);
                method = Class.forName("com.sun.management.ThreadMXBean")
                        .getMethod("getThreadAllocatedBytes", long.class);
            }
            return (Long) method.invoke(bean, Thread.currentThread().getId());
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }
}
