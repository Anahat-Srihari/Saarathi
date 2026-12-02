# Test results — 2026-11-12 (Phase 1 build)

## Build

| Target | Result | Output |
|---|---|---|
| `assembleDebug` (arm64-v8a + x86_64, unstripped) | success | `android/app/build/outputs/apk/debug/app-debug.apk` (176 MB) |
| `assembleRelease` (minified, debug-signed) | success | `android/app/build/outputs/apk/release/app-release.apk` (95 MB), copy in `dist/` |
| Native llama.cpp b12319 via NDK 27.2 | compiled for both ABIs | `libsaarathi_llama.so` |
| Merged manifest permissions | `POST_NOTIFICATIONS` (`RECORD_AUDIO` removed in 0.3.4), WorkManager's `WAKE_LOCK`/`RECEIVE_BOOT_COMPLETED`/`FOREGROUND_SERVICE` | **no `INTERNET`, no `ACCESS_NETWORK_STATE`** (checked with `aapt dump permissions`) |

## JVM unit tests (`testDebugUnitTest`)

`com.saarathi.app.rag.QueryAnalyzerTest`: 7 tests, 0 failures (0.2 s).

| Test | Checks |
|---|---|
| emotionalMessageIsSupportWithThemes | "working very hard but nothing is going right… giving up" → SUPPORT with failure/depression/work themes |
| hinglishFearIsDetected | "mujhe bahut dar lagta hai exam ka" → SUPPORT, fear |
| greetingIsCasual | "Hare Krishna!", "hi" → CASUAL (fixed: greeting outranks the scripture-question trigger) |
| explicitVerseReferenceIsScripture | "chapter 2 verse 47", "gita 18.66" → SCRIPTURE with the parsed refs |
| characterQuestionIsScripture | "Why did Karna fight for Duryodhana?" → SCRIPTURE, both names found |
| crisisIsFlagged | English and Hinglish crisis phrases → CRISIS |
| shortFollowUpInheritsThemes | "but what if I fail?" after a work/fear message keeps the thread's themes |

## Scripture compiler checks

| Check | Result |
|---|---|
| Verses parsed from the Slokas PDF | 657 records = 700 verses, 18 chapters, counts per chapter match the standard edition |
| Devanagari generation | spot-checked 2.47, 1.21-22, 18.66, 2.29 against printed shlokas; sandhi joins and avagraha correct |
| Besant translation | 692/700 verses (missing 3.42, 6.23, 8.20, 9.14, 10.31, 11.8, 17.19, 18.14, 18.32 due to Wikisource footnote layout) |
| Edition page map (Macmillan scan) | 675/700 verses located; 19 translations empty; 25 verse headings not found |
| Mahabharata | 9,554 passages, 18 books, speakers attributed (Vaisampayana 2.3k, Bhishma 2.1k, Sanjaya 1.2k, Krishna 137 after alias merge) |
| Database queries | FTS on "fear/afraid" and on "karna duryodhana" return rows; 2.47 card has Sanskrit, IAST, translation, pages 6 (Slokas) and 161 (edition) |

## Phone run — 2026-11-13, Moto G82 5G (Snapdragon 695: 2×A78 + 6×A55, 8 GB RAM, Android 17 / API 37)

Driven over adb with `tools/phone_test.ps1`; debug build with optimized native code.

| Step | Result |
|---|---|
| Install, onboarding, Setup | ok; scripture database self-installed (657 verse rows, 9,554 passages) |
| Gemma 3 4B Q4_K_M load | ok in 5 s, 2.9 GB RSS, but generation several times too slow for this chip (dropped) |
| Gemma 3 1B Q4_K_M load | 2 s; warm-up of the 514-token system prompt runs in the background |
| Turn 1 "I am afraid of changing my job" | SUPPORT, themes work/change/fear, prompt 725 tokens (507 reused), first word 8.5 s, 21 s total |
| Turn 2 "But what if I fail?" | context kept (themes doubt/failure/work/change), prompt 1014 (852 reused), first word 6.7 s, related-teaching card 6.38 |
| Turn 3 "What does Gita 2.47 mean?" | SCRIPTURE, 2.47 retrieved first; model explained it without writing the reference, so the explicit-reference card rule was added |
| Turn 4 "Hare Krishna!" | CASUAL, no verse, prompt 1924 (1911 reused), first word 0.66 s |
| Memory after 4 turns | 1.7 GB RSS, 0.3 MB swapped |
| Retest "What does Gita 2.47 mean?" after the fixes | verified 2.47 card attached (cites=1), prompt 581 tokens (507 reused), first word 2.7 s, 20 s total |

