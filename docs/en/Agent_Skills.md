# Agent skills
<!-- asked: how do I get my coding assistant to answer launcher questions? | my terminal agent only knows Termux and ignores the launcher | launcher agent skills -->

A coding agent in the terminal knows Termux, not Termux Launcher. Two skills from
[tlstore](Tlstore.md) teach it the rest, and Claude Code, Codex, OpenCode, pi or any agent that
reads skills picks them up on its own.

| Skill | What your agent can do with it |
| --- | --- |
| `termux-launcher` | Run its work in a pane or window beside you, notify you, show progress, and answer questions about the launcher from these pages. |
| `termux-launcher-speak` | Read its answers aloud on the phone when you ask. |

## Install them
<!-- asked: how do I install the agent skills for the launcher? | I ran the install command but my agent still does not know them | install agent skills -->

```sh
tlstore install termux-launcher-skill
tlstore install termux-launcher-speak
```

Both go to `~/.agents/skills/`, where Codex, OpenCode and pi look, and are linked from
`~/.claude/skills/` for Claude Code. Start a new agent session afterwards.

## Ask for them
<!-- asked: how do I ask my assistant to change the terminal font? | the agent keeps asking which skill to use instead of just doing it | read answers aloud -->

You never name a skill; say what you want. For example:

- "How do I change the terminal font?"
- "Read your answers aloud from now on."

## Reading aloud
<!-- asked: how do I get the agent to read its answers out loud? | the voice reading keeps going and i do not know how to stop it | read out loud -->

The speech skill uses the phone's own voice, so it needs the **KittenTTS Nano** voice model:
**Settings → AI features → On-device AI → Model centre → Get models → Voice output**. Say "stop" to cut a
reading short, and tell the agent when you want written answers only again. See
[Text to speech](Text_To_Speech.md).
