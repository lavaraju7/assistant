# Device check: dictation (SPEC CC12, decision 107)

Dictation is not live. It records, then Whisper transcribes after you tap stop. A dictation stops itself at two minutes. This check covers what unit tests cannot: a real voice, a real microphone, real models and the real wait.

**Needs:** a release build, the speech models (Whisper and VAD) and the chat model installed, and someone to speak. Do it once on the tablet in landscape and once on a phone in portrait. Write the results under "Device runs" in PROGRESS.md: the date, the device, and pass/fail for each row with a note.

## 1. Microphone placement (all 13 fields)

For each field: is the mic visible without scrolling the field sideways? Does it stay clear of the clear (×) icon and the keyboard? Is it reachable with one thumb? Does TalkBack read "Speak instead of typing"?

| Screen | Field (owner id) |
|---|---|
| Onboarding | Name (`onboarding_name`), Goals (`onboarding_goals`) |
| Setup | Test your microphone card |
| Settings | Name (`settings_name`), Goals (`settings_goals`), Add filler dialog (`settings_filler`) |
| Profile | Goals (`profile_goals`), New memory (`profile_memory_new`), Edit memory (`profile_memory_edit`) |
| Library | Search (`library_search`) |
| Story bank | Title (`story_title`), Notes (`story_notes`) |
| AI conversation | Message (`chat_message`) |

Pass: in every field the mic is visible, does not overlap anything, and has its spoken label.

## 2. Transcription delay

Dictate 10 s, 30 s, 60 s and 120 s (the 120 s one should stop itself). For each, time it from tapping stop to the words appearing.

Pass: "Writing…" and the spinner show the whole time. The 120 s dictation stops by itself and is transcribed. Record the four times. Over 1.5 times the recording length is a known issue, not a failure, but write it down.

## 3. Names and technical terms

In the Story notes field, say each sentence once:

1. "My manager Srinivas Reddy moved the release to Thursday."
2. "We use Kotlin, Jetpack Compose and SQLCipher for the database."
3. "I met Priya at the Gachibowli office in Hyderabad."
4. "The API returns a JSON payload over HTTPS."

Count the names and terms that come back right (Srinivas Reddy, Kotlin, Jetpack Compose, SQLCipher, Priya, Gachibowli, Hyderabad, API, JSON, HTTPS), out of 10. Then fix one wrong word with the keyboard.

Pass: the text is editable after insertion and the cursor works. Record the count; misheard names are known and expected.

## 4. Permission denied

1. In Android settings, remove the app's microphone permission.
2. Tap a mic and choose "Don't allow". The dialog explains why the permission is needed and offers Settings.
3. Tap the mic again (Android will not ask a second time). The same dialog appears, and Settings opens the app's page.
4. Grant the permission there, return, and tap the mic: dictation starts.

Pass: the app never crashes and never records without permission, and each step shows the dialog described.

## 5. Switching between Whisper and the chat model

1. In AI conversation, dictate a message and send it. The reply must come. The chat model reloads after Whisper, so note how long the first reply takes.
2. Dictate a second message straight after the reply.
3. Send a typed message.

Pass: all three replies arrive, and nothing hangs or shows "model not loaded". Record the extra wait on the first reply.

## 6. During a Speaking practice recording

1. Start a Speaking practice recording and let it run.
2. Leave the screen while it keeps recording in the background, open Story bank, and tap the Notes mic.
3. Expected: "The microphone is in use by another recording. Finish that first." Dismiss it.
4. Tap the mic again, then leave the screen at once.
5. Go back to Practice and stop the recording.

Pass: the practice recording is still running at step 5, and it is analysed with its full length. A unit test covers the bug where tapping a field's mic could end the practice recording (`DictationControllerTest`, 2026-12-19). This step checks it on a real recorder.

## Also check

- Airplane mode: dictation works with no network.
- After any dictation, the app's `cache/dictation` folder is empty (`adb shell run-as <package> ls cache/dictation` on a debug build).
