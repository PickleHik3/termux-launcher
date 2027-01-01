package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.assistant.link.CodingAgent;
import com.termux.app.assistant.link.SignInScreen;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BooleanSupplier;

/** A sign-in with a program that behaves as the agents were seen to on 2026-12-30: here it is a shell script. */
public class AgentAccountsTest {
    /** What Claude Code's own command does: it opens one page, prints another, and takes a code. A file is its account. */
    private static final String CLAUDE = "case $2 in\n"
        + "status) if [ -e \"$ACCOUNT\" ]; then echo '{ \"loggedIn\": true }'; else echo '{ \"loggedIn\": false }'; exit 1; fi;;\n"
        + "login) echo 'Opening browser to sign in'; [ -n \"$OPENS\" ] && echo https://claude.com/cai/oauth?state=1 > \"$TL_OPENED\"\n"
        + "printf '\\033[1mvisit:\\033[0m\\nhttps://claude.ai/oauth/authorize?state=2\\nPaste code here if prompted > '\n"
        // A terminal shows the Enter key as a new line.
        + "read -r code; echo\n"
        + "if [ \"$code\" = 'good#0123456789abcdef_-XYZ' ]; then touch \"$ACCOUNT\"; echo Done; else echo \"Couldn't log in: That code wasn't accepted.\"; exit 1; fi;;\n"
        + "esac\n";

    @Rule public final TemporaryFolder folder = new TemporaryFolder();
    private final ExecutorService main = Executors.newSingleThreadExecutor();
    private final List<String> browsed = new CopyOnWriteArrayList<>();
    private final List<Process> started = new CopyOnWriteArrayList<>();
    private final List<CodingAgent> told = new CopyOnWriteArrayList<>();
    private boolean opens = true;
    private volatile boolean seen = true;
    private File account;
    private AgentAccounts accounts;

    @Before
    public void setUp() throws Exception {
        account = new File(folder.getRoot(), "account");
        Files.write(new File(folder.getRoot(), "claude").toPath(), CLAUDE.getBytes(StandardCharsets.UTF_8));
        accounts = new AgentAccounts(new AgentAccounts.Phone() {
            @Nullable @Override public File find(@NonNull CodingAgent agent) {
                File program = new File(folder.getRoot(), agent.program);
                return program.exists() ? program : null;
            }

            @NonNull @Override public AgentAccounts.Said ask(@NonNull List<String> argv) throws IOException, InterruptedException {
                Process process = run(argv, null);
                int exit = process.waitFor();
                byte[] said = new byte[1000];
                int n = process.getInputStream().read(said);
                return new AgentAccounts.Said(exit, n < 0 ? "" : new String(said, 0, n, StandardCharsets.UTF_8));
            }

            @NonNull @Override public AgentAccounts.Terminal start(@NonNull List<String> argv, @NonNull File opened) throws IOException {
                Process process = run(argv, opened);
                started.add(process);
                return new AgentAccounts.Terminal() {
                    @NonNull @Override public InputStream out() { return process.getInputStream(); }

                    @NonNull @Override public OutputStream in() {
                        // A terminal makes a line's end of the Enter key.
                        return new java.io.FilterOutputStream(process.getOutputStream()) {
                            @Override public void write(int b) throws IOException { super.write(b == '\r' ? '\n' : b); }
                        };
                    }

                    @Override public int await() throws InterruptedException { return process.waitFor(); }

                    @Override public void end() { process.destroy(); }
                };
            }

            @NonNull @Override public File fresh() throws IOException { return folder.newFile(); }

            @Override public void browse(@NonNull String link) { browsed.add(link); }

            @Override public void signedIn(@NonNull CodingAgent agent) { told.add(agent); }
        }, main);
    }

    @After
    public void tearDown() {
        for (Process each : started) each.destroyForcibly();
        main.shutdownNow();
    }

