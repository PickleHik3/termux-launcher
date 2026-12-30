---
status: accepted
date: 2026-12-30
amends: 0078 (a capable model gets plain tools), on what is kept of a chat
---

# The Assistant keeps what the user said and made, and lets the rest go

Decided with the developer on 2026-12-30, from measurements on their phone and a picture of the page.

On that phone six chats took 0.8 MB of database, of which 475 KB were what the tools had printed and 35 KB the words.
The files made in the chats took 28 MB. Nothing listed those, and nothing ever deleted them: a chat's folder stays when
the chat goes, unless it is empty. The whole of a long output could grow to about 640 MB for one chat.

## Decision

1. **SQLite stays**, opened with Android's write-ahead log. An answer is saved once a second in one transaction: a save
   took 0.2 ms in place of 14.2 on that phone. A faster engine would have nothing left to win, and would add a native
   library to every edition and a migration to every phone.
2. **Questions, answers and files are the user's.** Nothing removes or shortens them but the user.
3. **What the tools printed is let go**: once a chat was not used for 30 days (or 7, as the user picks) each long result
   keeps its first and last lines. The calls stay, so the chat still says what was done and to which files.
4. **Long outputs go after 7 days, and the oldest past 100 MB** for all chats together, never one that is still written
   or belongs to a chat at work. The older limit of 20 for one chat holds with every choice, and the page says so.
5. **An update deletes nothing.** The time is stored with the chats, as 30 days in a database that is made new. One that
   was there before has none, which means everything is kept until its user picks a time.
6. **It happens once a day**, as an Android job that waits for the charger and a phone nobody uses, and not with Battery
   Saver on or a warm phone. An install that keeps everything has no such job.
7. **Deleting a chat asks about its files** with a tick that is off. Delete all Assistant data has it on: its name says
   all, and the tick is how to keep them.
8. **Deleting all data removes rows and folders, never the database file**: usage totals and the answers about projects
   live in it. Folders count as the Assistant's only by a chat's id for a name, and no link is followed.

## Rejected

- **A file for each chat**, as pi has it: cheap to write, but search and usage would need an index of their own.
- **A limit on the size of all chats, with the oldest deleted**: words are small, and nobody expects a chat to vanish.
- **Cleaning up as soon as a time is picked**: a wrong tap in a list would delete at once.
