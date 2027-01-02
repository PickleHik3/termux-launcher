---
status: accepted
date: 2026-11-25
---

# The model chooses, the app does

This is how a guided model changes settings, which is every model on the phone ([0078](0078-a-capable-model-gets-plain-tools.md)).

## Decision

1. **The app looks up the settings nearest to the message** and sends the model only those 8, as tools. One the Assistant may not offer is never sent.
2. **The model answers in words, proposes up to two changes, asks one question, or declines.**
3. **The app checks what it chose**: the setting must be one of the 8, and the value one its declaration allows, or "up" or "down" for one step. Anything else is dropped. With nothing left, the answer leads to Settings' search.
4. **It is shown as a card**: the setting's title, from what, to what, and Apply. Nothing changes before the tap, which writes through the settings registry.
5. **The app may write cards of its own**, such as an offer to sort new apps. They come from measured facts, are never sent to the model, and are no part of a chat. Nothing else is written in advance: no starter questions, no suggestions.

No model's output reaches a store without passing the setting's declaration. So a small model's mistake costs nothing.
