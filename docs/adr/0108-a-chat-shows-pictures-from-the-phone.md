---
status: accepted
date: 2027-01-02
---

# A chat shows pictures from the phone

Words are a poor way to say how a Home would look. An agent has pictures of the launcher ([0106](0106-an-agent-sees-the-launcher-as-the-launcher-draws-it.md)), and the user saw none of
them unless they opened a step of its work.

## Decision

1. **A picture is a line of the answer**: `![words](file)`, as every model writes Markdown already. Pictures that follow each other stand in one row, each at its full size, and the row scrolls.
   One among words is a link to its file.
2. **Only files of this phone are shown.** A web address in a picture's place is a link and never loaded: loading it would tell a server of the user's what was read, and an answer that a page put
   words into could carry the user's own words away in the address.
3. **An answer of a question can have a picture** (`ask_user`, `picture`). The answers then stand side by side, each under its picture. Where the room is low the pictures get lower, and what an
   answer says stays in view. A file that is not there is refused before the user is asked.
4. **A layout is shown before it is put on** with `launcherctl layout picture`: the launcher wears it only within the one step of the main thread in which the picture is made, and the stores go on
   saying what is stored to every other thread and to every write. So it is the place itself with the user's wallpaper, apps and sizes, and not a drawing of it.
   Another grid of Home is refused: the widgets are moved to fit one, and that is stored.
5. **The agent is told that it can, and not when to.** Its prompt and the tools' descriptions say what there is. Whether to ask first, and how many pictures to make, is the model's.

## Rejected

- **A tool that shows a picture**: one more thing to call, and the picture would stand apart from the words about it.
- **Drawing any setting ahead of time**: most act through more than the page's own views, such as the theme, the wallpaper and the keyboard. Those are changed and go back with one tap
  ([0107](0107-what-a-chat-changes-of-the-launcher-can-go-back.md)).
- **Small pictures that grow on a tap**: a Dock of a phone cannot be read at a third of its size.
