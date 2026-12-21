# Lemma

Our own text-expansion app. Type a shortcut anywhere, get the whole phrase.

- Native Kotlin, single module, local database only.
- No Internet permission, no ads, no trackers, no account, no premium.
- Persistence first: companion foreground service, 15-minute watchdog,
  boot receiver, restart on swipe-away, and a Survival screen with live
  status and one-tap repairs.
- Two replacement roads: accessibility set-text, verified; if it does not
  land, clipboard paste with the user's clipboard restored afterwards.
- 1.1: pinned and most-used phrases lead the lists, smarter near-shortcut
  suggestions, custom date/time formats such as `{date:MM/dd/yyyy}`,
  overlay opacity and position, a clipboard row in the assistant, backup
  format 2 (per-phrase settings survive), and a CSV reader that keeps
  quoted multi-line phrases whole.
- 1.2: password fields are ignored unless the user opts in; the engine
  learns per app which replacement road works and pastes first there;
  the preview sits next to the field being typed in; the app filter
  lists launchable apps, so the view-all-packages permission is gone;
  clipboard copies are saved at honest moments (on request, or when the
  assistant opens) instead of a promised background history.
- 1.4: Actions, the third kind of shortcut (the one the original sold as
  Premium and then took away when it stopped recognising a paid licence).
  An action runs a sequence of steps over the field being typed in:
  cursor to start/end; select all / before / after the cursor / the last
  or next N words; copy, cut and paste over the same territories and the
  selection; delete over the same territories; transform the field
  (uppercase, lowercase, title case, clean spaces, bullet or numbered
  list); insert text (variables work); share or email the field. Actions
  run from their shortcut with a trigger or a tap on the preview, and
  from the assistant. Backspace right after undoes the whole action.
  Two examples are seeded on first run: `sel3` selects the last three
  words, `cp3` copies them. Free, like everything in Lemma.
- 1.3: the wrap law applied to every surface. Bordered territory cards,
  every row its own sunken card, nothing loose: the home header carries
  the icon and the promise as one piece, status reads as label and value
  rows with a state dot, the search lives inside its card, variables are
  a compact chip grid, settings group by territory with gold section
  labels, filled gold for the main action, gold tint for secondary ones,
  red only as a tint on delete, and the assistant and panels gained
  boxed search and hairline order. No function changed.

Package: `com.oscarvelz.lemma`. Built by GitHub Actions; the fixed signing
key lives in `app/debug.p12` so every version updates the previous one.
