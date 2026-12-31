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
   command line. Only the words for a box that asks for some are, as the browser takes them no other way. A start takes
   about 1 s on the hub phone.
2. **Each chat has a page of its own**, named by its id in every command, so nothing is ever done in a browser the user has
   open. It closes after five idle minutes, unless it stands in a pane or its chat still writes or waits for an answer to a
   question, and with its chat. The browser's list of tabs holds
   those of every browser of the profile, and its program has gone over to a tab that opened elsewhere: so the last thing
   asked in each step is which tab it was in, and a page that isn't the chat's is thrown away unread. So is a look that has
   one site's address before the list and another's after it.
3. **It is signed out.** The Assistant's profile is `~/.assistant/web`: every folder the browser would use is set to it.
   With `mine` it runs in the user's own profile instead, and each site is asked about once in a chat, as each app is with
   Phone control (ADR 0087). A click that leads to another site shows the model nothing of it until that is opened too. A
   site is the last two parts of its host, three below names such as `co.uk`. What stands in a page's frames is left out
   there: it may be another site's, signed in as well, and the list doesn't tell whose. A picture of the page still shows them.
4. **What sends, buys or deletes is asked about each time**, by the words of Phone control (`assistant/act`) and the model's
   own word, whichever says more. After something was typed, every button of the page counts as one that sends it: a
   button's words cannot be known in every language, and a list of what the browser knows about forms misses pages that
   send by script. A page's own actions for agents (WebMCP) are asked about unless it says that they only read.
   **Right before each act the page is looked at again**, and nothing is done when the address, what is written on the
   element, its dialog or the question to the user would be another by then. That is one more start of the program.
5. **It types no password and no card number.** The list does not tell such fields apart, so each is asked what it is for
   before something is typed in it, and a card's number is known by its check digit.
6. **The page is shown only after a yes**, in a pane that attaches to it. The user signs in or solves a puzzle there.
7. **By hand in a shell** the same program is asked about each time (`BashRisk`): it reaches the user's signed-in browser.
8. **It gives way to everything else**, as what agents start does. Chromium raises the priority of its own threads, which
   Android lets any program do; the limit set before its start (`ulimit -e 0`) keeps all of them at the lowest. A page in
   the user's own profile has no such limit: they may be looking at another page of the same process.

A click by a place in a picture, uploads and scripts run in the page are left out: none of them can be told in a question.

## Limits

- Between the last look at a page and the act lies the start of the program: a page that changes just then is acted on as
  it was judged.
- A box that a page opens while it loads or in the very moment it is read holds the step up for half a minute, at worst a
  whole one: the program that reads the page waits that long for it. A plain notice it closes by itself.
- What a button does is guessed by its words. A page can lie, also about which of its actions only read.
- A site that tells people by a phone's window size gets a page for phones; one that refuses such browsers refuses.
- On a phone with few packages it takes 1.2 GB and a download of 222 MB (measured on the hub phone, 2026-12-31), nearly all of
  it Termux's Electron and the libraries that needs.
- A box that asks for words is cancelled by the browser itself while no pane shows the page: the page hears that nothing was
  typed.
- Pages of one site share a process, and a question open in one of them stops the others, also a page of the user's own. The
  browser says so and names the command that answers it. The Assistant is told only that such a question is open: it may be
  the user's to answer.
- A frame in a page can be stopped the same way. The rest of the page works, and in the Assistant's own profile the list says
  in the frame's place that it does not answer. Such a page never finishes loading, nor does one with a picture that never
  comes. All of a page is waited for once, up to 5 s as it is opened by its address and up to 8 s elsewhere, and 1 s in each
  look after that: 18 s to open and 6 s for a look with a stopped frame, 9 s and 3 s with such a picture (measured on the hub
  phone, 2026-12-31).
- A server that takes the connection and never answers holds its page up. The Assistant is told so after 46 s as it opens the
  address and after 47 s as a link leads there, and then after 16 s for each look (measured on the hub phone, 2026-12-31).
  Another address opens at once meanwhile, and a page that comes later is there at the next look.
- The store builds the browser for the Termux edition only. Elsewhere the switch is not shown unless the program is there.
- Downloads go to `~/.assistant/web/downloads`, or in the user's own profile where theirs go. Nobody is asked about them.