Bugs found and fixed during the run: empty native batch (`n_tokens` never set); weights repacked into anonymous memory
and swapped to zram on an 8 GB phone (now mmap-only for models over 1.5 GB); full-size SWA KV cache (now
window-sized); four threads landing on efficiency cores (now performance-core count); the debug variant compiled ggml
at -O0 (now Release for all variants); model loads queued behind the warm-up (now interrupt it); "giving up" matched
the charity theme.

## Phase 2 run — 2026-11-13, same phone (`tools/phone_test_phase2.ps1`)

| Check | Result |
|---|---|
| JVM unit tests | 11 tests, 0 failures (`QueryAnalyzerTest` 7, `RetrievalScoringTest` 4 incl. tokenizer conventions) |
| Compile-time embeddings | 652 verses embedded with quantized MiniLM; sanity: fear-vs-fear-verse 0.65, fear-vs-banyan -0.02 |
| Embedding model on the phone | ready in 328 ms after the LLM warm-up |
| "Everyone keeps comparing me to my cousin and it makes me feel small" | SUPPORT, theme jealousy; retrieved 12.13-14, 4.22, 18.27 (all about envy and equanimity); related-teaching card 12.13-14; first word 7.1 s |
| Reader search "anger" | 15 verses (2.56, 2.62 first) and 20 Mahabharata passages with speaker and section; bookmarks work |
| Daily Wisdom screen (menu → Today's verse) | 13 Nov 2026 → Gita 6.32 with reflection and discuss button |
| Test notification | posted on channel `daily_wisdom` with a content intent back into the app (seen in `dumpsys notification`) |

## Phase 3 run — 2026-11-13, same phone (`tools/phone_test_phase3.ps1`, build 0.3.0-phase3)

| Check | Result |
|---|---|
| Build | `assembleDebug` 222 MB, `assembleRelease` 156 MB (debug-signed), copies in `dist/`; merged manifest still has no `INTERNET` / `ACCESS_NETWORK_STATE` (`aapt dump permissions`) |
| JVM unit tests | 23 tests, 0 failures: `QueryAnalyzerTest` 7, `RetrievalScoringTest` 4, `KarmaStepsTest` 6, `DecisionCompassTest` 3, `GitaJourneyTest` 3 |
| Database migration 1 → 2 | Installed over the Phase 2 build with existing conversations; app started normally, old conversations intact, migration SQL identical to Room's exported `2.json` |
| Journal: create "Job offer" with body and tags, Reflect with Krishna | Chat opened with chip `JOURNAL · Job offer` (163 characters read) and the reflect prompt pre-filled; reply after 43 s (prompt 727 tokens, 507 reused) addressed the entry's content (Pune, startup, father); entry then shows "reflected with Krishna" and "Open the conversation about this entry" |
| Karma Steps: "give me three small steps … as a numbered list" | Reply contained a 3-item numbered list (18 s, prompt 701); "Save as Karma Steps (3)" shown under the bubble, became "Saved as Karma Steps"; new chat shows the Karma Steps card "0 of 3 done today" with checkboxes; ticking one gave "1 of 3 done today"; Karma Steps screen listed Open · 2 / Done · 1 with "Open the conversation" |
| Decision Compass: seven answers about a startup offer vs a bank job | Each step rendered with its question; "Begin with Krishna" created an Arjuna Mode conversation and sent the composed message automatically (prompt 952 tokens, first word 15.7 s, 43 s total); the reply asked what specifically excites the user about each option instead of giving a verdict |
| Gita journey | Overview "0 of 657 verses read · 0 of 18 chapters complete" with one reflection prompt per chapter; scrolling part of chapter 1 gave "14 of 39 verses read"; the reader's end card shows the chapter 1 prompt ("Arjuna's bow slipped from his hand…"), "Mark chapter as read" made it "Complete · 39 verses" and "1 of 18 chapters complete"; "Write in journal" opened the editor pre-filled with "Chapter 1 · Arjuna's Despair" and the prompt |
| Memory after the run | 1.5 GB RSS with the 1B model loaded |

Fixed during the run: Karma Steps from one reply were listed in reverse order; the orchestrator overwrote the
"Compass: …" conversation title with the first message. A second, fully scripted pass after a cold restart
(startup primed the 514-token system prompt in 16.7 s) reproduced every result above with the fixes in place:
journal reply in 13 s with the tags `#work #family` shown, a second 3-step list saved ("2 of 6 done today"),
and the Compass conversation listed in history as "Compass: Whether to take the startup offer in Pun…".

## 0.3.1 "In simple words" run — 2026-11-24, same phone (`tools/phone_test_simple.ps1`)

| Check | Result |
|---|---|
| Plain meanings | 657/657 records, average Flesch reading ease 74, no archaic words, no copied As It Is phrasing (`validate_simple.py`) |
| 1922 translation alignment | re-cut chapter 1, 4.29-31, 6.20-24; fixed 17.19-20 and 18.14-15; 7 missing verses recovered; `align_besant.py` leaves only reviewed false positives |
| JVM unit tests | 23 tests, 0 failures |
| Daily Wisdom screen | 24 Nov → Gita 17.15, opens collapsed with "In simple words" first, Sanskrit below, exact translation behind a tap |
| Chat "I keep worrying about the results of my exams" | SUPPORT, first word 6.4 s; related-teaching card 2.47 shows the plain meaning first |
| Scripture DB upgrade on an existing install | version 3 copied over version 2 without losing conversations |

## 0.3.2 plain replies — 2026-11-24, same phone

Krishna's instructions gained a plain-words rule (everyday words, short sentences, no poetic imagery, at most one simple
comparison), the same rule is repeated at the end of every user turn, and the reply temperature dropped from 0.7 to 0.55.
Reading ease is the Flesch score of the whole reply (higher is easier).

