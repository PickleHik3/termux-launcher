package com.termux.app.launcher.home;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The fields a source file declares, for the tests that let a fact be kept in one place only. Locals are left out. */
public final class SourceFields {

    public static final class Field {
        public final String type;
        public final String name;
        public final boolean isFinal;

        Field(String type, String name, boolean isFinal) {
            this.type = type;
            this.name = name;
            this.isFinal = isFinal;
        }
    }

    private static final Pattern FIELD = Pattern.compile(
        "((?:@\\w+ |private |protected |public |static |volatile |transient |final )*)([\\w.]+(?:<.*?>)?(?:\\[\\])*) (\\w+(?: ?, ?\\w+)*)(?:[ ,=].*)?");
    private static final Pattern NOT_CODE = Pattern.compile(
        "/\\*(?s:.*?)\\*/|//[^\\n]*|\"(?:\\\\.|[^\"\\\\\\n])*\"|'(?:\\\\.|[^'\\\\])*'");
    private static final Pattern CLASS_HEAD = Pattern.compile(
        "\\b(?:class|interface|enum)\\s+\\w+|\\bnew\\s+[\\w.<>, ?]+\\([^;]*\\)\\s*$");

    private SourceFields() { }

    /** Every field of {@code source}, its nested classes' included, in order. */
    public static List<Field> of(String source) {
        String code = NOT_CODE.matcher(source).replaceAll(" ");
        List<Field> found = new ArrayList<>();
        Deque<Boolean> inClass = new ArrayDeque<>();
        int start = 0;
        for (int at = 0; at < code.length(); at++) {
            char c = code.charAt(at);
            if (c != '{' && c != '}' && c != ';') continue;
            String statement = code.substring(start, at).trim().replaceAll("\\s+", " ");
            start = at + 1;
            if (c == '{') inClass.push(CLASS_HEAD.matcher(statement).find());
            else if (c == '}') inClass.poll();
            else if (Boolean.TRUE.equals(inClass.peek())) {
                Matcher field = FIELD.matcher(statement);
                if (!field.matches()) continue;
                for (String name : field.group(3).split(" ?, ?"))
                    found.add(new Field(field.group(2), name, field.group(1).contains("final ")));
            }
        }
        return found;
    }

    /**
     * The folder {@code path} of the app's module, from either folder a test runs in. The test names it in full: that is how
     * scripts/contract-tests.sh finds the tests that read the sources.
     */
    public static Path folder(String path) throws IOException {
        Path folder = Paths.get("..", "app", path);
        if (!Files.isDirectory(folder)) folder = Paths.get("app", path);
        if (!Files.isDirectory(folder)) throw new IOException("no folder " + path);
        return folder;
    }
}