    private Process run(List<String> argv, @Nullable File opened) throws IOException {
        List<String> all = new ArrayList<>(Collections.singletonList("sh"));
        all.addAll(argv);
        ProcessBuilder builder = new ProcessBuilder(all).redirectErrorStream(true);
        builder.environment().put("ACCOUNT", account.getPath());
        builder.environment().put("OPENS", opens ? "1" : "");
        if (opened != null) builder.environment().put("TL_OPENED", opened.getPath());
        return builder.start();
    }

    private <T> T onMain(java.util.concurrent.Callable<T> asks) throws Exception {
        return main.submit(asks).get();
    }

    private void does(Runnable work) throws Exception {
        main.submit(work).get();
    }

    private void until(String what, java.util.concurrent.Callable<Boolean> done) throws Exception {
        for (long end = System.currentTimeMillis() + 15_000L; System.currentTimeMillis() < end; Thread.sleep(5)) if (onMain(done)) return;
        throw new AssertionError("never: " + what);
    }

    private AgentAccounts.SignIn now() {
        return accounts.signIn(CodingAgent.CLAUDE);
    }

    @Test
    public void thePageItOpensIsOpenedAndACodeSignsIn() throws Exception {
        does(() -> accounts.look(CodingAgent.CLAUDE));
        until("it says that nobody is", () -> Boolean.FALSE.equals(accounts.signedIn(CodingAgent.CLAUDE)));
        does(() -> accounts.begin(CodingAgent.CLAUDE, () -> seen));
        until("it takes a code", () -> now() != null && now().step == AgentAccounts.Step.IN_BROWSER && now().takesCode);
        assertEquals("the page that comes back by itself, not the printed one", Arrays.asList("https://claude.com/cai/oauth?state=1"), browsed);
        does(() -> accounts.giveCode("good#0123456789abcdef_-XYZ"));
        until("signed in", () -> now() == null);
        assertTrue(onMain(() -> accounts.signedIn(CodingAgent.CLAUDE)));
        assertTrue(onMain(() -> accounts.signedOut().isEmpty()));
        assertEquals(1, browsed.size());
        assertEquals("its running programs are to hear of it", Arrays.asList(CodingAgent.CLAUDE), told);
    }

    @Test
    public void aWrongCodeIsToldInItsOwnWords() throws Exception {
        does(() -> accounts.begin(CodingAgent.CLAUDE, () -> seen));
        until("it takes a code", () -> now().takesCode);
        does(() -> accounts.giveCode("wrong#0123456789abcdef_-XYZ"));
        until("it failed", () -> now().step == AgentAccounts.Step.FAILED);
        assertEquals("Couldn't log in: That code wasn't accepted.", onMain(this::now).why);
        assertTrue(told.isEmpty());
        does(accounts::cancel);
        assertNull(onMain(this::now));
    }

    @Test
    public void whereItOpensNoneThePrintedPageIsOpened() throws Exception {
        opens = false;
        does(() -> accounts.begin(CodingAgent.CLAUDE, () -> seen));
        until("a page is open", () -> !browsed.isEmpty());
        assertEquals(Arrays.asList("https://claude.ai/oauth/authorize?state=2"), browsed);
        does(accounts::browseAgain);
        assertEquals(2, browsed.size());
        does(accounts::cancel);
        assertNull(onMain(this::now));
        BooleanSupplier ended = () -> !started.get(0).isAlive();
        until("its program is ended", ended::getAsBoolean);
        assertFalse(account.exists());
    }

    @Test
    public void itsPageDoesNotOpenOverSomethingElse() throws Exception {
        seen = false;
        does(() -> accounts.begin(CodingAgent.CLAUDE, () -> seen));
        until("it has its page", () -> accounts.signIn(CodingAgent.CLAUDE).step == AgentAccounts.Step.IN_BROWSER);
        assertTrue(browsed.isEmpty());
        does(() -> accounts.browseAgain());
        assertEquals(1, browsed.size());
    }

