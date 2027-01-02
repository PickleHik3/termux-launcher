---
status: accepted
date: 2027-01-02
---

# The first time it is opened, the Assistant asks who answers

Without a model the Assistant's page said that answers need a model on the phone, and offered Gemma E2B. That model answers and
changes settings; it can't do a job in files or terminals. Nothing told the user that an online service can, or that Claude Code,
Codex and OpenCode, which the launcher's store has, can answer there too: those stood behind a switch on the Experimental page.

## Decision

1. **Who never used the Assistant is asked once, on its own page** (`AssistantFirstStart`, `AssistantFirstSteps`): a card in the
   field's place with "Add a provider" (API, and each agent), then the phone's own model with what it is limited to. "Not now"
   leaves the page as it is without a model. It is not part of the launcher's own setup, and nothing on Home leads to it.
   It is not shown where there ever was a chat, and not where a key was given in setup.
2. **The agents are offered, installed or not.** A tap on one that is missing installs it through tlstore, in the same line of
   installs as everything else (`AgentInstalls`), and it answers once it is there. Only where the store builds for this edition;
   Trmx lists those that are installed. pi is not in the store, and is listed where it is installed.
   Picking an agent is what switches "Other agents" on; who switched that off is not offered any.
   The model list offers the missing ones in the same way, at any time.
3. **Claude Code is signed in to in a terminal.** The page says so and opens one with `claude` running in it, which asks for
   the account by itself. There is no Sign in button for Claude until Anthropic has answered whether there may be one
   ([ADR 0094](0094-the-user-talks-with-a-coding-agent-and-signs-in-from-the-page.md), "Accounts"). Codex begins its sign-in as soon as it is
   installed, and only while the page is looked at: a browser must not open over something else. OpenCode is not signed in
   to: it answers with free models of its own, and its sign-in with a ChatGPT account stays in its card.
4. **Then three things to try**, on the page only, by what the one who answers can do: jobs for a provider, questions and
   settings for the phone's model. A tap writes one into the field and does not send it.
5. **After the first answer its button is offered for the Dock**, once. It goes where a row has room, or beside the Apps, and
   never in the place of something.
6. **The AI page comes with the first opening.** A way in asks first when the page is off; for who opens the Assistant for the
   first time that question and "Who should answer?" would be two in a row.
7. **Called into the Dock it asks there**: the same card with its question as a heading, since no page stands over it, and without
   the keyboard, since there is no field. Back goes from the key to who answers before it puts the card away.

## Left out

The web browser, phone control, the sandbox, extensions, memory and skills are not named in the first start. Each is switched on
or asks where it is first needed, and a list of them would stand between the user and the first answer.
