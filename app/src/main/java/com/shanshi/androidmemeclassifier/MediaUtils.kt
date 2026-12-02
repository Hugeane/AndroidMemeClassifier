package com.shanshi.androidmemeclassifier

import android.Manifest
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import androidx.documentfile.provider.DocumentFile

object MediaUtils {

    fun hasImagePermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_IMAGES) ==
            PackageManager.PERMISSION_GRANTED

    fun loadFolderImages(context: Context, treeUri: Uri): List<Uri> {
        if (hasImagePermission(context)) {
            val mediaUris = queryMediaStore(context.contentResolver, treeUri)
            if (mediaUris != null) {
                return mediaUris
            }
        }
        return listViaSaf(context, treeUri)
    }

    fun treeDocumentId(treeUri: Uri): String = DocumentsContract.getTreeDocumentId(treeUri)

    fun shareImage(context: Context, uri: Uri) {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = context.contentResolver.getType(uri) ?: "image/*"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(sendIntent, context.getString(R.string.share_image)))
    }

    fun folderName(context: Context, treeUri: Uri): String {
        DocumentFile.fromTreeUri(context, treeUri)?.name?.let { return it }
        val documentId = treeDocumentId(treeUri)
        return documentId.substringAfterLast(':').substringAfterLast('/').ifEmpty { documentId }
    }

    private fun queryMediaStore(resolver: ContentResolver, treeUri: Uri): List<Uri>? {
        val folderPath = treeUriToPrimaryPath(treeUri) ?: return null
        val externalRoot = Environment.getExternalStorageDirectory().absolutePath
        val relativePath = folderPath.removePrefix(externalRoot).trim('/')
        val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val selection = if (relativePath.isEmpty()) {
            "${MediaStore.Images.Media.RELATIVE_PATH} IS NULL OR ${MediaStore.Images.Media.RELATIVE_PATH} = ''"
        } else {
            "${MediaStore.Images.Media.RELATIVE_PATH} = ?"
        }
        val args = if (relativePath.isEmpty()) null else arrayOf("$relativePath/")
        val uris = mutableListOf<Uri>()
        resolver.query(
            collection,
            arrayOf(MediaStore.Images.Media._ID),
            selection,
            args,
            "${MediaStore.Images.Media.DATE_ADDED} DESC"
        )?.use { cursor ->
            val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            while (cursor.moveToNext()) {
                uris.add(ContentUris.withAppendedId(collection, cursor.getLong(idColumn)))
            }
        }
        return uris
    }

    private fun treeUriToPrimaryPath(treeUri: Uri): String? {
        val documentId = try {
            treeDocumentId(treeUri)
        } catch (e: Exception) {
            return null
        }
        val parts = documentId.split(":", limit = 2)
        if (parts[0] != "primary") {
            return null
        }
        val root = Environment.getExternalStorageDirectory().absolutePath
        val subPath = parts.getOrNull(1).orEmpty().trim('/')
        return if (subPath.isEmpty()) root else "$root/$subPath"
    }

    private fun listViaSaf(context: Context, treeUri: Uri): List<Uri> =
        DocumentFile.fromTreeUri(context, treeUri)
            ?.listFiles()
            ?.filter { it.isFile && it.type?.startsWith("image/") == true }
            ?.sortedBy { it.name.orEmpty() }
            ?.map { it.uri }
            .orEmpty()
}
