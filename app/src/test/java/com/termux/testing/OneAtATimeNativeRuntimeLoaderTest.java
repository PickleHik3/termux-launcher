package com.termux.testing;

import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.lang.reflect.InvocationTargetException;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

public class OneAtATimeNativeRuntimeLoaderTest {

    /** Goes through Robolectric's own entry, so it is red too when Robolectric no longer takes our loader. */
    @Test(timeout = 60_000)
    public void aSandboxThatStartsWhileAnotherLoadsWaitsForIt() throws Exception {
        List<URL> classPath = new ArrayList<>();
        for (String entry : System.getProperty("java.class.path").split(File.pathSeparator))
            classPath.add(new File(entry).toURI().toURL());
        // Classes of its own, as a sandbox has.
        ClassLoader sandbox = new URLClassLoader(classPath.toArray(new URL[0]), ClassLoader.getSystemClassLoader().getParent());
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread next = new Thread(() -> {
            try {
                sandbox.loadClass("org.robolectric.nativeruntime.DefaultNativeRuntimeLoader")
                    .getMethod("injectAndLoad").invoke(null);
            } catch (InvocationTargetException e) {
                failure.set(e.getCause());
            } catch (Throwable t) {
                failure.set(t);
            }
        });
        boolean waited;
        synchronized (OneAtATimeNativeRuntimeLoader.PROCESS_LOCK) {
            next.start();
            while (next.isAlive() && !waitsForTheLoad(next)) Thread.sleep(5);
            waited = next.isAlive();
        }
        next.join();
        assertNull(failure.get());
        assertTrue("it loaded while another sandbox was loading", waited);
    }

    /** Blocked in our loader itself: the thread also blocks for a moment now and then while classes load. */
    private static boolean waitsForTheLoad(Thread thread) {
        StackTraceElement[] stack = thread.getStackTrace();
        return thread.getState() == Thread.State.BLOCKED && stack.length > 0
            && stack[0].getClassName().equals(OneAtATimeNativeRuntimeLoader.class.getName());
    }
}
