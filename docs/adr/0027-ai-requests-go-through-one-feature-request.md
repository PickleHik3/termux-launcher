---
status: accepted
date: 2026-11-11
---

# AI requests go through one Feature request

Getting from "this feature wants an answer" to words was decided in many places: two chat paths, two places that chose how to load, and twenty files that
worked out which models are on the phone. Stopping one answer stopped another program's too.

## 1. Which models are there

One module answers which models are on the phone and which one serves a feature, in what state. "Loaded" comes from the runtime itself. The model store tells it
of changes, and no screen keeps a copy. Where Automatic finds nothing for a feature but a chat model is installed, it uses the smallest that fits. The model used when a
request names none is the **Default model**.

## 2. The engines

LiteRT-LM and MNN take one call, `generate(request, callback)`. An online model is not behind that interface: it runs in the launcher's process, and the engines only in
`:tai_runtime`.

## 3. Across the process border

Generating and loading go through a typed interface with two ways in, in the process and by messages. One contract test runs against both and a fake. Every generation has an id and a
priority, and cancelling an id stops that one alone, running or waiting.

## 4. The request

A caller names a feature, the messages and where the answer goes. The request works out the load plan once, chooses the phone or the online service, loads the model and gives back
events (Waiting, Loading, Text, Done, Error) and a handle that cancels it.

- `launcherctl` turns the events into OpenAI's format at its own edge, and cancels a request whose client hangs up.
- One generation runs at a time and is never interrupted. What a person waits for in the app (the Assistant, cleanup) goes ahead of app sorting, checks and every HTTP request.
- An HTTP request that names no feature is served as the Assistant, with the Default model.
