# Agent skills
<!-- asked: how do I get my coding assistant to answer launcher questions? | my terminal agent only knows Termux and ignores the launcher | launcher agent skills -->

A coding agent in the terminal knows Termux, not Trmx Launcher. Two skills teach it the rest, and Claude Code,
Codex, OpenCode, pi or any agent that reads skills picks them up on its own. The launcher writes the first one
itself; the second comes from [tlstore](Tlstore.md).

| Skill | What your agent can do with it |
| --- | --- |
| `termux-launcher` | Run its work in a pane or window beside you, notify you, and answer questions about the launcher from these pages. |
| `termux-launcher-speak` | Read its answers aloud on the phone when you ask. |

## Where they come from
<!-- asked: how do I install the agent skills for the launcher? | I ran the install command but my agent still does not know them | install agent skills | I changed the launcher skill and want the original back | the launcher put a skill in my home folder -->

**`termux-launcher`** needs no install. When the launcher finds `claude`, `codex`, `opencode` or `pi`, it writes the skill to
`~/.agents/skills/termux-launcher` and, for Claude Code, links it from `~/.claude/skills/`. After an update of the
launcher it writes it again, so it always fits the launcher you have. Start a new agent session afterwards.

If you change it or delete it, the launcher leaves it so. **Settings → AI → Assistant → Skills** says when that is the case:
tap `termux-launcher` there and then **Put back** to get the launcher's own again.

**`termux-launcher-speak`** is part of the tlstore item `launcher-skill`, in every edition:

```sh
tlstore update                    # gets the newest list of items; say yes if it asks for minisign
tlstore install launcher-skill
```

If you installed Claude Code or OpenCode from tlstore, it is already there. `tlstore upgrade` keeps it up to date.

## Ask for them
<!-- asked: how do I ask my assistant to change the terminal font? | the agent keeps asking which skill to use instead of just doing it | read answers aloud -->

You never name a skill; say what you want. For example:

- "How do I change the terminal font?"
- "Read your answers aloud from now on."

## Reading aloud
<!-- asked: how do I get the agent to read its answers out loud? | the voice reading keeps going and i do not know how to stop it | read out loud -->

The speech skill uses the phone's own voice, so it needs a voice model, such as **KittenTTS Nano**:
**Settings → AI → Add a model → Read aloud**. Say "stop" to cut a
reading short, and tell the agent when you want written answers only again. See
[Text to speech](Text_To_Speech.md).
