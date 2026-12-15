// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.google.zxing.qrcode.encoder.Encoder
import com.google.zxing.qrcode.encoder.QRCode
import java.io.File
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * QR codes de transfert d'une tâche ([TaskTransfer]) : la carte à afficher ou à envoyer (QR code
 * et photo de la tâche dessous, cf. [QrCardLayout]), et sa lecture dans une photo ou une image
 * reçue, photo de la tâche comprise. Bibliothèque ZXing,
 * qui sait aussi les lire : aucune dépendance ajoutée.
 */
object QrCodes {
    /** Au-delà, le QR code devient trop dense pour être lu à coup sûr sur l'écran d'un autre
     *  téléphone (version 25 = 117 × 117 cases, environ 1 000 caractères). */
    const val MAX_VERSION = 25

    private val ENCODE_HINTS = mapOf(EncodeHintType.CHARACTER_SET to "UTF-8")
    private val DECODE_HINTS = mapOf(
        DecodeHintType.TRY_HARDER to true,
        DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
        DecodeHintType.CHARACTER_SET to "UTF-8"
    )

    private fun encode(payload: String): QRCode? =
        try { Encoder.encode(payload, ErrorCorrectionLevel.M, ENCODE_HINTS) } catch (e: Exception) { null }

    /** Le contenu tient-il dans un QR code lisible ? */
    fun fits(payload: String): Boolean = encode(payload)?.version?.versionNumber?.let { it <= MAX_VERSION } == true

