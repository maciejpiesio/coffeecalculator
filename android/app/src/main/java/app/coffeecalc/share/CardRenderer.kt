package app.coffeecalc.share

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.text.TextPaint
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import app.coffeecalc.R
import app.coffeecalc.domain.CardLayout
import app.coffeecalc.domain.CardMeasure
import app.coffeecalc.domain.ShareCard
import app.coffeecalc.domain.ShareFormat
import app.coffeecalc.domain.layoutCard
import app.coffeecalc.ui.SwissColors
import java.io.File

/**
 * Brew card (SHARE-002, spec 7.2/7.3): flat Swiss layout drawn locally on a Bitmap with Inter and the active palette.
 * Values are px at 1080 wide (share-card.json layout). Red appears only in the mark's arc. No network, no library.
 */
object CardRenderer {
    private const val MARGIN = 72f

    private class Fonts(val w600: Typeface, val w700: Typeface, val w800: Typeface) {
        fun of(weight: Int) = when (weight) { 800 -> w800; 700 -> w700; else -> w600 }
    }

    /** Never draws with a fallback font: a missing Inter weight throws, and the sheet offers the text instead. */
    private fun fonts(ctx: Context) = Fonts(
        requireNotNull(ResourcesCompat.getFont(ctx, R.font.inter_600)),
        requireNotNull(ResourcesCompat.getFont(ctx, R.font.inter_700)),
        requireNotNull(ResourcesCompat.getFont(ctx, R.font.inter_800)),
    )

    private fun paint(face: Typeface, size: Float, tnum: Boolean) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = face; textSize = size
        if (tnum) fontFeatureSettings = "'tnum'"
    }

    private fun measure(f: Fonts): CardMeasure = { text, weight, size, tnum -> paint(f.of(weight), size, tnum).measureText(text) }

    /** The full layout of [card] in [format], measured with the Inter the card is drawn with; overflow = the format cannot hold it. */
    fun layout(ctx: Context, card: ShareCard, format: ShareFormat): CardLayout = layoutCard(card, format, measure(fonts(ctx)))

    /** Renders [card] in [format] with palette roles bg, fg (ink), muted (secondary), hair (divider) and accent. Refuses an overflowing layout. */
    fun render(ctx: Context, card: ShareCard, format: ShareFormat, colors: SwissColors): Bitmap {
        val f = fonts(ctx)
        val l = layoutCard(card, format, measure(f))
        check(!l.overflow) { "card does not fit ${format.id}" }
        val role = mapOf("bg" to colors.bg, "fg" to colors.ink, "muted" to colors.secondary, "hair" to colors.divider, "accent" to colors.accent).mapValues { it.value.toArgb() }
        val bmp = Bitmap.createBitmap(l.width, l.height, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        cv.drawColor(role.getValue("bg"))
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        for (r in l.rects) { fill.color = role.getValue(r.fill); cv.drawRect(r.x, r.y, r.x + r.w, r.y + r.h, fill) }
        for (t in l.texts) {
            val p = paint(f.of(t.weight), t.size, t.tnum).apply { color = role.getValue(t.fill); if (t.end) textAlign = Paint.Align.RIGHT }
            cv.drawText(t.text, t.x, t.y, p)
        }
        // The Dial mark at 48 px; red appears only in its arc.
        l.markY?.let { drawMark(cv, MARGIN, it, 48f, role.getValue("fg"), role.getValue("accent")) }
        return bmp
    }

    /** docs/brand/mark.svg: a ring (r 24, stroke 8 in a 56 box) with a red arc over its first third and a centre knob (r 4). */
    private fun drawMark(cv: Canvas, x: Float, y: Float, size: Float, ink: Int, accent: Int) {
        val s = size / 56f
        val cx = x + 28 * s; val cy = y + 28 * s; val r = 24 * s
        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 8 * s }
        val box = RectF(cx - r, cy - r, cx + r, cy + r)
        ring.color = ink; cv.drawArc(box, 30f, 240f, false, ring)
        ring.color = accent; cv.drawArc(box, -90f, 120f, false, ring)
        cv.drawCircle(cx, cy, 4 * s, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink })
    }
}

/** Files, the system share sheet, the clipboard and Pictures/Dial (spec 7.4, 8). Nothing is uploaded. */
object ShareOut {
    /** cacheDir/share/[name], after deleting what a previous share left there. */
    fun cacheFile(ctx: Context, name: String, write: (java.io.OutputStream) -> Unit): Uri {
        val dir = File(ctx.cacheDir, "share")
        dir.listFiles()?.forEach { it.delete() }
        dir.mkdirs()
        val file = File(dir, name)
        file.outputStream().use(write)
        return FileProvider.getUriForFile(ctx, "${ctx.packageName}.share", file)
    }

    fun png(ctx: Context, bmp: Bitmap, name: String) = cacheFile(ctx, name) { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }

    /** ACTION_SEND through the chooser: the text in EXTRA_TEXT, a file as EXTRA_STREAM with ClipData for the sheet's preview. */
    fun send(ctx: Context, text: String?, stream: Uri?, mime: String) {
        val i = Intent(Intent.ACTION_SEND).setType(if (stream != null) mime else "text/plain")
        text?.let { i.putExtra(Intent.EXTRA_TEXT, it) }
        if (stream != null) {
            i.putExtra(Intent.EXTRA_STREAM, stream)
            i.clipData = ClipData.newRawUri(null, stream)
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(Intent.createChooser(i, null))
    }

    /** No own toast: Android 13+ shows one. */
    fun copy(ctx: Context, text: String): Boolean = runCatching {
        ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Dial", text))
    }.isSuccess

    /** MediaStore insert into Pictures/Dial; no storage permission on SDK 36. */
    fun savePicture(ctx: Context, bmp: Bitmap, name: String): Boolean = runCatching {
        val r = ctx.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Dial")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = requireNotNull(r.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values))
        try {
            requireNotNull(r.openOutputStream(uri)).use { check(bmp.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            r.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) { r.delete(uri, null, null); throw e }
    }.isSuccess
}