| Message | 0.3.1 reply | 0.3.2 reply |
|---|---|---|
| "I keep worrying about the results of my exams" | 76, "worry is a restless river… the swirling waters of your worries" | 89, plain; one comparison (a sandcastle); asks what is hardest |
| "I feel lost and I do not know what to do with my life" | 82 (first rule only), flame + river + shadows | 87, plain; one comparison (sun behind clouds); asks what used to bring joy |
| "I am very angry with my brother" | 81 (first rule only), wildfire + storm, and it copied the rule's quoted example about exams | 92, short; still says "a storm brewing" and opens "My dear brother" |

Lesson: a 1B model copies quoted examples from its instructions word for word, so the rule now has none.
First word stays at 7-9 s.

## Testing pass — 2026-11-24 to 2026-12-01, same phone (0.3.3 → 0.3.4)

Items that had never been tried on the phone. Driven over adb with `tools/test_airplane.ps1`, `test_attach.ps1`,
`test_daily_schedule.ps1`, `test_model_import.ps1` and `phone_lib.ps1`.

| Check | Result |
|---|---|
| Airplane mode | pass: every radio off, no network reachable; cold start, model ready, reply in 17 s |
| Edition pack import (file picker) | pass after fixes: re-parsed scan now gives 648 records / 630 imported (was 610); merged verses split (1.23/1.24, 10.7/10.8, 11.36/11.37), 7.1-7.3 moved out of chapter 6, running chapter titles stripped, ~2,000 garbled names repaired (`parse_gita_edition.py`, `work/ocr_name_repairs.json`). Earlier import survives a scripture DB upgrade |
| Verse card with the edition | pass: As It Is translation + page, Besant as second translation, purport labelled as commentary |
| Link PDFs + open page from a card | pass after fixes: "Open page N" is now one tappable control; it no longer falls back to a Slokas-PDF page number inside the full book; page 819 = chapter 17 TEXT 15, Next works; a deleted PDF now shows "This PDF can't be opened … link it again" instead of an endless spinner |
| Chat screenshot OCR | pass after fixes: no duplicated lines (Devanagari reader used only for real Hindi), chat written as "Them:"/"You:" lines. The 1B model still misreads who is upset |
| Photo with no text | pass after fix: the reply is prefilled with "I cannot see pictures…" (the model had invented "a young man" and "a landscape") |
| PDF attachments | removed by the owner's decision; PdfBox dropped (debug APK −13 MB) |
| Karma Steps / reply text | single-asterisk italics stripped ("*observe*" → "observe"); unit-tested |
| Daily Wisdom schedule | bug found and fixed: the 24-hour periodic job drifted (queued 16 h 34 min ahead for an 08:00 setting). Now one job for the next 08:00, which queues the following day after running. Verified: queued +8 h 10 min; forced run posted "Bhagavad Gita 18.33" with the plain meaning and queued the next for 08:00. Slider now schedules the hour it was released at |
| Model import (file picker) | pass: 0.8 GB GGUF copied in 12 s, loaded ("Ready: gemma3 1B") |
| Unit tests | 27 tests, 0 failures |

