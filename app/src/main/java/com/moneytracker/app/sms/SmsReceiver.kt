package com.moneytracker.app.sms

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Telephony
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.moneytracker.app.MainActivity
import com.moneytracker.app.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Called by Android for every new SMS. Only senders you taught are looked at; OTPs are dropped. */
class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val parts = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        val bySender = parts.groupBy { it.originatingAddress ?: "" }
        val pending = goAsync()
        val app = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val outcomes = bySender.mapNotNull { (sender, msgs) ->
                    runCatching {
                        SmsProcessor.process(app, sender, msgs.joinToString("") { it.messageBody ?: "" }, System.currentTimeMillis())
                    }.getOrNull()
                }
                SmsNotify.show(app, outcomes)
            } finally {
                pending.finish()
            }
        }
    }
}

/** One message from your inbox, for the teach screen. OTPs are never listed. */
data class InboxSms(val sender: String, val body: String, val time: Long)

/** Recent inbox messages, newest first, without OTPs. Only used while you teach the app. */
fun recentInbox(c: Context, limit: Int = 300): List<InboxSms> {
    if (!SmsScanner.hasPermission(c)) return emptyList()
    val out = mutableListOf<InboxSms>()
    c.contentResolver.query(
        Uri.parse("content://sms/inbox"), arrayOf("address", "body", "date"), null, null, "date DESC",
    )?.use { cur ->
        while (cur.moveToNext() && out.size < limit) {
            val a = cur.getString(0) ?: continue
            val b = cur.getString(1) ?: continue
            if (SmsParser.isOtp(b)) continue
            out += InboxSms(a, b, cur.getLong(2))
        }
    }
    return out
}

/** Catches up on bank SMS that arrived while the app was closed (only messages after you switched SMS reading on). */
object SmsScanner {
    private const val PREFS = "sms"
    private const val KEY_LAST = "lastScan"

    fun hasPermission(c: Context) =
        ContextCompat.checkSelfPermission(c, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(c, Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED

    /** Called once when you switch SMS reading on: older messages are never imported. */
    fun startFromNow(c: Context) {
        val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (p.getLong(KEY_LAST, 0L) == 0L) p.edit().putLong(KEY_LAST, System.currentTimeMillis()).apply()
    }

    suspend fun scan(c: Context) {
        if (!hasPermission(c) || !com.moneytracker.app.data.Settings.smsEnabled(c)) return
        if (!historyDone(c)) { importHistory(c); return }
        val senders = SmsProcessor.senders(com.moneytracker.app.data.AppDatabase.get(c).dao())
        startFromNow(c)
        val prefs = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val last = prefs.getLong(KEY_LAST, System.currentTimeMillis())
        var newest = last
        val outcomes = mutableListOf<Outcome>()
        c.contentResolver.query(
            Uri.parse("content://sms/inbox"),
            arrayOf("address", "body", "date"),
            "date > ?", arrayOf(last.toString()), "date ASC",
        )?.use { cur ->
            while (cur.moveToNext()) {
                val address = cur.getString(0) ?: continue
                val date = cur.getLong(2)
                if (date > newest) newest = date
                if (SmsParser.normSender(address) !in senders && EgyptBanks.bankOf(address) == null) continue
                val body = cur.getString(1) ?: continue
                runCatching { SmsProcessor.process(c, address, body, date) }.getOrNull()?.let { outcomes += it }
            }
        }
        prefs.edit().putLong(KEY_LAST, newest).apply()
        SmsNotify.show(c, outcomes)
    }
}

/** Reading all your old bank messages once, and its progress for the screen. */
object HistoryImport {
    @Volatile var running = false
    @Volatile var done = 0
    @Volatile var total = 0
}

private const val KEY_HISTORY = "historyDone"

fun historyDone(c: Context) = c.getSharedPreferences("sms", Context.MODE_PRIVATE).getBoolean(KEY_HISTORY, false)

/**
 * Reads every old message from البنك الأهلي، CIB and الأهلي الكويتي in your inbox, oldest first.
 * Messages already counted are skipped, so running it again is safe. Afterwards each bank account's
 * starting balance is set so the app's balance matches the bank's last reported balance.
 * Returns how many entries were added.
 */
suspend fun importHistory(c: Context): Int {
    if (!SmsScanner.hasPermission(c) || HistoryImport.running) return 0
    HistoryImport.running = true
    try {
        val dao = com.moneytracker.app.data.AppDatabase.get(c).dao()
        val before = dao.transactionsNow().size
        val msgs = mutableListOf<InboxSms>()
        c.contentResolver.query(
            Uri.parse("content://sms/inbox"), arrayOf("address", "body", "date"), null, null, "date ASC",
        )?.use { cur ->
            while (cur.moveToNext()) {
                val a = cur.getString(0) ?: continue
                if (EgyptBanks.bankOf(a) == null) continue
                val b = cur.getString(1) ?: continue
                msgs += InboxSms(a, b, cur.getLong(2))
            }
        }
        HistoryImport.total = msgs.size
        HistoryImport.done = 0
        var newest = 0L
        for (m in msgs) {
            runCatching { SmsProcessor.process(c, m.sender, m.body, m.time, history = true) }
            if (m.time > newest) newest = m.time
            HistoryImport.done++
        }
        // Starting balances: the bank's last balance minus everything recorded up to that message.
        val txns = dao.transactionsNow()
        for (a in dao.accountsNow()) {
            if (!a.note.startsWith("bank:")) continue
            val bank = a.bankBalance ?: continue
            val upTo = txns.filter { it.time <= (a.bankBalanceTime ?: Long.MAX_VALUE) }
            val moved = com.moneytracker.app.data.balances(listOf(a.copy(openingBalance = 0)), upTo)[a.id] ?: 0L
            dao.updateAccount(a.copy(openingBalance = bank - moved))
        }
        val p = c.getSharedPreferences("sms", Context.MODE_PRIVATE)
        p.edit().putBoolean(KEY_HISTORY, true)
            .putLong("lastScan", maxOf(newest, p.getLong("lastScan", 0L), System.currentTimeMillis())).apply()
        return dao.transactionsNow().size - before
    } finally {
        HistoryImport.running = false
    }
}

object SmsNotify {
    private const val CHANNEL = "to_check"

    fun show(c: Context, outcomes: List<Outcome>) {
        val lines = outcomes.flatMap {
            listOfNotNull(it.duplicate?.let { d -> "راجع: $d" }, it.budget?.let { b -> "الميزانية: $b" }, it.toCheck?.let { t -> "راجع: $t" }, it.mismatch?.let { m -> "الرصيد: $m" })
        }
        if (lines.isEmpty()) return
        if (ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "رسايل بنك محتاجة مراجعة", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(
            c, 0, Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(c, CHANNEL)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle("مصاريفي")
            .setContentText(lines.first())
            .setStyle(NotificationCompat.BigTextStyle().bigText(lines.joinToString("\n")))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(c).notify((System.currentTimeMillis() % 100000).toInt(), n) }
    }
}
