# Overnight progress (2026-12-07 → 08)

Plain-language log so you can catch up in one read. Newest entries at the bottom.

## What you asked for
1. Check that the ChatGPT / Claude / Gemini memory research is correct. You prefer the ChatGPT and Gemini approach.
2. Auto-archive chats like "u up?" or "test" that you send only to check that a model works.
3. Ship releases while you sleep.

## Done
- **Research re-checked.** A second agent reopened every source. Corrections are in `docs/reports/memory-reference-chat-history-plan.md`, section "Verification". Short version:
  - ChatGPT injects a list of about 15–40 recent chats, each carrying only your own messages.
  - It also injects dated saved facts and an LLM-written profile of you.
  - Since 2026 it searches past chats only when that helps, and shows them as sources.
  - Gemini has a similar profile with dates on each fact, plus past-chat sources.
  - Two details in my first report were unsupported: "~4k tokens" and "refreshed every few days".
- **Auto-archive test chats, released in v2.42.0.**
  - Chats made only of check-ins ("u up?", "you there", "hello?", "test", "ping") are archived after the model replies. Short replies like "ok" or "thanks" don't change that.
  - Nothing is deleted; these chats are in the Archived filter.
  - If you continue one with a real message, it moves back to your main list.
  - Existing check chats are archived once when you update.
  - The switch is Settings → Chat → "Auto-archive test chats", on by default.
  - Check messages also skip memory recall and memory saving, so they no longer pollute memory.
  - Tests: the full unit suite passes (890 tests). Device tests passed on Android 8 and Android 15 emulators on GitHub.
  - Not checked on your phone yet.
  - Release: https://github.com/FammasMaz/MaterialChat/releases/tag/v2.42.0
- **Release hiccups, all handled.**
  - The first release run failed because my new device test used a mocking trick that doesn't work on Android 8. I fixed the test and reverted the leftover version bump.
  - The second run hit a GitHub emulator start-up flake. I reran it and it passed.

## In progress
- Phase 1 of ChatGPT/Gemini-style memory. See the next entries.

## Phase 1 memory: "Reference chat history" (built, being verified)
Commit 5725b314. It works like ChatGPT's and Gemini's versions:
- **Recent chats.** Every message you send to a cloud model now carries a short list of your ~30 most recent chats. Each entry has the date, the title and what *you* typed, never the assistant's replies. Check-ins like "u up?" are dropped, and the list is capped at about 1.5k tokens.
- **"About you".** A short profile with sections: Preferences, About them, Projects and interests, Notable past topics. Every line carries the date it was last seen.
  - The model rebuilds it in the background once at least 3 chats have changed and at least 12 hours have passed. Each rebuild only reads the chats that changed since the last one.
  - It uses your memory-extraction model if you assigned one, otherwise the cloud model of the chat you were in. On-device models are never used for it.
  - You can see it at the top of Settings → Data → Memories, and Edit, Update, or Clear it. Lines you add yourself are kept.
- **Switches** under Settings → Data: "Reference saved memories" and "Reference chat history". Both are on by default.
- Never used in temporary chats, for check-ins, or with on-device models.
- **Checks so far.** The full unit suite passes (899 tests). The hosted device run and an independent code review (Sonnet 5.5) are running now.
