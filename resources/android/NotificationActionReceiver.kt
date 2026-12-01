package com.blutrixx.plugins.nativephp_sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.RemoteInput
import org.json.JSONObject
import java.util.UUID

/**
 * Reply, Mark as read and Copy code on a message notification, without opening the app. A reply is sent like any text
 * (SmsSender: its row, one status, the journal) and marks the conversation read, which clears its notification.
 */
class NotificationActionReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION_REPLY = "com.blutrixx.plugins.nativephp_sms.REPLY"
        const val ACTION_MARK_READ = "com.blutrixx.plugins.nativephp_sms.MARK_READ"
        const val ACTION_COPY_CODE = "com.blutrixx.plugins.nativephp_sms.COPY_CODE"
        const val ACTION_DISMISSED = "com.blutrixx.plugins.nativephp_sms.DISMISSED"
        private const val TAG = "NativephpSms.Action"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_COPY_CODE) {
            intent.getStringExtra(SmsNotifier.EXTRA_CODE)?.let { copyCode(context.applicationContext, it) }
            return
        }
        val threadId = intent.getStringExtra(SmsNotifier.EXTRA_THREAD) ?: return
        val address = intent.getStringExtra(SmsNotifier.EXTRA_ADDRESS) ?: ""
        val text = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(SmsNotifier.REPLY_KEY)?.toString()?.trim().orEmpty()
        val app = context.applicationContext
        val upto = intent.getLongExtra(SmsNotifier.EXTRA_UPTO, Long.MAX_VALUE)
        val pending = goAsync()
        Background.executor.execute {
            try {
                if (intent.action == ACTION_DISMISSED) dismissed(app, threadId, upto)
                else handle(app, intent.action, threadId, address, text)
            } finally {
                pending.finish()
            }
        }
    }

    /**
     * Copy code: the code on the clipboard, marked sensitive (Android 13+ hides it in its own "Copied" preview, which it
     * shows itself; before that a short toast says so). The notification stays; nothing is logged.
     */
    internal fun copyCode(context: Context, code: String) {
        val clip = android.content.ClipData.newPlainText("code", code)
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            clip.description.extras = android.os.PersistableBundle().apply { putBoolean(android.content.ClipDescription.EXTRA_IS_SENSITIVE, true) }
        }
        context.getSystemService(android.content.ClipboardManager::class.java)?.setPrimaryClip(clip)
        if (android.os.Build.VERSION.SDK_INT < 33) android.widget.Toast.makeText(context, "Code copied", android.widget.Toast.LENGTH_SHORT).show()
    }

    /**
     * The notification was swiped away (or cleared with Clear all): the conversation is marked read, here and in the
     * phone's SMS store, unless the setting is off. A text newer than the ones it showed (it came as it was swiped)
     * leaves the conversation unread, so it is never marked read unseen. Nothing to cancel: it is already gone.
     */
    internal fun dismissed(context: Context, threadId: String, upto: Long) {
        try {
            if (SmsDb.setting(context, SmsNotifier.DISMISS_READ_KEY) == "off") return
            val newer = SmsDb.get(context).rawQuery(
                "SELECT 1 FROM messages WHERE thread_id = ? AND direction = 'in' AND read = 0 AND ts > ? LIMIT 1", arrayOf(threadId, upto.toString()),
            ).use { it.moveToFirst() }
            if (newer) return
            StoreWrites.saveThread(context, threadId, mapOf("read" to true))
            EventJournal.append(context, "notification_dismissed", JSONObject().put("thread", threadId))
        } catch (e: StoreWrites.NotFound) {
            // the conversation went meanwhile (deleted, hidden): nothing to mark
        } catch (e: Exception) {
            Log.e(TAG, "dismiss failed", e)
            EventJournal.append(context, "notification_action_failed", JSONObject().put("action", ACTION_DISMISSED).put("error", e.message ?: e.javaClass.simpleName))
        }
    }

    internal fun handle(context: Context, action: String?, threadId: String, address: String, text: String) {
        try {
            when (action) {
                ACTION_REPLY -> {
                    if (text.isNotEmpty() && address.isNotEmpty()) {
                        SmsSender.send(context, address, text, UUID.randomUUID().toString(), SmsSender.lastSubscription(context, threadId))
                        EventJournal.append(context, "notification_reply", JSONObject().put("thread", threadId).put("body_len", text.length))
                    }
                    StoreWrites.saveThread(context, threadId, mapOf("read" to true))
                }
                ACTION_MARK_READ -> StoreWrites.saveThread(context, threadId, mapOf("read" to true))
            }
        } catch (e: Exception) {
            Log.e(TAG, "notification action failed", e)
            EventJournal.append(context, "notification_action_failed", JSONObject().put("action", action ?: "").put("error", e.message ?: e.javaClass.simpleName))
        } finally {
            SmsNotifier.cancelThread(context, threadId)
        }
    }

}
