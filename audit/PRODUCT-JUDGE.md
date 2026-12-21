# Blind product judge — defect list (delivered 2026-12-21)

Judged cold from source + the two phone screenshots. 30 items, ranked by damage.

1. Home vs Survival contradict on engine state. One shared state function, re-evaluated on resume of both. (Partially cured in 1.5.2 for Home; unify the function.)
2. No first-run experience: Home drops a new user into a library with a dead engine and no steps. Setup sequence on Home (accessibility step, battery step), disappears when both pass, plus a test field with a seed shortcut.
3. Assistant doors are silent dead taps when the engine is off (Home row, QS tile, notification action all broadcast to a dead service). Check state first; if off, open Survival instead.
4. Seed `sig` ships the developer's real name and job title ("Oscar Velasquez / Substance Abuse Counselor") as a sample. Neutral placeholder + mark seeds as examples.
5. Editors save shortcuts that can never fire: engine matches only letters, digits, underscore; editors reject only whitespace. Validate against the engine's character set in both editors.
6. Variables card stays visible in List mode and inserts into the hidden phrase field; save() stores the invisible text. Hide the card in List mode or retarget chips.
7. ProcessTextActivity mishandles actions (labelled "List of 0 phrases", tap replaces with empty screen), read-only mode closes silently, list drill-down has no back, truncation take(90) with no ellipsis.
8. Settings "Where Lemma works" line rendered once in onCreate, stale after AppFilter changes. Render in onResume.
9. Four settings contradict/overlap silently: instant vs trigger precedence unstated; undo chip ignores previewEnabled; "Overlay position" also moves the Assistant; "Opacity" fades all panels. Explanatory lines + honest labels ("Panels: position and opacity"), undo chip obeys preview switch or gets its own.
10. Assistant silently archives the clipboard on EVERY open (incl. passwords/OTPs); saved copies can never be deleted. Save only on the explicit row tap; long-press delete on copies + "Clear saved copies".
11. Assistant empty state lies: search with no matches renders "No phrases yet. Create them in the Lemma app." Branch on query.
12. Import/export data loss: CSV export skips lists/actions silently; CSV import over an action's shortcut overwrites its steps while kind stays action; import failure toast shows raw e.message. State exclusions, skip kind conflicts with a count, fixed error sentence. (Folds into the import cure already ordered.)
13. Per-phrase overrides never show the followed global value ("Follow global (on/off)"), cannot re-collapse after opening, and use different labels/order than Settings. Live global value in the label, refresh summary after every pick, Settings labels verbatim in Settings order.
14. Home empty state confuses empty library with empty search: both render bare "No phrases found." Two states with actions (New phrase / Clear search).
15. Internal vocabulary is the public language: "Survival", "engine", "Signs of life", "The honest limits", "Last watchdog check", "Learned: ... pastes first", notification "Lemma is on guard / Your shortcuts are being watched for" (ungrammatical). Rename to user language. NOTE for adjudication: Survival/engine are Oscar's own fleet words (Tactus doctrine); decide with that in hand.
16. Survival Battery card: green/unrestricted still shows the loud filled-gold button. Demote to a text row when unrestricted.
17. Repair alert posted on IMPORTANCE_LOW channel; POST_NOTIFICATIONS never requested, so on Android 13+ alerts can be silently suppressed with no screen saying so. Request permission in first-run; own default-importance channel for the off alert.
18. QS tile has no state/subtitle and dead-taps when off. Set state on onStartListening from shared state; subtitle "On" / "Off — tap to repair".
19. "Kind" is database vocabulary; screen title says "Edit phrase" while editing a list; card headed "The phrase" for a list. Label "Type", title "Edit list", card "The list".
20. "Switch to an action instead" discards typed work silently; present even when editing an existing list. Confirm when dirty; remove row when editing an existing record.
21. Action steps cannot be edited (delete + re-add only); ↑/↓/✕ unlabelled; end arrows dead. Tap step reopens its dialog pre-filled; dim impossible arrows; accessible labels.
22. Editor feedback inconsistent: PhraseEdit errors are transient toasts, ActionEdit save is silent. Inline errors under fields + focus in both; identical saved confirmation.
23. Home search hint promises notes/phrases but search matches only the phrases table: list items unsearchable, actions searched by internal encoding. Search displayed text (list items, step labels) or narrow the hint.
24. AppFilter unusable at scale: no search, no icons, duplicate names indistinguishable, mode label is a double-negative sentence, recreate() loses scroll, whitelist with zero apps = silent total shutdown with no warning. Search + icons, short label + separate explanation line, no recreate, inline warning when whitelist is empty.
25. Floating panels sized in raw pixels (520/560 heights, 760/820 widths). Convert to dp, cap at screen width minus margins.
26. Panel microcopy: "N shortcuts" singular/plural, decorative ⌕ glyph, list preview trailing "…" that promises content, Assistant truncation at 50 chars with no ellipsis. Fix all.
27. Delete from Home is an undiscoverable long-press, duplicated by the editor's Danger card. One visible path; name the gesture if it stays.
28. Half the app untranslated: only 6 strings in resources (with es); all screens hardcoded English. Move strings to resources + translate, or commit to English-only. NOTE: big item; adjudicate scope.
29. No About/version/identity anywhere; the privacy claim (no Internet permission) is only in the README. Final Settings card with name, version from package, one-line privacy claim.
30. Manifest declares SYSTEM_ALERT_WINDOW but no code uses draw-over-apps. Remove the permission.
