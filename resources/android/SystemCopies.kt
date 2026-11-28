package com.blutrixx.plugins.nativephp_sms

import android.content.ContentUris
import android.content.Context
import android.provider.Telephony
import android.util.Log

/**
 * A text moving into the vault leaves the phone's SMS store, every copy of it: the row this app wrote or imported (by its
 * id), and any other row with the same number and words within a minute of it that no message in sms.sqlite points at (a
 * copy the phone or another app wrote for the same text). A row another message still points at is never touched.
 *
 * Other SMS apps that keep their own database (Google Messages, Samsung Messages) can go on showing a copy they took
 * earlier: no app can delete from another app's files. They drop it when they next read the phone's SMS store again.
 */
object SystemCopies {
    class Text(val systemId: Long?, val address: String, val body: String, val ts: Long)

    /** Counts only, for the journal: rows asked about, rows removed, rows still there afterwards. */
    data class Outcome(val texts: Int, val removed: Int, val left: Int)

    private const val NEAR_MS = 60_000L
    private const val TAG = "NativephpSms.Copies"

    fun remove(context: Context, texts: List<Text>): Outcome {
        if (texts.isEmpty()) return Outcome(0, 0, 0)
        var removed = 0
        var left = 0
        for (t in texts) {
            for (id in copies(context, t)) removed += delete(context, id)
            left += copies(context, t).size
        }
        return Outcome(texts.size, removed, left)
    }

    /** The store rows that are this text: its own row, and unclaimed rows with the same number and words near its time. */
    private fun copies(context: Context, t: Text): Set<Long> {
        val found = mutableSetOf<Long>()
        t.systemId?.let { id -> if (exists(context, id)) found += id }
        val key = SmsPrefs.normalize(t.address)
        try {
            context.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                arrayOf(Telephony.Sms._ID, Telephony.Sms.ADDRESS, Telephony.Sms.BODY),
                "${Telephony.Sms.DATE} BETWEEN ? AND ?",
                arrayOf((t.ts - NEAR_MS).toString(), (t.ts + NEAR_MS).toString()),
                null,
            )?.use { c ->
                while (c.moveToNext()) {
                    if (c.getString(2) == t.body && SmsPrefs.normalize(c.getString(1)) == key) found += c.getLong(0)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "store read failed", e)
        }
        return found.filterTo(mutableSetOf()) { it == t.systemId || !claimed(context, it) }
    }

    private fun exists(context: Context, id: Long): Boolean = try {
        context.contentResolver.query(ContentUris.withAppendedId(Telephony.Sms.CONTENT_URI, id), arrayOf(Telephony.Sms._ID), null, null, null)
            ?.use { it.moveToFirst() } ?: false
    } catch (e: Exception) {
        false
    }

    /** Another message in sms.sqlite is this row: it stays. */
    private fun claimed(context: Context, id: Long): Boolean =
        SmsDb.get(context).rawQuery("SELECT 1 FROM messages WHERE system_id = ? LIMIT 1", arrayOf(id.toString())).use { it.moveToFirst() }

    private fun delete(context: Context, id: Long): Int = try {
        context.contentResolver.delete(ContentUris.withAppendedId(Telephony.Sms.CONTENT_URI, id), null, null)
    } catch (e: Exception) {
        Log.w(TAG, "store delete failed", e)
        0
    }
}
