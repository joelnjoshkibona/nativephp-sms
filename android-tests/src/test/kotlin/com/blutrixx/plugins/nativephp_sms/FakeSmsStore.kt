package com.blutrixx.plugins.nativephp_sms

import android.app.role.RoleManager
import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.Telephony
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf

/** The phone's SMS store as far as these tests need it: rows by id, written, read by id or by a date range, deleted. */
class FakeSmsStore : ContentProvider() {
    companion object {
        val rows = linkedMapOf<Long, ContentValues>()
        private var next = 1L

        /** This app holds the SMS role, with an empty store behind content://sms. */
        fun install(context: Context) {
            rows.clear(); next = 1L
            Robolectric.setupContentProvider(FakeSmsStore::class.java, "sms")
            shadowOf(context.getSystemService(RoleManager::class.java)).addHeldRole(RoleManager.ROLE_SMS)
        }

        /** A row another app (or the phone) wrote: no message in sms.sqlite points at it. */
        fun add(address: String, body: String, date: Long): Long =
            (next++).also { rows[it] = ContentValues().apply { put("address", address); put("body", body); put("date", date) } }

        fun of(address: String): List<Long> = rows.filter { it.value.getAsString("address") == address }.keys.toList()
    }

    override fun onCreate() = true
    override fun getType(uri: Uri): String? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri {
        val id = next++
        rows[id] = ContentValues(values ?: ContentValues())
        return ContentUris.withAppendedId(Telephony.Sms.CONTENT_URI, id)
    }

    private fun idOf(uri: Uri): Long? = uri.lastPathSegment?.toLongOrNull()

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): Cursor {
        val cols = projection ?: arrayOf(Telephony.Sms._ID, Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE)
        val id = idOf(uri)
        val picked = rows.filter { (k, v) ->
            when {
                id != null -> k == id
                selection?.contains("BETWEEN") == true && args != null -> (v.getAsLong("date") ?: 0L) in args[0].toLong()..args[1].toLong()
                else -> true
            }
        }
        return MatrixCursor(cols).apply {
            picked.forEach { (k, v) -> addRow(cols.map { if (it == Telephony.Sms._ID) k else v.get(it) }) }
        }
    }

    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?): Int {
        val row = idOf(uri)?.let { rows[it] } ?: return 0
        values?.let { row.putAll(it) }
        return 1
    }

    override fun delete(uri: Uri, selection: String?, args: Array<out String>?): Int =
        idOf(uri)?.let { if (rows.remove(it) != null) 1 else 0 } ?: 0
}