    /**
     * La carte : le QR code (noir sur blanc) et, s'il y en a une, la photo de la tâche dessous, à
     * l'emplacement que [QrCardLayout] décrit. [title] : bandeau en haut (image envoyée par
     * messagerie). Environ [widthPx] de large, cases du QR code d'un nombre entier de pixels.
     */
    fun card(payload: String, photo: Bitmap?, title: String?, widthPx: Int): Bitmap? {
        val matrix = encode(payload)?.matrix ?: return null
        val modules = matrix.width
        val scale = maxOf(1, widthPx / QrCardLayout.cardWidth(modules))
        val width = QrCardLayout.cardWidth(modules) * scale
        val titleSize = width / 18f
        val band = if (title != null) (titleSize * 2.2f).toInt() else 0
        val image = createBitmap(width, band + QrCardLayout.cardHeight(modules, photo != null) * scale)
        val canvas = Canvas(image)
        canvas.drawColor(android.graphics.Color.WHITE)
        if (title != null) {
            val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.BLACK
                textSize = titleSize
                textAlign = Paint.Align.CENTER
            }
            val label = TextUtils.ellipsize(title, paint, width * 0.9f, TextUtils.TruncateAt.END).toString()
            canvas.drawText(label, width / 2f, titleSize * 1.4f, paint)
        }
        val originX = QrCardLayout.MARGIN * scale.toFloat()
        val originY = band + QrCardLayout.MARGIN * scale.toFloat()
        val black = Paint().apply { color = android.graphics.Color.BLACK }
        for (y in 0 until modules) for (x in 0 until modules) {
            if (matrix[x, y].toInt() == 1) {
                val left = originX + x * scale
                val top = originY + y * scale
                canvas.drawRect(left, top, left + scale, top + scale, black)
            }
        }
        if (photo != null) {
            val box = QrCardLayout.photoBox(modules, photo.width.toFloat() / photo.height)
            val target = RectF(
                originX + box.left * scale, originY + box.top * scale,
                originX + (box.left + box.width) * scale, originY + (box.top + box.height) * scale
            )
            canvas.drawBitmap(photo, null, target, Paint(Paint.FILTER_BITMAP_FLAG))
        }
        return image
    }

    /** Image à envoyer par messagerie : la carte avec le titre de la tâche en haut. */
    fun shareImage(context: Context, payload: String, title: String, photo: Bitmap?): File? {
        val image = card(payload, photo, title, 1000) ?: return null
        val file = File(context.cacheDir, "shared").apply { mkdirs() }.resolve("maintask-qr.png")
        file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return file
    }

    /** QR code lu dans une image : son texte, l'image (réduite) où il a été trouvé, et la position
     *  de ses motifs de repérage dans cette image (ordre de [QrCardLayout.referenceCenters]). */
    class Read(val text: String, val image: Bitmap, val points: List<Pair<Float, Float>>)

    /** Lit le QR code de l'image [uri] (photo ou image reçue), ou `null`. Hors du thread principal. */
    fun read(context: Context, uri: Uri): Read? {
        val bitmap = loadScaled(context, uri, 2048) ?: return null
        read(bitmap)?.let { return it }
        // Photo très détaillée : une version réduite se lit parfois mieux.
        if (maxOf(bitmap.width, bitmap.height) > 1200) {
            val ratio = 1024f / maxOf(bitmap.width, bitmap.height)
            read(bitmap.scale((bitmap.width * ratio).toInt(), (bitmap.height * ratio).toInt()))?.let { return it }
        }
        return null
    }

    private fun read(bitmap: Bitmap): Read? {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        val source = RGBLuminanceSource(bitmap.width, bitmap.height, pixels)
        listOf(HybridBinarizer(source), GlobalHistogramBinarizer(source)).forEach { binarizer ->
            try {
                val result = QRCodeReader().decode(BinaryBitmap(binarizer), DECODE_HINTS)
                return Read(result.text, bitmap, result.resultPoints.orEmpty().map { it.x to it.y })
            } catch (e: Exception) { /* essai suivant */ }
        }
        return null
    }

    /**
     * Découpe la photo de la tâche, dessinée sous le QR code ([QrCardLayout]), dans l'image où le QR
     * code a été lu — même prise de biais : les motifs de repérage donnent la correspondance entre
     * les cases du QR code et les pixels de l'image (perspective avec 4 repères, sinon 3).
     * `null` si la photo sort de l'image (mal cadrée) : le formulaire invite alors à la reprendre.
     */
    fun extractPhoto(read: Read, aspect: Float): Bitmap? {
        val modules = encode(read.text)?.matrix?.width ?: return null
        val count = minOf(read.points.size, 4)
        if (count < 3) return null
        val reference = QrCardLayout.referenceCenters(modules)
        val src = FloatArray(count * 2)
        val dst = FloatArray(count * 2)
        for (k in 0 until count) {
            src[2 * k] = reference[k].first;   src[2 * k + 1] = reference[k].second
            dst[2 * k] = read.points[k].first; dst[2 * k + 1] = read.points[k].second
        }
        val toImage = Matrix()
        if (!toImage.setPolyToPoly(src, 0, dst, 0, count)) return null

        val box = QrCardLayout.photoBox(modules, aspect)
        val corners = floatArrayOf(
            box.left, box.top, box.left + box.width, box.top,
            box.left, box.top + box.height, box.left + box.width, box.top + box.height
        )
        toImage.mapPoints(corners)
        val tolerance = 0.02f * maxOf(read.image.width, read.image.height)
        for (k in 0 until 4) {
            val x = corners[2 * k]; val y = corners[2 * k + 1]
            if (x < -tolerance || y < -tolerance || x > read.image.width + tolerance || y > read.image.height + tolerance) return null
        }
        // Taille de sortie : celle qu'occupe la photo dans l'image (bord du haut), 1600 px au plus.
        val shown = hypot(corners[2] - corners[0], corners[3] - corners[1])
        val outWidth = shown.roundToInt().coerceIn(64, 1600)
        val outHeight = (outWidth / aspect).roundToInt().coerceAtLeast(1)

        // Pixel de sortie → case du QR code → pixel de l'image ; on dessine avec l'inverse.
        val outToImage = Matrix(toImage).apply {
            preTranslate(box.left, box.top)
            preScale(box.width / outWidth, box.height / outHeight)
        }
        val imageToOut = Matrix()
        if (!outToImage.invert(imageToOut)) return null
        val out = createBitmap(outWidth, outHeight)
        Canvas(out).apply {
            drawColor(android.graphics.Color.WHITE)
            drawBitmap(read.image, imageToOut, Paint(Paint.FILTER_BITMAP_FLAG))
        }
        return out
    }

    /** Image de [uri] réduite (puissance de 2) pour que son plus grand côté reste ≤ [maxSide]. */
    private fun loadScaled(context: Context, uri: Uri, maxSide: Int): Bitmap? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxSide) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
    } catch (e: Exception) {
        null
    }
}
