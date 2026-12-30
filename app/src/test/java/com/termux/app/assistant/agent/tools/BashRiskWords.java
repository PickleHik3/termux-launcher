package com.termux.app.assistant.agent.tools;

import java.util.List;

/** The words a shell makes of one plain command, for a test in another package. */
public final class BashRiskWords {
    public final List<String> list;

    public BashRiskWords(String command) {
        list = ShellLine.read(command).commands.get(0).words;
    }
}
