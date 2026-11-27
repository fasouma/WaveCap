package com.example.data

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.example.model.AudioFormatOption
import com.example.model.RecordingItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class MediaStoreRecordingRepository(private val context: Context) {

    companion object {
        const val APP_MUSIC_FOLDER = "WaveCap"
    }

    fun buildTargetFolderDisplay(organizeByDate: Boolean, nowMillis: Long = System.currentTimeMillis()): String {
        return if (organizeByDate) {
            val dateFolder = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMillis))
            "Music/$APP_MUSIC_FOLDER/$dateFolder"
        } else {
            "Music/$APP_MUSIC_FOLDER"
        }
    }

    fun buildRecordingFilename(format: AudioFormatOption, nowMillis: Long = System.currentTimeMillis()): String {
        val timestamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date(nowMillis))
        return "WaveCap_${timestamp}.${format.extension}"
    }

    suspend fun saveTempFileToMusicStore(
        tempFile: File,
        format: AudioFormatOption,
        organizeByDate: Boolean,
        durationMs: Long,
        createdAtMillis: Long = System.currentTimeMillis()
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(tempFile.exists() && tempFile.length() > 0L) {
                "No audio data was captured."
            }

            val fileName = buildRecordingFilename(format, createdAtMillis)
            val dateFolder = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(createdAtMillis))
            val relativeDir = if (organizeByDate) {
                "${Environment.DIRECTORY_MUSIC}/$APP_MUSIC_FOLDER/$dateFolder"
            } else {
                "${Environment.DIRECTORY_MUSIC}/$APP_MUSIC_FOLDER"
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = context.contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.Audio.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Audio.Media.MIME_TYPE, format.mimeType)
                    put(MediaStore.Audio.Media.RELATIVE_PATH, relativeDir)
                    put(MediaStore.Audio.Media.IS_MUSIC, 1)
                    put(MediaStore.Audio.Media.DATE_ADDED, createdAtMillis / 1000L)
                    put(MediaStore.Audio.Media.DATE_MODIFIED, createdAtMillis / 1000L)
                    if (durationMs > 0L) {
                        put(MediaStore.Audio.Media.DURATION, durationMs)
                    }
                    put(MediaStore.Audio.Media.IS_PENDING, 1)
                }

                val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                val itemUri = resolver.insert(collection, values)
                    ?: error("Failed to create MediaStore entry in $relativeDir")

                try {
                    resolver.openOutputStream(itemUri)?.use { out ->
                        FileInputStream(tempFile).use { input ->
                            input.copyTo(out, bufferSize = 32 * 1024)
                            out.flush()
                        }
                    } ?: error("Failed to open output stream for $itemUri")

                    val completedValues = ContentValues().apply {
                        put(MediaStore.Audio.Media.IS_PENDING, 0)
                        put(MediaStore.Audio.Media.DATE_MODIFIED, System.currentTimeMillis() / 1000L)
                        if (durationMs > 0L) {
                            put(MediaStore.Audio.Media.DURATION, durationMs)
                        }
                    }
                    resolver.update(itemUri, completedValues, null, null)
                } catch (e: Exception) {
                    resolver.delete(itemUri, null, null)
                    throw e
                }
            } else {
                @Suppress("DEPRECATION")
                val musicRoot = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC)
                val targetDir = if (organizeByDate) {
                    File(File(musicRoot, APP_MUSIC_FOLDER), dateFolder)
                } else {
                    File(musicRoot, APP_MUSIC_FOLDER)
                }
                if (!targetDir.exists()) targetDir.mkdirs()
                val outFile = File(targetDir, fileName)
                tempFile.copyTo(outFile, overwrite = true)
                MediaScannerConnection.scanFile(
                    context,
                    arrayOf(outFile.absolutePath),
                    arrayOf(format.mimeType),
                    null
                )
            }

            "$relativeDir/$fileName"
        }
    }

    suspend fun loadRecordings(): List<RecordingItem> = withContext(Dispatchers.IO) {
        val result = mutableListOf<RecordingItem>()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return@withContext loadLegacyRecordings()
        }

        val resolver = context.contentResolver
        val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.RELATIVE_PATH,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.DATE_MODIFIED,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.SIZE
        )
        val selection = "${MediaStore.Audio.Media.RELATIVE_PATH} LIKE ? AND ${MediaStore.Audio.Media.IS_PENDING} = 0"
        val selectionArgs = arrayOf("${Environment.DIRECTORY_MUSIC}/$APP_MUSIC_FOLDER%")
        val sortOrder = "${MediaStore.Audio.Media.DATE_ADDED} DESC"

        val todayKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val yesterdayCal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
        val yesterdayKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(yesterdayCal.time)
        val dateKeyFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val prettyDateFormat = SimpleDateFormat("EEE, MMM d, yyyy", Locale.getDefault())
        val timeFormat = SimpleDateFormat("h:mm:ss a", Locale.getDefault())

        resolver.query(collection, projection, selection, selectionArgs, sortOrder)?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
            val pathCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.RELATIVE_PATH)
            val dateAddedCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
            val dateModCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_MODIFIED)
            val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)

            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                val displayName = cursor.getString(nameCol) ?: continue
                val relativePath = cursor.getString(pathCol) ?: "${Environment.DIRECTORY_MUSIC}/$APP_MUSIC_FOLDER/"
                val dateAddedSec = cursor.getLong(dateAddedCol)
                val dateModSec = cursor.getLong(dateModCol)
                val effectiveSec = if (dateAddedSec > 0L) dateAddedSec else dateModSec
                val timestampMs = if (effectiveSec > 0L) effectiveSec * 1000L else System.currentTimeMillis()
                val durationMs = cursor.getLong(durationCol).coerceAtLeast(0L)
                val sizeBytes = cursor.getLong(sizeCol).coerceAtLeast(0L)

                val ext = displayName.substringAfterLast('.', "m4a")
                val format = AudioFormatOption.fromExtension(ext)
                val contentUri = ContentUris.withAppendedId(collection, id)

                val dateObj = Date(timestampMs)
                val dateGroupKey = dateKeyFormat.format(dateObj)
                val dateGroupLabel = when (dateGroupKey) {
                    todayKey -> "Today"
                    yesterdayKey -> "Yesterday"
                    else -> prettyDateFormat.format(dateObj)
                }
                val timeLabel = timeFormat.format(dateObj)

                val trimmedPath = relativePath.trimEnd('/')
                val prefix = "${Environment.DIRECTORY_MUSIC}/$APP_MUSIC_FOLDER/"
                val subfolderName = if (relativePath.startsWith(prefix)) {
                    relativePath.removePrefix(prefix).trimEnd('/').ifBlank { null }
                } else {
                    null
                }

                result += RecordingItem(
                    id = id,
                    uri = contentUri,
                    displayName = displayName,
                    format = format,
                    dateGroupKey = dateGroupKey,
                    dateGroupLabel = dateGroupLabel,
                    timeLabel = timeLabel,
                    subfolderName = subfolderName,
                    relativePath = trimmedPath,
                    timestampMillis = timestampMs,
                    durationMs = durationMs,
                    sizeBytes = sizeBytes
                )
            }
        }
        result
    }

    @Suppress("DEPRECATION")
    private fun loadLegacyRecordings(): List<RecordingItem> {
        val musicRoot = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC)
        val appDir = File(musicRoot, APP_MUSIC_FOLDER)
        if (!appDir.exists()) return emptyList()

        val todayKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val yesterdayCal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
        val yesterdayKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(yesterdayCal.time)
        val dateKeyFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val prettyDateFormat = SimpleDateFormat("EEE, MMM d, yyyy", Locale.getDefault())
        val timeFormat = SimpleDateFormat("h:mm:ss a", Locale.getDefault())

        return appDir.walkTopDown()
            .filter { it.isFile && it.extension.lowercase() in setOf("m4a", "wav", "ogg") }
            .sortedByDescending { it.lastModified() }
            .mapIndexed { idx, file ->
                val ts = file.lastModified()
                val dateObj = Date(ts)
                val dateGroupKey = dateKeyFormat.format(dateObj)
                val dateGroupLabel = when (dateGroupKey) {
                    todayKey -> "Today"
                    yesterdayKey -> "Yesterday"
                    else -> prettyDateFormat.format(dateObj)
                }
                val parentName = file.parentFile?.name?.takeIf { it != APP_MUSIC_FOLDER }
                RecordingItem(
                    id = file.absolutePath.hashCode().toLong() + idx,
                    uri = Uri.fromFile(file),
                    displayName = file.name,
                    format = AudioFormatOption.fromExtension(file.extension),
                    dateGroupKey = dateGroupKey,
                    dateGroupLabel = dateGroupLabel,
                    timeLabel = timeFormat.format(dateObj),
                    subfolderName = parentName,
                    relativePath = if (parentName != null) "Music/$APP_MUSIC_FOLDER/$parentName" else "Music/$APP_MUSIC_FOLDER",
                    timestampMillis = ts,
                    durationMs = 0L,
                    sizeBytes = file.length()
                )
            }.toList()
    }

    suspend fun renameRecording(item: RecordingItem, newBaseName: String): Boolean = withContext(Dispatchers.IO) {
        val sanitized = newBaseName.trim().replace(Regex("[/\\\\:*?\"<>|]"), "_")
        if (sanitized.isBlank()) return@withContext false
        val newDisplayName = if (sanitized.endsWith(".${item.format.extension}", ignoreCase = true)) {
            sanitized
        } else {
            "$sanitized.${item.format.extension}"
        }
        runCatching {
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, newDisplayName)
            }
            context.contentResolver.update(item.uri, values, null, null) > 0
        }.getOrDefault(false)
    }

    suspend fun deleteRecording(item: RecordingItem): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.delete(item.uri, null, null) > 0
        }.getOrDefault(false)
    }

    suspend fun saveTrimmedRecording(
        original: RecordingItem,
        trimmedTempFile: File,
        newDurationMs: Long,
        overwriteOriginal: Boolean,
        organizeByDate: Boolean
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            if (overwriteOriginal) {
                context.contentResolver.openOutputStream(original.uri, "wt")?.use { out ->
                    FileInputStream(trimmedTempFile).use { input ->
                        input.copyTo(out, bufferSize = 32 * 1024)
                        out.flush()
                    }
                } ?: error("Could not overwrite original recording")

                val values = ContentValues().apply {
                    put(MediaStore.Audio.Media.DURATION, newDurationMs)
                    put(MediaStore.Audio.Media.SIZE, trimmedTempFile.length())
                    put(MediaStore.Audio.Media.DATE_MODIFIED, System.currentTimeMillis() / 1000L)
                }
                context.contentResolver.update(original.uri, values, null, null)
                "${original.relativePath}/${original.displayName}"
            } else {
                val baseName = original.displayName.substringBeforeLast('.')
                val stamp = SimpleDateFormat("HHmmss", Locale.US).format(Date())
                val customName = "${baseName}_trim_${stamp}.${original.format.extension}"
                val nowMillis = System.currentTimeMillis()
                val dateFolder = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMillis))
                val relativeDir = if (organizeByDate) {
                    "${Environment.DIRECTORY_MUSIC}/$APP_MUSIC_FOLDER/$dateFolder"
                } else {
                    "${Environment.DIRECTORY_MUSIC}/$APP_MUSIC_FOLDER"
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val resolver = context.contentResolver
                    val values = ContentValues().apply {
                        put(MediaStore.Audio.Media.DISPLAY_NAME, customName)
                        put(MediaStore.Audio.Media.MIME_TYPE, original.format.mimeType)
                        put(MediaStore.Audio.Media.RELATIVE_PATH, relativeDir)
                        put(MediaStore.Audio.Media.IS_MUSIC, 1)
                        put(MediaStore.Audio.Media.DATE_ADDED, nowMillis / 1000L)
                        put(MediaStore.Audio.Media.DATE_MODIFIED, nowMillis / 1000L)
                        put(MediaStore.Audio.Media.DURATION, newDurationMs)
                        put(MediaStore.Audio.Media.IS_PENDING, 1)
                    }
                    val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                    val newUri = resolver.insert(collection, values)
                        ?: error("Failed to create trimmed MediaStore entry")

                    try {
                        resolver.openOutputStream(newUri)?.use { out ->
                            FileInputStream(trimmedTempFile).use { input ->
                                input.copyTo(out, bufferSize = 32 * 1024)
                                out.flush()
                            }
                        } ?: error("Failed to write trimmed output stream")

                        val done = ContentValues().apply {
                            put(MediaStore.Audio.Media.IS_PENDING, 0)
                            put(MediaStore.Audio.Media.DURATION, newDurationMs)
                        }
                        resolver.update(newUri, done, null, null)
                    } catch (e: Exception) {
                        resolver.delete(newUri, null, null)
                        throw e
                    }
                } else {
                    @Suppress("DEPRECATION")
                    val musicRoot = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC)
                    val targetDir = File(musicRoot, APP_MUSIC_FOLDER)
                    if (!targetDir.exists()) targetDir.mkdirs()
                    val outFile = File(targetDir, customName)
                    trimmedTempFile.copyTo(outFile, overwrite = true)
                    MediaScannerConnection.scanFile(
                        context,
                        arrayOf(outFile.absolutePath),
                        arrayOf(original.format.mimeType),
                        null
                    )
                }
                "$relativeDir/$customName"
            }
        }
    }
}
