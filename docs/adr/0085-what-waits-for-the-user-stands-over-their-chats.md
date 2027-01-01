---
status: accepted
date: 2026-12-30
---

# What waits for the user stands over their chats

With several chats at work and coding agents in terminals beside them, one of them often stands still because it asks something.

## Decision

1. **The list of chats begins with what waits**: first **Needs you**, then **Finished**. With nothing waiting neither heading is there.
2. **An agent in a pane is a row too**, named after the agent and its Workspace. Shell watch knows that it asks or is done. Nobody is asked on a timer.
3. **A question about one command is answered in the row**, with the whole command to read. One that needs more to judge opens its chat.
4. **The Chats button has a number**, of what needs the user. What is finished does not count.
5. **A row goes when it is answered or looked at.** A swipe takes it off, with Undo.
6. **Later** puts a question off: an hour, this evening, tomorrow. It counts in the list and in the Dock alike. The number leaves it out, and the next question of that chat comes at once.
7. **How a chat ended is kept with the chats**, so a restart still shows it. Questions end with the launcher's process.
8. **In another app the Assistant uses Android's notifications**: one alert for each question, and one quiet line while it works that then says how it ended. They have two channels. A locked screen shows no command.
9. **A notification has no Run button.** A command is allowed where it can be read whole.

## Rejected

- **A page of its own for what waits**: one more place to look.
- **An alert when a chat is finished**: with four chats that is four sounds for something that can wait.
