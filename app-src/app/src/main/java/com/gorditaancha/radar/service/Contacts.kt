package com.gorditaancha.radar.service

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import com.gorditaancha.radar.engine.Phone

/**
 * Busca el número de un vendedor en tus contactos. Solo funciona si le diste
 * permiso de Contactos a la app (se pide la primera vez que tocás "Hablarle").
 * No se guarda ni se sube nada: se consulta en el momento.
 */
object Contacts {
    fun granted(ctx: Context) = ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    /** Número a partir del enlace de contacto que trae la notificación. */
    fun phoneFor(ctx: Context, contactUri: String?): String? {
        if (contactUri == null || !granted(ctx)) return null
        return runCatching {
            val id = ctx.contentResolver.query(Uri.parse(contactUri), arrayOf(ContactsContract.Contacts._ID), null, null, null)
                ?.use { if (it.moveToNext()) it.getString(0) else null } ?: return null
            numberForContactId(ctx, id)
        }.getOrNull()
    }

    /** Número a partir del nombre como aparece en WhatsApp (tiene que ser igual al de tu agenda). */
    fun phoneByName(ctx: Context, name: String?): String? {
        if (name.isNullOrBlank() || !granted(ctx)) return null
        return runCatching {
            ctx.contentResolver.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME}=?", arrayOf(name.trim()), null)
                ?.use { if (it.moveToNext()) Phone.normalize(it.getString(0)) else null }
        }.getOrNull()
    }

    private fun numberForContactId(ctx: Context, id: String): String? =
        ctx.contentResolver.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
            "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID}=?", arrayOf(id), null)
            ?.use { if (it.moveToNext()) Phone.normalize(it.getString(0)) else null }
}
