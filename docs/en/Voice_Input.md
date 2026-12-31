# Dictation
<!-- asked: how do i make my speech turn into text | i spoke but nothing got typed | switch speech engine -->

Dictation turns speech into text. What you say collects in a small card, at the top
right until you move it; nothing is typed while you speak. When you stop, you decide what happens to
the text: type it once at the cursor, copy it, or throw it away.

What takes your speech is the list under **Runs on** in **Settings → Keyboard & input → Dictation**
(the same page as **Settings → AI → Dictation**): the tick is before the one in use, and a tap on another
line changes it. A speech model you download (TinyASR, Parakeet or Whisper) runs in the launcher's own AI
runtime, and the audio never leaves the phone. (The text can, if you have set up an online model: see
[Cleanup](#cleanup).) **Android** hands the microphone to the
phone's own recognizer, which types its result straight away. With an
[online model](On_Device_AI.md#online-model) from a service that also turns speech into text, the list has
that service too: see [Dictating through the online service](#dictating-through-the-online-service).
**Add a model** opens the models to get. The first time you dictate, the
launcher asks which one you want.

## Dictating through the online service
<!-- asked: can dictation use groq or openai whisper | use my api key for speech to text | dictate without downloading a model -->

Once an [online model](On_Device_AI.md#online-model) is set up with **Groq**, **OpenAI**, **Mistral** or
**OpenRouter**, **Runs on** lists the service with its speech model, such as **Groq · whisper-large-v3-turbo**,
marked **Online · sends your voice**. It uses the key you already gave; nothing is downloaded. Setting the
service up does not choose it: dictation goes there only after you tap that line.

- Each phrase is sent as you finish it, as sound, and comes back as text in the same card. It needs a
  connection: when the service cannot be reached or refuses, the dictation stops and says why. Your voice
  then goes nowhere else: the phone's own recognizer does not take over, also not when the microphone is
  busy or not allowed.
- **Voice language** set to a language is passed on; **Auto-detect** lets the service hear which it is.
- **Google**, **NVIDIA** and **Anthropic** take no speech, so the line is not there with them.
- Your choice is of that one service. With another service in use, dictation is as it was before you
  picked (a speech model on the phone when there is one), also when the new one takes speech: its line
  is there for you to tap. Back on the service you picked, dictation goes to it again.
- A service that says you are sending too fast is waited for, as long as it asks and the phrase's time
  allows, and the card reads "Transcribing…" meanwhile; a free plan allows only a few phrases a minute.
- With a **Custom** address, name its speech model in **Speech model** on the online model's page (for
  example `whisper-1`); the line appears once it is named. The address has to answer
  `/audio/transcriptions` the way OpenAI's does.
- **Remove** on the online model's page ends it. A service set up later is not chosen for you.

## Quick start
<!-- asked: how do i start speaking to type | i swiped enter but the mic never turned on | install speech model -->

1. Swipe up on the built-in keyboard's Enter key.
2. The first time, the launcher asks **Dictate on this phone?** Tick the languages you speak, one or
   more; **Download** says how much they come to (45 to 70 MB for each pack of languages) and the
   launcher says when dictation is ready. On a phone set to a language TinyASR does not know, it offers
   Whisper Small (273 MB) instead, which knows many more.
   **Use Google's** (or **Use the phone's**) dictates with the phone's own recognizer from then on.
   Other models are under **Settings → AI → Add a model**; see [Speech models](#speech-models).
3. Swipe up on Enter again and speak. Allow the microphone the first time.
4. Tap **Pause** on the card, or just stop talking; after **Stop after silence** (5 s by default)
   the dictation stops by itself.
5. Tap **Insert** to type the text at the cursor, or **Copy**.

## Starting a dictation
<!-- asked: how do i add a dictate button to the dock | the dictate key does nothing on my home screen | swipe up on enter -->

- **The voice key** is the swipe up on Enter on the built-in [keyboard](Keyboard.md). A swipe
  starts a dictation; a second swipe pauses it. Swiping up and holding opens Android's **Choose
  speech recognizer** list instead. A dictation started here belongs to the keyboard: hiding the
  keyboard stops it.
- **The Dictation key**, `tool:voice.dictate` (**Dictation**), starts or stops a dictation on Home,
  Terminal and Display, with the keyboard up, down, or not the launcher's at all. It is not on the
  row out of the box; add a **Dictation** button to the Dock in edit mode.
- **The Android recognizer.** With **Runs on** set to **Android**, both keys open the
  phone's recognizer and its result is typed directly, without the card. It also takes over when
  the on-device engine cannot start; see [Cleanup](#cleanup) for what that means for your words.

Leaving the app stops listening. The text heard so far stays in the card.

## The dictation card
<!-- asked: how do i fix a wrong word in the card | i tapped x and my text disappeared | move the dictation card -->

The card sits at the top of the screen, in the same place on Home and Workspaces. It is whole
from the start, in three parts.

**The strip** on top holds:

- the state: **Listening…**, **Transcribing…**, **Cleaning up…**, then what became of the text:
  **Ready**, **Cleaned up** or **Kept as heard**. It is in the accent colour only while the
  microphone is open. A small ring turns while something loads or runs, and a few words follow:
  **· warming up** (the model is still loading; keep talking, recording has started),
  **· cleanup undone**, **· at the cursor**, **· to the clipboard**;
- a handle in the middle, where you grab the card;
- **×** ("Discard and close") on the right: it stops listening, throws the text away and closes
  the card. Swiping the card sideways does the same. × never means stop; use **Pause** for that.

**The text** shows up to seven lines, the oldest scrolling off the top (fewer where there is less
room). With TinyASR the words appear while you speak: the last few are fainter until they are certain,
and may still change. With the other models a soft bar stands in for a phrase while it transcribes. When
one phrase cannot be read, **…** marks the gap and the dictation goes on; when the next one fails too, it
stops and says why. Text as heard, while a cleanup is
still to come or after undo, is *italic* and dimmer; cleaned text is upright.

**Tap the text to fix a word** before you use it. A cursor appears where you tapped and the
keyboard types into the card; press Enter or tap outside the text when you are done. Tapping while
the card listens pauses it, and an edit made before the cleanup lands keeps your text as it is.
**Undo** takes you back to the text before your edit.

**The control bar** is there from the start:

- **Pause**, carrying your voice's waveform, closes the microphone. Phrases still transcribing
  arrive, then the cleanup runs. The voice key and the Dictation key do the same;
- **Resume** listens again and carries on the same text;
- **Undo** takes back a cleanup or command formatting and turns into **Redo**;
- **Copy** puts the text on the clipboard;
- **Insert** ("Insert at the cursor") types the text once where the keyboard would type. It never
  presses Enter.

**Copy** and **Insert** work early too: the dictation stops and the press is carried out once the
text is final. The strip then says **Inserted** or **Copied**, and the card closes a moment later.
Nothing reaches the terminal while you dictate, and starting a new dictation while text is waiting
carries on from that text.

**Moving the card.** Drag the strip to put the card anywhere on the place; it stays below the top
bars and above the keyboard, and comes back there next time. Portrait and landscape each remember
their own spot. **Double-tap the strip** to put it back in the top right corner. Placed low, the
card grows upward.

### Where Insert types
<!-- asked: how do i choose where insert puts my text | insert copied my text instead of typing it | insert text location -->

In this order, on the place you are looking at:

1. whatever has taken the launcher keyboard's typing: the command palette, the drawer's search, a
   rename field, an open sheet, or on Display, the display itself;
2. on **Display**, the Linux display, even with no launcher keyboard up (copied instead if no X
   server is connected);
3. a focused text field of the launcher's own, such as a widget's editor;
4. on **Terminal**, the shell in the focused pane.

On **Home** with no search or field open, nothing takes typing, so the text is copied instead.

## Cleanup
<!-- asked: how do i turn off cleanup for dictation | cleanup changed words i actually wanted to keep | dictation cleanup settings -->

Cleanup removes hesitations like "uh" and "um" on its own, then rewrites only the sentences that
need it (a stumble, a self-correction, a spoken list) and leaves the rest exactly as you said it.
It writes in the language you spoke and keeps your spelling. A dictation with nothing to fix is
kept as heard. Where it rewrites, it reads the passage and writes what you meant: misheard words replaced from context, broken sentences
put back together, run-ons split, fillers removed and self-corrections resolved ("at five, no,
six" becomes "at six"). It keeps your points and adds nothing you did not say. Changed and added
words show in the accent colour and removed words struck through; **Insert** and **Copy** use the
plain cleaned text.

The settings are on **Settings → AI → Tidy dictation**, which the Dictation page's **Tidy dictation** row
also opens. Switched off, the page is its switch alone:

| Setting | Choices | Default |
| --- | --- | --- |
| **Tidy dictation** | on or off | on |
| **Runs on** | **Automatic**, an installed model (**Local**), the online model (**Online**), or **Raw text** (no model) | Automatic |
| **Level** | **Light**: one cleaned-up paragraph. **Polished**: also paragraphs and lists | Polished |
| **Fine-tuning** (on the Dictation page) | What cleanup does, and shell commands | |

**Automatic** uses Gemma 4 E2B, then E4B, then raw text. On a phone with 6 GB of RAM or less it
means **Raw text**. An online model is used only when you pick it: Automatic never chooses it. The model loads while you speak, so the pass at the end does not wait for it.
When cleanup runs on the phone's graphics chip or an online model, it also tidies your words at
natural pauses while you talk, so your cleaned text is ready a moment after you stop. The card
shows what you said until then.
Both levels use the cleanup model.

**When your words go online.** With a speech model on the phone the sound never leaves it (with the
online service picked under Dictation's **Runs on** it is the sound that is sent), and without
an [online model](On_Device_AI.md#online-model) the text does not either. With an online model, the text is
sent to its service only when you pick it under **Runs on**. **Automatic**, a local model, **Raw text**, or
**Tidy dictation** off keep it on the phone: when the local model has no room in memory, the text is left as
heard. If Tidy dictation already used your online model before this was so, the app picked it for you once
when it updated, and the tick under **Runs on** shows it. Where the online model only stood in for a model
on the phone that had no room, it still does, and the line under **Runs on** says "If it can't load: online";
picking another line under **Runs on** ends that. **Remove** on the online model's page puts Tidy dictation back on
**Automatic**.

The phone's own recognizer is different: it gets the sound itself, and its maker decides whether that goes
online. You use it:

- with **Android** under **Runs on**, **Use Google's** or **Use the phone's**;
- when you swipe up on Enter and hold;
- when the on-device engine cannot start: the microphone was refused or would not open, the phone cannot
  run a speech model, or, with the voice key, the model did not load.

A Polished
result's line breaks are pasted only into programs that accept bracketed paste; elsewhere they are
joined with spaces.

The text is **Kept as heard** when the dictation has fewer than 4 words, when it is a spoken
command, when the model's answer looks like a reply instead of a cleanup (or drops most of your
words), when the model takes too long or cannot load, or when the dictation ended on a failure.

## Spoken commands
<!-- asked: how do i say a linux command out loud | my spoken command was typed as normal words | voice command list -->

A dictation that starts with a command name is written as a command by fixed rules, with no model,
whether cleanup is on or off. The strip says **Cleaned up** and **Undo** takes it back.

| You say | You get |
| --- | --- |
| "ls dash la" or "L S dash L A" | `ls -la` |
| "cd slash home slash user" | `cd /home/user` |
| "cd dot dot" | `cd ..` |
| "git add dot" | `git add .` |
| "find dot dash name star dot txt" | `find . -name *.txt` |
| "ls dash dash color equals auto" | `ls --color=auto` |
| "dot slash gradlew" | `./gradlew` |

- The first word must be a known command (`git`, `ls`, `cd`, `sudo`, `pkg`, `tai`, `launcherctl`
  and about seventy-five more) or a path (`./…`, `/…`, `~/…`). Spelled letters join up: "L S" is
  `ls`.
- "dash" is `-`, "dash dash" is `--`, "dot" is `.`, "slash" is `/`, "tilde" is `~`, "pipe" is `|`,
  "star" or "asterisk" is `*`, "equals" is `=`, "underscore" is `_`.
- Everyday words that are also commands (`cat`, `find`, `make`, `go`, `python` and a few more)
  count as a command only in a one- or two-word dictation, or with a symbol word, flag or path.
- "dash L dash A" gives `-l -a`; a long option needs "dash dash". Other symbols and number words
  are not converted.

## Speech models
<!-- asked: how do i download a speech model | the speech model download keeps failing | choose speech model -->

| Model | Languages | Download | Suggested RAM |
| --- | --- | ---: | ---: |
| TinyASR | 74 languages; you tick the ones you speak | 45 to 70 MB for each pack | 4 GB+ |
| Parakeet | 25 European languages, detected automatically | 350 MB | 6 GB+ |
| Whisper Small | Many languages | 273 MB | 8 GB+ |

- **TinyASR** is the one the launcher suggests: the smallest, the fastest, and the only one that shows
  your words while you speak. **Parakeet** makes fewer mistakes, most of all where people are
  talking nearby, and needs more memory. **Whisper Small** is for the languages the other two do not
  know, and is the slowest.
- TinyASR comes in packs of one to seven languages. With several languages ticked it listens for all of
  them and picks one for each phrase, so you can change language after a pause. **Languages** on the
  Dictation page, or on the model's page, adds and removes them later.
- **Your words** on the Dictation page, with TinyASR, is a list of names and terms, one on each line, up
  to 32. Dictation then prefers them to words that sound alike.
- The first speech model to finish becomes the one in use. With several installed, choose with
  the **Dictation** switch under **Used for** on the model's page (**AI → Models**), or under **Runs on** on the Dictation page.
  **Advanced** at the Dictation page's end has **Unload after**, which is how long the model stays in
  memory (2 minutes by default).
- **Processor** (Advanced, not with TinyASR) chooses **Auto**, **CPU** or, where the phone can, **GPU**. The GPU
  uses less battery and may be slower.
- **Voice language** (Settings) applies to the multilingual Whisper models only.
  **Auto-detect** listens to your first phrase and keeps that language for the rest of the
  dictation. Until it is sure, it uses your keyboard layout's language, then your phone's. When it
  hears a language other than those, the card names it beside Listening. Parakeet detects the
  language itself.
- Other models you installed earlier (Whisper Base, the English-only Whispers, Whisper Base GPU and
  Parakeet v3) stay on the phone and go on working. They are no longer offered for download.

## Listening settings
<!-- asked: how do i make it stop listening after silence | it hears the tv when i am talking | mic sensitivity setting -->

On **Settings → Keyboard & input → Dictation**, the first three under **Fine-tuning**:

| Setting | Choices | Default |
| --- | --- | --- |
| **Phrase pause** | 400 ms, 600 ms, 800 ms, 1.2 s: how long a pause closes a phrase | 600 ms |
| **Mic sensitivity** | **Normal: ignores background talk** or **High: for soft speech; may hear others** | Normal |
| **Stop after silence** | 5 s, 10 s, 30 s, **Until tap** | 5 s |
| **Listening sounds** | A sound when listening starts or stops | on |

Speech detection uses Silero VAD, a small bundled model, so fans and keyboard clicks are not taken
for speech; other voices and a TV can be, more often on **High**. Haptics follow the keyboard's
haptic setting. The screen stays on while the card is up, until the waiting text has been left
alone for 3 minutes.

## From the terminal: `tai transcribe`
<!-- asked: how do i transcribe an audio file from terminal | tai transcribe says no speech model configured | tai transcribe command -->

`tai transcribe` runs the speech model dictation uses on a file. It prints the text as heard, with
no cleanup and no command formatting:

```sh
tai transcribe recording.wav
tai transcribe recording.wav --language de
tai transcribe recording.wav --prompt "launcherctl tmux nvim"
tai transcribe recording.wav --model whisper-acft-small
```

Input is a WAV file (16 kHz mono 16-bit preferred; other rates are resampled) or raw 16-bit PCM at
16 kHz mono. `--language` names the language for TinyASR (one you have ticked) and multilingual
Whisper; `--prompt` gives Whisper words to lean towards. It never waits behind a chat generation.

## The API: `/v1/audio/transcriptions`
<!-- asked: how do i use the transcription api with curl | the api returned stt model not configured | audio transcriptions api -->

The same route serves `tai transcribe`, curl and OpenAI clients: OpenAI's multipart form with
`file`, `model`, `language`, `prompt` and `response_format` (`json`, `text` or `verbose_json`).

```sh
curl -sS -H "Authorization: Bearer $(cat ~/.launcherctl/token)" \
  -F "file=@recording.wav" "$(cat ~/.launcherctl/endpoint)/v1/audio/transcriptions"
```

Without a speech model installed it answers `stt_model_not_configured`.

When something goes wrong, see
[Dictation problems](Launcher_Troubleshooting.md#dictation-does-not-hear-or-type). To hear text
read aloud, see [Text to speech](Text_To_Speech.md); for the models, see
[On-device AI models](On_Device_AI_Models.md).
