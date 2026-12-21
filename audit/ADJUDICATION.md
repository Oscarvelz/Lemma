# Adjudication of the three blind lists + import cure + image shortcuts — Lemma 1.6.0

Commander decisions, 2026-12-21. The build follows this file.

## Adopted whole
- Engineering 1-18 (all). The liveness truth becomes process-local
  (EngineState): if the process died, the flag died with it. Watchdog
  verifies connection, not just the Settings switch. Tap-time actions
  re-read and re-validate the field (package + text) before writing.
  pasteReplace returns its verification. Panels expire and die on
  window change. Selection coerced at event entry. Phrase book cached
  in memory, invalidated by a DB version counter; markUsed off the
  main thread. Db.save never writes use_count/last_used on update;
  save+items transactional. Receiver registration guarded; handler
  callbacks cancelled on destroy. Overlay failures and restart
  failures recorded and shown in Survival. CompanionService.start
  catches and records.
- Product 1, 3, 5-14, 16-27, 29, 30 and Form 1-6, 8-14, 16, 17,
  19, 20 (with the adaptations below).
- Import cure as ordered (content recognition, Texpand protobuf,
  CSV sanity gate, plain report, Remove-all in Settings).
- Image shortcuts (kind 3) as ordered by Oscar: editor with preview,
  private storage, clipboard-paste expansion with grant, Assistant
  thumbnails, Texpand image import, backup format 3 with base64.

## Adapted
- Product 2 (first run): a "Set up Lemma" card on Home with the two
  steps (accessibility, battery) shown only while they fail, each
  with its door, plus one line telling the user to try `gm`. The
  header already carries live state; the card disappears when both
  pass. No separate wizard.
- Product 15 / Form 19 (vocabulary): the notification copy is fixed
  ("Lemma is on" / "Type a shortcut and it expands."), "Last watchdog
  check" becomes "Last automatic check", the paste-learning line is
  rewritten plain. KEPT: "Survival" and "engine" — they are Oscar's
  own fleet words since Tactus, he uses them himself, and renaming
  his vocabulary against his usage is not a cure. "The honest limits"
  stays; it is plain speech.
- Product 4 (sig seed): the seed becomes a neutral placeholder
  ("Your Name\nYour role") with an example note. Oscar's existing
  install keeps his real signature untouched (seeds run only at DB
  creation); fresh installs stop shipping a stranger's name.
- Form 5: Survival figures stay label/value rows (the house pattern
  for figures); failure and paste-first entries become row-cards.
- Form 7: Library splits into two territories (Create / Doors and
  data). Home's header card stays as it is (brand + live state in one
  card is the settled 1.5 composition Oscar approved); other screens
  keep title + subtitle.
- Form 13 (type ladder): the drifts at the call sites being touched
  anyway are normalized (row labels 15, captions 12, assistant rows
  15). No separate sweep of untouched literals.
- Form 18 (medallion): a drawn vector keycap mark (gold stroke,
  transparent ground) replaces the pasted launcher foreground.
- Product 9: undo chip obeys the preview switch; Overlay card
  renamed "Panels" and says it moves/fades every panel; one line in
  Expansion explains instant vs trigger.

## Deferred, with the reason stated to Oscar
- Product 28 (full string-resource extraction + Spanish): one user,
  English is his working language in this app, and the extraction is
  a full second pass over every string in the app. Not in 1.6.0.
  The six system strings keep their Spanish versions.

## Rejected
- Nothing else. Every other item is built.
