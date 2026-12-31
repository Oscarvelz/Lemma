# Lemma

Our own text-expansion app. Type a shortcut anywhere, get the whole phrase.

- Native Kotlin, single module, local database only.
- No ads, no trackers, no account, no premium. The Internet
  permission serves one named purpose (1.9.40): the app checks
  its own repository for a newer version of itself and
  downloads it when the user asks; nothing the user writes
  ever leaves the phone.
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
- 1.9.41: el asistente se queda abierto. Abierto desde la propia
  app se cerraba en el mismo instante: su ventana lleva el
  nombre de Lemma, y el motor la tomaba por la app viniendo al
  frente. Ahora cada panel sabe sobre qué app se abrió y solo
  muere cuando esa app deja el frente; Atrás también lo cierra,
  y sin un campo donde escribir, la frase elegida se copia.
  Además: el azulejo ya no cierra Lemma en Android 14 con el
  motor apagado; los botones de la notificación abren su
  pantalla en Android 12 o posterior; el instalador de
  versiones nuevas llega a abrirse y su tarjeta se va una vez
  instalada; elegir de la lista de un comando reemplaza ese
  comando y no la palabra del cursor; las listas elegidas desde
  las sugerencias sí insertan; exportar dice la verdad cuando
  no pudo guardar; y girar el teléfono no borra lo que estabas
  escribiendo en un editor.
- 1.9.40: Lemma te avisa en su pantalla principal cuando sale
  una versión nueva, con el botón para descargarla e
  instalarla ahí mismo. Internet se usa solo para eso; nada
  de lo que escribes sale del teléfono.
- 1.9.39: Lemma ahora está en español: cada pantalla, botón y
  aviso se lee en español. Y las mayúsculas con sentido ya no
  reformatean tu frase: si el teclado le pone mayúscula a tu
  atajo, solo sube la primera letra y el resto sale tal como
  lo guardaste.
