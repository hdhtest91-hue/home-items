package com.family.myhome

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.util.Base64
import android.util.LruCache
import java.io.ByteArrayOutputStream
import java.io.File

// 물품 사진은 서버(구글 시트 한 칸)에 들어가야 해서 아주 작게 줄여요 (긴 변 240px, 40,000글자 이하).
object Photos {
    private const val MAX_CHARS = 39000
    private const val PREFIX = "data:image/jpeg;base64,"
    private val cache = object : LruCache<String, Bitmap>(12 * 1024 * 1024) { override fun sizeOf(key: String, v: Bitmap): Int = v.byteCount }

    // 고른 사진(주소)을 읽어서 줄이고 회전을 바로잡아 글자(data URL)로 바꿔요. 실패하면 null.
    fun toDataUrl(ctx: Context, uri: Uri): String? {
        return try {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            if (opts.outWidth <= 0 || opts.outHeight <= 0) return null
            var sample = 1
            while (opts.outWidth / sample > 960 || opts.outHeight / sample > 960) sample *= 2
            var bmp = ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) } ?: return null
            val rot = try { ctx.contentResolver.openInputStream(uri)?.use { s ->
                when (ExifInterface(s).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f; ExifInterface.ORIENTATION_ROTATE_180 -> 180f; ExifInterface.ORIENTATION_ROTATE_270 -> 270f; else -> 0f }
            } ?: 0f } catch (e: Exception) { 0f }
            if (rot != 0f) { val m = Matrix(); m.postRotate(rot); val b2 = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true); if (b2 !== bmp) bmp.recycle(); bmp = b2 }
            for (side in intArrayOf(240, 200, 160, 120)) {
                val scale = Math.min(1f, side.toFloat() / Math.max(bmp.width, bmp.height))
                val small = if (scale < 1f) Bitmap.createScaledBitmap(bmp, Math.max(1, Math.round(bmp.width * scale)), Math.max(1, Math.round(bmp.height * scale)), true) else bmp
                for (q in intArrayOf(80, 70, 60, 50, 40)) {
                    val out = ByteArrayOutputStream(); small.compress(Bitmap.CompressFormat.JPEG, q, out)
                    val s = PREFIX + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                    if (s.length <= MAX_CHARS) { if (small !== bmp) small.recycle(); bmp.recycle(); return s }
                }
                if (small !== bmp) small.recycle()
            }
            bmp.recycle(); null
        } catch (e: Exception) { null }
    }

    // 라벨 읽기용 사진: 글자가 읽히도록 긴 변 1280px로 줄이고 JPEG 글자(base64)로 바꿔요. 실패하면 null.
    fun scanJpeg(ctx: Context, uri: Uri): String? {
        return try {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            if (opts.outWidth <= 0 || opts.outHeight <= 0) return null
            var sample = 1
            while (opts.outWidth / sample > 2600 || opts.outHeight / sample > 2600) sample *= 2
            var bmp = ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) } ?: return null
            val rot = try { ctx.contentResolver.openInputStream(uri)?.use { s ->
                when (ExifInterface(s).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f; ExifInterface.ORIENTATION_ROTATE_180 -> 180f; ExifInterface.ORIENTATION_ROTATE_270 -> 270f; else -> 0f }
            } ?: 0f } catch (e: Exception) { 0f }
            val scale = Math.min(1f, 1280f / Math.max(bmp.width, bmp.height))
            if (scale < 1f || rot != 0f) { val m = Matrix(); m.postScale(scale, scale); if (rot != 0f) m.postRotate(rot); val b2 = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true); if (b2 !== bmp) bmp.recycle(); bmp = b2 }
            for (q in intArrayOf(85, 75, 65, 55)) {
                val out = ByteArrayOutputStream(); bmp.compress(Bitmap.CompressFormat.JPEG, q, out)
                val s = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                if (s.length <= 2_200_000) { bmp.recycle(); return s }
            }
            bmp.recycle(); null
        } catch (e: Exception) { null }
    }

    // 인터넷에서 고른 사진(data URL 또는 사진 파일 내용)을 목록용 작은 사진(긴 변 240px, 40,000글자 이하)으로 줄여요.
    fun shrinkToThumb(source: String): String? {
        return try {
            val i = source.indexOf("base64,"); val bytes = Base64.decode(if (i >= 0) source.substring(i + 7) else source, Base64.DEFAULT)
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
            for (side in intArrayOf(240, 200, 160, 120)) {
                val scale = Math.min(1f, side.toFloat() / Math.max(bmp.width, bmp.height))
                val small = if (scale < 1f) Bitmap.createScaledBitmap(bmp, Math.max(1, Math.round(bmp.width * scale)), Math.max(1, Math.round(bmp.height * scale)), true) else bmp
                for (q in intArrayOf(80, 70, 60, 50, 40)) {
                    val out = ByteArrayOutputStream(); small.compress(Bitmap.CompressFormat.JPEG, q, out)
                    val s = PREFIX + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                    if (s.length <= MAX_CHARS) { if (small !== bmp) small.recycle(); bmp.recycle(); return s }
                }
                if (small !== bmp) small.recycle()
            }
            bmp.recycle(); null
        } catch (e: Exception) { null }
    }

    fun bitmap(dataUrl: String): Bitmap? {
        if (dataUrl.isEmpty()) return null
        val key = dataUrl.length.toString() + ":" + dataUrl.hashCode()
        cache.get(key)?.let { return it }
        return try {
            val i = dataUrl.indexOf("base64,"); if (i < 0) return null
            val bytes = Base64.decode(dataUrl.substring(i + 7), Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.also { cache.put(key, it) }
        } catch (e: Exception) { null }
    }
}

// 카메라 앱이 사진을 저장할 파일을 잠깐 열어 주는 창구예요 (외부 라이브러리 없이 직접 만든 FileProvider 역할).
class PhotoProvider : ContentProvider() {
    companion object {
        const val AUTH = "com.family.myhome.files"
        fun dir(ctx: Context): File = File(ctx.cacheDir, "share").apply { mkdirs() }
        fun uriFor(name: String): Uri = Uri.parse("content://$AUTH/share/$name")
    }
    private fun resolve(uri: Uri): File {
        val n = uri.lastPathSegment ?: throw java.io.FileNotFoundException("no file")
        if (n.contains("/") || n.contains("..")) throw java.io.FileNotFoundException("bad name")
        return File(dir(context!!), n)
    }
    override fun onCreate(): Boolean = true
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor = ParcelFileDescriptor.open(resolve(uri), ParcelFileDescriptor.parseMode(mode))
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
        val f = resolve(uri)
        val c = MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)); c.addRow(arrayOf<Any>(f.name, f.length())); return c
    }
    override fun getType(uri: Uri): String = "image/jpeg"
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}
