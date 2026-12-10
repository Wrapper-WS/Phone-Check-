package com.example.diagnostic

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.R
import com.example.model.PhoneCheckResult
import com.example.model.ShareCardCopy
import com.example.model.ShareCardStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

sealed interface SaveGalleryOutcome {
    data object Saved : SaveGalleryOutcome
    data class NeedsDocumentFallback(val fileName: String, val bitmap: Bitmap) : SaveGalleryOutcome
    data object Failed : SaveGalleryOutcome
}

object ShareHelper {

    suspend fun createShareUri(
        context: Context,
        result: PhoneCheckResult,
        copy: ShareCardCopy,
        style: ShareCardStyle,
        ownerName: String = "",
    ): Uri = withContext(Dispatchers.IO) {
        val bitmap = ShareCardRenderer.renderBitmap(context, result, copy, style, ownerName)
        try {
            val dir = File(context.cacheDir, "shared_cards").apply { mkdirs() }
            val file = File(dir, "phone_check_score_${result.totalScore}.png")
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file,
            )
        } finally {
            bitmap.recycle()
        }
    }

    suspend fun saveToGallery(
        context: Context,
        result: PhoneCheckResult,
        copy: ShareCardCopy,
        style: ShareCardStyle,
        ownerName: String = "",
    ): SaveGalleryOutcome = withContext(Dispatchers.IO) {
        val bitmap = ShareCardRenderer.renderBitmap(context, result, copy, style, ownerName)
        val fileName = "PhoneCheck_${result.totalScore}_${System.currentTimeMillis()}.png"
        val resolver = context.contentResolver

        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(
                    MediaStore.Images.Media.RELATIVE_PATH,
                    "${Environment.DIRECTORY_PICTURES}/Phone Check",
                )
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }

        val uri: Uri? = try {
            resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        } catch (_: SecurityException) {
            return@withContext SaveGalleryOutcome.NeedsDocumentFallback(fileName, bitmap)
        } catch (_: Exception) {
            bitmap.recycle()
            return@withContext SaveGalleryOutcome.Failed
        }

        if (uri == null) {
            bitmap.recycle()
            return@withContext SaveGalleryOutcome.Failed
        }

        try {
            val opened = resolver.openOutputStream(uri)
            if (opened == null) {
                resolver.delete(uri, null, null)
                bitmap.recycle()
                return@withContext SaveGalleryOutcome.Failed
            }
            opened.use { out ->
                if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                    throw IllegalStateException("PNG compression failed")
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val doneValues = ContentValues().apply {
                    put(MediaStore.Images.Media.IS_PENDING, 0)
                }
                resolver.update(uri, doneValues, null, null)
            }
            bitmap.recycle()
            SaveGalleryOutcome.Saved
        } catch (_: SecurityException) {
            runCatching { resolver.delete(uri, null, null) }
            SaveGalleryOutcome.NeedsDocumentFallback(fileName, bitmap)
        } catch (_: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            bitmap.recycle()
            SaveGalleryOutcome.Failed
        }
    }

    suspend fun writeBitmapToUri(
        context: Context,
        uri: Uri,
        bitmap: Bitmap,
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            val out = context.contentResolver.openOutputStream(uri) ?: return@withContext false
            out.use { stream ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
            }
        } catch (_: Exception) {
            false
        } finally {
            if (!bitmap.isRecycled) {
                bitmap.recycle()
            }
        }
    }

    fun buildShareMessage(context: Context, score: Int, ownerName: String): String {
        val cleanName = ownerName.trim()
        return if (cleanName.isNotEmpty()) {
            context.getString(R.string.share_intent_text_named, cleanName, score)
        } else {
            context.getString(R.string.share_intent_text, score)
        }
    }

    fun launchWhatsAppOrFallback(
        context: Context,
        imageUri: Uri,
        score: Int,
        ownerName: String = "",
    ) {
        val shareText = buildShareMessage(context, score, ownerName)
        val whatsAppPackages = listOf("com.whatsapp", "com.whatsapp.w4b")

        for (pkg in whatsAppPackages) {
            val targeted = buildSendImageIntent(imageUri, shareText).apply {
                setPackage(pkg)
            }
            if (targeted.resolveActivity(context.packageManager) != null) {
                try {
                    context.startActivity(targeted)
                    return
                } catch (_: ActivityNotFoundException) {
                    // Try next package or fall back to chooser
                }
            }
        }

        launchSystemShareSheet(context, imageUri, score, ownerName)
    }

    fun launchSystemShareSheet(
        context: Context,
        imageUri: Uri,
        score: Int,
        ownerName: String = "",
    ) {
        val shareText = buildShareMessage(context, score, ownerName)
        val intent = buildSendImageIntent(imageUri, shareText)
        val chooser = Intent.createChooser(
            intent,
            context.getString(R.string.share_chooser_title),
        ).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(chooser)
    }

    private fun buildSendImageIntent(imageUri: Uri, text: String): Intent {
        return Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, imageUri)
            putExtra(Intent.EXTRA_TEXT, text)
            clipData = ClipData.newRawUri("Phone Check score", imageUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}
