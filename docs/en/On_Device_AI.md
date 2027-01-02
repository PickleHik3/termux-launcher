# On-device AI
<!-- asked: how do i run tai commands | the ai process crashed my launcher | local ai models -->

On-device AI runs AI models on the phone itself and serves them to the launcher's own features
(dictation, tidy dictation, read aloud, app categories) and to any app or command-line tool that
speaks the OpenAI or Ollama API. This page covers the settings, online and local models, and the `tai`
command. The models themselves are on [On-device AI models](On_Device_AI_Models.md).

The short version:

- Models run on this phone, in a separate `:tai_runtime` process, so a crash in a model never takes
  the launcher down with it. Prompts and replies stay on the phone unless you set up a
  [online model](#online-model) or turn on LAN access.
- No model is inside the APK. You download or import the ones you want.
- Two runtimes are built in: LiteRT-LM and MNN. GGUF and other raw weight files are not supported.
- Apps reach it through a local, token-protected endpoint. The command-line tool is `tai`.

## Where it lives
<!-- asked: how do i find ai settings | i cannot open the ai settings page | ai settings -->

Open **Settings → AI**. The page has three parts:

- **Features**: **Assistant**, **Dictation**, **Tidy dictation**, **Read aloud**, **App categories**
  and **Search by meaning**, each with what it does and where it runs now. See [Features](#features).
- **Models**: a row for each model you have, [the online one](#online-model) once it is set up and
  [each one on this phone](#models-on-this-phone), with what uses it; **Add a model**; and **Use
  first**: which answers when an online and a local model both can. It shows once an online model is
  set up and a model on this phone can run something the online one also can.
- **Advanced**: **Benchmark**, **Local API** (**API base URL**, **Load models automatically**,
  **Require API token**, **LAN access**), **Parameters**, the global overrides such as **Idle unload**,
  10 minutes by default, **Memory limits**, **Runtime logs** and **Share diagnostics log**; see
  [Memory](On_Device_AI_Models.md#memory).

## Models for this phone
<!-- asked: how do i download models for this phone | the models card never showed up | phone models -->

Setup asks how the Assistant should run. Dictation, Read aloud, Depth effects and sorting apps each ask
for their own model the first time you use them.

To get models yourself, open **Settings → AI → Add a model**. The line at the top
of that page names the phone, such as "Tier 2 · 12 GB · chip · Android 15"; the tier decides what the
launcher picks for each feature ([Device tiers](#device-tiers-and-what-automatic-picks)).

## Online model
<!-- asked: how do i use a remote ai model | my remote model will not connect | how do i get a free ai key | use claude or chatgpt with my own key -->

**Settings → AI → Online model** connects a model on the internet, or on a computer of your
own, with your own key. The app never ships a key.

1. Pick a service from the list: **Groq**, **Google**, **OpenRouter**, **Mistral**, **NVIDIA**, **OpenAI** or
   **Anthropic**, or **Custom** for any other address. Each line says whether its key is free and what
   to know before you use it.
2. Tap **Get a free key** (**Get a key** for OpenAI and Anthropic, whose keys are paid), make a key on the
   service's page, and copy it.
3. Tap **Your key** and paste it. With a free key the launcher picks a model; with a paid one you pick it
   from the service's list. It then checks that the model answers and says whether it understands images.

Once a service is set up, the page opens on it. Its **Service** row names it and opens the list again,
where a tick marks the service in use. Looking at another service changes nothing until you save a key
(or Custom's address) for it.

- **Model** changes the model: it is picked from the service's list, or typed when there is none. The
  model's name in the [Assistant's page](#the-assistants-page) changes it too: it lists all the models your service has
  and the local ones.
- **Custom** takes the address of a service or of a server on your network, such as Ollama. Plain
  `http://` is allowed only for this phone and your own network, and a server there usually needs no key.
- **Format** is there for a **Custom** address. The launcher works with servers that are OpenAI compatible
  and with Anthropic Messages ones, and finds out which one it has. Set it yourself if it guesses wrong.
  Anthropic's own address is the **Anthropic** service, which needs no format set. A server with OpenAI's
  Responses API is not found this way: pick **OpenAI Responses**, or type an address that ends in
  `/responses`. That also works for OpenAI itself (`https://api.openai.com/v1/responses`), which otherwise
  stays on the OpenAI compatible format; type `https://api.openai.com/v1/chat/completions` to go back.
- **Speech model** is there for a **Custom** address too: the name of its model that turns speech into
  text, if it has one. With it named, [Dictation can run on the address](Voice_Input.md#dictating-through-the-online-service).
- **Test connection** sends one short message and says what is wrong when it fails: the key, the
  plan's limit, or the connection.
- **Remove** forgets the address, key and model. The key is stored encrypted on the phone.

What you send to a feature that uses the online model goes to that service. These can use it:

- the **Assistant**, and with it any program that uses the launcher's AI without naming a model. What such a
  program sends goes online too; to keep it on the phone, have the program name a model on the phone;
- **App categories**, which sends your app list;
- **Tidy dictation**, only when you pick the online model under its **Runs on**. It sends the text, never the
  sound. **Automatic** does not send it, with one exception kept from before: see
  [When your words go online](Voice_Input.md#cleanup);
- **Dictation**, only when you pick the service under its **Runs on**, which is there for Groq, OpenAI,
  Mistral, OpenRouter and a Custom address with a speech model named. It sends the sound of what you say:
  see [Dictating through the online service](Voice_Input.md#dictating-through-the-online-service).

**Read aloud**, Dictation with a speech model on the phone and search by meaning (embeddings) always run on the
phone. With Dictation's **Runs on** set to **Android**, your voice goes to the phone's own recognizer, and its
maker decides whether that sends it online.

**Use first: Local does not keep everything on the phone.** Once an online model is set up:

- the Assistant and App categories on **Automatic** use the online one when they have no local model to run. The
  Assistant can run any installed chat model. **App categories** runs only
  [its own](#device-tiers-and-what-automatic-picks), and on a phone with 6 GB of RAM or less none, so there
  it always goes online;
- **Tidy dictation** stays on the phone unless you pick the online model for it. When its local model has no
  room in memory, the text is left as heard. Only where the online model already stood in at such moments
  before this was so does it still: the line under **Runs on** then says "If it can't load: online".

To keep what you dictate on the phone, have Dictation run on a speech model of the phone's (not the line
marked **Online · sends your voice**), and leave Tidy
dictation on **Automatic** (without that line under it), a model that says **Local**, or **Raw text**. When that engine cannot start, the phone's own recognizer takes over; see
[Cleanup](Voice_Input.md#cleanup). To send nothing to an online model, **Remove** it.

## Models on this phone
<!-- asked: how do i import a model from hugging face | deleting a model broke voice typing | how do i unload a model -->

**Settings → AI** lists every model on this phone under **Models**, each with its size and
the features that use it. With more than five, it lists five, the ones in use first, and **All
models** has the rest. A download's notification opens **All models** too, with the downloads on top.

- **A model's row** opens its page: a line with its size and how it fits this phone, **Used for**
  with a switch for each feature it can run, **Settings** with what the model has to set, and
  **Delete**. While the model is in memory, a card above says what it is doing and has **Unload**, or
  **Stop** during a reply.
- **Add a model** is where a model is got. The header repeats the phone's tier line. Downloads
  that are running come next, then **Suggested for this phone**: the **Online model** while none is
  set up, and the models this phone's tier is suggested. **Also available** has the rest of the
  catalogue. Each model says what it turns on ("Turns on Dictation"), its size and, under **Also
  available**, how it fits the phone. **Your own**, with the import bar, **Simultaneous downloads**
  and **Hugging Face token** are at the end.

The import bar takes a Hugging Face link: paste it into **Paste a Hugging Face link…** and tap
**Add**, or tap **File** to pick a model file on the phone. **More ways to add a model → Add a
model folder (MNN)** imports an MNN model folder. Details are in
[Importing and downloading](On_Device_AI_Models.md#importing-and-downloading).

On its page a chat model has **Load model**, **Parameters** and **Benchmark** under **Settings**; a
Whisper model has **Window**, and a voice has **Voice settings**. In **All models** the same are in
a model's overflow menu, with **Use for…**. Deleting a model that a feature uses warns you first
("In use by …") and says what each feature falls back to.

## Features
<!-- asked: how do i change the default ai model | read aloud reads too fast | default model -->

**Settings → AI** has one row per feature under **Features**. At its end stands where the
feature runs now: **Local**, **Online** or **Android**. **Off** means you switched it off or it waits
to be asked for. **Raw text** (Tidy dictation) means nothing tidies yet and your words go in as you said
them; the row never asks for a model. **Needs a model** and **Needs a voice** mean it is on and has nothing
to run on yet.

| Feature | What it does |
| --- | --- |
| **Assistant** | The chat model for the Assistant page and any program that names no model |
| **Dictation** | Turns speech into text for [dictation](Voice_Input.md) |
| **Tidy dictation** | Cleans up a dictation once you stop |
| **Read aloud** | Speaks text for [text to speech](Text_To_Speech.md) |
| **App categories** | Sorts the app drawer into categories |
| **Search by meaning** | Lets the Assistant find settings by meaning, and programs search through [`/v1/embeddings`](LauncherCtl_API.md#post-v1embeddings) |

Every feature opens a page of its own, and every page has the same shape: a line saying what the feature
does, **Runs on**, then the feature's settings. **Runs on** is one list with a tick before the choice in
use; a tap on another line is the change:

- **Automatic**: the pick for this phone's tier, named under it. "If it can't load:" under the list names
  the fallbacks. Dictation has no Automatic: its list is its speech models and **Android**.
- each installed model that can serve the feature, marked **Local** with how it fits this phone;
- the online model, by its service and name, marked **Online**, once one is set up;
- **Android** (Dictation): Android's own speech service;
- **Raw text** for Tidy dictation and **Off** for App categories: the feature without a model;
- **Add a model**, which opens the list of models to get and the online model's set-up.

Nothing is chosen for you beyond Automatic, and Tidy dictation never asks for a model.

Where it applies, **Advanced** at the page's end has **Processor**, which chooses **GPU** or **CPU** for a
chat model on the phone, with **Answers look wrong? Use the CPU** and **Try the GPU again**, and **Check how
it runs on this phone**, which measures the feature's own work and says under it how the feature runs now
and why.

A model's page sets the same from the other side: under **Used for**, a feature's switch turned on
makes that model the feature's choice, and turned off gives the choice back to **Automatic**. A
feature that runs on the model because Automatic chose it reads "In use · Automatic" with its switch
off. Dictation has no Automatic: its switch off hands dictation to Android's own speech service.

## Device tiers and what Automatic picks
<!-- asked: how do i check my phone ai tier | my phone is fast but ai feels slow | device tier -->

The launcher puts the phone in a tier by its RAM. Swap and "virtual RAM" do not count.

| | Tier 1 (6 GB or less) | Tier 2 (8 to 12 GB) | Tier 3 (16 GB or more) |
| --- | --- | --- | --- |
| Assistant | none | Gemma 4 E2B | Gemma 4 E4B (E2B when there is no GPU path) |
| Dictation | Whisper Base | Whisper Small | Whisper Small |
| Tidy dictation | Raw text | Gemma 4 E2B | Gemma 4 E2B |
| Read aloud | KittenTTS Nano 0.8 | KittenTTS Nano 0.8 | KittenTTS Nano 0.8 |
| App categories | Off | Gemma 4 E2B | Gemma 4 E4B |
| Search by meaning (embeddings) | EmbeddingGemma 2 Text 270M | EmbeddingGemma 2 Text+Vision 440M | EmbeddingGemma 2 Text+Vision 440M |

Whisper picks the English-only file when the phone is set to English. When the automatic pick is
not installed, the feature falls back down its chain: for example, Tidy dictation tries E4B next
and then raw text, and search by meaning takes the other EmbeddingGemma 2 file and then
EmbeddingGemma 300M. Read aloud takes Phonon when KittenTTS is not installed and Phonon is.

## Connect an AI app
<!-- asked: how do i connect another app to local ai | my ai client cannot connect to the endpoint | openai endpoint -->

**Settings → AI → Advanced → Local API → API base URL** opens the **Endpoint & access** dialog: the
**OpenAI base URL**, the **Bearer token** with **Copy** and **Reveal**, **Recreate token** and
**Randomize port**. The same two values are written to files every time the launcher starts:

```text
~/.launcherctl/endpoint
~/.launcherctl/token
```

The address looks like `http://127.0.0.1:54298`. OpenAI-compatible clients need `/v1` added;
Ollama-compatible clients use the address as it is. Read both at call time rather than copying the
token into a config file:

```sh
export OPENAI_BASE_URL="$(cat ~/.launcherctl/endpoint)/v1"
export OPENAI_API_KEY="$(cat ~/.launcherctl/token)"
```

Use `/v1/responses` for Codex-style clients and `/v1/chat/completions` for other OpenAI clients.
With **Load models automatically** on (the default), the first request for an installed model loads it after a
clean safety check. The full route list is in [LauncherCtl API](LauncherCtl_API.md).

## Using with aichat
<!-- asked: how do i use aichat with the launcher | aichat cannot find my model id | aichat -->

Install `aichat`, set it up as an OpenAI-compatible client with the two exports above, and pick a
model id from `tai models`, for example:

```text
gemma-4-e2b-it-litert-lm
```

The first request loads the model if it is installed and not yet loaded.

## Ask what you missed
<!-- asked: what did i miss | summarise my notifications | stop the assistant sending my notifications | the assistant says it needs notification access -->

Ask the Assistant "What did I miss?", or tap **Summarise** on an empty chat, which shows how many
notifications came since the last summary. It says in one line what waits for you, then has a line for
each app. Tap an app's line to open its notification.

- **It reads what came in the last day and is still in the notification shade**, and needs
  [notification access](Notifications.md#notification-access). Silent notifications and lasting ones,
  such as a running timer, are left out.
- **A local model reads them on the phone.** Before the first summary by an online model the Assistant
  asks whether your notifications may go to its server, and keeps your answer. Change it with
  **Settings → AI → Assistant → Notification summaries**.
- **Login codes are hidden**, on the card too.
- The summary stays in the chat until you delete it.

## The first time you open the Assistant
<!-- asked: who should answer | set up the assistant | the assistant asks for a provider | which ai should i choose | install codex from the assistant | the assistant button is not on my dock -->

The Assistant asks **Who should answer?** Pick one; you can choose another at any time with a tap on the model's name.

- **API** is an [online model](#online-model) with a key of your own. Choose the service, tap **Where to get a free key**, copy
  the key there, come back and tap **Paste your API key**.
- **Claude Code**, **Codex** and **OpenCode** are coding agents that answer
  [with their own account](#chat-with-claude-code-codex-opencode-or-pi). One with a download arrow is installed first.
  OpenCode also answers without an account, with free models. Their makers may train on what you send.
- **On device** is Gemma E2B. It is free and nothing leaves the phone, but it only answers and changes settings.
- **Not now** leaves the page without a model.

Then it shows three things **to try**. A tap puts one in the text field, where you can change it before you send it. After the
first answer it offers to put the Assistant's button on your Dock.

If you gave a key in setup, or have used the Assistant before, it does not ask.

## The Assistant's page
<!-- asked: where is the new chat button | where do i change the assistant's model | the assistant's title bar is gone | change the buttons under the assistant | add my apps to the assistant's page | where do i type to the assistant | what does the turning bar mean | what is the speech bubble with stars -->

The Assistant's sign is a cursor, a short upright bar. It turns while the Assistant works, is a **!** when it needs you, a
check when it is done and a cross when something failed. In the Dock, in notifications and everywhere else outside this page
it stands in a speech bubble with stars.

At the foot of the page is the text field, with **Chats** beside it and the folder and the model over it. Tap the model to
choose another, and to set how long it thinks.

- **Chats** opens all your chats, those that need you first, with a search and **+** for a new chat.
- **The folder** is where the chat works. [Tap it to choose another](#choose-the-folder-a-chat-works-in).
- **+** in the field is [**Attach**](#attach-a-file-or-a-terminal).
- **While the Assistant works** the field says what it is doing, with **Stop**. Tap it to write the next question meanwhile.
- **What the Assistant asks you takes the field's place**: whether to run a command,
  [which way to go](#read-an-answer-and-open-what-it-made), or what went wrong with an answer. Answer or stop it, and you
  can write again.
- **Your own buttons**: [**Edit Dock**](Dock.md#arrange-the-dock) has a page for this one, **Assistant**. Buttons you add
  stand after the model. With apps, the open windows or a clock in it, the Dock is drawn under the field as elsewhere.
- **In landscape** the field stands at the foot of the page, and the buttons are on the Dock at the side.

## The Assistant in a Workspace and on Home
<!-- asked: ask the assistant about what is on my screen | open the assistant without leaving my terminal | what is the line over my dock | how do i close the chat over my terminal | use trmx as my phone's assistant app | assistant shortcut key -->

Call the Assistant without leaving where you are: **Call the Assistant** in **Search**, on a Dock button or a key, or the
Dock's [Assistant item](Dock.md#what-it-can-hold). To use Android's assistant gesture for it, choose the launcher under
**Digital assistant app** in Android's settings.

The Dock then turns into the text field. In a Workspace the question goes with what the terminals in front of you show;
tap **×** on **This screen** to leave that out.

- **While it works** there is one line more on top of your Dock, with what it is doing and **Stop**. At the end the line
  says how it went, until you look. With a wide Assistant item in the Dock the item says that itself, and there is no line.
- **Tap the line** and the chat opens in the Dock. Tap the terminal, swipe down or go back, and it is a line again.
- **What it asks you** opens in the Dock too, in every Workspace and on Home. Tap the question to see the chat. An Assistant
  item as wide as the Dock and two rows tall asks it itself.
- **The button with two arrows** opens the chat on the Assistant's page.
- **A Dock at the side** has no room for the line. There the Assistant item shows the question, and calling the Assistant
  goes to its page.

## Let the Assistant run commands
<!-- asked: can the assistant use the terminal | can the assistant see my home screen | let ai run a command for me | stop the assistant asking before every command | hide the assistant's terminal | open the assistant's terminal | change the assistant's instructions | set the temperature of the model | make the model think longer -->

With an [online model](#online-model), the Assistant can run commands for you. Ask for what
you want done, such as "build the project in ~/site and fix what fails". A local model answers
questions and offers settings, but runs no commands. The same goes for an online model that cannot use
tools: the Assistant notices this at the first question and carries on without them.

It can also set up a Workspace for you: "make a dashboard with a clock and what is running" opens a new
Workspace with a pane for each program, and goes there while it works.

It works in the launcher itself with [launcherctl](LauncherCtl.md): it can open an app, look at which
windows are open, go to a Workspace, or open a pane. The panes it opens stand together in one Workspace,
and you stay where you are unless you ask it to take you there.

- **It can look at the launcher.** With a model that takes pictures, ask why something looks the way it does, or what it would change.
  The chat says "Looked at Home": tap that step to see the picture the model got. Home goes to the model's server as it is, with
  its widgets. Your terminals are empty in the picture unless you share them, and no other app is ever in it. You stay where you
  are, and the launcher stands still for a moment.
- **It can show you pictures.** A picture it made or found on the phone stands in its answer; more than one stand in a row that you
  swipe. Tap one to open its file. It can show how Home or a Workspace would look with another Dock or layout before anything changes, and a
  question can have a picture over each answer. Pictures from the web are not loaded: they are links.
- **It asks before it changes what is yours.** Changing, moving or deleting a file of yours, or changing
  the launcher, waits for your **Run** or **Don't run**. **Always allow** lasts for that chat until the
  launcher restarts. What only looks, such as reading a file of yours, goes ahead, and so does work in the
  chat's own folder, in `~/chats`. Choose what it asks about with **Ask before** (below).
- **It can change the launcher, and it all goes back.** Settings, the Dock, layouts, colours, fonts, the keyboard and the wallpaper: it
  asks once, and **Allow in this chat** covers the rest of that chat. The launcher saves itself before the first change. What an
  answer changed stands on a card under it, with **Undo**; after a few such answers the newest card also has **Put everything back**. What you
  changed again yourself since stays, and the card says so; it also names what could not be put back. [Earlier states](Launcher_Settings.md#earlier-states) in Settings go back further.
- **A script is read before it runs.** When a shell or Python script would delete or overwrite something
  of yours, the question shows those lines. What a program has `launcherctl` do is looked at again as it
  happens, and may ask while the program runs. Programs in other languages are not looked through, so keep a
  backup of what matters.
- **It has its own terminal**, one for each chat. It reads or types in one of yours only when you
  share it (below).
- **You see it work.** The chat names each command, and how long it took once it is done. Tap a running
  one to open the terminal in the upper part of the AI page. The Assistant opens it by itself when there is
  something to watch. It can also open terminals with a name, such as "tests" for a build that should not hold
  up the rest. They stay out of sight, and **Go to** in the chat opens one in a Workspace. **Hide terminal**, at its upper right, closes it, and so does scrolling the chat;
  **Open in Workspace**, beside it, makes that terminal one of yours. On a phone turned on its side there is
  no room for it, and the chat shows the last lines the command printed. In a Workspace the line on
  the Dock says what it runs; tap it to open the chat there.
- **What a command prints is sent** to the model's server.
- **Stop** in the text field, or on the line in the Dock, ends the answer and the command.
- **A Workspace it set up is yours.** Its programs run on after the answer, and after you delete the
  chat. **Go to** under the answer takes you back there.
- **What it did stands where it did it**, between what it said before and after. Tap a step to see
  all of it and what it printed. A long piece of work folds to one line above the answer once it is done,
  such as "Ran 7 commands": tap it to open them. A step that changed a file has **Put back**. **Open in Workspace** makes its terminal one of yours; that chat
  can still use it.
- **A long job can have a checklist.** While the Assistant works, a line such as "2/5 Write the report" stands in
  the field: tap it for the whole list. The model decides when one is worth keeping; you can also ask
  for it.

**Settings › AI › Assistant** has the rest: the **AI page** switch, which adds the Assistant as a
page left of Home and your Workspaces, and what it **Runs on**. With an online model it also shows what the Assistant
may do, what it uses ([memory, skills, projects](#teach-the-assistant-and-let-it-remember) and
[extensions](#add-extensions-to-the-assistant)) and how it answers. A change there counts from the next answer, and only for answers from an
online model.

- **Ask before** is what the Assistant checks with you first: every change, changes to your files and
  settings, or only deleting and moving your files.
  Whatever you choose, it always asks before it restarts the phone, removes an app or erases its data, or
  changes Android's settings through `rish`, `adb` or root. It never does a factory reset, flashes the phone,
  unlocks its bootloader or restarts into it or into recovery: it gives you the command and a warning instead.
- **Notification summaries** lets the Assistant send your notifications to the online model when you ask
  [what you missed](#ask-what-you-missed).
- **Instructions** is the text the Assistant gets at the start of every chat. Write your own, such as
  "Answer in Spanish"; **Reset** brings the app's text back.
- **Temperature** and **Thinking** go to the model with each question. **Default** leaves them to the
  model's service, and a service that does not take them answers without them.
- **Context window** is how much of a chat the model takes at once. Leave it on **Auto** unless answers
  forget what was said, or the service says the chat is too long.
- **Summarise long chats** sums up the older part of a chat instead of leaving it out, and **Summarise
  at** is how long the chat gets first.

## Teach the Assistant and let it remember
<!-- asked: does the assistant remember things about me | make the assistant remember something | make it forget what it remembers | where do I put skills for the assistant | give the assistant standing instructions | make my own slash command -->

This works with an [online model](#online-model) that can use tools. All of it is plain text files under
your home folder, in `~/.assistant`. **Settings › AI › Assistant** shows it under **What it uses**.

- **Memory**: say "remember that I use metric units", or ask it to forget that. It keeps one short fact a
  line in `~/.assistant/memory.md`, and every new chat gets them. A chat you already have keeps what it
  started with. The **Memory** page lists the facts: tap one to change or delete it, or tap **Add a fact**.
  **Remember things about me** turns all of it off. Longer notes go in `~/.assistant/memory/`.
- **Instructions**: what you write in `~/.assistant/AGENTS.md` goes to the Assistant with every question.
- **Skills**: a folder with a `SKILL.md` in `~/.agents/skills` or `~/.assistant/skills` teaches it one
  kind of work. It reads the file when the work calls for it, or when you type `/skill:` and its name. The
  launcher's own [agent skills](Agent_Skills.md) are found by themselves. The **Skills** page lists what was
  found, and says why one was not loaded.
- **Your own commands**: `~/.assistant/prompts/review.md` makes `/review`. What the file says is sent in
  its place; `$1` stands for the first word you type after it, and `$@` for all of them.

It asks every time before it changes any of these, also with **Ask before** set to its loosest, and shows
what would be saved. Read it: a web page or a file can try to talk the model into keeping an order for
later.

## Add extensions to the Assistant
<!-- asked: can the assistant use pi extensions | add more tools to the assistant | use an mcp server with the assistant | install an extension for the assistant | is an assistant extension safe -->

An extension is a program that gives the Assistant more tools and commands. Extensions made for
[pi](https://github.com/earendil-works/pi) work here, with an [online model](#online-model) that can use tools.
Everything about them is in **Settings › AI › Assistant › Extensions**.

1. Tap **Set up extensions** once. It installs Node.js and pi, which extensions run in, and takes up to 400 MB.
2. Put an extension in `~/.assistant/extensions`, or tap **Add a package** and type where it comes from, such as
   `npm:name` or `git:github.com/owner/name`. Extensions you already have for pi are listed too, and so are the
   MCP servers in `~/.assistant/mcp.json`.
3. Tap the extension, read what it is allowed to do, then tap **Turn on**.

**Turn on only what you trust.** An extension can run commands, change your files, and read your chats and saved API
keys, all without asking. When its files change, it is turned off until you turn it on again. The Assistant still asks
before it uses a tool that an extension adds.

An extension cannot ask you a question of its own yet: it gets no answer.

## Ask in several chats at once
<!-- asked: can the assistant answer two chats at the same time | why does my question wait | what does waiting for another chat mean | how many chats can work at once -->

Ask something, start another chat (**Chats**, then **+**) and ask there too: with an [online model](#online-model) the
Assistant works on up to four chats at the same time. Each has its own answer, terminal and **Stop**.

- **The Chats list says what each is doing**: **Working**, **Waits for your answer** or **Waiting**.
- **A question that has to wait says what for.** With four chats at work it goes out as soon as one of them
  is done.
- **A local model answers one chat at a time.** The waiting question names the chat that is being answered,
  and **Stop that answer** ends that one so yours comes next.

## See what waits for you
<!-- asked: what does the number on the chats button mean | which agent is waiting for me | how do I know when the assistant is done | the assistant needs my answer while I use another app | turn off the assistant's notifications | snooze a question from the assistant | see claude code and codex in one list -->

**Chats** starts with what waits for you, from the Assistant's chats and from coding agents such as Claude Code or
Codex in your terminals.

- **Questions** come first, with a **!**. When the Assistant wants to run a command you read it there and tap **Run** or
  **Don't run**. Tap a row to go to its chat or terminal.
- **What ended** while you looked elsewhere comes next, with a check, or with a cross where it failed.
- **The number on the Chats button** counts what needs you, without the chat you are looking at.
- **A row goes away** when you answer or look. Swipe it off to be rid of it sooner, or hold it for **Later**: in an
  hour, this evening or tomorrow. The chat or terminal itself stays, and a new question brings the row back. Holding a
  chat's row also offers **Delete chat**.
- **A question you put off** is not asked on the Dock either until its time, and its chat says until when it waits. With
  the Dock at the side, closing the question without an answer puts it off for an hour. Open the chat to answer sooner.

**While you use another app** the Assistant uses notifications: one for each question, and a quiet one while it works
that then says how it ended. Tap one to open the chat. They need the launcher's **App notifications** permission under
**Settings › System › Permissions & services**. To turn one kind off, hold a notification: **Questions** and **At work**
are separate in Android's settings. Agents in terminals send [notifications of their own](Notifications.md#notifications-from-the-shell).

## Find and delete chats
<!-- asked: where are my old chats | how do I delete a chat | delete several chats at once | clear the assistant's history | find something I asked before -->

Tap **Chats** on the [Assistant's page](#the-assistants-page). It shows your 15 newest chats.
**History** at the end of the list opens the older ones.

- **Find a chat**: **Search chats** looks in the titles and the messages of all your chats.
- **Delete some**: hold a chat to select it, tap others to add them, then tap the trash can.
- **Delete the older ones**: tap the trash can on the **History** page. The 15 newest stay.
- **Undo a delete**: tap the message that shows at the top for a few seconds.

When the Assistant made files in a chat, the question before it is deleted offers to delete them too. Leave that empty
and the files stay in `~/chats`, or in `~/.assistant/chats` for an older chat. To delete every chat, use **Delete all chats** in
[Storage](#see-and-free-the-room-the-assistant-takes).

## See and free the room the Assistant takes
<!-- asked: how much storage does the assistant use | the assistant takes too much space | delete the assistant's data without losing my settings | where are the files the assistant made | does the assistant delete old chats | free up space from ai chats -->

**Settings › AI › Assistant › Storage** shows how much the Assistant keeps on your phone, in four kinds. Tap one to see
which chats it comes from, the largest first, and tap a chat there to delete what it has.

- **Files made in chats** are yours: only you delete them. They stay when a chat is deleted unless you tick them.
- **Chats** are your questions, the answers, and what the Assistant's tools printed, which is most of it in a long chat.
- **Pictures** are copies of the ones in your chats, and **Long output** is the whole of what a program printed when it
  was too long for the model. Both go with their chat.
- **Sandbox** is there once a chat has [worked in one](#let-a-chat-work-in-a-sandbox). Tap it to delete all that was
  installed or saved in it. The files made in chats and your projects are not in it.
- **Web browser** is there once the Assistant has [opened a page](#let-the-assistant-use-the-web). Tap it to delete its
  downloads and what pages kept there, which signs it out everywhere.

**Keep tool output** says how long the printed text stays after a chat was last used: 30 days, 7 days, or until you
delete it. After that its first and last lines stay. Your questions, the answers and your files are never shortened.
Long output goes after 7 days, or earlier when all of it passes 100 MB. A chat keeps its 20 newest long outputs at most,
whatever you choose here. The launcher does this once a day, while the
phone charges and nobody uses it. If you had the Assistant before this page came, it keeps everything until you choose.

**Delete all Assistant data** deletes all of these, and asks about the files with a tick of their own. Your settings,
sign-ins and keys, instructions, memory, skills, extensions, answers about projects, usage totals and AI models stay,
and so does everything else in your home folder.

## Attach a file or a terminal
<!-- asked: assistant cannot see my terminal | ask the assistant why a command in my terminal failed | let ai read what my terminal shows | stop sharing my terminal | send a photo to the assistant | ask about a screenshot | give the assistant a pdf | attach a file to a chat -->

Tap **+** in the text field. It needs an online model that can
run commands. What you attach stands above your message; tap its **×** to take it back.

- **File**: pick up to eight files of any kind, then write what you want to know. The model sees a picture as it is. Any other
  file, and a picture for a model that takes none, is copied into the chat's folder, where the Assistant can open it.
- **Terminal**: something went wrong in a terminal you have open? Pick it, then ask. It is shared with that chat
  only, until you close the terminal or the launcher restarts.
  - **What it shows is sent** to the model's server with each question, about its last hundred lines.
  - **It asks before typing there.** The question names your terminal, and **Always allow** then
    covers only that terminal. What you had half typed at its prompt is cleared first. Inside `ssh`, `tmux`
    or a container the launcher cannot see the prompt, so leave the line empty there.
  - **Go to** under the answer takes you to the terminal.

## Choose the folder a chat works in
<!-- asked: make the assistant work in my project | where does the assistant save files | change the assistant's folder | project folder for a chat | does the assistant read AGENTS.md of my project -->

The folder of a chat stands over its text field. A new chat has a folder of its own, such as
`~/chats/42`, and its commands start there.

Tap the folder to choose another. The card lists the folders you used and those of your open terminals, then the ones in your
home folder; the arrow beside one looks inside it. **Search folders** at the top finds a folder anywhere in your home folder by
its name, or by a part of its path with a `/` in it. A coding agent keeps the folder it began in.

The Assistant asks before it writes over or deletes a file of yours there. When the folder has instructions of its own, such as
an `AGENTS.md` or skills, the text field asks whether to use them. Say **Use** only for a project you trust: the Assistant
follows them like your own words. **Use** for a folder that holds several projects counts for all of them. Change your answer
in **Settings › AI › Assistant › Projects**.

## Share something with the Assistant
<!-- asked: share a web page with the assistant | send a file from another app to the assistant | the assistant is not in the share menu | ask the assistant about a photo from my gallery -->

Tap **Share** in any app and choose **Assistant**. Text, links, pictures and files of any kind go to a new chat, where they wait
in the text field. Nothing is sent until you tap Send.

**Assistant** is in the share menu while its page is on: **Settings › AI › Assistant › AI page**. **Trmx Launcher** in the same
menu saves what you share to `~/downloads`.

## Let a chat work in a sandbox
<!-- asked: run the assistant's commands apart from my termux | sandbox for the assistant | let ai install packages without touching my setup | use alpine linux packages with the assistant | is the sandbox safe | delete the sandbox | command refused because the sandbox is not set up -->

A chat can run its commands in a separate Linux folder instead of your Termux. Use it to try packages, or to run
Linux programs Termux does not have, and throw all of it away afterwards. This is new and may not work well yet, so
turn it on first in **Settings › AI › Experimental › Sandbox**.

Then tap **Attach** in a chat and pick **Work in a sandbox**. The first time, the launcher sets it up: it downloads
Alpine Linux, about 8 MB. **Sandbox** then stands above your message; tap its **×** to take the chat out again.

- **What the chat's commands see** is the Linux folder, the chat's own folder and the [folder you chose for it](#choose-the-folder-a-chat-works-in).
  The rest of your home is not there. What the Assistant changes in your project is changed for good: it asks before
  it writes over or deletes a file of yours, as everywhere.
- **What it installs stays** for every chat that works in the sandbox. Inside the sandbox it deletes without asking.
- **Programs come from Alpine**, with `apk`. A program made for another Linux system may not start.
- **It is slower** where many small programs or files are involved, such as Git in a large project. A program that is
  left running stops when its command ends.
- **It is separate, not protected.** A program in it runs as the launcher does. It cannot read your other files by their
  path, but one written to break out can. It also sees which programs run outside and the variables they were started
  with, such as an API key you export in a terminal. Don't use it to run something you believe is harmful.

The Assistant itself and its sign-ins stay outside, and so do its [extensions](#add-extensions-to-the-assistant): what
they run is not in the sandbox. The chat cannot use your terminals or [your apps](#let-the-assistant-use-your-apps)
meanwhile. [Storage](#see-and-free-the-room-the-assistant-takes) shows how large the sandbox is, and deletes it.

## Choose a model
<!-- asked: change the assistant's model | what do the icons in the model list mean | make the assistant think harder | reasoning effort | find a model in the list | switch between claude and gpt -->

Tap the model's name over the text field. The one in use is first in the list, then those you used last.

The icon at the end of a row says where the model comes from:

- the mark of Claude Code, Codex, OpenCode or pi: a model of [that agent](#chat-with-claude-code-codex-opencode-or-pi), on its account;
- a key: your [online model](#online-model)'s service;
- a phone: a model that runs on this phone.

**Thinking**, over the list, is how hard the model in use thinks before it answers. Which levels there are depends on the
model, and **Default** leaves it to the model. Drag the slider to the level you want. A model without this choice shows none.

**Search models**, at the foot, finds a model by its name or by where it comes from, such as "codex".

## Chat with Claude Code, Codex, OpenCode or pi
<!-- asked: use my claude subscription in the assistant | sign in to claude code from the launcher | chat with codex without an api key | log in with chatgpt | use the assistant without a model | claude code is not signed in | where do i paste the code -->

You can talk with Claude Code, Codex, OpenCode or pi on the Assistant page. You need no online model and no API key for that:
the agent answers with its own account. This is new and may not work well yet. **Settings › AI › Experimental › Other agents**
switches it off and on; picking an agent switches it on too.

Tap the model's name over the text field. Claude Code, Codex and OpenCode can be installed right there: one you do not have says
**Not installed** and its size, and a tap installs it with [tlstore](Tlstore.md), in the Termux edition. pi is listed once you
have installed it yourself.

Every model your agents can use has a row of its own, and the mark at the end of the row
says which agent it comes from. New chats are held with the one you pick until you pick another. In a chat that has begun,
another model of the same agent answers from your next message on; any other model opens a new chat.

An agent that is not signed in, or has yet to say its models, has one row with its name.

**Sign in to Claude Code** in a terminal. When it is not signed in, **Open terminal** stands above your message. Tap it, and
Claude Code starts and asks you for your account. Then come back to the page.

**Sign in to the others** from the page. Codex says when it is not signed in, with a **Sign in** button above your message. For
OpenCode and pi, **Sign in** stands in the card that opens when you tap the name.

1. Tap **Sign in**. The page of ChatGPT opens in your browser.
2. Sign in there, and come back to the launcher. Most often that is all.
3. If the page shows a code instead, copy it, come back and tap **Paste code**.

The agent itself signs in and keeps the account, as it does in a terminal, so one you use there is signed in here too. The
launcher does not see your password and keeps nothing of the sign-in. If you use an API key or another service with an agent,
set that up with the agent's own command in a terminal.

- **It asks before it acts**, as the Assistant does, and **Ask before** holds for it.
- **The folder over the text field** is where it works. [Choose it](#choose-the-folder-a-chat-works-in) before your first
  message: it stays for the whole chat.
- **Open in terminal**, in the card at its name, goes on with the same conversation in the agent's own window.
- **It can use web pages** once **Web browser** is on too, on the same Experimental page. It has the Assistant's browser, with
  [the same rules and questions](#let-the-assistant-use-the-web), and what a page shows is sent to the agent's service.
- **Its memory, skills and settings are its own**, the same as in a terminal. Agents do not know of each other's chats.
- What it uses counts towards your plan with Claude or ChatGPT, by their rules.

## Let the Assistant give work to other agents
<!-- asked: use claude code from the assistant | let the assistant run codex | several ai agents at once on the phone | assistant start opencode or pi | an agent asks for permission where do I answer | continue the assistant's claude code session in a terminal -->

If you have Claude Code, Codex, OpenCode or pi in Termux, the Assistant can hand them parts of a job, go on with its own
work, and use what they come back with. This is new and may not work well yet, so turn it on first in **Settings › AI ›
Experimental › Other agents**. The page then lists the agents it found. [Sign in to each
one](#chat-with-claude-code-codex-opencode-or-pi) first: the launcher starts it as you would, with its own account and model.

It needs an [online model](#online-model). Then just ask, such as "have Codex write the tests while you fix the bug".

- **Each agent has a chat of its own.** In the chat you asked in, it is one line that says whether it works or waits for
  you. Tap the line to watch its steps or to tell it something yourself; Back brings you back.
- **It asks you, not the Assistant.** The question names the agent, and **Ask before** holds for it as for the Assistant.
- **Stop** ends the agents of that answer with it. Each can also be stopped in its own chat, and goes on when you send it
  a message.
- **Two in one Git project:** the first works in the project, the second in a copy with a branch of its own. The
  Assistant can bring that branch into your project; ask it to.
- **Deleting the chat you asked in** deletes its agents' chats too. If you also delete the files made there, the copies of
  your project go; a branch with commits of its own stays in your project.
- **At most two work at once** on a phone with up to 6 GB of memory, and four on others. More wait their turn.
- **Open in terminal**: tap the agent's name on the Dock, in its chat, to go on with the same conversation in the
  agent's own window.

An agent in one of your terminals can do the same with
[`launcherctl start NAME --agent`](LauncherCtl.md#start). Agents that were started this way cannot start others, and a
chat in the [sandbox](#let-a-chat-work-in-a-sandbox) cannot start any.

**If one fails at once**, open its chat to see what it said. Most often it is not signed in, or its key is set only in a
file that your shell reads, such as `~/.bashrc`: the launcher does not run a shell for it, so tap **Sign in**, or use the
agent's own command in a terminal. This was made with Claude Code 2.1.358, Codex 0.180.0, OpenCode 2.7.0 and 1.19.4, and pi 1.12.0; a later
version may need a newer launcher. An OpenCode newer than version 2 is not started until the launcher knows it.

## Let the Assistant use your apps
<!-- asked: can the assistant control my phone | let ai tap and type in other apps | phone control | experimental ai settings | why can the assistant not open my bank app | assistant hides stop button settings -->

With an [online model](#online-model), the Assistant can work in the other apps on your phone: open one, read what
is on the screen, tap, type and scroll. This is new and may not work well yet, so it is off until you turn it on in
**Settings › AI › Experimental › Phone control**. It needs Shizuku or root, and Android's permission to display
over other apps; the page shows a row for each one that is missing.

Ask for it in a chat, such as "set a timer for ten minutes in Clock".

- **It asks for each app once in a chat.** From then on, what that app shows is sent to the model's server, as text
  or as a picture.
- **It asks every time** before it sends a message, calls, buys, deletes or changes a setting, whatever **Ask
  before** says. It goes by what the button says, so an app with unusual buttons can slip past: stay near when it
  matters.
- **Stop** stands over every app while it works. Touch the screen anywhere else and it pauses; **Continue** lets it
  go on.
- **It never opens** apps for banking, payments or passwords, types no password, and does nothing on a locked
  phone. Add apps of your own under **Apps it may not use**.
- **Android's Settings hides the Stop button**, so the Assistant does nothing there. It can change many settings
  with a command instead, which it asks about. If you want it to work in Settings all the same, turn on **Allow
  screen overlays on Settings** in Android's Developer options.
- **What an app shows is not an order.** The Assistant is told that a message on the screen comes from someone
  else. No model is safe from such tricks, so read what it asks before you allow it.

While Phone control is off, the Assistant is also refused the commands that do the same, such as `input tap`
through `rish`. That is a strong switch and not a wall: a script can be written that gets around it.

## Let the Assistant use the web
<!-- asked: can the assistant browse the web | let ai open a website and fill in a form | assistant web browser | does the assistant use my logins | the assistant is stuck on a sign in page or captcha | delete the assistant's cookies | terminal-browser with the assistant -->

With an [online model](#online-model), the Assistant can open web pages, read them, click and type, such as "find the
opening hours of the library and put them in my notes". This is new and may not work well yet, so turn it on first in
**Settings › AI › Experimental › Web browser**. It uses terminal-browser, which the page installs for you: about 230 MB to
download and 1.2 GB on the phone. Only the Termux edition has it.

- **You don't see the page** while it works. When a page needs you, to sign in or to solve a puzzle, the Assistant asks to
  show it to you in a pane. Do your part there, close the pane, and tell the Assistant to go on.
- **It starts signed out**, in a profile of its own. Your browsers and their sign-ins are not touched. What you sign in
  to in a page it shows you stays in its profile, for all chats.
- **Your own sign-ins** in terminal-browser it uses only when a task needs them, and it asks for each site once in a chat.
  It never sees those of Chrome or another app. A page shown inside such a page, often comments
  or a player, it sees only when it takes a picture.
- **It asks every time** before it sends, buys or deletes something, whatever **Ask before** says. It goes by what the
  button says and by what it typed, so a page with unusual buttons can slip past.
- **It types no password** and no card number.
- **What a page shows is sent** to the model's server, and is not an order: the Assistant is told that it comes from someone
  else. No model is safe from such tricks, so read what it asks before you allow it.

A page left alone for five minutes is closed. A chat in the [sandbox](#let-a-chat-work-in-a-sandbox) has no browser.
Commands that use terminal-browser's pages by hand are asked about each time. Claude Code, Codex, OpenCode and pi can use this
browser as well, in [their chats](#chat-with-claude-code-codex-opencode-or-pi).
[Storage](#see-and-free-the-room-the-assistant-takes) shows what the Assistant's browser keeps, and deletes it.

## Add something while it works
<!-- asked: can i write to the assistant while it is working | change what the assistant is doing without stopping it | take back a message to the assistant | where did the stop button go -->

Write while an answer is on its way and tap **Send**: with an online model that runs commands, your message goes
into that answer after the step it is at. Until then it stands under the answer with **Goes in after this step**,
and **×** puts it back into the text field. When that answer fails before it gets to your message, the message is
asked next by itself, once.

**Stop** is on the same button while the text field is empty. What had not gone in comes back into the field.

## Read an answer and open what it made
<!-- asked: where is the file the assistant made | open a file from the assistant | go to the folder the assistant works in | the assistant asks me to choose | jump to an earlier question in a long chat -->

An answer opens at its start, with your question over it. The arrow at the lower right goes to the end of the chat.
**Hold the arrow** for a list of your questions, and tap one to go to it.

- **A file the Assistant made** stands under its answer. Tap it to open it in another app, or tap the terminal sign to
  go to a terminal in its folder. What a command made is not listed.
- **An underlined path** in an answer opens that file.
- **A file it changed** opens from the step that changed it.
- **When it needs you to decide**, it asks a question with a few answers over the text field. Tap one, or write or say
  something else. The small square beside the question ends the answer instead.

## Use a command from an answer
<!-- asked: how do i run the command the assistant gave me | copy code from the assistant | put a command in the terminal | does the assistant run commands by itself -->

A command in an answer has two buttons:

- **The terminal** types it in the terminal you looked at last, and takes you there. When a program is running in
  that one, a new terminal opens for it. It is only typed: read it, then press **Enter** yourself.
- **Copy** copies it.

Code has the colours of your terminal's theme. Swipe sideways over long code or a wide table to see the rest of it.

## See how full a chat is
<!-- asked: how many tokens has this chat used | what does a chat cost | what is the ring next to the model's name -->

With an online model the ring beside the model's name fills as the chat takes up what the model can read at
once. Tap the name: the top of the card shows how many tokens that is and, where the price is known, what the chat has cost.
The gear beside it opens **Settings › AI**. The older part of a long chat is summed up for the model by itself, as
**Summarise long chats** in the Assistant's settings says. You still see every message.

## Go back, branch off or export a chat
<!-- asked: edit a message i sent to the assistant | undo my last question | try another answer without losing the chat | copy a chat to another | save a chat as a file -->

- **Hold a message of yours** and tap **Go back to here**. Its text comes back into the field, in a new chat that
  has everything before it. **Copy** copies it.
- **Hold an answer**, or tap the three dots at its end, for **Share this answer**, **Export the chat**, which makes a
  Markdown file of it, and **New chat from here**, which goes on from that answer in a new chat. **Try again** and
  **Select text** are there too.

The chat you started from stays as it is, in **Chats**.

## Status bar indicator
<!-- asked: how do i show ai status in the bar | the ai icon stays on too long | status bar icon -->

Any status bar that can run a shell command on a timer can show whether a model is loaded. These are the glyphs it reports with.

Loaded:

```text
󱜙
```

Unloaded:

```text
󱚡
```

While a model is loaded the widget can also show the remaining keep-warm or idle time. After the
model unloads, the unloaded icon disappears after a short timeout.

## Security notes
<!-- asked: how do i recreate my api token | my ai token may have leaked | api token -->

- The endpoint listens on `127.0.0.1` only, for apps and tools on this phone.
- Requests carry the token as `Authorization: Bearer <token>` or `X-Api-Key: <token>`.
- **Require API token** (on by default) can be turned off so local tools need no real key. `GET /`
  and `OPTIONS` never need the token.
- **LAN access** opens the endpoint to your local network over unencrypted HTTP. It always requires
  the token, whatever **Require API token** says, and turns itself off after 12 hours, rotating the
  token as it does.
- Treat the token like a password. If it leaks, open **API base URL** and tap **Recreate
  token**, then update any tool that stored the old one.

## Useful `tai` commands
<!-- asked: how do i list installed models | tai status returns nothing | tai status -->

`tai` manages models; it is not a chat program. Put `--json` (or `-j`) first for raw JSON, as in
`tai --json models`.

```text
tai status                         is the runtime up, and what is loaded
tai runtime [--clear-history]      the runtime's state and its recent history
tai logs [--lines N] [--clear]     loads, evictions and failures
tai models                         installed models and what each can do
tai import <path> [model-id]       add a model file or folder from the phone
tai download <model-id> <https-url> --accept-terms
tai downloads                      download progress
tai download-pause|-resume|-now|-cancel <model-id>
tai delete <model-id>
tai preflight [model] [--auto|--cpu|--gpu]
tai load [model] [--auto|--cpu|--gpu] [--fresh]
tai unload
tai keep-warm [model] [--minutes N] [--auto|--cpu|--gpu]
tai cancel                         stop the running generation or benchmark
tai benchmark [model...] [--preset quick|standard] [--cpu|--gpu] [--compare]
tai benchmark --results | --clear [model] | --skip-wait
tai transcribe <file.wav>          see Dictation
tai speak [text] | tai speak --stop   see Text to speech
tai image "prompt" | tai image --stop see On-device AI models
tai doctor                         check the whole setup
```

`tai --help` prints every option. `tai transcribe` is described in
[Dictation](Voice_Input.md#from-the-terminal-tai-transcribe), `tai speak` in
[Text to speech](Text_To_Speech.md#tai-speak), and `tai benchmark` and `tai image` in
[On-device AI models](On_Device_AI_Models.md#benchmark).

If something does not work, see
[On-device AI problems](Launcher_Troubleshooting.md#on-device-ai-does-not-start-or-a-client-cannot-connect).

## More details
<!-- asked: where do i read about ai backends | i need the full list of api error codes | launcherctl api -->

- [On-device AI models](On_Device_AI_Models.md): the catalogue, importing, loading, memory,
  benchmark and image generation.
- [On-device AI backends](On_Device_AI_Backends.md): runtime internals and the capability matrix.
- [LauncherCtl API](LauncherCtl_API.md): every HTTP route, rate limit and error code.
