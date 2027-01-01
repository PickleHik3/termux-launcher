---
status: accepted
date: 2026-12-30
renumbered: 2027-01-01 from 0088, a number another ADR has
---

# A chat can work in a separate Linux folder

Decided with the developer on 2026-12-30, from a proposal page with measurements: "dedicated proot vased sandbox for
agents". They chose "a proot folder, described as separate but not protected".

## Decision

1. **Alpine, started with Termux's `proot` package**, in `~/.assistant/sandbox`. One folder for all chats that work
   there: a language installed once is there for the next chat. The download is checked against the checksum Alpine lists.
2. **It is a property of a chat**, set from its Add menu as its project folder is, and shown at the text field. It
   takes hold from the next question on. A branch of the chat has it too. A chat that is in it never runs a command outside:
   with the sandbox switched off, missing or being set up, the command is refused and the model says why.
3. **A command sees** the Linux folder, `/dev` and `/proc`, the chat's own folder, its long outputs, and the project the
   user gave it. Those have the same path inside as outside, so that a path means the same file everywhere.
4. **The file tools go by the same rules.** `ToolContext.resolve` turns a path into the file a program in there would
   open, links included, and a search does so for each link it meets; `~` is `/root`. Skills and the guide can be read
   there and not written, a skill the user keeps elsewhere and linked as well. While no command runs there, no file tool
   gets at the folder either: what it saved would go with the next set-up.
5. **What is in the folder is the chat's own to change and delete**, unasked, as its own folder is. The user's project is
   not, and neither is a folder a shared one lies in, such as `/`. What is done to all in a folder is asked about when the
   project lies in it. The phone's devices and programs in `/dev` and `/proc`, such as another terminal, are not the
   chat's either. A folder in the sandbox is not offered as a project.
6. **No tools that reach around it**: the terminals, Phone control and `launcherctl` are left out, and a terminal the user
   had shared with the chat is taken back. The launcher's settings, the memory and extensions stay; they act for the
   Assistant, not for a command.
7. **What a command leaves running ends with it** (`--kill-on-exit`). Without that, a command ends only when all it
   started has.
8. **Hard links only while something is installed.** Android refuses them, and proot's stand-in makes links by whole
   path: a commit in the user's project then broke once the project was moved. Alpine's packages need them, git, uv and
   others copy without. So proot gets `--link2symlink` only for a command that calls `apk`, and git in there is told to
   make files in any case.
9. **Setting it up again keeps a sandbox that is whole**, as when only the `proot` package was removed.
10. **The switch is on the Experimental page**, off at first and no launcher setting.

## Limits

It is separate and not protected, and the app says so before the first download. All of it runs as the launcher does:

- a program in there can signal one outside, and reach the launcher's own port, which asks for a key it cannot read;
- it needs `/proc`, so it sees the programs outside too, and can read the environment each was started with. A key that
  is exported in a terminal is in there. Their files are not reached that way (`/proc/<pid>/root` and `cwd` were empty);
- proot works by watching a program's calls. A program written to get out of it can;
- starting programs costs more: a small one took 114 ms in place of 24 on the developer's phone, and looking through
  7,600 files 2.4 s in place of 0.04. Calculating costs next to nothing.

## Rejected

- **A real container or a virtual machine**: needs root, or Android's own virtual machine, which few phones give to apps.
- **Debian**: programs made for other Linux systems run there, but it starts at many times the size.
- **A folder for each chat**: every chat would download its tools again.
- **`proot-distro`**: another program between, for one folder that two commands set up.
- **Links or copies of the user's home in it**: what is not there cannot be read by mistake.