    /** Its version 2 takes other words, and answers the old ones with its help and a failure. */
    @Test
    public void openCodeIsAskedInTheWordsOfItsVersion() throws Exception {
        String[][] each = {{"1.19.4", "auth login -p openai -m ChatGPT Pro/Plus (browser)"}, {"opencode v2.7.0", "auth login openai --method chatgpt-browser"}};
        for (String[] one : each) {
            browsed.clear();
            Files.write(new File(folder.getRoot(), "opencode").toPath(), ("case \"$*\" in\n--version) echo '" + one[0] + "';;\n'" + one[1]
                + "') echo https://auth.openai.com/oauth/authorize?state=1; echo \"If the browser can't reach this machine, paste the URL it was redirected to\"; sleep 30;;\n"
                + "*) echo USAGE; exit 1;;\nesac\n").getBytes(StandardCharsets.UTF_8));
            does(() -> accounts.begin(CodingAgent.OPENCODE, () -> seen));
            until(one[0] + " opens its page", () -> !browsed.isEmpty());
            assertEquals(Collections.singletonList("https://auth.openai.com/oauth/authorize?state=1"), new ArrayList<>(browsed));
            does(() -> accounts.cancel());
        }
    }

    @Test
    public void whatIsNotInstalledSaysSo() throws Exception {
        does(() -> accounts.begin(CodingAgent.PI, () -> seen));
        until("it failed", () -> accounts.signIn(CodingAgent.PI).step == AgentAccounts.Step.FAILED);
        assertEquals("pi is not installed.", onMain(() -> accounts.signIn(CodingAgent.PI)).why);
        assertNull("the others' chats say nothing of it", onMain(this::now));
    }

    /** Lines as the programs printed them, with what is secret made up. */
    @Test
    public void theirScreensAreRead() {
        SignInScreen codex = new SignInScreen("Starting local login server on http://localhost:1455.\nIf your browser did not open, navigate to this URL to authenticate:\n\n"
            + "https://auth.openai.com/oauth/authorize?response_type=code&redirect_uri=http%3A%2F%2Flocalhost%3A1455%2Fauth%2Fcallback&state=x\n");
        assertEquals("https://auth.openai.com/oauth/authorize?response_type=code&redirect_uri=http%3A%2F%2Flocalhost%3A1455%2Fauth%2Fcallback&state=x", codex.link);
        assertFalse(codex.takesCode);
        SignInScreen pi = new SignInScreen("\u001b[?25lOpen this URL to sign in:\r\n  \u001b]8;;https://auth.openai.com/a\u0007https://auth.openai.com/a\u001b]8;;\u0007\r\n"
            + "Complete login in your browser, or paste the authorization code / redirect URL here: ");
        assertEquals("https://auth.openai.com/a", pi.link);
        assertTrue(pi.takesCode);
        assertNull("no other page is opened", new SignInScreen("An update is there: https://github.com/x/y").link);
        for (String other : new String[] {"https://claude.ai.example.org/", "http://claude.ai/", "https://claude.ai@example.org/", "file:///x", "https://notopenai.com/"}) {
            assertFalse(other, SignInScreen.isSignIn(other));
        }
        assertEquals("aB/c+d#0123456789abcdef", SignInScreen.code(" aB/c+d#0123456789abcdef\n"));
        String back = "http://localhost:1455/auth/callback?code=ac_1&state=x";
        assertEquals(back, SignInScreen.code(back));
        // What else a user has copied, a password first of all, is not handed on.
        for (String other : new String[] {"two words", "correcthorse", "Pa55#word!", "Tr0ub4dor#3xy", "https://claude.ai/login?code=1", "http://example.org:80/?code=1", "", "#"}) {
            assertNull(other, SignInScreen.code(other));
        }
        assertNull(SignInScreen.code(null));
        assertNull("a program that broke is not signed out", CodingAgent.CLAUDE.signedIn(1, "Segmentation fault"));
        assertEquals(Boolean.FALSE, CodingAgent.CODEX.signedIn(1, "Not logged in\n"));
    }
}
