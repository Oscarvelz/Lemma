package com.oscarvelz.lemma

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/**
 * The image editor: a picture, and the shortcut that pastes it. The fourth
 * kind of element, at the same level as phrases, lists and actions.
 */
class ImageEditActivity : Activity() {

    private lateinit var db: LemmaDb
    private var editingId: Long = 0

    private lateinit var shortcutField: EditText
    private lateinit var noteField: EditText
    private lateinit var preview: ImageView
    private lateinit var errorLine: TextView
    private var pinSwitch: Switch? = null
    private var pinned: Boolean = false
    private var category: String = ""
    private var categorySetter: ((String) -> Unit)? = null

    /** The stored file name of the image as it will be saved. */
    private var imageName: String = ""
    /** The file name the record held when the editor opened (to clean up a replaced picture). */
    private var originalImageName: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.boot(this)
        db = LemmaDb(this)
        editingId = intent.getLongExtra("id", 0)
        buildUi()
        if (editingId != 0L) loadExisting()
    }

    private fun buildUi() {
        val screen = Ui.pinnedScreen(this)
        val root = screen.column
        Ui.title(root, if (editingId == 0L) "Imagen nueva" else "Editar imagen")
        Ui.subtitle(root, "Escribe el atajo y la imagen se pega en el campo.")

        val imgCard = Ui.card(root)
        Ui.sectionLabel(imgCard, "La imagen")
        preview = ImageView(this)
        preview.adjustViewBounds = true
        preview.maxHeight = Ui.dp(this, 260)
        preview.scaleType = ImageView.ScaleType.FIT_CENTER
        preview.visibility = View.GONE
        imgCard.addView(preview)
        Ui.ghostButton(imgCard, if (editingId == 0L) "Elegir una imagen" else "Elegir otra imagen") {
            val i = Intent(Intent.ACTION_OPEN_DOCUMENT)
            i.addCategory(Intent.CATEGORY_OPENABLE)
            i.type = "image/*"
            startActivityForResult(i, REQ_PICK_IMAGE)
        }
        Ui.text(
            imgCard,
            "La imagen cae solo donde se aceptan imágenes, como los chats. Un campo de texto simple no tiene dónde ponerla, y Lemma lo dirá.",
            13f, Ui.MUTED
        )

        val main = Ui.card(root)
        Ui.sectionLabel(main, "El atajo")
        shortcutField = Ui.field(main, "Atajo, por ejemplo logo")
        noteField = Ui.field(main, "Nota (opcional)")
        categorySetter = Ui.categoryRow(this, main, db, "") { category = it }
        pinSwitch = Ui.switchRow(main, "Fijar al principio de cada lista", pinned) { pinned = it }
        errorLine = Ui.text(main, "", 13f, Ui.RED_SOFT)
        errorLine.visibility = View.GONE

        if (editingId != 0L) {
            val danger = Ui.card(root, gapBefore = 12)
            Ui.sectionLabel(danger, "Peligro", Ui.RED_SOFT)
            Ui.dangerButton(danger, "Eliminar este atajo de imagen") {
                Ui.confirm(
                    this, "¿Eliminar «${shortcutField.text}»?", null,
                    confirmLabel = "Eliminar", danger = true
                ) {
                    Images.delete(this, originalImageName)
                    db.delete(editingId)
                    finish()
                }
            }
        }

        Ui.button(screen.bar, "Guardar") { save() }
    }

    private fun loadExisting() {
        val p = db.getById(editingId) ?: return
        shortcutField.setText(p.shortcut)
        noteField.setText(p.note)
        category = p.category
        categorySetter?.invoke(p.category)
        pinned = p.pinned == 1
        pinSwitch?.isChecked = pinned
        imageName = p.phrase
        originalImageName = p.phrase
        showPreview()
    }

    private fun showPreview() {
        if (imageName.isEmpty()) {
            preview.visibility = View.GONE
            return
        }
        try {
            val bmp = android.graphics.BitmapFactory.decodeFile(Images.file(this, imageName).absolutePath)
            if (bmp != null) {
                preview.setImageBitmap(bmp)
                preview.visibility = View.VISIBLE
            }
        } catch (_: Exception) {}
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_PICK_IMAGE || resultCode != RESULT_OK) return
        val uri: Uri = data?.data ?: return
        val name = Images.store(this, uri)
        if (name == null) {
            showError("Esa imagen no se pudo leer.")
            return
        }
        imageName = name
        showPreview()
    }

    private fun showError(msg: String) {
        errorLine.text = msg
        errorLine.visibility = View.VISIBLE
    }

    private fun save() {
        val sc = shortcutField.text.toString().trim()
        if (!ShortcutRule.valid(sc)) {
            showError(ShortcutRule.MESSAGE)
            shortcutField.requestFocus()
            return
        }
        if (sc.length < Prefs(this).minCommandLength) {
            showError("Los comandos necesitan al menos ${Prefs(this).minCommandLength} caracteres. Ese largo es una decisión de Ajustes.")
            shortcutField.requestFocus()
            return
        }
        if (imageName.isEmpty() || !Images.exists(this, imageName)) {
            showError("Elige primero una imagen.")
            return
        }
        val clash = db.findByShortcut(sc)
        if (clash != null && clash.id != editingId) {
            showError("«$sc» ya existe. Edita ese.")
            return
        }
        errorLine.visibility = View.GONE
        val existing = if (editingId != 0L) db.getById(editingId) else null
        val p = existing ?: Phrase()
        p.shortcut = sc
        p.kind = 3
        p.phrase = imageName
        p.note = noteField.text.toString().trim()
        p.category = category
        // A new image with no category is an Image, by the same rule.
        if (existing == null && p.category.isEmpty()) p.category = "Images"
        p.pinned = if (pinned) 1 else 0
        db.save(p)
        // A replaced picture leaves no orphan behind.
        if (originalImageName.isNotEmpty() && originalImageName != imageName) {
            Images.delete(this, originalImageName)
        }
        Toast.makeText(this, "Guardado «$sc».", Toast.LENGTH_SHORT).show()
        finish()
    }

    companion object {
        private const val REQ_PICK_IMAGE = 601
    }
}
