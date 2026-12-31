package com.oscarvelz.lemma

import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast

class SettingsActivity : Activity() {

    private lateinit var prefs: Prefs
    private lateinit var db: LemmaDb
    private var whereLine: TextView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.boot(this)
        prefs = Prefs(this)
        db = LemmaDb(this)
        val root = Ui.root(this)
        Ui.title(root, "Ajustes")
        Ui.subtitle(root, "Cómo se expande en todas partes. Cada frase puede cambiar esto solo para ella.")

        val app = Ui.card(root)
        Ui.sectionLabel(app, "Apariencia")
        Ui.explain(app, "Una geometría, tres vestidos. El tema llega a todas las superficies, paneles flotantes incluidos.")
        for (t in Themes.ALL) {
            val active = t.id == prefs.themeId
            val host = Ui.rowCard(app)
            host.orientation = LinearLayout.HORIZONTAL
            host.gravity = android.view.Gravity.CENTER_VERTICAL
            host.minimumHeight = Ui.dp(this, 52)
            if (active) {
                // The chosen one wears the state language of the whole
                // app, blended solid: until 1.9.29 the ground was the
                // translucent tint laid over the pale card, which in
                // Ivory washed out until the active row was the
                // plainest of the three (Oscar's photo, 2026-12-22).
                // A check at the right carries the state too, so it
                // never hangs on color alone.
                val bg = android.graphics.drawable.GradientDrawable()
                bg.setColor(Ui.mix(Ui.GOLD, Ui.SUNKEN, 0.25f))
                bg.cornerRadius = Ui.dp(this, 12).toFloat()
                bg.setStroke(Ui.dp(this, 1), Ui.borderOf(Ui.GOLD))
                host.background = bg
            }
            for (c in listOf(t.bg, t.accent, t.text)) {
                val dot = View(this)
                val d = android.graphics.drawable.GradientDrawable()
                d.shape = android.graphics.drawable.GradientDrawable.OVAL
                d.setColor(c)
                // A 1dp rim, not 1px: at phone density a pixel-wide
                // rim is a hairline that vanishes, and the pale
                // swatches went with it.
                d.setStroke(Ui.dp(this, 1), t.stroke)
                dot.background = d
                val dlp = LinearLayout.LayoutParams(Ui.dp(this, 18), Ui.dp(this, 18))
                dlp.rightMargin = Ui.dp(this, 6)
                host.addView(dot, dlp)
            }
            val name = TextView(this)
            name.text = t.name
            name.textSize = 15f
            name.setTextColor(Ui.TEXT)
            name.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            host.addView(name)
            if (active) {
                val check = android.widget.ImageView(this)
                try { check.setImageResource(R.drawable.ic_check) } catch (_: Exception) {}
                check.setColorFilter(Ui.GOLD, android.graphics.PorterDuff.Mode.SRC_IN)
                check.contentDescription = "En uso"
                host.addView(check, LinearLayout.LayoutParams(Ui.dp(this, 20), Ui.dp(this, 20)))
            }
            Ui.pressable(host)
            host.setOnClickListener {
                if (prefs.themeId != t.id) { prefs.themeId = t.id; recreate() }
            }
        }

        val beh = Ui.card(root)
        Ui.sectionLabel(beh, "Expansión")
        Ui.switchRow(beh, "Expandir con espacio o puntuación", prefs.expandOnTrigger) { prefs.expandOnTrigger = it }
        Ui.switchRow(beh, "Añadir un espacio tras la frase", prefs.appendSpace) { prefs.appendSpace = it }
        Ui.switchRow(beh, "Mayúsculas inteligentes (ty / Ty / TY)", prefs.smartCase) { prefs.smartCase = it }
        Ui.switchRow(beh, "Expandir al instante, sin disparador", prefs.instantDefault) { prefs.instantDefault = it }
        Ui.switchRow(beh, "Expandir dentro de las palabras", prefs.withinWords) { prefs.withinWords = it }
        Ui.switchRow(beh, "Borrar justo después deshace", prefs.undoOnBackspace) { prefs.undoOnBackspace = it }
        Ui.navRow(beh, "Comando más corto: ${prefs.minCommandLength} ${if (prefs.minCommandLength == 1) "carácter" else "caracteres"}") {
            Ui.choose(
                this, "Comando más corto",
                listOf("1 carácter", "2 caracteres"),
                selectedIndex = prefs.minCommandLength - 1
            ) { which ->
                prefs.minCommandLength = which + 1
                recreate()
            }
        }
        Ui.explain(beh, "Los comandos más cortos no aparecen ni se expanden al escribir, y no se pueden crear.")
        Ui.explain(
            beh,
            "El instante y el disparador pueden estar encendidos a la vez: una frase instantánea se dispara al escribirla; el disparador manda en las demás."
        )

