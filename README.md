# Lemma

Our own text-expansion app. Type a shortcut anywhere, get the whole phrase.

- Native Kotlin, single module, local database only.
- No Internet permission, no ads, no trackers, no account, no premium.
- Persistence first: companion foreground service, 15-minute watchdog,
  boot receiver, restart on swipe-away, and a Survival screen with live
  status and one-tap repairs.
- Two replacement roads: accessibility set-text, verified; if it does not
  land, clipboard paste with the user's clipboard restored afterwards.

Package: `com.oscarvelz.lemma`. Built by GitHub Actions; the fixed signing
key lives in `app/debug.p12` so every version updates the previous one.
