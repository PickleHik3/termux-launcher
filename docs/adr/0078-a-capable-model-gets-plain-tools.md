---
status: accepted
date: 2026-12-28
---

# A capable model gets plain tools, a small one stays guided

A model on the phone has a small window and needs the app to choose for it. Under the same limits an online model cannot do a job.

## 1. Two ways to answer, by what the model can do

*Guided* is for a model that takes no tools or has a small window ([0035](0035-the-model-chooses-the-app-does.md)). *Agent* is for one that takes tools and has room. Where a model runs does not decide. Today every model on the phone is guided, and every online one that takes tools is an agent.

## 2. The agent is a loop and a list of tools

The model answers or calls tools, the app runs them and sends back what they returned, until the model answers in words (`assistant/agent`). The loop knows no tool by name. A tool is a name, a schema, a risk for the arguments it was given, and a run.

## 3. The tools are the plain ones of a Linux machine

`read`, `write`, `edit`, `ls`, `grep`, `find`, `bash`, and `tool_search`, which brings in those that are not sent with every request. The file tools run in the app. `bash` starts a program for that one command, so output and exit code are exact and nothing is guessed from a screen.

## 4. The launcher is one tool

`launcher` calls what `launcherctl` calls, so the two cannot differ. Help is the guide, as files the model reads and searches.

## 5. The terminal is for what needs one

That is a program that asks questions, one that keeps running, or a Workspace of panes ([0075](0075-the-assistants-terminal-is-its-own.md)). What `bash` runs is shown there too, copied as it prints, and the model is told what the program said, never what the screen shows.

## 6. The system prompt is short, and the user's to change

The app adds what only it knows: the phone, the shell, the prefix, the date, where the guide lies. It is the same for every request of a chat.

## 7. A chat keeps what its tools were asked and returned

It is sent again with the next question. When it no longer fits, the older part is summed up as pi does it: the newest 20 000 tokens stay word for word, and the model writes down the rest once. This starts when 16 384 tokens are left, or at a length the user set, or never if they turned it off.

- The window is the served model's own: looked up in a list from pi's catalog (`model-windows.json`), else 128 000, or what the user says. A request that a service refuses as too long is summed up and sent once more.
- What the model thought before its calls goes back to it with them, and only to the model that thought it: DeepSeek refuses a request without it, and Claude refuses one whose conversation has changed since, so then it is marked to be left out.
- A deleted chat keeps nothing, not even a call that ends later.

## 8. Asking goes by risk

| Mode | Asks before |
|---|---|
| Ask | anything that changes something |
| Auto (the default) | what changes or loses a file of the user's own, and a settings change |
| Full | what loses something of the user's: a delete, a move, a git command that is hard to take back |

What lies in the chat's own folder is the chat's, and is changed unasked in Auto and Full. In every mode these ask: a root action, typing in a terminal the user shared, sending notifications to a service, and changing what the user set for the Assistant. "Always allow" holds for that chat until the process ends, and for one
kind of thing at a time: the user's files, losing them, each shared terminal. A yes to changing the launcher always holds for the chat ([0107](0107-what-a-chat-changes-of-the-launcher-can-go-back.md)).

Harmful is told from harmless by reading the command as a shell would (`ShellLine`, `BashRisk`, `CommandRisk`), with the shell and Python scripts it runs. One that cannot be taken apart asks. This is a seat belt for mistakes and no wall: a program in another language is not seen through.

`rish`, `adb` and `su` are read too (`PhoneRisk`). What changes the phone asks each time, and so does what is not known there. A factory reset, flashing, unlocking the bootloader and a restart into it or into recovery are never run (`Risk.NEVER`): the model gives the user the command, with a warning.

## 9. A settings change asks with its card

Once for the chat; in Full it applies at once. Either way it is checked against the registry, and its card has Undo ([0107](0107-what-a-chat-changes-of-the-launcher-can-go-back.md)).

## 10. Each chat has a folder of its own

It is `~/chats/<id>` ([0096](0096-a-chat-says-where-it-works-and-takes-any-file.md)). What it writes elsewhere is the user's files. Nothing walls it off.

## 11. Chats are answered side by side

One answer at a time for each chat, and up to four chats at once online, because each may hold a shell and a program in a process that never ends. On the phone it is one. What finds no place waits and says so, and the oldest goes first.