Found on the phone: Avast Mobile Security flagged the sideloaded, debug-signed app as "suspicious". The unused
`RECORD_AUDIO` permission was removed; a real release signing key is still needed.

## 0.3.5 built-in books — 2026-12-02, same phone (`tools/test_bundled.ps1`)

| Check | Result |
|---|---|
| APK contents | `assets/bundled/` holds the Macmillan scan (177 MB, stored), Slokas PDF, Mahabharata PDF (stored) and the edition pack; release APK 338 MB, debug 398 MB |
| Edition pack on launch | imported automatically (stamp `8:1598304` written); nothing linked or imported by hand |
| Setup | shows "Bhagavad-gītā As It Is PDF / Gita Slokas PDF / Mahabharata PDF: built in"; link and import buttons hidden |
| Gita 2.47 → Open page | pass: page 161 of 1034 shows TEXT 47 with its translation. First open 15 s (one-time copy), then instant |
| Karna search → Mahabharata passage → Open page | pass: page 5 of 2328, the Adi Parva passage naming "the book called Karna" |
| Shareable build (`-Psaarathi.bundleSources=false`) | compiles; `BUNDLED_SOURCES = false` |
| Unit tests | pass |

The two PDF copies pushed to `/sdcard/Documents/Saarathi/` for testing were deleted.

## 0.3.6 backup and restore — 2026-12-02, same phone (`tools/test_backup.ps1` + manual steps)

| Check | Result |
|---|---|
| Unit tests (`BackupCryptoTest`, 9 tests) | pass |
| Back up now → save to Downloads/Saarathi | pass: 28.5 kB file, read back and checked; "Backup saved and checked: 42 conversations, 2 journal entries" |
| Restore with a wrong password | refused: "Wrong password, or the file is damaged. Nothing was changed." |
| Restore with the right password | summary shown (42 conversations, 100 messages, 2 journal entries); after "Restore and restart" the app came back with identical counts (42 / 100 / 2 journal / 6 Karma Steps / 39 verse reads), no errors in logcat |
| Unused 4B model removed from the phone | 2.5 GB freed (copy stays in `models/` on the PC) |

Switch to the owner's signing key (same day): fresh backup checked, old debug-signed app uninstalled, key-signed
release installed, model re-imported through the picker (12 s), backup restored (42 conversations / 100 messages /
2 journal entries), app restarted with the data.

**Bug found and fixed: the minified release build crashed as soon as the model loaded** (all earlier phone tests used
the debug build). R8 renamed `TokenCallback.onToken/onPromptProgress`, which `llama_jni.cpp` looks up by name, and
ONNX Runtime's Java classes, which its native code looks up by name. `proguard-rules.pro` now keeps both; the release
build was verified on the phone with a full chat reply and verse card. Release APKs of 0.3.4 and 0.3.5 in `dist/`
have this bug; use 0.3.6.

Not done: shrinking the Macmillan PDF. Its text is ClearScan vector fonts (59 MB) and only the 99 colour plates can
shrink (58 → 35 MB), and the re-saved file came out larger; not worth it.

## Not yet tested

The 4B model on a flagship, journal search with many entries, a Karma Steps list spanning several days, a Daily
Wisdom notification arriving at 08:00 by itself (the queued job was verified, not the wait), and the rest of the
manual checklist in `TESTING.md`.
