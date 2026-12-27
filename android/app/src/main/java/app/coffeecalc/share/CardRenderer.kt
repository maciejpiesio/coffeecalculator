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
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import app.coffeecalc.R
import app.coffeecalc.domain.ShareCard
import app.coffeecalc.domain.ShareFormat
import app.coffeecalc.ui.SwissColors
import java.io.File

/**
 * Brew card (SHARE-002, spec 7.2/7.3): flat Swiss layout drawn locally on a Bitmap with Inter and the active palette.
 * Values are px at 1080 wide (share-card.json layout). Red appears only in the mark's arc. No network, no library.
 */
object CardRenderer {
    private const val MARGIN = 72f
    private const val GRID = 24f
    private const val RULE = 6f
    private const val HAIR = 3f
    private const val ROW = 96f

    private class Fonts(val w600: Typeface, val w700: Typeface, val w800: Typeface)

    /** Never draws with a fallback font: a missing Inter weight throws, and the sheet offers the text instead. */
    private fun fonts(ctx: Context) = Fonts(
        requireNotNull(ResourcesCompat.getFont(ctx, R.font.inter_600)),
        requireNotNull(ResourcesCompat.getFont(ctx, R.font.inter_700)),
        requireNotNull(ResourcesCompat.getFont(ctx, R.font.inter_800)),
    )

    private fun paint(face: Typeface, size: Float, color: Int, tnum: Boolean = false) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = face; textSize = size; this.color = color
        if (tnum) fontFeatureSettings = "'tnum'"
    }

    private fun layout(text: String, p: TextPaint, width: Int, line: Float, maxLines: Int, align: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL): StaticLayout {
        val fm = p.fontMetrics
        return StaticLayout.Builder.obtain(text, 0, text.length, p, width).setAlignment(align).setIncludePad(false)
            .setLineSpacing(line - (fm.descent - fm.ascent), 1f).setMaxLines(maxLines).setEllipsize(TextUtils.TruncateAt.END).build()
    }

    private fun Canvas.draw(l: StaticLayout, x: Float, y: Float) { save(); translate(x, y); l.draw(this); restore() }

    /** Renders [card] in [format] with palette roles bg, fg (ink), muted (secondary), hair (divider) and accent. */
    fun render(ctx: Context, card: ShareCard, format: ShareFormat, colors: SwissColors): Bitmap {
        val f = fonts(ctx)
        val bg = colors.bg.toArgb(); val fg = colors.ink.toArgb(); val muted = colors.secondary.toArgb()
        val hair = colors.divider.toArgb(); val accent = colors.accent.toArgb()
        val w = format.width; val h = format.height
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        cv.drawColor(bg)
        val inner = (w - 2 * MARGIN).toInt()
        val top = maxOf(MARGIN, format.safeTop.toFloat())
        val bottom = h - maxOf(MARGIN, format.safeBottom.toFloat())
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)

        // 6 px rule in fg at the margin.
        fill.color = fg
        cv.drawRect(MARGIN, top, w - MARGIN, top + RULE, fill)
        var y = top + RULE + GRID

        // Title: Inter 800, 112/120, up to 3 lines; steps down 8 px at a time to 72, then ends its last line with "…".
        var size = 112f
        var title: StaticLayout
        while (true) {
            val p = paint(f.w800, size, fg)
            title = layout(card.title, p, inner, size * 120f / 112f, Int.MAX_VALUE)
            if (title.lineCount <= 3 || size <= 72f) {
                if (title.lineCount > 3) title = layout(card.title, p, inner, size * 120f / 112f, 3)
                break
            }
            size -= 8f
        }
        cv.draw(title, MARGIN, y)
        y += title.height + GRID

        if (card.subtitle.isNotEmpty()) {
            val sub = layout(card.subtitle, paint(f.w600, 40f, muted), inner, 56f, 2)
            cv.draw(sub, MARGIN, y)
            y += sub.height
        }
        y += 2 * GRID

        // One 96 px row per field: 3 px hair above, label left (600 32/40 muted), value right (700 56/64, tabular figures).
        for (row in card.rows) {
            fill.color = hair
            cv.drawRect(MARGIN, y, w - MARGIN, y + HAIR, fill)
            val label = paint(f.w600, 32f, muted)
            val labelW = label.measureText(row.label)
            val avail = (inner - labelW - GRID).toInt().coerceAtLeast(1)
            var vs = 56f
            var value = paint(f.w700, vs, fg, tnum = true)
            while (value.measureText(row.value) > avail && vs > 40f) { vs -= 8f; value = paint(f.w700, vs, fg, tnum = true) }
            val two = value.measureText(row.value) > avail
            val rowH = if (two) 2 * ROW else ROW
            val mid = y + HAIR + (rowH - HAIR) / 2
            cv.drawText(row.label, MARGIN, mid - (label.descent() + label.ascent()) / 2, label)
            if (two) {
                val l = layout(row.value, value, avail, vs * 64f / 56f, 2, Layout.Alignment.ALIGN_OPPOSITE)
                cv.draw(l, w - MARGIN - avail, mid - l.height / 2f)
            } else {
                value.textAlign = Paint.Align.RIGHT
                cv.drawText(row.value, w - MARGIN, mid - (value.descent() + value.ascent()) / 2, value)
            }
            y += rowH
        }

        // Footer at the bottom margin: the mark at 48 px, "Dial" (700 32/40) and the domain in muted.
        if (card.brand) {
            val mark = 48f
            val my = bottom - mark
            drawMark(cv, MARGIN, my, mark, fg, accent)
            val dial = paint(f.w700, 32f, fg)
            val base = my + mark / 2 - (dial.descent() + dial.ascent()) / 2
            cv.drawText("Dial", MARGIN + mark + GRID, base, dial)
            val domain = paint(f.w600, 32f, muted).apply { textAlign = Paint.Align.RIGHT }
            cv.drawText("coffee.piesio.cloud", w - MARGIN, base, domain)
        }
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
