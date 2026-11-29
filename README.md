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
