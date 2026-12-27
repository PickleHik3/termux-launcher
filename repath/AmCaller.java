import java.util.Arrays;

/**
 * Runs Termux's am with the app id given first as its caller. am names itself com.termux, and Android
 * refuses a broadcast or an activity from an app that says it is another.
 */
public final class AmCaller {

    public static void main(String[] args) throws Exception {
        try {
            Class.forName("com.termux.termuxam.FakeContext").getField("PACKAGE_NAME").set(null, args[0]);
        } catch (ReflectiveOperationException e) {
            System.err.println("am: runs as com.termux: " + e);
        }
        Class.forName("com.termux.termuxam.Am").getMethod("main", String[].class)
            .invoke(null, (Object) Arrays.copyOfRange(args, 1, args.length));
    }
}
