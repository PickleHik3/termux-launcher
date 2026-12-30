---
status: accepted
date: 2026-12-28
amends: 0035 (a capable model's settings change may apply without a tap, once the user said so for the chat), 0075 §2 and §4 (commands ask by risk, not each one; the everyday command is a program, not a terminal)
amended-by: 0090 (§12 and the checklist: steps stand in cards coloured by what they did; the checklist's line stands at the end, beside the face)
---

# A capable model gets plain tools, a small one stays guided

Decided with the developer on 2026-12-28.

The Assistant was built for a model on the phone: a window of 2048 to 4096 tokens, a shortlist of
eight settings the app picks, guide parts sent with the question. Online models were then let in
through the same engine with tools added beside it (ADR 0075). They inherited every limit made for
the small one: the on-device model's window, a chat sent as text with no memory of what a tool
printed, a shell as the only way to touch a file, and a card before each `ls`.

## Decision

1. **Two ways to answer, chosen by what the model can do.** *Guided* is the engine as it was, for a
   model that takes no tools or has a small window: nothing in ADR 0035 or 0022 changes for it.
   *Agent* is for a model that takes tools and has room for them. Where a model runs does not
   decide; today every on-device model is guided and every online model that takes tools is an
   agent.
2. **The agent is a loop and a list of tools** (`assistant/agent`): the model answers or calls
   tools, the app runs them and sends back what they returned, until the model answers with words.
   The loop knows no tool by name. A tool is a name, a schema, a risk for the arguments it was given
   and a run (`AgentTool`); adding one is adding a class.
3. **The tools are the plain ones of a Linux machine**: `read`, `write`, `edit`, `ls`, `grep`,
   `bash`, and `tool_search`, which brings in those not sent with every request. The file tools run
   in the app; `bash` is a program started for that one command, so its output and exit code are
   exact and nothing is guessed from a screen.
4. **The launcher is one tool.** Settings, panes, Workspaces, apps and notifications are reached
   through `launcher`, which calls what `launcherctl` calls, so the tool and the command cannot
   differ. Help is the guide as files the model reads and searches like any others.
5. **The Assistant's terminal stays, as the place for what needs a terminal**: a program that asks
   questions, one that keeps running, a Workspace of panes. The page shows it as ADR 0075 (4) says. Its tools
   come through `tool_search`. What `bash` runs shows in it too, copied there as it prints: the
   program stays one of its own, the shell in the terminal knows nothing of it and gets an Enter
   after it, and the model is told what the program said, never what the screen shows. A shell that
   is busy, not there or in a Workspace shows nothing of it, and the page shows its last lines.
   (Typing a wrapper at the shell was
   tried on paper: the first command would wait for the shell, and its end would again be a guess
   from the prompt whenever the wrapper did not come back.)
6. **The system prompt is short and the user's to change** (Settings), with a reset. The app adds
   what only it knows and the user need not write: the phone, the shell, the prefix, the date, where
   the guide lies. It is the same for every request of a chat.
7. **A chat keeps what its tools were asked and what they returned** (a deleted chat keeps nothing: a call that ends
   afterwards is not stored, and what an older build's delete left goes when the store is opened; a summary that may
   tell of notifications is not sent once they may not leave the phone, and what it stood for is sent in its place;
   a newest step with more results than stay word for word stays whole), and sends it again with the
   next question. When it no longer fits, its older part is summed up as pi does it: the newest
   20 000 tokens stay word for word, the model writes the rest down once, and the summary stands in
   its place. This starts when 16 384 tokens of the window are left, or at a length the user set;
   the user may turn it off. The window is the served model's own, never the on-device model's:
   looked up by name in a list taken from pi's catalog (`model-windows.json`), 128 000 for a model
   the list does not know, or what the user says. A request a service refuses as too long is
   summed up and sent once more. What the model thought before its calls goes back to it with them, in
   the field it came in and only to the model that thought it, as pi does: DeepSeek refuses a request
   without it. A service that refuses the field gets the request again without it. Claude signs its
   thought for the conversation it came from and refuses the request once that has changed, by a tool
   more or by a summary: the request says that such a thought is to be left out instead, as pi's does.
8. **Asking goes by risk**, in one of three modes the user picks:

   | Mode | Asks before |
   |---|---|
   | Ask | anything that changes something |
   | Auto (the default) | what changes or loses a file of the user's own, and a settings change |
   | Full | what loses something of the user's: a delete, a move, a git command that is hard to take back |

   The chat's own is what lies in its folder, whoever put it there: it is the chat's to change and
   delete, unasked, in Auto and Full. Writing over a file of the user's is a change, not a loss: it
   asks in Auto and not in Full. A command that writes to a file of the user's that is not there yet
   makes one and asks nothing. In every mode these ask: a root action, typing in a terminal the
   user shared, sending notifications to a service, and changing the mode itself or anything else
   the user set for the Assistant, or applying a settings file, which may hold those.

   "Allow for this chat" holds as in ADR 0075 §2: for that chat, until the process ends, never
   written down. It is kept apart for changing the user's files, for losing them, for settings and
   for each shared terminal (ADR 0075 §9), so a yes to one is no yes to another; a yes to a root
   action, to sending notifications, to a setting changed by a command or to losing something in a
   shared terminal is for that once. Telling a harmful command from a harmless
   one is a guess from its words, once it is taken apart as a shell does it (`ShellLine`, `BashRisk`, `CommandRisk`),
   and from what the shell and Python scripts it runs would do (`PythonRisk`); one that cannot be taken apart asks. The card then shows the lines that made it ask. It is a seat belt for mistakes, not a wall:
   a program in another language, or a path only running it would tell, is not seen through.
   What reaches past the app (the developer, 2026-12-29): `rish`, `adb` and `su` are looked into, and what they are told
   is judged (`PhoneRisk`). Opening and looking runs as elsewhere, but for root, which asks whatever it is for. What
   changes the phone asks each time in every mode, and so does a command not known there, since no list of what harms is
   whole, and any script that names `rish`, `adb`, `su` or their kin. A factory reset, flashing and unlocking the
   bootloader, and a restart into it or into recovery, are never run and never asked about (`Risk.NEVER`): the model gives the user the command with a warning.

9. **A settings change asks with its card** in Ask and Auto, as in ADR 0035, and the card's
   "Allow for this chat" is its "don't ask again": later changes of that chat then apply at once. In Full they apply at
   once from the first. Either way each is checked against the registry and each has Undo; the
   registry's check is never skipped.
10. **Each chat has a folder of its own** to work in, `~/.assistant/chats/<id>`, under the hidden
    folder where the Assistant's own things live, as other agents keep theirs. What it writes
    elsewhere is the user's files. Nothing walls it off: it is the same user as every other program
    here.

11. **Chats are answered side by side.** A chat has one answer at a time; an online model answers up to
    four chats at once, each with its own steps, cards, terminal and Stop, and a yes in one is no yes in
    another. Four, because each may hold a shell, a program and a screen in a process that never ends,
    and a free service takes few requests a minute. On the phone it is one, whose memory holds one model
    at work. What finds no place waits, says what for, and goes out oldest first. The face, the status
    line and the mood are the open chat's: an idle chat has an idle face while another works. The list
    says which chats work, and a dot on its button that one waits for the user.
12. **Steps stand where they were taken**, between the words before and after them. A step keeps how
    long the answer was at that moment, so the order is the same while it is written, when the chat is
    opened again and after the app was ended midway. While the answer works, its newest three are lines
    too, a command's with how long it took at its end, and a tap on one opens the terminal: the terminal
    stays closed by itself ([0075](0075-the-assistants-terminal-is-its-own.md) §4), so these lines are how
    the work is followed. Each step that ended is one quiet line with an icon
    for its kind, which opens to all of it and what it printed. Three or more in one place are one line;
    so is all above an answer's last words, once it has ended with steps in three or more places (chosen
    by the developer from pictures, over leaving it all and over never folding). These lines look like
    the model's thinking, with no box: a card is only for a step that asks. Boxes among the words looked
    like the message box (chosen from pictures, over a count in the row under the answer and over a
    small chip). What such a line opens is one close list: a circle on the thin line for each step, and
    the words between them small, since they are not the answer (the developer's wish).
13. **In doubt, as pi does it** (the developer, 2026-12-28): the goal is what pi's users have, with as
    little steering of the model as can be. So a command has no time limit unless the model gives one,
    the same call may be made again and again, and a request that fails in passing (a server's own fault,
    a stream that broke off) is sent again three times, 2, 4 and 8 seconds apart. What the app adds to pi
    is what a phone's owner needs and a model does not see: the questions of §8, the refusals that belong
    to them, and Stop.
14. **The face's mood is asked for by a part of the prompt that the user can switch off** (Settings,
    Moods on the face; the developer's wish, 2026-12-28). It stands after the user's own instructions,
    which it never changes, and the editor of the instructions shows its text. It asks for the eight
    feelings in words, with a strength, and not for the eight chemicals of Kindalive that the app turns
    them into: asked for chemicals, the same models moved our face less. It is on by default, since the
    mood was asked for before there was a switch.
15. **A model on the phone is not asked for its mood** (the developer's wish, 2026-12-28): only a
    capable model can drive one. The face shows instead what the answer is doing (`AssistantLook`):
    it thinks, works, asks, answers, and for a moment shows how it went. The same looks stand in for
    the mood of an online model while Moods on the face is off; with it on they show while the answer is
    written, and the mood takes the place of how it went (2026-12-29). They are the ones the face wears
    while it watches the terminal, which come first while it does.

16. **What a request takes is counted by its service** (2026-12-29): `assistant/usage` keeps the tokens of every online
    request in the parts that are priced apart, summaries and stopped answers too, and what it cost: what the service
    says, else the user's own price (`~/.assistant/prices.json`), else the list taken from pi's catalog, by service and
    model. A nought the user wrote for kept tokens is free; one in the app's list means the list does not know. A price nobody knows is unknown, never nought, and tokens a service does not tell are guessed and marked so.
    The numbers outlive the chat, for the money was spent. The length of a chat is the last count and a guess of what
    came after it, where all of it was a guess before.

17. **A message can steer the answer being written** (`AssistantEngine.steer`; `send` and `hold` keep their meaning:
    the next question). As pi does it, the model gets it after the results of the step it is at and before its next
    request; a model that answers in words while one waits goes on with it. It is kept among the answer's steps, at
    that place, and is part of that turn when the chat is cut to fit. What waits is stored until the model has it. An
    answer that ends first, however it ends (finished, failed, stopped, the process gone), leaves each as a held
    question, answered in its turn, as a follow-up held today is after Stop: it is not handed back, since no page may
    be there to take it. A page that is there takes it back before it stops the answer (ADR 0082). Making an answer again asks what was steered into the old one again. A steered `/command` is
    expanded as a sent one is (§26), and the chat keeps what was typed. What an extension adds (ADR 0081) stands where a
    steered message would, but it is never the user's question: not for cutting the chat to fit, nor when the answer
    is made again, held, shown or written out.

    **Stop always wins**: an answer the user stopped is stored as stopped, with its words, whichever thread ends it and
    whatever that thread was told, a cancelled online request's error too. A request that failed in passing and is sent
    again shows what it thought once. A reply is taken for a call leaked as words, and asked again, only when it begins
    with that markup or holds nothing else: an answer that speaks of the markup or quotes it is kept, for it is paid for.

    **A question stopped before a word of its answer is marked so for the model** (the developer, 2026-12-30), and so is
    one that was steered in and not answered. A chat never has two questions in a row, so the next one joins it: without
    the mark the model did both, the stopped one too, which is what pi does. It stays, for what follows may lean on it.
    A question whose answer failed is not marked: nobody stopped it.

18. **Calls that only read run side by side.** When every call of one reply only reads, with a tool that says it can
    run beside others (`read`, `ls`, `grep`, `find`), up to four run at once; their results go back in the order of the
    calls, and each step of the page is told its own by the call's id. One call that asks or changes, and all of that
    reply run one after another as before. Stop ends them all, and each call still has one result.

19. **`find` looks for names, as pi's does**, and `find` and `grep` walk alike (`FileWalk`): what `.gitignore` leaves
    out they leave out, up to the repository's top, and `.git`; a link to a folder is listed and never entered; a walk
    ends after 100 000 entries or on Stop. A file or folder named to search is searched, ignored or not.

20. **Images reach a model that takes them.** `read` on a png, jpg, gif, webp or bmp shows it; a question may carry
    picture files (`send` and `steer` with files). Whether the model takes images is asked before each request (the
    probe or the user's word, `TaiRemoteSettings.understandsImages`); one that does not is told so. The chat keeps a
    copy of its own in the app's folder, upright, at most 2000 px a side and 3 MB, decoded by samples so a large photo
    does not fill memory, and keeps the path, never the bytes; the copies go with the chat. As pi's chat completions
    provider does it, a result stays text and its pictures follow the step's results in a message of the user's;
    Claude's format takes them from there. A picture counts 1200 tokens, and old pictures are the first thing left out
    of a chat that no longer fits. The pictures of one request come to 12 MB of files at most, the oldest left out first
    and said so: their text is copied several times on the way out, in the home screen's process, and running out of
    memory there fails the answer, never the launcher. The guided way sends words alone.

21. **The user can have a chat summed up** (`compact`, with a line on what to mind), while it is idle: it holds the
    chat as an answer does, and Stop ends it. The mark is kept with the last answer, and goes if that answer is made
    again. A summary that finds an earlier one brings it up to date with what came since, as pi does, rather than
    summing up the summary.

22. **A chat may work in a project folder** (`setFolder`): commands and relative paths start there, and the prompt
    says so. It does not become the chat's own of §8: that stays `~/.assistant/chats/<id>`. What lies in the project is
    the user's files, so writing over one asks in Auto, deleting one or `git reset --hard` asks in Auto and Full, and
    a relative path there counts as theirs (`ToolContext.workDir` and `ownDir`). A project folder that went is not
    made anew. The Assistant's terminal (§5) starts where it did before.

23. **A chat can be forked, gone back in and written out.** `fork` makes a new chat with everything up to a
    message, the agent's steps and summaries with it, its project folder and copies of its pictures. `goBack` to an
    earlier question is a fork that ends before it and hands the question back to be sent as it is or changed: the chat
    gone back from is untouched. Before the first question there is nothing to copy, so that one is only handed back. No branch column in the store: a fork is a chat like any other to every build that
    opens it, older ones too, and nothing can be lost by it. What the chat made in its own folder is not copied, what
    was steered into an answer is no question to go back to, and usage stays with the chat that spent it. `export`
    writes Markdown to read, or JSONL with each thing said, called and returned.
24. **Skills, instructions and templates are pi's** (2026-12-29), for agents only. Skills are `SKILL.md` folders under
    `~/.assistant/skills`, `~/.agents/skills` (where the launcher's own are installed) and `.agents/skills` of the chat's
    working folder and its ancestors up to the repository's root. The prompt holds each one's name, description and path;
    the model reads the file when the task calls for it. The first of a name wins, and the user's own come first.
    `AGENTS.md`, `CLAUDE.md` and `AGENTS.override.md` are read from `~/.assistant`, then from the filesystem's root down to
    the working folder, wrapped as pi wraps them. All of it is bounded in number and size, a link is followed once, and a
    scan is kept until a file of it changes. What was skipped or cut is told by `AgentKnowledge.load().diagnostics`. Not
    taken over from pi: `.gitignore` files among skills, loose `.md` skills, and leaving out the main repository's file in
    a worktree inside it.
25. **A project says nothing until the user trusts it.** Skills, instructions and templates (`.pi/prompts` of the working
    folder; the user's own of a name wins) that lie in a project are orders from whoever wrote it. Unlike pi, this holds
    for `AGENTS.md` too, and each file is judged by the folder it lies in, so trusting a folder trusts what is under it and
    nothing above. The decisions live in the chats' database and are set through `ProjectTrust.set` alone: no command,
    tool or file of the model's changes them, and a command that would write that database does not run. The Assistant's
    page asks and calls it (ADR 0082).
26. **`/name` is a command** the engine expands for an agent: a template (`~/.assistant/prompts/*.md`, pi's arguments),
    `/skill:name`, or what `AgentKnowledge.add` was given, which is where the commands of enabled extensions stand
    (ADR 0081; the user's own template of a name comes before one of those). The chat shows and keeps what was typed; the expansion is kept
    with the question among the agent's steps, so a later question sends the same text. A `/` that names no command is an
    ordinary question.
27. **The Assistant remembers little**: one fact a line in `~/.assistant/memory.md` (100 of 300 characters), and longer
    notes in `memory/*.md`, listed by name. The `remember` tool adds, changes and removes them. A chat gets the memory as
    it was at its first answer, marked as notes and not as orders, so its prompt does not change under it.
    `AssistantEngine.setMemoryOn` turns it off and on; the switch is kept in the chats' database, which is guarded as
    §25 says. Settings › AI › Assistant has a page each for the memory, the skills that were found and the folders the
    user was asked to trust (the developer, 2026-12-30).
28. **What changes every later chat is asked about each time**, in every mode, with no "Allow for this chat": skills,
    instructions, templates, memory, the prices file, what extensions load from (`~/.assistant/extensions`, `~/.pi`,
    `.pi/`), by `write`, `edit`, `remember` or a command or script that writes there, so that a page the model read cannot
    plant a lasting order (`LastingFiles`, at `Ground`'s writes, losses, copies and unpacking). The card shows all that is
    saved, up to 16 000 characters, and the text of the files a command takes it from. Reading asks nothing. As §8 says,
    this is a seat belt and no wall. Not seen: `git pull`, `merge`, `apply` or an archive that bring such a file into a
    folder that had none, or change one without naming it; a program that is not read (a binary, a script past 64 KB or
    three deep, one built from pieces or decoded); a relative name written after an earlier command moved the Assistant's
    terminal, and keys typed into an editor there; a hard link; a file changed between the card and the run.

29. **OpenAI's Responses API is a third request format**, turned from and into chat completions beside Claude's
    (`TaiResponsesFormat`). It is used where the address the user typed ends in `/responses`, or the user chose it for
    an address of their own; a server is never asked which, and OpenAI's own address stays on chat completions until
    the user says otherwise. Nothing is kept on the server (`store: false`): the model's thinking comes back sealed
    and goes out again in `reasoning_details`, each thought before the call it came before, and only to the model that
    thought it (§7). Calls go back by their `call_id` without the server's item id, so a chat whose thoughts were left
    out is not refused. A parameter a model or server refuses is left out and asked again. Not taken over from pi:
    `prompt_cache_key`, `phase` on messages, custom (grammar) tools and tool search. No subscription logins.

30. **A longer job may have a checklist** (`PlanTool`, `update_plan`; asked for by the developer, 2026-12-30). Pi has none
    built in, so §13 does not settle it. Codex and Claude Code each had one, and by now offer it only to older models or
    where it is switched on: newer ones keep track without it, and its text and reminders take up the chat. What is left
    for it to do here is to show the user where long work stands, and to outlive a summary. So it is one tool of Codex's
    shape, the whole list with each call, its words of use in its description and none in the prompt, and nobody is
    reminded of it. It is offered to every agent, since the app does not guess from a name what a model can do, and it
    reads what other models call the same things.

    Nothing is stored beside the chat: the newest call is the plan. The app, not the summary's writer, carries it over
    word for word when the call is summed up (`AgentTool.standing`), until all of it is done; where a chat is cut to fit
    instead, the prompt says it. On the page it is one line, "2/5 Write the tests", over the newest steps while the
    answer works, which opens to the list; afterwards each stands as a quiet line where it was written, as a step does,
    and is not counted as one.

## Consequences

- `AssistantEngine` loses its online branches once the agent answers for those models; the guide
  tools and the settings shortlist are then the guided way's alone.
- The limits of ADR 0075 (24 rounds, 6000 characters of one output) become a fuse no real work meets
  and a cut the tools make of their own output, head and tail.
- A model on the user's own server is an agent when it takes tools, however small it is. If such a
  model does badly, whether the user may pick Guided for it is still to be decided; the app does not
  guess from a name.