## 12. Steps are kept in the order they were taken

A step keeps how long the answer was at that moment, so the order is the same while it is written and when the chat is opened again. How they look is [0092](0092-the-page-holds-what-was-said-the-field-what-is-done.md).

## 13. In doubt, as pi does it

As little steering of the model as can be: a command has no time limit unless the model gives one, the same call may be made again, and a request that fails in passing is sent again three times, 2, 4 and 8 seconds apart. What the app adds is what a phone's owner needs: the questions of §8, what is never run, and Stop.

## 14. What a request takes is counted

`assistant/usage` keeps the tokens of every online request, summaries and stopped answers too, and the cost: what the service says, else the user's own price (`~/.assistant/prices.json`), else pi's catalog. A price nobody knows is unknown and never nought. The numbers outlive the chat.

## 15. A message can steer the answer being written

The model gets it after the step it is at. What waits is stored until the model has it. An answer that ends first leaves it as the next question, unless a page is there to put it back into the field. An answer made again is asked what was steered into the old one too.

## 16. Stop always wins

A stopped answer is stored as stopped, with its words, whichever thread ends it. A question stopped before a word of its answer is marked so for the model: the next question joins it, and without the mark the model did both. One whose answer failed is not marked.

## 17. Calls that only read run side by side

Up to four, when every call of one reply only reads. One that asks or changes, and all of that reply run one after another.

## 18. `find` and `grep` walk alike

They leave out what `.gitignore` leaves out, and `.git`, list a link to a folder without entering it, and end after 100 000 entries or on Stop (`FileWalk`).

## 19. Images reach a model that takes them

`read` shows one, and a question may carry some. The chat keeps a copy of its own, upright, at most 2000 px a side and 3 MB, and stores the path. The pictures of one request come to 12 MB at most, with the oldest left out and said so: running out of memory there may fail the answer, never the launcher.

## 20. The engine can sum a chat up when told to

`compact` holds the chat as an answer does, and Stop ends it. A new summary brings the earlier one up to date and does not sum up the summary.

## 21. A chat may work in a project folder

Commands and relative paths start there. What lies in it is still the user's files, so §8 asks as anywhere else.

## 22. A chat can be forked, gone back in and written out

A fork is a new chat with everything up to a message. Going back is a fork that ends before a question and hands the question back; the old chat is untouched. Export writes Markdown to read, or JSONL with every call.

## 23. Skills, instructions and templates are pi's

Skills are `SKILL.md` folders under `~/.assistant/skills`, `~/.agents/skills` and a project's `.agents/skills`. The prompt holds each one's name, description and path, and the model reads the file when it needs it. `AGENTS.md`, `CLAUDE.md` and `AGENTS.override.md` are read from `~/.assistant` and then down to
the working folder. All of it is bounded in number and size.

## 24. A project says nothing until the user trusts it

Skills, instructions and templates in a project are orders from whoever wrote it. Trusting a folder trusts what is under it and nothing above. The answers are in the chats' database, set through `ProjectTrust.set` alone, and a command that would write that database does not run.

## 25. `/name` is a command

It is a template (`~/.assistant/prompts/*.md`), `/skill:name` or an extension's ([0081](0081-pi-extensions-run-in-a-node-process-of-their-own.md)), and the user's own template comes first. The chat keeps what was typed, and the expansion beside it.

## 26. The Assistant speaks OpenAI's two formats and Claude's

Chat completions is the one inside. Responses (`TaiResponsesFormat`) is used where the address ends in `/responses` or the user chose it. Nothing is kept on the server (`store: false`), and the thinking goes back sealed.

## 27. It remembers little

One fact a line in `~/.assistant/memory.md`, 100 of 300 characters, and longer notes in `memory/*.md`. A chat gets the memory as it was at its first answer, marked as notes and not as orders. The user can switch it off.

## 28. What changes every later chat is asked about each time

In every mode, and with no "Always allow": skills, instructions, templates, memory, the prices file and what extensions load from (`LastingFiles`). So a page the model read cannot plant a lasting order. The card shows all that is saved. Not seen: `git pull` or an archive that brings such a file, a program that is not read, a
file changed between the card and the run.

## 29. A longer job may have a checklist

`update_plan` takes the whole list with each call, and nobody is reminded of it. It is there to show the user where long work stands, and to outlive a summary: the app carries the newest one over word for word.
