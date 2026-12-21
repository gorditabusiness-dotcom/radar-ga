package com.gorditaancha.radar.service

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap

/**
 * Fotos de las publicaciones (EXPERIMENTAL).
 *
 * Cuando alguien manda una foto, la notificación de WhatsApp trae un enlace interno
 * a la imagen para mostrar la vista previa. Si Android nos deja leerlo, guardamos una
 * miniatura chica (~480 px) dentro de la app. Si no nos deja, seguimos sin foto.
 *
 * Muchos vendedores mandan las fotos primero y el texto después ("precio por privado"),
 * así que guardamos la última foto de cada vendedor en cada grupo unos minutos y se la
 * pegamos al mensaje de venta que llegue después.
 */
object Photos {
    private const val TAG = "Photos"
    private const val MAX_SIDE = 480
    /** Cuánto esperamos el texto después de una foto suelta. */
    const val PAIR_WINDOW_MS = 15 * 60_000L

    private data class Pending(val path: String, val time: Long)
    private val pending = ConcurrentHashMap<String, Pending>()
    private val seenUris = ConcurrentHashMap<String, String>()

    private fun dir(ctx: Context) = File(ctx.filesDir, "thumbs").apply { mkdirs() }

    /** Lee la imagen de la notificación y guarda una miniatura. Devuelve la ruta o null. */
    fun save(ctx: Context, uri: Uri?, bitmap: Bitmap? = null): String? {
        if (uri != null) seenUris[uri.toString()]?.let { if (File(it).exists()) return it }
        val bmp = bitmap?.let { scale(it) } ?: uri?.let { decode(ctx, it) } ?: return null
        return try {
            val f = File(dir(ctx), "${System.currentTimeMillis()}-${(Math.random() * 1e6).toInt()}.jpg")
            FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.JPEG, 78, it) }
            if (uri != null) seenUris[uri.toString()] = f.path
            f.path
        } catch (e: Exception) { Log.w(TAG, "no pude guardar", e); null }
    }

    private fun decode(ctx: Context, uri: Uri): Bitmap? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= MAX_SIDE && bounds.outHeight / (sample * 2) >= MAX_SIDE) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }?.let { scale(it) }
    } catch (e: SecurityException) {
        Log.i(TAG, "WhatsApp no deja leer la foto: ${e.message}"); null
    } catch (e: Exception) { Log.w(TAG, "no pude leer la foto", e); null }

    private fun scale(b: Bitmap): Bitmap {
        val side = maxOf(b.width, b.height)
        if (side <= MAX_SIDE) return b
        val f = MAX_SIDE.toFloat() / side
        return Bitmap.createScaledBitmap(b, (b.width * f).toInt().coerceAtLeast(1), (b.height * f).toInt().coerceAtLeast(1), true)
    }

    private fun key(group: String, sender: String?) = "$group|${sender ?: ""}"

    /** Foto suelta (sin texto de venta): la guardamos por si el texto llega después. */
    fun remember(group: String, sender: String?, path: String, time: Long) { pending[key(group, sender)] = Pending(path, time) }

    /** La foto que mandó este vendedor en este grupo hace poco, si hay. */
    fun recent(group: String, sender: String?, now: Long): String? {
        val p = pending[key(group, sender)] ?: return null
        return if (now - p.time <= PAIR_WINDOW_MS && File(p.path).exists()) p.path else null
    }

    /** Borra miniaturas viejas que no quedaron pegadas a ninguna oportunidad. */
    fun prune(ctx: Context, keep: Set<String>, now: Long) {
        dir(ctx).listFiles()?.forEach { f ->
            val old = now - f.lastModified()
            if ((f.path !in keep && old > 2 * 3_600_000L) || old > 30L * 24 * 3_600_000L) f.delete()
        }
        pending.entries.removeIf { now - it.value.time > PAIR_WINDOW_MS }
        seenUris.entries.removeIf { !File(it.value).exists() }
    }

    /** Miniaturas ya abiertas: la lista no vuelve a leer el archivo cada vez que se redibuja. */
    private val cache = object : android.util.LruCache<String, Bitmap>(6 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    fun load(path: String?): Bitmap? = path?.let { p ->
        cache.get(p) ?: runCatching { BitmapFactory.decodeFile(p) }.getOrNull()?.also { cache.put(p, it) }
    }
}
