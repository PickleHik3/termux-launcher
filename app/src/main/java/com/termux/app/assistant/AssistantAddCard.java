package com.termux.app.assistant;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.termux.R;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * What the chat can be given, in a card at the Dock's Add button: one of the user's terminals, a picture, a
 * folder to work in. The folder is found in the same card, among those used before and those the terminals are
 * in, or by going through the folders from home.
 */
final class AssistantAddCard {
    private static final float WIDTH_DP = 304f;
    /** As many folders used before, or in a terminal, are offered. */
    private static final int FEW = 5;

    enum Answers {
        /** The Assistant, which can use all of it. */
        ASSISTANT,
        /** A model that can use none. */
        PLAIN_MODEL,
        /** A coding agent: it has its folder, and is given pictures. */
        CODING_AGENT,
        /** One in a chat that has not begun: it has no folder yet. */
        CODING_AGENT_TO_COME
    }

    interface Host {
        /** Who answers in the chat. */
        @NonNull Answers answers();

        /** The model's readable name. */
        @NonNull String modelName();

        void chooseModel(@NonNull AssistantPopupCard.Anchor at);

        void addTerminal(@NonNull AssistantPopupCard.Anchor at);

        /** Whether the chat's model takes pictures. */
        boolean seesPictures();

        void addPicture();

        /** An answer is written in this chat, which has its folder until that ends. */
        boolean isAnswering();

        /** The chat's folder of the user's; null for its own. */
        @Nullable String folder();

        /** Folders chats worked in, the newest first. Off the main thread. */
        @NonNull List<String> usedFolders();

        /** The user's terminals: the folder one is in is likely meant too. */
        @NonNull List<OpenTerminal> terminals();

        void setFolder(@Nullable String path);

        /** Where the sandbox is for this chat; null where chats are not offered one. */
        @Nullable default Box sandbox() {
            return null;
        }

        void setSandbox(boolean in);

        /** Puts the chat in the sandbox and sets that up, on the install screen; that alone while it is on its way. */
        void setUpSandbox();

        /** Runs {@code work} off the main thread, then {@code then} on it. */
        void away(@NonNull Runnable work, @NonNull Runnable then);
    }

    /** The sandbox, for the chat this is asked of. */
    enum Box { OUT, IN, OUT_MISSING, IN_MISSING, OUT_COMING, IN_COMING;
        boolean in() {
            return this == IN || this == IN_MISSING || this == IN_COMING;
        }
    }

    @NonNull private final AssistantPopupCard card;
    @NonNull private final Host host;
    @NonNull private final File home;

    AssistantAddCard(@NonNull AssistantPopupCard card, @NonNull File home, @NonNull Host host) {
        this.card = card;
        this.home = home;
        this.host = host;
    }

    void show(@NonNull Context c, @NonNull AssistantPopupCard.Anchor at, @NonNull AssistantUi.Palette p) {
        String title = c.getString(R.string.assistant_add_title);
        AssistantCardList list = new AssistantCardList(c, p).title(title);
        if (host.answers() == Answers.CODING_AGENT || host.answers() == Answers.CODING_AGENT_TO_COME) {
            list.row(R.drawable.ic_symbol_photo, c.getString(R.string.assistant_add_picture), null, 0, () -> {
                card.dismiss();
                host.addPicture();
            });
            String folder = host.folder();
            if (host.answers() == Answers.CODING_AGENT_TO_COME) list.row(R.drawable.ic_symbol_folder, c.getString(R.string.assistant_add_folder),
                folder != null ? shown(folder) : c.getString(R.string.assistant_add_folder_note), 0, () -> folders(c, at, p));
        } else if (host.answers() == Answers.PLAIN_MODEL) {
            list.note(c.getString(R.string.assistant_add_words_only, host.modelName()))
                .row(R.drawable.ic_ms_auto_awesome, c.getString(R.string.assistant_choose_model), null, 0, () -> host.chooseModel(at));
        } else {
            boolean sees = host.seesPictures(), answers = host.isAnswering();
            String folder = host.folder();
            Box box = host.sandbox();
            boolean boxed = box != null && box.in();
            list.row(R.drawable.ic_ms_terminal, c.getString(R.string.assistant_add_terminal),
                    c.getString(boxed ? R.string.assistant_add_terminal_sandbox : R.string.assistant_add_terminal_note), 0,
                    boxed ? null : () -> host.addTerminal(at))
                .row(R.drawable.ic_symbol_photo, c.getString(R.string.assistant_add_picture),
                    sees ? null : c.getString(R.string.assistant_add_picture_blind, host.modelName()), 0, !sees ? null : () -> {
                        card.dismiss();
                        host.addPicture();
                    })
                .row(R.drawable.ic_symbol_folder, c.getString(R.string.assistant_add_folder),
                    answers ? c.getString(R.string.assistant_add_folder_later) : folder != null ? shown(folder) : c.getString(R.string.assistant_add_folder_note), 0,
                    answers ? null : () -> folders(c, at, p));
            if (box != null) {
                boolean missing = box == Box.OUT_MISSING || box == Box.IN_MISSING, coming = box == Box.OUT_COMING || box == Box.IN_COMING;
                list.row(R.drawable.ic_ms_deployed_code, c.getString(R.string.assistant_add_sandbox),
                    c.getString(answers ? R.string.assistant_add_folder_later : coming ? R.string.assistant_add_sandbox_coming
                        : boxed && missing ? R.string.assistant_add_sandbox_missing : R.string.assistant_add_sandbox_note),
                    boxed ? R.drawable.ic_rl_check : 0, answers ? null : missing ? () -> aboutSandbox(c, at, p) : () -> {
                        card.dismiss();
                        if (coming) host.setUpSandbox();
                        else host.setSandbox(!boxed);
                    });
            }
        }
        card.show(list.view, at, WIDTH_DP, title, p, null);
    }

