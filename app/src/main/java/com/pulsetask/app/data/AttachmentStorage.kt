// SPDX-FileCopyrightText: 2026 Kapoué
// SPDX-License-Identifier: GPL-3.0-or-later

package com.pulsetask.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import androidx.core.graphics.createBitmap
import androidx.exifinterface.media.ExifInterface
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.util.UUID

/** Pièce jointe (photo) d'une tâche : un fichier dans le stockage privé de l'appli
 *  (`filesDir/attachments/`), jamais dans la galerie publique. [Task.attachmentFileName]
 *  ne stocke que le nom de fichier, résolu ici en `File`. */
object AttachmentStorage {

    private const val DIR_NAME = "attachments"

    fun dir(context: Context): File =
        File(context.filesDir, DIR_NAME).apply { mkdirs() }

    // Passe par AttachmentPaths.resolveInside : un nom hostile (`../…`) lève au lieu de sortir du dossier.
    fun fileFor(context: Context, fileName: String): File = AttachmentPaths.resolveInside(dir(context), fileName)

    private fun newFileName(): String = "${UUID.randomUUID()}.jpg"

    /** Fichier cible pour une capture caméra — le fichier n'existe pas encore,
     *  c'est l'appareil photo qui va y écrire via l'Uri FileProvider. */
    fun newCameraTargetFile(context: Context): File = fileFor(context, newFileName())

    fun uriFor(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)

    /** Copie le contenu d'un Uri choisi dans la galerie vers le stockage privé de l'appli, puis
     *  la compresse ([compressInPlace]). Renvoie le nom de fichier créé, ou null en cas d'échec —
     *  le fichier partiellement écrit est alors supprimé (avant : il restait orphelin).
     *  À appeler hors du thread principal. */
    fun copyFromUri(context: Context, uri: Uri): String? {
        val name = newFileName()
        val file = fileFor(context, name)
        return try {
            val copied = context.contentResolver.openInputStream(uri)?.use { input ->
                file.outputStream().use { output -> input.copyTo(output) }
            }
            if (copied == null) { file.delete(); return null }
            compressInPlace(file)
            name
        } catch (e: Exception) {
            file.delete()
            null
        }
    }

    /**
     * Réduit une photo trop grande ou trop lourde (règles : [PhotoSizing]) : JPEG de [PhotoSizing.MAX_SIDE]
     * px de côté maximum. La rotation EXIF est appliquée aux pixels (l'image écrite n'a plus d'EXIF,
     * donc plus besoin de la corriger à l'affichage) ; un fond blanc remplace une éventuelle
     * transparence (PNG). En cas d'échec, la photo d'origine est gardée telle quelle : on ne perd
     * jamais une photo pour une compression ratée. À appeler hors du thread principal.
     */
    fun compressInPlace(file: File): Boolean {
        val tmp = File(file.parentFile, file.name + ".tmp")
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return false
            if (!PhotoSizing.needsCompression(bounds.outWidth, bounds.outHeight, file.length())) return true

            val opts = BitmapFactory.Options().apply { inSampleSize = PhotoSizing.sampleSize(bounds.outWidth, bounds.outHeight) }
            val decoded = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return false
            val (w, h) = PhotoSizing.targetSize(decoded.width, decoded.height)
            val matrix = orientationMatrix(file).apply {
                preScale(w.toFloat() / decoded.width, h.toFloat() / decoded.height)
            }
            val transformed = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
            val opaque = createBitmap(transformed.width, transformed.height)
            Canvas(opaque).apply { drawColor(Color.WHITE); drawBitmap(transformed, 0f, 0f, null) }
            val ok = tmp.outputStream().use { opaque.compress(Bitmap.CompressFormat.JPEG, PhotoSizing.JPEG_QUALITY, it) }
            decoded.recycle(); transformed.recycle(); opaque.recycle()
            ok && tmp.length() > 0L && tmp.renameTo(file)
        } catch (e: Throwable) {   // OutOfMemoryError compris : la photo d'origine reste
            false
        } finally {
            tmp.delete()
        }
    }

    /** Supprime les photos que plus aucune tâche ne référence ([referenced]) et qui ont plus de
     *  [minAgeMillis] (règle : [PhotoSizing.orphans]). Rattrape tout ce qui a pu fuir : formulaire
     *  abandonné par un plantage, appli tuée pendant un import, ancienne version… À appeler hors
     *  du thread principal. Renvoie le nombre de fichiers supprimés. */
    fun deleteOrphans(context: Context, referenced: Set<String>, minAgeMillis: Long): Int {
        val files = dir(context).listFiles()?.filter { it.isFile } ?: return 0
        val names = PhotoSizing.orphans(files.map { it.name to it.lastModified() }, referenced,
            System.currentTimeMillis(), minAgeMillis)
        return names.count { name -> runCatching { File(dir(context), name).delete() }.getOrDefault(false) }
    }

    /** Enregistre [bitmap] comme nouvelle pièce jointe (photo découpée dans un QR code reçu).
     *  Renvoie son nom, ou null en cas d'échec. À appeler hors du thread principal. */
    fun saveBitmap(context: Context, bitmap: Bitmap): String? {
        val name = newFileName()
        val file = fileFor(context, name)
        return try {
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            name
        } catch (e: Exception) {
            file.delete()
            null
        }
    }

    fun delete(context: Context, fileName: String?) {
        if (fileName.isNullOrBlank()) return
        runCatching { fileFor(context, fileName).delete() }
    }

    /** Duplique le fichier d'une pièce jointe sous un nouveau nom — nécessaire pour
     *  [com.pulsetask.app.viewmodel.TaskViewModel.duplicateTask] : sans ça, la tâche
     *  copiée pointerait sur le même fichier que l'originale, et supprimer/remplacer la
     *  photo de l'une effacerait aussi celle de l'autre. Renvoie null si la source est
     *  introuvable. */
    fun duplicate(context: Context, fileName: String): String? {
        val source = fileFor(context, fileName)
        if (!source.exists()) return null
        val newName = newFileName()
        return try {
            source.copyTo(fileFor(context, newName), overwrite = true)
            newName
        } catch (e: Exception) {
            null
        }
    }

    /** Décodage sous-échantillonné pour éviter l'OOM sur une photo haute résolution
     *  (l'appareil photo produit facilement plusieurs Mo, un affichage plein écran
     *  n'a besoin que de quelques centaines de pixels). */
    fun decodeSampledBitmap(context: Context, fileName: String, reqWidth: Int, reqHeight: Int): Bitmap? {
        val file = fileFor(context, fileName)
        if (!file.exists()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        var inSampleSize = 1
        if (bounds.outHeight > reqHeight || bounds.outWidth > reqWidth) {
            val halfHeight = bounds.outHeight / 2
            val halfWidth  = bounds.outWidth / 2
            while ((halfHeight / inSampleSize) >= reqHeight && (halfWidth / inSampleSize) >= reqWidth) {
                inSampleSize *= 2
            }
        }
        val opts = BitmapFactory.Options().apply { this.inSampleSize = inSampleSize }
        val decoded = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
        val matrix = orientationMatrix(file)
        if (matrix.isIdentity) return decoded
        return Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
    }

    // EXIF defines reflection before rotation. Use the same transform for previews and exports.
    private fun orientationMatrix(file: File): Matrix {
        val matrix = Matrix()
        val exif = try {
            ExifInterface(file)
        } catch (_: java.io.IOException) {
            return matrix
        }
        if (exif.isFlipped) matrix.postScale(-1f, 1f)
        matrix.postRotate(exif.rotationDegrees.toFloat())
        return matrix
    }
}
