---
status: accepted
date: 2026-12-29
amends: 0079 (the Assistant's text field) §1 and §3 (Share a terminal is Add), 0078 §17 (what Stop does with a message on its way) and §25 (the page asks whether a project is trusted)
---

# What the agent can do stands where it is used

Decided with the developer on 2026-12-29, from pictures.

The agent could be steered, count a chat's tokens, sum a chat up, take pictures, work in a project folder, go back,
branch off and write a chat out (ADR 0078 §17 and §20 to §25), and none of it could be reached on the page. The page
had just lost its top row for want of room, so a menu that holds all of it was not wanted back.

## Decision

1. **One round button sends and stops.** While an answer is written it is Send as soon as something is typed, and Stop
   once the field is empty again. What is sent goes into the answer.
2. **What waits for its model is an outlined bubble** under the answer with "Goes in after this step" and a × that puts
   its words and pictures back into the field. Once the model has it, it is an ordinary bubble at that place in the
   answer, whose parts before and after it each fold their own work.
3. **Stop gives back what has not gone in**: to the field, before the answer is stopped. Asking it at once would answer
   what the user had just stopped. With no page there, ADR 0078 §17 holds.
4. **The dot at the model's name is a ring** where the chat's model has a window that is known, in the Dock and in the
   field. The model card begins with Context: how much is taken and what it cost, on one row, for every chat and
   model, a chat not begun too. A gear there opens Settings › AI. Under it all models are one list: the online ones as
   the service lists them, then the local ones, marked Local. (30 December 2026: until then it had This chat with
   Sum up now, and the online and the local models apart. A long chat is still summed up by itself.)
5. **Share a terminal is Add**: a card with Terminal, Picture and Project folder. The action keeps its name
   (`assistant.share_terminal`), which stands in people's Docks and key rows. What was added stands as a chip in the
   field, each with its ×. A row that cannot be used now stays and says why.
6. **A project's instructions are asked about in the field**, once for the project: Use or Don't use. A folder above the
   project is asked about after it. Home and what lies above it never are: a yes there would be one to every project.
   A yes holds for everything inside the folder, and the question says so where the folder is no project itself. A no
   holds for the folder it was said of: a project inside it is still asked about.
7. **Holding one's own message** offers Go back to here and Copy; **an answer's share button** offers Share this answer,
   Export the chat and New chat from here. Both open a new chat and leave the old one as it is, and say so.
8. **A picture is never sent to a model that takes none**: the field keeps it and says so. One that is still being read
   (it may lie online) stands in the field already, and the question waits for it.

## Rejected

- **Stop and Send side by side** (what was recommended): a second round button in the field's narrow line.
- **A line over the field for the chat's size**: always there for what matters late in a long chat.
- **One menu for everything about the chat**: a place to look for things, instead of the thing at hand.
