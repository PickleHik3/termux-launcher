---
status: accepted
date: 2026-12-30
amends: 0076 (chats answer at the same time): the dot on the Chats button is a count
---

# What waits for the user stands over their chats

Decided with the developer on 2026-12-30, after a review of T3 Code (its threads that need the user come first, with
Snooze and Settle) and from a picture of the list.

With four chats at work, and coding agents in terminals beside them, one of them often stands still because it asks
something. The Chats button had a dot for the Assistant's own chats only, the list showed the question's chat among
the others by its day, and nothing said that an answer had come while the user was elsewhere. In another app the
Assistant said nothing at all.

## Decision

1. **The Chats list begins with what waits**: first **Needs you**, then **Finished**. There is no page of its own and
   no new button. With nothing waiting neither heading is there.
2. **An agent in a pane is a row too**, named after the agent and its Workspace. Shell watch already knows that it asks
   or is done, and that its user looked; the list asks it again only when a mark changes. A program that is no agent
   is not listed.
3. **A question about one command is answered in the row**, with the whole command to read. A question that needs more
   to judge, such as a changed file or a command for a Workspace, opens its chat. The chat on the page has its question in the Dock and no second
   pair of buttons.
4. **The button has a number**, of what needs the user. What is finished does not count: it can wait.
5. **A row goes by itself** when it is answered, or when its chat or pane was looked at. A swipe takes it off with an
   undo, and holding it offers **Later**: in an hour, this evening, tomorrow. The next question of the same chat comes
   back at once. A chat stands in one place: over the days while it waits, and in its day again after that. The rows
   above cannot be selected, so holding one of a chat offers **Delete chat** as well.
6. **How a chat ended is kept with the chats**, so a restart still shows it, and says so of an answer the restart cut
   off. Questions end with the launcher's process, and so does what was put aside of them.
7. **In another app the Assistant uses Android's notifications**: one alert for each question, however often the user
   comes home and leaves again before they answer it, and one quiet line after
   five seconds of work that then says how it ended. Both go when the launcher is in front. A tap opens the chat. They
   have two channels, so one can be turned off without the other, and a locked screen shows no command.
8. **A notification has no Run button.** A command is allowed where it can be read whole.
9. **Panes add no notification here**: the terminal has its own.
10. **Later counts in the Dock too** (2027-01-01). A question is put off once, for both places: until the time picked in the
   list, or for an hour when its card beside a side Dock is closed with no answer. A time picked before stays. Until then the
   Dock only marks it, the number leaves it out, and its chat stands in its day with the time it waits until, and does not
   read as working. In its chat it can be answered all the while.

## Rejected

- **An inbox page with a button of its own**: one more place to look, for rows that lead to a chat anyway.
- **A list that asks every pane on a timer**: it costs power while nothing changes.
- **An alert when a chat is finished**: with four chats that is four sounds for something that can wait.