    /** What it is and is not, before the first download. */
    private void aboutSandbox(@NonNull Context c, @NonNull AssistantPopupCard.Anchor at, @NonNull AssistantUi.Palette p) {
        String title = c.getString(R.string.assistant_add_sandbox);
        AssistantCardList list = new AssistantCardList(c, p).title(title).note(c.getString(R.string.assistant_sandbox_about));
        list.row(R.drawable.ic_rl_download, c.getString(R.string.assistant_sandbox_set_up), c.getString(R.string.assistant_sandbox_download), 0, () -> {
            card.dismiss();
            host.setUpSandbox();
        });
        card.show(list.view, at, WIDTH_DP, title, p, null);
    }

    private void folders(@NonNull Context c, @NonNull AssistantPopupCard.Anchor at, @NonNull AssistantUi.Palette p) {
        List<String> found = new ArrayList<>();
        List<OpenTerminal> open = host.terminals();
        String now = host.folder();
        host.away(() -> {
            List<String> in = new ArrayList<>();
            for (OpenTerminal terminal : open) {
                String cwd = terminal.shell.getCwd();
                if (cwd != null) in.add(cwd.length() > 1 && cwd.endsWith("/") ? cwd.substring(0, cwd.length() - 1) : cwd);
            }
            found.addAll(likely(now, host.usedFolders(), in));
        }, () -> {
            String title = c.getString(R.string.assistant_add_folder);
            AssistantCardList list = new AssistantCardList(c, p).title(title);
            list.row(R.drawable.ic_assistant_chats, c.getString(R.string.assistant_folder_own), null, now == null ? R.drawable.ic_rl_check : 0, () -> pick(null));
            for (String path : found) {
                list.row(R.drawable.ic_symbol_folder, shown(path), null, path.equals(now) ? R.drawable.ic_rl_check : 0, () -> pick(path));
            }
            list.row(R.drawable.ic_assistant_search, c.getString(R.string.assistant_folder_other), null, R.drawable.ic_assistant_arrow_end, () -> browse(c, at, p, home));
            card.show(list.view, at, WIDTH_DP, title, p, null);
        });
    }

    /** The folder in use, those used last, those a terminal is in, and older ones; home is no project. */
    @VisibleForTesting
    @NonNull
    List<String> likely(@Nullable String now, @NonNull List<String> used, @NonNull List<String> open) {
        Set<String> out = new LinkedHashSet<>();
        if (now != null) out.add(now);
        List<String> offered = new ArrayList<>(used.subList(0, Math.min(2, used.size())));
        offered.addAll(open);
        offered.addAll(used);
        for (String path : offered) {
            if (out.size() >= FEW) break;
            if (!path.equals(home.getPath()) && !path.equals("/") && !AssistantSandbox.isIn(home, path) && new File(path).isDirectory()) out.add(path);
        }
        return new ArrayList<>(out);
    }

    private void browse(@NonNull Context c, @NonNull AssistantPopupCard.Anchor at, @NonNull AssistantUi.Palette p, @NonNull File folder) {
        List<File> inside = new ArrayList<>();
        host.away(() -> inside.addAll(foldersIn(folder)), () -> {
            String title = shown(folder.getPath());
            AssistantCardList list = new AssistantCardList(c, p).title(title);
            if (!folder.equals(home)) {
                list.row(R.drawable.ic_rl_check, c.getString(R.string.assistant_folder_here), null, 0, () -> pick(folder.getPath()));
                File up = folder.getParentFile();
                if (up != null) list.row(R.drawable.ic_rl_arrow_up, c.getString(R.string.assistant_folder_up), null, 0, () -> browse(c, at, p, up));
            } else if (inside.isEmpty()) {
                list.note(c.getString(R.string.assistant_folder_none));
            }
            for (File each : inside) {
                list.row(R.drawable.ic_symbol_folder, each.getName(), null, R.drawable.ic_assistant_arrow_end, () -> browse(c, at, p, each));
            }
            card.show(list.view, at, WIDTH_DP, title, p, null);
        });
    }

    /** The folders in {@code folder} that are not hidden, by name. */
    @VisibleForTesting
    @NonNull
    static List<File> foldersIn(@NonNull File folder) {
        File[] all = folder.listFiles(each -> !each.isHidden() && each.isDirectory());
        if (all == null) return new ArrayList<>();
        Arrays.sort(all, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        return new ArrayList<>(Arrays.asList(all));
    }

    private void pick(@Nullable String path) {
        card.dismiss();
        host.setFolder(path);
    }

    @NonNull
    private String shown(@NonNull String path) {
        return shown(path, home);
    }

    /** {@code path} as a prompt writes it, with ~ for home. */
    @NonNull
    static String shown(@NonNull String path, @NonNull File home) {
        String at = home.getPath();
        return path.equals(at) ? "~" : path.startsWith(at + "/") ? "~" + path.substring(at.length()) : path;
    }
}