- 1.9.38: the dialogs take their focus and their keyboard by
  name (Oscar's report, 2026-12-24, over his photo of the New
  list editor: choosing in the Type box gave him a battle, and
  naming a category from the Category box's header door gave
  him a battle with the phone's keyboard). Two named defects
  in the house dialog shell: an input dialog never asked its
  window for the keyboard and never gave its field the focus,
  so the IME rose late or not at all; and a dialog opening
  while another closed, or over a raised keyboard, could come
  up without the window focus its rows expect. Now every
  dialog window clears any not-focusable flag and takes its
  focus on show, and the input dialog sets
  SOFT_INPUT_STATE_ALWAYS_VISIBLE, focuses its field, and
  shows the IME to the field in so many words.
- 1.9.37: the panels judge the field by its bottom edge
  (Oscar's photo, 2026-12-22: in the Muse app the suggestion
  chip landed mid-screen, on the conversation, right at the
  composer's edge, while other apps placed it normally). The
  placement rule asked the field's centre whether the field
  rides high; this app's composer sits at the screen's foot
  but its node reports a tall area whose centre reads "high",
  so the chip took the centre. The rule now asks the bottom
  edge: a field rides high only when its whole body, down to
  its bottom, sits in the upper half of the screen. A tall
  report's bottom still tells the truth, because it reaches
  the screen's foot. Both freeParams and the Assistant's
  params carry the rule, so every floating window judges the
  same way.
- 1.9.36: the suggestions get their own territory (Oscar's
  correction, 2026-12-22, over the 1.9.35 photo: not a tag
  sharing each suggestion's row). The floating list is now
  built in two parts: the record whose shortcut is the very
  word typed stands alone at the top, with its doors; below
  it, the guesses live under their own header, "Suggestions"
  in gold, with the premium line under the header (the accent
  at 45% at its centre, fading at the ends, the same stops as
  Ui.premiumDivider). With no command in the list, the header
  heads the panel itself. The per-row tag of 1.9.35 is gone,
  and the list is built by its own hand now (record rows,
  picks and holds unchanged in behaviour), so the editor and
  the delete confirmation return to the same two territories.
- 1.9.35: a suggestion says it is one (Oscar's order, 2026-12-22,
  over his photo of the window: he typed "Ho", the exact command
  and a subsequence guess at "Shortcut" wore the same face, and
  "Shortcut → Phrase" read as a header, not as an offer). The
  suggestion list now knows the word that was typed: the record
  whose shortcut is that very word is the command itself and
  wears no tag; every other row carries a quiet muted
  "Suggestion" tag at its right, before its doors, so a guess
  never wears the command's face. The tag travels through the
  window's editor and the delete confirmation and back, so the
  list a door returns to is labelled the same as the one left.
- 1.9.34: the shortest command is the user's choice (Oscar's
  decision, 2026-12-22, carrying 1.9.33). Settings, in the
  Expansion card, gains "Shortest command: 1 character / 2
  characters", and it ships set to 2, as he settled it. The
  length stands at the one gate every typing road passes
  (findShortcut): below it a word is not a command while
  typing, so it neither appears nor expands; the standing
  one-letter commands sleep in the book, unharmed, and wake
  if the choice returns to 1. Creation honours it in every
  editor, the app's three and the floating window's, with the
  reason named. The suggestion chip keeps its own floor of
  two letters and two matches, untouched.
- 1.9.33: the floating window keeps its own house (Oscar's
  order, from a photo of the Suggestions panel standing over
  his chat). Every row of the suggestion list, the family list
  included, now carries two doors at its right: a pencil and a
  trash can. The trash stands behind a confirmation window of
  its own, as he required: Cancel returns to the list
  untouched, Delete removes the record and the list reopens
  without it. The pencil opens the record's editor inside the
  window itself: shortcut and text, a list's items or an
  action's steps, one per line, validated like the app's own
  editors (the shortcut rule, no clash with a standing record,
  no empty phrase), saved to the book in place, and the list
  reopens showing the change. The window takes focus for the
  editing, as the assistant's does, and typing keeps it alive.
  An image record renames its shortcut here; its picture still
  changes in the app. Category and the per-phrase overrides
  stay with the full editor, which a hold on the same row
  still opens.
- 1.9.32: three orders from Oscar's morning photos (carrying
  1.9.31). (1) The looping swipe between the shelves is gone:
  it shipped in 1.9.30 and he removed it the same morning, "I
  don't need it"; the tabs alone travel now, and a tap keeps
  its short settle-in. (2) A premium divider closes the filter
  and opens the list inside the library card: the accent at
  45% through its middle, fading at both ends (wrap law rule
  16, Ui.premiumDivider). (3) The filter row's ground quieted
  to the common row color: its solid accent tint stood out too
  much; the design stayed whole, the gold tag, border and
  chevron included, only the ground changed.
- 1.9.31: the Settings explanations breathe. Oscar's photos
  showed them still glued to the piece below: they were plain
  text with no margin of their own, and a row card brings no top
  margin, so the air between an explanation and what it explains
  was zero (wrap law rule 13, class 23). Explanations are now
  one helper, Ui.explain, which carries 10dp of air beneath it
  toward the piece it explains; every Settings explanation goes
  through it (Appearance, Expansion, Preview, Panels, Safety,
  Danger, About), and the Where Lemma works line, the same glue
  in another size, carries the same air above its door.
- 1.9.30: travel between the shelves (carrying 1.9.29, whose
  first build fell on an unqualified TextView in the new filter
  row). A fast sideways swipe moves to the next or previous
  shelf, and the shelves form a loop: past Clipboard comes
  Phrases again, and before Phrases, Clipboard. The detector
  only reports and never eats a touch, so scrolling, taps and
  holds keep their behaviour; swipes that start on the search
  field stay with the field. The change of shelf is no longer a
  hard cut: the creation door and the library card settle in
  from the side of travel with a short slide and fade, while
  the header stands still, and a system reduced-motion setting
  stills the travel entirely.
- 1.9.29: two form orders from Oscar's photos. (1) On Home the
  search stands first and the category selector below it, and
  the pair stops looking like twin flat slabs: the search keeps
  its sunken field with the lens now in the accent, and the
  filter row wears a solid accent tint with its border and a
  tag icon, the dress of a chosen state. (2) Settings, judged
  as a Faro window under the wrap law. The switches' tracks did
  not read: the off track was tinted the row's own sunken color
  and vanished, the on track was the faint 13% tint, so state
  hung on the knob's color alone; the tracks now carry the
  accent at half strength on, a visible grey off. The active
  theme row's translucent tint washed out over the pale Ivory
  card until the chosen theme was the plainest row of the
  three: its ground is now a solid blend, its border a real
  1dp, and a check at the right carries the state with the
  color. The swatch dots' rims were 1px wide and vanished at
  phone density; they are 1dp now. Two explanations that ran
  to three lines inside their cards (Panels, the Expansion
  closing note) were shortened to say the same in two.
- 1.9.28: the full set of missing steps Oscar approved, 18 new
  steps taking the catalogue from 34 to 52. Lines and sentences
  become units: cursor to the start or end of the line, select
  the line, select the sentence (a dot between digits is not a
  boundary), delete the line with one of its newlines so no
  empty line stands. The transforms learn the selection:
  UPPERCASE, lowercase, Title Case and Sentence case over the
  selected region only, plus Sentence case for the whole field;
  sentence case raises only each sentence's first letter, so
  names and acronyms (PSA, MSE) survive as written. Join lines
  turns the selection's single newlines into spaces and keeps
  paragraph breaks. A Wrap family wraps the selection, or the
  word at the cursor, in « », “ ”, ( ) or [ ]. Duplicate repeats
  the selection after itself or the line below itself, cursor
  following. Press Enter / Send and the word count are deferred
  effects: they fire only after the sequence's final text is
  verified in the field, because Enter pressed mid-sequence
  would send the old text; the count (words, characters, lines,
  of the selection or the field) arrives in a small panel.
- 1.9.27: the Doors box, judged as a Faro window (carrying
  1.9.26). Oscar's photo of the box in the light theme showed
  two wrap-law defects. (1) The doors glyph beside the title
  was a ghost: the dialog shell set the header icon untinted,
  and the stroke icons are drawn white for runtime tinting, so
  in Ivory there was nothing to see. The shell now tints the
  header glyph with the accent, always; the medallion is a
  monochrome gold mark, so the tint is faithful to it too.
  (2) Six loose text rows with nothing ordering them: rule 15
  says the icons order the pieces. Ui.choose learned per-row
  icons, and every door now carries its own: power for the
  switch, the medallion for the assistant, a heart for
  Survival, arrows for import and export, sliders for Settings.
- 1.9.26: the add door moves to the top, and the catalogue
  calms down (carrying 1.9.25's arrows and icons). (1) Oscar:
  adding a category must not wait at the bottom of the list.
  The Category box now carries a plus in its header, in the
  accent tint cell; tapping it opens the same New category
  prompt, and "New category..." no longer exists as a row.
  Ui.choose and the dialog shell learned the header door, so
  any box can have one. (2) The step catalogue's options were
  gold chips paired by label length, ragged and loud; they now
  unfold as uniform sunken rows, one step per row, the label
  in plain text and a gold plus at the right end.
- 1.9.25: arrows and icons, two orders from Oscar's editor
  screenshots. (1) Undo and redo, the classic curved arrows, in
  the phrase editor: a pair stands at the right of the Phrase
  text and List items headers. Each long field keeps its own
  history (a typing burst is one step; the loaded text is the
  floor, not a step), the arrows act on the field touched last,
  and an arrow with nothing to do sits dimmed in its sunken
  cell while a live one wears the accent tint. (2) The override
  rows no longer carry loose value text: an icon says the
  state. A globe when the row follows Settings, a check when
  on, an X when off; the colour carries whether the state it
  shows is on (accent) or off (muted). The words remain as the
  icon's spoken description.
- 1.9.24: the icon steps back, and the explanations learn
  brevity. (1) The 1.9.23 icon cure rides in this version: the
  adaptive foreground carries his medallion at 76% of the canvas
  on his own ground colour, measured radius 136.6 against the
  144 every circular mask guarantees, so the outline is no
  longer clipped. (2) Oscar, on the 1.9.22 screenshots: the two
  editor explanations were glued to what followed them, and
  both said in many words what fits in few; brevity is part of
  the wrap law and it was not being applied. Both texts are cut
  to about half (Variables: the chips' own lines already name
  what each token names, so the explanation no longer repeats
  the list; This phrase only: one sentence) and each now
  carries 10dp of air beneath it. (3) The Variables grid: a
  token never wraps now; long tokens step down in size instead
  of breaking mid-word and towering over their row, and the
  longest description is shortened to fit its line.
- 1.9.23: the medallion steps back inside the mask. Oscar's
  launcher photo showed the new icon's outline clipped at the
  sides: adaptive icons are zoomed and masked by the launcher,
  and art filling the canvas edge to edge loses its rim. The
  adaptive foreground now carries his image at 76% of the
  canvas, centred on his own ground colour; measured on the
  built file, the medallion's farthest gold lands at radius
  136.6 against the 144 every circular mask guarantees, so the
  whole outline stands inside. The legacy bitmaps keep his
  exact framing (they are never zoomed), and nothing else in
  the app changed.
- 1.9.22: his medallion becomes the icon, and two editor cards
  learn to say what they are. (1) The launcher icon is now the
  exact image Oscar sent (the header medallion: gold asterisk in
  a rounded square on near-black), used as it is: every density
  is a resize of that file and nothing else, the adaptive
  foreground fills its canvas with the same framing, and the
  adaptive background is the image's own ground colour sampled
  from its corner (#1B1A20). The keycap icon of 1.0 retires.
  (2) Ui.choose scrolls: long lists were stacked in the dialog
  with no scroll and no cap, so his fifteen categories clipped
  the last card in half and buried New category and Cancel;
  the list now scrolls inside a capped window and Cancel stays
  pinned below. (3) The phrase editor's Variables card says
  what the tokens do (replaced at expansion by what they name;
  the small line is today's example), its label shortens, and
  its chips share each row's height with the inter-chip margin
  carried once. (4) This phrase only explains itself (Settings
  governs every phrase; here one phrase can bend alone) and its
  summary counts what was changed instead of always claiming
  all follow.
- 1.9.21: edit anything you see, and the reading folds. (1) A long
  press on anything Lemma shows opens that record in the app, at
  its own editor: the preview card, every row of the family list,
  the chooser (which opens the list behind it) and every Assistant
  row. Oscar's words: a way to edit anything he sees, precisely.
  (2) Signs of life stays, on his conditions: it explains itself
  in one line ("What the engine last saw... the fault can be read
  here instead of guessed"), it stands folded behind a Show the
  reading row, and the choice is remembered. The reading earned
  its place cornering Beeper and the preview; it is a diagnostic,
  not a dashboard, and it no longer lengthens the screen.
- 1.9.20: at last, and then three orders on the standing card.
  Oscar's verdict on 1.9.19 was "At last!", with photos of the
  preview standing over the Muse field and the expansion
  inserted. His fixes: (1) The card leaves the field's territory
  for good: it sits at the top of the screen when the field
  rides low, and at the centre when the field rides high. The
  preview, the suggestion chip, the chooser and the message
  panels all take the new free placement; the Settings position
  chooser, now a knob connected to nothing, is removed, and
  opacity stays. (2) The undo chip is deleted: backspace is his
  undo, the keyboard is at his hand, and the second card was
  furniture. The undo record in Survival stays. (3) A tap on the
  preview no longer accepts blindly: when other phrases share
  the typed command, the tap opens the family list, this phrase
  first, and picking from the list is the insert, as in the app
  Lemma follows. The caption says "Tap to choose" exactly when
  that is what the tap does.
- 1.9.19: the card was killing itself by being born. The
  Preview log's first full reading named it: shown "Wb" at
  22:52:42 and hidden the same second, cause "lemma's own
  window", twice in three seconds; shown "Li" and replaced,
  then three more own-window hides in one second. Lemma's
  overlay windows carry Lemma's package, and adding one reports
  a window change for it; the service's own-package branch,
  written to hide overlays when Lemma's screens come forward,
  believed that report and removed the card it had just drawn.
  Every earlier layer (timers, the keyboard's churn, cursor
  readings) was real and secondary; this was underneath them
  all, racing, which is why the card sometimes stood and mostly
  vanished. Now the branch believes a window event only while a
  real Lemma screen is in front, tracked by an Application
  lifecycle flag (LemmaApp / EngineState.uiForeground): an
  overlay is furniture over another app, not Lemma arriving.
- 1.9.18: the card is pinned to its word, and no timer kills
  it. Oscar's order, after 1.9.17: solve it once and for all,
  help this card stay on my screen. The root defect outlived
  five cures because the card's life was re-judged on every
  event against the cursor's exact word, and chat fields emit
  many readings per keystroke — composing settlements, selection
  echoes, re-renders — any one of which could disagree for a
  breath and end the card. Now the preview is pinned to its
  birth span: the package, the typed word and its place in the
  field text. While that word still stands at that place as its
  own word, no reading about the cursor can take the card down;
  it dies only when the word itself is edited away, when a
  trigger expands it, when it is tapped, or when a real app
  change takes the front. The thirty-second backstop is gone:
  there is no clock on the card at all.
- 1.9.17: the whole card is the door, and a flicker is given a
  log. The confession's first reading acquitted the lifetime:
  shown "Wb" 22:34:48, hidden 22:34:56, cause "lemma's own
  window" — the card stood eight seconds and died by Oscar's
  own hand opening Lemma. What his "Unstable!" named lives
  elsewhere: taps that land on the card's padding or caption
  met a layout with no listener and died without a record (the
  listener lived only on the text line), and a field negotiating
  its composing text can report the word gone and back within a
  breath, flickering the card. Now the whole card carries the
  tap in all three cards of the family (preview, undo chip,
  suggestion chip), word-driven hides wait a 600-millisecond
  grace that any new card cancels, and the preview keeps a ring
  log of its last ten births, deaths and taps in Survival, so a
  flicker shows its rhythm instead of hiding behind a last pair.
- 1.9.16: the preview confesses. Oscar's probe photo on 1.9.15
  showed the matcher healthy in a second app too (Kimi: word
  "Wb", shortcut yes, gate open, so the preview was born) and
  its death still unrecorded, after four cures that each removed
  a real killer. The preview now keeps a birth and death record:
  every show writes the word and the second, every hide of a
  standing card writes its named cause and the second (window
  change, word gone, word changed, a timer, a tap that found
  its word moved, and more), readable in Survival's Signs of
  life as "Preview last shown" and "Preview last hidden". No
  fifth guess: the next report names the layer from the card's
  own confession.
- 1.9.15: the keyboard is furniture, not a world change. Oscar,
  on 1.9.14: the preview still vanished at once, and still rode
  the field's top edge. Two causes, both outside the preview's
  own life: the engine treated every window-state event from a
  package other than the field's app as an app change, and the
  keyboard fires exactly those events as its suggestion strip
  settles after a word, so the preview died within a second in
  every app whatever its clock said; and the preview window
  wrapped its content, so it could render narrower than the
  width its height was measured at, wrap one line more, and
  grow down onto the field. Window-state events from the
  keyboard on duty or the system bar no longer count as a world
  change (a real app change still takes the panels down), and
  the preview window takes the fixed width it was measured at.
- 1.9.14: the preview stands while its word stands. Oscar's
  photo showed 1.9.13's placement working and the deeper defect
  untouched: the card still lived a second or less and vanished,
  and he could not tell what it was or what it did. It lived on
  the preview-seconds timer meant for a glance, rebuilt on every
  echo of the same word, and any focus or click event that
  resolved no node killed it on the spot. Now: a preview already
  standing for the same phrase is not rebuilt, its only clock is
  a thirty-second backstop against becoming furniture, node-less
  non-text events leave it alone, hidePreview cancels its own
  pending timers, and the card carries one short muted line
  naming its door: Tap to insert, Tap to choose, Tap to run. A
  door that will not stay open is not a door.
- 1.9.13: the preview takes the free side of the screen. Oscar
  confirmed the undo cured ("It worked muse! I could undo the
  order") and photographed the remaining eyesore: the expansion
  preview for "Wb" drawn over the keyboard's own strip, the
  keyboard painting through it, unreadable. The anchored
  placement measured the room below the field against the whole
  screen height, so the keyboard counted as room and the preview
  landed inside it. Placement now reads the field's place on the
  screen: a field whose bottom sits in the lower half has the
  keyboard below it, so the panel goes above the field, lifted
  by its own measured height; a field riding high keeps the
  room below. The preview, the undo chip, the suggestion chip
  and the message panel all anchor this way. This is the wrap
  law's class 24 (a panel over the work) applied to the preview
  family, as the assistant was in 1.9.1.
- 1.9.12: the echo had more than one voice, and the chip learns
  manners. Oscar, testing 1.9.11: delete still brought the
  expansion back, and he asked whether a setting protects it.
  None does; the undo fired and its restore echoed twice, the
  text change and the selection settling on the same text, and
  the 1.9.11 guard swallowed only the first. The single swallow
  is now a suppression window: while the restored package's
  field still holds exactly the restored text (up to 1500 ms),
  every event from it is the echo and none is matched or
  recorded. The suggestion chip, photographed flashing over his
  keyboard for a pasted link fragment ("6 shortcuts for
  "QmJt8qZr3tyLG8sh6"", a 17-letter token matched by
  subsequence), now only speaks for stems of 2 to 10 letters,
  and stands on its own eight-second dwell instead of the
  preview's timer, so the tap it exists for can actually land.
- 1.9.11: the undo was undoing itself. Oscar: delete after an
  expansion made the text flicker and come back, everything
  intact. The mechanism was in the house: the undo restores the
  before-text, which contains the shortcut and its trigger with
  the cursor standing right after them, and the text-changed
  event that restore generates went through the matcher like any
  typing and expanded again on the spot. The undo state had been
  cleared before the write, but the matcher never needed it. The
  restore now leaves a fingerprint (its exact text, for 800 ms)
  and the matcher swallows that one event whole, on both undo
  paths (the backspace proof and the chip's tap).
- 1.9.10: the cursor the node would not name. Oscar's two probe
  photos (2026-12-21, 19:54 and 20:01) cornered the Beeper failure
  by elimination: Beeper's events arrive, its text reads in full
  (10 of 10), its field is a normal editable EditText, and yet no
  match record for Beeper has ever been written, while Muse's
  records show words forming, triggers seen, gates open. The one
  number left standing between the reading and the matcher was the
  cursor: the handler trusted node.textSelectionStart, coerced
  from -1 to 0 for a field that reports no selection, so the
  matcher stared at position 0 forever and no word ever formed.
  When the node's selection is out of range, the cursor is now
  derived from the event itself (fromIndex + addedCount for a text
  change, fromIndex for a selection change). The per-package entry
  also gains a handler diary (event kind, cursor used, text
  length) and its own undo record, merged field by field so no
  writer erases another's evidence.
- 1.9.9: the match-check record is kept per package. Oscar's
  1.9.8 photo showed why the flat record failed him: its last word
  was "Nothing", written by the Muse app, because the words he
  typed to report the failure overwrote the Beeper reading before
  the photograph. The record is now a small JSON map, package to
  its own last word, shortcut, trigger and gate, capped at eight
  packages, and Survival lists each app's reading under its name,
  newest first. Reporting can no longer erase the evidence.
- 1.9.8: a real defect at the Muse end, and the match-check
  record for Beeper. Oscar's probe photo (2026-12-21 19:16) cleared
  the detection layers at last: Beeper's events arrive as plain
  text-changed events, the field is found, editable, a normal
  android.widget.EditText. What the throttled reading still could
  not keep was the matcher's own moment, so handleTextChange now
  records it unthrottled: the last word of two or more letters, is
  it a shortcut, did a trigger stand before the cursor, and was the
  expand-on-trigger gate open for it. The same round found the
  Muse end's defect in the code, no phone needed: the assistant's
  insertIntoField never armed lastUndo, so the undo chip it showed
  rode on an earlier expansion's state and delete after an
  assistant insertion did nothing. Insertions now arm the same
  backspace undo as expansions, and the undo itself reports to the
  probe: armed, fired, or lost, with the reason it was lost.
- 1.9.7: the probe stands in front of the gates. Oscar dropped
  the bubble: Lemma does not work in the Beeper app at all, and a
  blocked app and an event that never arrives were indistinguishable
  in the probe, because the recording began after the paused,
  app-filter and password gates had already discarded the event.
  A text event is now recorded as "received" before any gate, and
  each gate leaves its name as the stage ("paused", "blocked by
  app filter", "password field"), so one test in any app names its
  own blocker. The throttle learned one exception: a "read" that
  completes a "received" always lands.
- 1.9.6: the second ear, and a probe that keeps the right reading.
  Oscar's first probe screenshot (2026-12-21 18:51) showed a System
  UI window change and no field: his navigation to Survival had
  overwritten the bubble's own reading, because the probe recorded
  every event kind. It now records only text events, and it also
  keeps the field's class name. The same screenshot proved no text
  event from the bubble survived to be read, which names the next
  suspect in plain terms: the engine never subscribed to
  text-selection events at all. A custom editor may report typing
  only as selection movement; the service now subscribes to it,
  and a selection event is processed through the undo and the
  trigger path only, so a bare cursor move into old text can never
  expand on its own, while a cursor standing right after a shortcut
  and its trigger is answered like the typing it came from.
- 1.9.5: measure first, and delete undoes actions. After three
  bubble cures missed, the engine grows a probe instead of a fourth
  guess: every event leaves its reading in Survival (app, kind,
  field found, editable or not, text the event carried, text read,
  and how far it got: read, match, expanded, write failed, action
  ran, action failed). Two things the probe's design already
  exposed are cured in the same wave. A node that reports no text
  failed every write verification on paper, because verification
  meant reading the text back; a mute node's writes are now judged
  by the action's own answer. And actions rejoin phrases under the
  delete-to-undo rule, as in Texpand: the strict three-way proof of
  1.9.1 is what makes it safe, executeSteps returns the state the
  steps actually left, and the proof arms only on a point cursor.
- 1.9.4: the bubble, third layer, the one Oscar's own test pointed
  to: Texpand works in Beeper's bubble and Lemma did not, so the
  events were arriving all along and the loss was inside Lemma.
  The bubble's field is web-hosted: its node does not call itself
  editable and reports no text of its own. Lemma believed both
  answers and stayed silent. Now a text change is its own proof
  (the event's source is accepted as the field when the event
  carries text), the working text falls back to the event's own
  payload when the node reports none, with the cursor where the
  announced change ended, and expand() falls back to that same
  decision text when the node still reports nothing at write time
  instead of returning in silence. Fields that speak for
  themselves, the normal road everywhere else, are untouched.
- 1.9.3: the bubble, second layer, and the Signs of life card.
  1.9.2's event-source trust was not enough on Oscar's phone: the
  service never asked Android for the interactive windows, so a
  floating bubble's window was not even in the service's world.
  The config now carries flagRetrieveInteractiveWindows; the field
  search, after the event's own node (now walked up to its editable
  ancestor, or searched down), walks every window the service can
  see, the event's app first. Survival's Signs of life card is
  fixed twice over: the manifest declares a narrow <queries> (apps
  with a launcher door, nothing else), so an app's own name can be
  shown instead of its raw package; and a figure whose value is
  long stacks, label over value at full width, instead of crushing
  the label into a column a word wide.
- 1.9.2: the Beeper wave and two finishes. Oscar tried to answer a
  message inside a Beeper chat bubble and Lemma stayed silent, as if
  off, while working everywhere else; and where expansions did land
  through the paste road, the shortcut stayed in the field beside
  its expansion. Two causes, both in the engine: the field was
  derived from the active window's focus, and a floating bubble is
  not the active window, so no field was ever found there; the
  engine now trusts the event's own source first. And the paste
  road verified itself with "the insertion is somewhere in the
  field", which a failed selection passes with honours; it now
  verifies the field reads exactly as it should, and repairs a
  wrong landing once through set-text before booking a failure.
  The house dialogs gain their premium finish: an icon beside the
  title (wrap law rule 12), the title in the accent, the premium
  line of rule 16 under it, and a shell bordered in the accent at
  45%; the doors dialog carries the doors icon. Survival's state
  lines are recomposed: the state word on its own line, the
  explanation full width under it, never wrapped beside the word
  like a centered paragraph (class 17).
- 1.9.1: four cures from Oscar's phone. (1) The crazy field after
  actions: the automatic backspace-undo guessed from the whole
  field's text ("after-text minus its last character"), so any app
  that trimmed or reformatted its field resurrected whole deleted
  regions; the undo is now proven three ways (same app, cursor one
  step behind the expansion's end, exactly that character missing),
  and actions never undo from a keystroke guess at all, only from
  the undo chip's tap. (2) The assistant takes the far side of the
  screen, top when the field is low, bottom when it rides high, and
  never covers the writing again. (3) The suggestion chip needs two
  or more near shortcuts and, once up for a stem, is not rebuilt on
  every keystroke, so it stops flickering away. (4) The doors menu
  gains Turn Lemma off / on: a real pause the engine obeys, with the
  header, tile and notification all telling the same state. The
  category filter becomes one selector row that breathes, and the
  row tags lose their pills: kind and category are small print, and
  the category is not printed under its own filter.
- 1.9.0: the automatic sorter. Oscar had his whole Texpand book
  categorized from the house (555 elements, fifteen categories drawn
  from the book itself: the prompt families, Anki & HTML, symbols,
  selling, personal), delivered as a category-only backup that the
  importer now supports: it applies categories to existing records
  and touches nothing else, not a text, not a note, not a setting.
  In the app, AutoSort carries a seed of generic keyword profiles
  plus a learned model built on the device from every category in
  the book and every category set by hand afterwards. A new phrase
  saved without a category is offered to the sorter and the toast
  names where it landed; new actions and images take their kind's
  name. Settings gains "Sort the library automatically", which
  teaches from the book, then sorts only what has no category, and
  reports what it could not place. The category filter turns smart:
  every chip carries its count and the biggest categories lead.
- 1.8.1: two orders from Oscar's screenshots of 1.8.0. The creation
  card's two bubbles breathe (a real 12dp gap between the filled door
  and the clipboard row), and the door itself is rebuilt as one
  centered group, the plus and the label together in the middle. And
  Doors and data leaves the Home flow: it lives behind one icon in
  the header's top right corner (a framed card holding four dots),
  which opens the five doors as a house list; the icon is always
  there, in both engine states. The search fields get their better
  look in the same wave: a magnifier in the engraved line register
  at the left of the box, in Home, the app filter and the assistant.
- 1.8.0: the tab bar, designed. Oscar's verdict on 1.7.0 was that the
  bar was function without form, and that creation did not belong to
  the shelves. Two specialist briefs (composition, icon family) later:
  the bar is a plinth, SUNKEN and full width under a hairline, radius
  zero, with four engraved-line icons drawn as vectors (phrase card,
  picture frame, double chevron, clipboard) over 11sp labels; the
  active cell is an inlaid keycap in tint with its 45% border, and the
  active Actions chevron fills. The global Create card is gone: each
  shelf opens with its own filled creation door (New phrase, New
  image, New action) between setup and library, stepping down to tint
  while setup owns the filled treatment; the Clipboard shelf's door is
  its tinted save-a-copy row, first in the shelf.
- 1.7.0: the organization Oscar asked for after living with the
  imported book. Home carries the original app's bottom tabs, pinned so
  they never scroll away: Phrases, Images, Actions, Clipboard (the
  saved copies live there now, tap to put one back on the clipboard).
  Every shortcut can carry a category, set in its editor from the
  categories in use or a new name; the library shelves filter by
  category chips, and the category rides the full backup. And the
  scroll freeze is cured at its cause: the list is built a page of 50
  rows at a time with a Show more row, instead of all 480 rows as real
  views in one ScrollView, and image thumbnails decode at thumbnail
  size.
- 1.6.0: the serious pass. Three blind judges (product, form,
  engineering) read the whole app cold and returned 68 findings; this
  release is their adjudicated cure wave, plus two orders of Oscar's.
  The engine's liveness truth is now process-local (a persisted flag
  could certify a dead engine), the watchdog verifies the connection
  itself, and every tap-time action re-reads and re-proves the field
  before writing. The importer recognizes its file by content: Lemma
  backups, CSV behind a sanity gate, and real Texpand backups (ZIP of
  protobuf records: phrases, lists, actions converted step by step,
  and the image), refusing anything else whole. Image shortcuts are
  the fourth kind of element: an editor with preview, private storage,
  paste-by-clipboard expansion, thumbnails in the assistant. Form:
  house dialogs everywhere (no stock Android surfaces), the floating
  panels rebuilt on the app's own dp tokens, pressed states, the tint
  law with its 45% borders, Survival speaking in state words instead
  of colored sentences. Product: a setup card on Home while setup is
  incomplete, doors that check the engine before opening, a clipboard
  that is saved only on request and can be cleared, honest empty
  states, an About card, the unused draw-over-apps permission removed.
- 1.5.2: two cures from the phone. The Home header no longer photographs
  the engine's state when the screen is built: it re-renders on every
  resume from the same live checks Survival uses, so the two surfaces
  can never again disagree (Home said "off" while Survival, checking
  live, said on and connected). And Survival's honest limits stop being
  a wall of text: one limit per row, a short name and one short line.
- 1.5.1: cure for the assistant's flicker. A manifest receiver whose job
  was to relay the "show assistant" broadcast re-sent that same broadcast
  every time it arrived, so one tap on any assistant door (tile,
  notification, Home row) started an endless loop: the panel rebuilt
  itself dozens of times a second, flickered, and no button ever reacted
  because the view under the finger kept being replaced. The relay is
  deleted; the engine's own receiver is the only door, which is all the
  assistant ever needed, since the panel is built by the engine itself.
  The loop survived from 1.0 unnoticed because the assistant had never
  been summoned on the phone before 1.5 gave it a front door.
- 1.5: the voltage raise. A theme engine with three complete themes
  sharing one geometry (Obsidian Gold, Midnight Navy, Ivory Bronze),
  chosen in Settings under Appearance and applied to every surface,
  floating panels included; every surface rebuilds when the theme
  changes, so the app is never caught wearing two themes. Home is three
  cards: a header whose only line is the engine's state (tappable to
  Survival when off), a library with one filled action, two creation
  paths and quiet rows for the rest, and the phrase list with its search
  inside the card. Both editors keep Save pinned at the bottom; the
  phrase editor shows only the field its kind uses, its variables are a
  two-line chip grid, and its per-phrase overrides collapse to one
  summary row while they all follow the global settings. The action
  editor numbers its steps, groups its catalogue by collapsible family,
  and summarises the action above the save bar. The assistant opens
  anchored to the field, already filtered when a shortcut is half-typed,
  and can save the current clipboard as a copy; after any expansion or
  action, the preview slot offers "Inserted · tap to undo" instead of
  vanishing.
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