        val prev = Ui.card(root)
        Ui.sectionLabel(prev, "Vista previa y sugerencias")
        Ui.switchRow(prev, "Mostrar la vista previa de la frase al escribir", prefs.previewEnabled) { prefs.previewEnabled = it }
        Ui.explain(prev, "La oferta de deshacer tras una inserción viaja en la vista previa; este interruptor también la manda.")
        sliderRow(
            prev, "La vista previa dura", "${prefs.previewSeconds} segundos",
            min = 2, max = 12, value = prefs.previewSeconds,
            format = { "$it segundos" }
        ) { prefs.previewSeconds = it }
        Ui.switchRow(prev, "Sugerir atajos parecidos", prefs.suggestionsEnabled) { prefs.suggestionsEnabled = it }

        val panels = Ui.card(root)
        Ui.sectionLabel(panels, "Paneles")
        Ui.explain(panels, "Los paneles flotan lejos del campo, arriba o al centro. Esta opacidad los manda a todos.")
        sliderRow(
            panels, "Opacidad", "${prefs.overlayOpacity}%",
            min = 50, max = 100, value = prefs.overlayOpacity,
            format = { "$it%" }
        ) { prefs.overlayOpacity = it }

        val sec = Ui.card(root)
        Ui.sectionLabel(sec, "Seguridad")
        Ui.explain(sec, "Apagado es lo seguro: los atajos nunca se expanden donde se escribe una contraseña.")
        Ui.switchRow(sec, "Trabajar en campos de contraseña", prefs.workInPasswords) { prefs.workInPasswords = it }

        val apps = Ui.card(root)
        Ui.sectionLabel(apps, "Dónde trabaja Lemma")
        whereLine = Ui.text(apps, "", 14f, Ui.MUTED)
        // The same glue as the explanations: this line describes the
        // door under it and carried no air of its own.
        (whereLine?.layoutParams as? LinearLayout.LayoutParams)?.let { it.bottomMargin = Ui.dp(this, 10) }
        Ui.navRow(apps, "Elegir las apps") { startActivity(Intent(this, AppFilterActivity::class.java)) }

        val library = Ui.card(root)
        Ui.sectionLabel(library, "Biblioteca")
        Ui.valueRow(library, "Atajos guardados", db.count().toString())
        Ui.valueRow(library, "Copias guardadas del portapapeles", prefs.clipHistory().size.toString())
        Ui.navRow(library, "Ordenar la biblioteca automáticamente") {
            val unsorted = db.allPhrases().count { it.category.isEmpty() }
            if (unsorted == 0) {
                Ui.inform(this, "Ordenar la biblioteca", "Todo ya tiene categoría.")
            } else {
                val (sorted, left) = AutoSort.sortLibrary(prefs, db)
                Ui.inform(
                    this, "Ordenar la biblioteca",
                    "Ordenados $sorted de $unsorted." +
                        (if (left > 0) " $left no tenían categoría clara y se quedaron como estaban." else "") +
                        " El ordenador aprendió de las categorías que ya están en el libro, y aprende de cada categoría que pongas a mano."
                )
                recreate()
            }
        }
        Ui.navRow(library, "Borrar las copias guardadas del portapapeles") {
            prefs.clearClips()
            recreate()
        }
        val danger = Ui.card(root, gapBefore = 12)
        Ui.sectionLabel(danger, "Peligro", Ui.RED_SOFT)
        Ui.explain(danger, "Elimina cada frase, lista, acción e imagen. Los ajustes se quedan. No hay deshacer.")
        Ui.dangerButton(danger, "Eliminar todo") {
            val n = db.count()
            Ui.confirm(
                this, "¿Eliminar los $n atajos?",
                "Frases, listas, acciones e imágenes, todas. Esto no se puede deshacer.",
                confirmLabel = "Eliminar todo", danger = true
            ) {
                for (p in db.allPhrases()) if (p.kind == 3) Images.delete(this, p.phrase)
                db.deleteAll()
                Toast.makeText(this, "La biblioteca está vacía.", Toast.LENGTH_SHORT).show()
                recreate()
            }
        }

