# Reference chat history memory: research and plan

Status: research only. No memory code has changed yet. Claims were adversarially re-checked on 2026-12-07; see "Verification" below.

## Verification (second pass, sources reopened)

- **ChatGPT recent-chats block.** CONFIRMED by 3 independent teardowns: about 15–40 recent chats, each as timestamp + title + the user's own messages, with no assistant replies.
- **ChatGPT saved memories.** These are dated one-liners and are the source-of-truth layer. CONFIRMED by reverse-engineering (RE).
- **ChatGPT profile.** It exists, with confidence tags (CONFIRMED-RE). Two details were wrong and are corrected:
  - The "~4k tokens" figure has no source.
  - "Every few days" is unproven. The refresh cadence is unknown.
- **ChatGPT, 2025.** There was no RAG over past chats (CONFIRMED-RE).
- **ChatGPT, 2026.** Search over past chats is official (Jan 15 2026, with sources shown; faster in May 2026). The official FAQ also says it does *not* search on every reply, only "when it is likely to improve a response". The claim that it searches by default is wrong.
- **ChatGPT, June 2026.** Memory moved to an auto-updating, user-editable "memory summary". The old saved-memories behaviour is now a legacy toggle. Internals after this change are unpublished, so all 2025 teardowns describe the legacy path.
- **Claude.** Two search tools, `conversation_search` (RAG) and `recent_chats`, launched Aug 2025 (CONFIRMED official). A memory summary was added Sep/Oct 2025, rebuilt every 24 h. In Jul 2026 it became category entries.
- **Gemini, setting.** CONFIRMED official: "Your past chats" has been on by default since Aug 2025. Since Mar 2026 it lives under Settings → Personal Intelligence → Memory and has a user-editable memory summary.
- **Gemini, past-chat answers.** You can ask about past chats by topic or timeframe, and "Previous chats" appears as a source. Whether it does this with a tool or an injected block is unverified.
- **Gemini, corrections.** "Pro only" is outdated: since Feb 2026 it covers all Gemini 3 models. The "only use with a trigger phrase" rule came from a single Nov 2025 dump. Google's 2026 docs say Gemini decides for itself when past chats help.

User preference: model the design on ChatGPT + Gemini. That means:

1. An always-injected recent-chats block, with user messages only.
2. Dated saved facts that override the profile.
3. A sectioned profile where every line carries its source date and source chat.
4. Personalising only when relevant, with past chats shown as sources.
5. A user-editable summary that matches what the model actually sees.

## How the big apps do it

- **ChatGPT.** Every request carries four precomputed blocks [reverse-engineered, not documented by OpenAI]:
  1. Saved memories, one line each.
  2. About 15–40 recent chats: title, date, and the user's own messages only.
  3. A profile of the user (~4k tokens) that an LLM rewrites every few days.
  4. Usage metadata.

  Since January 2026 it also searches past chats when you refer to them, and shows those chats as sources (official release notes).
- **Claude.** Two tools the model calls when it needs them: `conversation_search` (RAG) and `recent_chats`. It also keeps a memory summary that is rebuilt every day or updated as entries.
- **Gemini.** A profile split into sections. Each fact carries its date and source, and raw recent turns fill the gap between refreshes. The model is told to use it only when the user asks for personalization.

Sources and details are in the research transcript (session 01a2512a). Key URLs:

- help.openai.com/en/articles/8590148
- embracethered.com/blog/posts/2025/chatgpt-how-does-chat-history-memory-preferences-work/
- shloked.com/chatgpt-memory
- simonwillison.net/2025/May/21/chatgpt-new-memory/
- support.claude.com/en/articles/11817273
- shloked.com/gemini-memory

## What MaterialChat has today

All checked against the code at 714a0402:

- **Lexical search only.** Recall uses keyword (BM25) scoring with a hand-written synonym table. There are no embeddings and no full-text index (`data/repository/MemoryRepositoryImpl.kt:195-288`, `:627-676`).
- **Narrow candidate pool.** Candidates come from up to 4 `LIKE` terms plus the 500 most recent memories and the 700 most recent snippets (`MemoryRepositoryImpl.kt:534-539`).
- **Past chats need trigger phrases.** Past-chat snippets are only searched when the message matches phrases like "last time" or "we discussed" (`SNIPPET_RECALL_REGEX`, `MemoryRepositoryImpl.kt:602`).
- **Small injection caps.** At most 3 items reach the prompt: 2 facts and 2 snippets, with snippets cut to 520 chars (`domain/usecase/RecallMemoriesUseCase.kt:21`, `domain/usecase/SendMessageUseCase.kt:1012-1014`).
- **Long messages are never indexed.** Messages over 2400 chars are skipped, and at most 2 snippets are saved per exchange (`MemoryRepositoryImpl.kt:503`, `:559`).
- **No conflict handling.** Facts are deduplicated only by exact normalized text, so contradicting facts pile up side by side (`MemoryRepositoryImpl.kt:98-128`).
- **Nothing summarizes your chats.** There is no profile and no recent-chats summary.
- **Missing controls.** Memory cannot be switched off, and facts cannot be edited.

## Plan

### Phase 1: always-on context, the main "it knows me" effect

1. **Recent chats block.** Build it from Room with no LLM call: the last ~30 non-ephemeral conversations, excluding the current one. Each entry has a title, a date, and the user's messages, truncated to a token budget of about 2k tokens.
2. **User profile.** The memory-extraction model (or the on-device model) writes it in sections. Every line carries a date and its source chat id. It is rebuilt incrementally in WorkManager over chats changed since the last run, once a day or after N new chats. It is about 1.5k tokens and can be viewed and edited on the Memories screen.
3. **Saved memories stay as they are.** These are the explicit "remember X" facts. They override the profile when the two conflict.
4. **Settings.** Two toggles, "Reference saved memories" and "Reference chat history", plus a per-provider opt-out. Without the opt-out, history from all chats is sent to whichever provider you are chatting with.
5. **Smaller budget for small models.** On-device or small-context models get a reduced budget.

### Phase 2: search across every chat

1. **Full-text index.** A Room `@Fts4` table over every message, with long messages split into chunks. The index is filled in once for existing chats, then kept current.
2. **Search on every turn.** It runs without the trigger-phrase gate, using a cheap rewrite of the question first. The top 3–5 excerpts are injected and shown as tappable "from past chat" sources.
3. **Model-requested search (optional).** The model can ask for a search with a `<<search:...>>` directive, the same in-text pattern that assistant actions use (memory #3945).

### Phase 3 (optional): meaning-based search

Add an on-device embedding model (gte-small at ~70 MB, or EmbeddingGemma at 300M parameters) as a download in On-device models. Its results are merged with the full-text results by reciprocal-rank fusion. This catches paraphrases that keyword search misses.

## Costs and risks

- **Tokens.** Each request carries roughly 3–5k extra tokens. Providers with prompt caching (OpenAI, Anthropic, Gemini) make that cheap.
- **Privacy.** Chat history is sent to whichever provider is in use, which needs a toggle and a per-provider opt-out.
- **Stale profile.** Dates and source ids on every fact let us drop facts from deleted chats and age out old ones.
- **Database.** Phase 2 needs a Room migration (DB version 22 → 23, memory #1042).
