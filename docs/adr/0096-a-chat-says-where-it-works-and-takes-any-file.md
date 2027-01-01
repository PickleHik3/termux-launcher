---
status: accepted
date: 2026-12-31
amends: 0079 §1 (what the page's Dock starts with), 0082 §5 (Add is Attach, and the folder is no row of it) and §8 (a picture for a model that takes none)
---

# A chat says where it works, and takes any file

The developer asked for a simpler Assistant page: no search on its Dock, the chats and a new chat together, the project
folder in sight on a new chat with its list one tap away and a search in it, any file and not only pictures, and the
Assistant in Android's share menu. They chose between drawings that could be tapped.

## Decision

1. **The Dock starts with Chats, Attach and the model.** Search opened the launcher's palette, which has its own places.
   Chats opens a card: the chats that wait for an answer, the newest up to five in all, All chats, and New chat unless the
   chat is new. The chat that is open has no row. So the empty page lists no chats. Both actions that left stay for
   people's own Docks and keys, and a Dock somebody changed stays as it is.
2. **The folder a chat works in stands over its field, as a path, in every chat and for every model.** A chat without a
   folder of the user's has one of its own, and that is said the same way, `~/.assistant/chats/42`: never a word in a
   path's place, and never nothing. For that a new chat's number is kept before its first question (`next_chat`); no other
   chat gets it. A coding agent keeps the folder it began in, so there the path is only read.
3. **A tap opens the folders at once**: the chat's own, those used, those of open terminals, then what is in the home
   folder, with an arrow that looks inside. The search at the top finds any folder in home by name, or by path with a `/`;
   hidden folders, `node_modules` and what lies behind a link seen already are left out. The launcher's own keyboard types into it, so a press
   there is the one press outside such a card that does not close it (`LayerPopupWindow.setBeneath`).
4. **Attach takes any file.** The model gets a picture as a picture. Any other file, and a picture for a model that takes
   none, is copied to `attached/` in the chat's folder, and the model is told the path, not the user: their bubble shows
   the file. A copy goes with its chat unless it was changed since. A model without tools gets no files, as it could open
   none.
5. **"Assistant" stands in Android's share menu** while the wall has its page. What is shared always begins a new chat, in
   the field, and nothing is sent. It is an activity of its own that passes on (`AssistantShareActivity`), off in the
   manifest and switched with the page; the launcher's older entry still saves to `~/downloads`.
6. **An address another app shares is not read where it leads to the launcher's own files**, but for home and the prefix.
   The launcher may read its keys and chats, and the app that shared the address may not.
7. **No explaining lines in these cards.** A second line stands only where a row cannot be used, and says why.

## Rejected

- **Two buttons on one plate** for Chats and New chat, and the pill on the empty page alone.
- **A row for pictures beside one for files**: two pickers for one thing.
- **Shared things in the chat that is open**: they would land in work they have nothing to do with.
- **A new chat in the folder used last**: its files would mix with a project's without a word.
