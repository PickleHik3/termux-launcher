---
status: accepted
date: 2026-12-30
---

# The Assistant uses the web in a browser of its own

The store ships terminal-browser: Chromium, drawn into a terminal, with agent-browser beside it, a program that lists a
page's elements and acts on them. Since version 0.19.0 a page can be open without a terminal and be shown in one later. The
developer chose on 2026-12-30 to connect it, behind a switch on the Experimental page that names the download.

## Decision

1. **One tool, `browser`, with all rules in it** (`assistant/web`). It answers with the page as a list, then only with what
   changed. The browser's own program is started for each step, with its commands on standard input: what is typed is in no
   command line. A start takes about 1 s on the hub phone.
2. **Each chat has a page of its own**, named by its id in every command, so nothing is ever done in a browser the user has
   open. It closes after five idle minutes, unless it stands in a pane, and with its chat. The browser's list of tabs holds
   those of every browser of the profile, and its program has gone over to a tab that opened elsewhere: so the last thing
   asked in each step is which tab it was in, and a page that isn't the chat's is thrown away unread.
3. **It is signed out.** The Assistant's profile is `~/.assistant/web`: every folder the browser would use is set to it.
   With `mine` it runs in the user's own profile instead, and each site is asked about once in a chat, as each app is with
   Phone control (ADR 0087). A click that leads to another site shows the model nothing of it until that is opened too. A
   site is the last two parts of its host, three below names such as `co.uk`.
4. **What sends, buys or deletes is asked about each time**, by the words of Phone control (`assistant/act`) and the model's
   own word, whichever says more. After something was typed, every button of the page counts as one that sends it: a
   button's words cannot be known in every language, and a list of what the browser knows about forms misses pages that
   send by script. A page's own actions for agents (WebMCP) are asked about unless it says that they only read.
5. **It types no password and no card number.** The list does not tell such fields apart, so each is looked at before
   something is typed in it, where the page has any or holds other pages.
6. **The page is shown only after a yes**, in a pane that attaches to it. The user signs in or solves a puzzle there.
7. **By hand in a shell** the same program is asked about each time (`BashRisk`): it reaches the user's signed-in browser.

8. **It gives way to everything else**, as what agents start does. Chromium raises the priority of its own threads, which
   Android lets any program do; the limit set before its start (`ulimit -e 0`) keeps all of them at the lowest. A page in
   the user's own profile has no such limit: they may be looking at another page of the same process.

A click by a place in a picture, uploads and scripts run in the page are left out: none of them can be told in a question.

## Limits

- What a button does is guessed by its words. A page can lie, also about which of its actions only read.
- A site that tells people by a phone's window size gets a page for phones; one that refuses such browsers refuses.
- The store builds the browser for the Termux edition only. Elsewhere the switch is not shown unless the program is there.
- Downloads go to `~/.assistant/web/downloads`, or in the user's own profile where theirs go. Nobody is asked about them.
