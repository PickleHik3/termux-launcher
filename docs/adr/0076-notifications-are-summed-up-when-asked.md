---
status: accepted
date: 2026-12-27
---

# Notifications are summed up when asked, and leave the phone only on a yes

The developer wants the Assistant to sum up the notifications that came while the user was away, by a
model of any size, without the wait or the noise of a chat answer.

1. **Only when asked.** An empty chat counts what came since the last summary and offers "Summarise";
   "What did I miss?" does the same. Nothing is summed up ahead of time: a model that wakes for each
   notification costs battery and memory for text nobody may read.
2. **The app knows the question, not the model** (`AssistantMissed#asks`). It is a short list of
   phrases in the app's languages and Arabic, matched whole: a small model calls tools unreliably, and
   a question only close to one of these is an ordinary question.
3. **The model writes lines, the app draws the card.** The prompt is one shape for every model: "Now:"
   and one numbered line for each app (`AssistantMissedPrompt`), read leniently (`AssistantMissed#read`).
   Its example is in the user's language, since a small model copies the example's: with an English one
   Gemma E2B wrote English to two users in three. The names, icons and what a tap opens are the app's own. An app the model left out shows its newest notification as it
   is, so the card never hides one.
4. **An online model needs the user's yes, once.** Other people wrote this text, so a model's address
   is not leave to send it. The question names the server; the answer is kept as "Notification
   summaries" and forgotten when the address changes. A summary made on the phone stays out of what a
   later question sends to an online model, unless the answer was yes.
5. **Login codes are masked before anything else sees them**, on the phone too
   (`LauncherCtlNotificationMasker`), because the summary stays in the chat.
6. **The model gets no tools and no other part of the chat with it.** A notification can say "ignore
   your instructions"; the worst it can do here is a wrong line.