        val versions = Ui.card(root)
        Ui.sectionLabel(versions, "Versiones")
        Ui.switchRow(versions, "Buscar versiones nuevas al abrir la app", prefs.updateCheck) { prefs.updateCheck = it }
        Ui.navRow(versions, "Buscar ahora") {
            UpdateCheck.now(this) { reached ->
                val found = prefs.updateName
                Toast.makeText(
                    this,
                    // A look that never arrived cannot say you are up to date.
                    if (!reached) "No se pudo mirar. Revisa la conexión e inténtalo de nuevo."
                    else if (found.isEmpty()) "Ya tienes la última versión."
                    else "Hay una versión nueva: $found. Está en la pantalla principal.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }

        val about = Ui.card(root)
        Ui.sectionLabel(about, "Acerca de")
        val version = try {
            packageManager.getPackageInfo(packageName, 0).versionName ?: ""
        } catch (_: Exception) { "" }
        Ui.text(about, "Lemma $version", 15f, Ui.TEXT, bold = true)
        Ui.explain(
            about,
            "Expansión de texto que se queda en tu teléfono. Sin cuenta, sin anuncios, sin rastreadores. Internet se usa para una sola cosa: mirar si hay una versión nueva de Lemma.",
            airAbove = 4
        )
    }

    override fun onResume() {
        super.onResume()
        Ui.ensureTheme(this)
        // This line describes a choice made on another screen; it is drawn
        // on resume, so it can never describe the previous mode.
        whereLine?.text = if (prefs.filterMode == 0) {
            "En todas partes, menos en las apps que excluyas."
        } else {
            "Solo en las apps que elijas."
        }
    }

    /** Label and value on one line, the slider under them, one row-card. */
    private fun sliderRow(
        parent: LinearLayout, label: String, initialValue: String,
        min: Int, max: Int, value: Int,
        format: (Int) -> String, onChange: (Int) -> Unit
    ) {
        val host = Ui.rowCard(parent)
        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        val l = TextView(this)
        l.text = label
        l.textSize = 15f
        l.setTextColor(Ui.TEXT)
        l.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        head.addView(l)
        val v = TextView(this)
        v.text = initialValue
        v.textSize = 15f
        v.setTextColor(Ui.GOLD)
        head.addView(v)
        host.addView(head)
        val seek = SeekBar(this)
        seek.max = max - min
        seek.progress = value.coerceIn(min, max) - min
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                val real = progress + min
                v.text = format(real)
                onChange(real)
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })
        seek.progressTintList = ColorStateList.valueOf(Ui.GOLD)
        seek.thumbTintList = ColorStateList.valueOf(Ui.GOLD)
        host.addView(seek)
        val ends = LinearLayout(this)
        ends.orientation = LinearLayout.HORIZONTAL
        val lo = TextView(this)
        lo.text = format(min)
        lo.textSize = 11f
        lo.setTextColor(Ui.MUTED)
        lo.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        ends.addView(lo)
        val hi = TextView(this)
        hi.text = format(max)
        hi.textSize = 11f
        hi.setTextColor(Ui.MUTED)
        ends.addView(hi)
        host.addView(ends)
    }
}
