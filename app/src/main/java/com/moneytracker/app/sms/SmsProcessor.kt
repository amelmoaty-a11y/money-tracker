package com.moneytracker.app.sms

import android.content.Context
import com.moneytracker.app.data.Account
import com.moneytracker.app.data.AppDatabase
import com.moneytracker.app.data.BudgetMath
import com.moneytracker.app.data.Duplicates
import com.moneytracker.app.data.MoneyDao
import com.moneytracker.app.data.SeenSms
import com.moneytracker.app.data.Settings
import com.moneytracker.app.data.Txn
import com.moneytracker.app.data.TxnKind
import com.moneytracker.app.data.balances
import com.moneytracker.app.data.bankExpected
import com.moneytracker.app.data.matchRule
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.security.MessageDigest

/** What happened after handling one SMS, used for the phone notification. */
data class Outcome(val toCheck: String? = null, val mismatch: String? = null, val budget: String? = null, val duplicate: String? = null)

object SmsProcessor {
    private val lock = Mutex()
    private const val MIN = 60_000L

    /** Kind of a template that only tells the balance. */
    const val BALANCE = "BALANCE"

    /** Senders you taught the app. Messages from anyone else are never looked at. */
    suspend fun senders(dao: MoneyDao): Set<String> = dao.templatesNow().map { SmsParser.normSender(it.sender) }.toSet()

    /** Entry point for every incoming SMS. */
    suspend fun process(context: Context, sender: String, body: String, time: Long, again: Boolean = false, history: Boolean = false): Outcome? {
        if (!Settings.smsEnabled(context)) return null
        // 1. OTPs are dropped right here: nothing about them is stored, logged or shown.
        if (SmsParser.isOtp(body)) return null
        val dao = AppDatabase.get(context).dao()
        // 2. Only the built-in banks (الأهلي، CIB، الأهلي الكويتي) and senders you taught are read.
        val ns = SmsParser.normSender(sender)
        val bank = EgyptBanks.bankOf(sender)?.takeIf { b -> dao.accountsNow().any { it.note == "bank:$b" } }
        if (bank == null && ns !in senders(dao)) return null
        return lock.withLock {
            // 3. Each exact message is handled once (repeated identical SMS are ignored).
            if (dao.markSeen(SeenSms(sha256("$ns|$body"))) == -1L && !again) return@withLock null
            val before = dao.transactionsNow().map { it.id }.toSet()
            val h = Handler(dao, sender, body, time, Settings.balanceCheck(context) && !history)
            val out = try {
                if (bank != null) h.handleBuiltIn(bank) else h.handle(SmsParser.read(sender, body, dao.templatesNow()))
            } catch (e: Exception) {
                // Never lose a bank message silently: put it in To check so you can fix it by hand.
                h.failed()
            }
            var res = out
            if (history) return@withLock res
            if (Settings.duplicateCheck(context)) {
                Duplicates.tidy(dao)
                val dup = dao.transactionsNow()
                    .filter { it.source == "SMS" && it.kind == TxnKind.EXPENSE && it.id !in before }
                    .firstNotNullOfOrNull { Duplicates.check(dao, it) }
                if (dup != null) res = (res ?: Outcome()).copy(duplicate = dup)
            }
            if (Settings.budgetsEnabled(context)) {
                val budgets = dao.budgetsNow()
                val all = dao.transactionsNow()
                val month = BudgetMath.payMonth(Settings.payday(context))
                val warn = all.filter { it.id !in before && it.kind == TxnKind.EXPENSE && it.amount > 0 }
                    .firstNotNullOfOrNull { t -> BudgetMath.warning(t, null, budgets, all, month, BudgetMath.parentsOf(dao.categoriesNow())) }
                if (warn != null) res = (res ?: Outcome()).copy(budget = warn)
            }
            res
        }
    }

    private fun sha256(s: String): String =
        MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    private class Handler(val dao: MoneyDao, val sender: String, val body: String, val time: Long, val balanceCheck: Boolean) {
        suspend fun cat(name: String): Long? = dao.categoriesNow().filter { it.name == name && !it.archived }.minByOrNull { if (it.parentId == null) 0 else 1 }?.id
            ?: dao.categoriesNow().firstOrNull { !it.archived && it.parentId == null && (it.name == "أخرى" || it.name == "Other") }?.id
            ?: dao.categoriesNow().firstOrNull { !it.archived }?.id

        suspend fun accountFor(id: Long?): Account? = dao.accountsNow().firstOrNull { it.id == id }

        fun sms(kind: String, amount: Long, account: Account, review: String? = null) = Txn(
            kind = kind, amount = amount, accountId = account.id, time = time, source = "SMS",
            smsAmount = amount, review = review, smsText = body, smsSender = sender,
        )

        suspend fun insert(t: Txn): Txn = t.copy(id = dao.insertTxn(t))

        suspend fun recent(window: Long) = dao.smsTxnsSince(time - window).filter { it.time <= time + window }

        suspend fun checkBalance(a: Account, bank: Long?): String? {
            if (bank == null) return null
            dao.setBankBalance(a.id, bank, time)
            if (!balanceCheck) return null
            val txns = dao.transactionsNow()
            val app = balances(dao.accountsNow(), txns)[a.id] ?: 0L
            // Count anything recorded after this message (e.g. read late) on top of the bank's number.
            val expected = bankExpected(a.copy(bankBalance = bank, bankBalanceTime = time), txns) ?: bank
            return if (app != expected) "${a.name}: البنك بيقول ${fmt(expected)} والبرنامج ${fmt(app)}" else null
        }

        suspend fun handle(r: Reading?): Outcome? {
            if (r == null) {
                // From a bank you taught, but a kind of message it hasn't seen: ask you, so you can teach it.
                if (!SmsParser.looksLikeMoney(body)) return null
                val a = dao.templatesNow().firstOrNull { SmsParser.normSender(it.sender) == SmsParser.normSender(sender) }
                    ?.let { accountFor(it.accountId) } ?: dao.accountsNow().firstOrNull() ?: return null
                insert(sms(TxnKind.EXPENSE, 0, a, "رسالة جديدة من $sender مش فاهمها. صلّحها هنا أو دوس \"علّمني الرسالة دي\".").copy(categoryId = cat("أخرى")))
                return Outcome(toCheck = "رسالة جديدة من $sender")
            }
            val t = r.template
            val account = accountFor(t.accountId) ?: return null
            val amount = r.amount
            if (t.kind == BALANCE || amount == null || amount <= 0) {
                return Outcome(mismatch = checkBalance(account, r.balance))
            }
            val out = when (t.kind) {
                TxnKind.INCOME -> {
                    insert(sms(TxnKind.INCOME, amount, account).copy(note = r.merchant ?: t.name, merchant = r.merchant))
                    Outcome()
                }
                TxnKind.TRANSFER -> {
                    val to = accountFor(t.toAccountId)
                    if (to == null) {
                        insert(sms(TxnKind.EXPENSE, amount, account, "فلوس خرجت من ${account.name}: اتصرفت في إيه؟").copy(categoryId = cat("أخرى")))
                        Outcome(toCheck = "${account.name} ${fmt(amount)}")
                    } else {
                        // The other account's bank may have already told about the same move.
                        val same = recent(30 * MIN).any { it.kind == TxnKind.TRANSFER && it.amount == amount && it.accountId == account.id && it.toAccountId == to.id }
                        if (!same) insert(sms(TxnKind.TRANSFER, amount, account).copy(toAccountId = to.id, note = t.name))
                        Outcome()
                    }
                }
                else -> {
                    val merchant = r.merchant
                    when {
                        merchant != null -> purchase(account, amount, merchant)
                        t.categoryId != null && dao.categoriesNow().any { it.id == t.categoryId && !it.archived } -> {
                            insert(sms(TxnKind.EXPENSE, amount, account).copy(categoryId = t.categoryId, note = t.name))
                            Outcome()
                        }
                        else -> {
                            insert(sms(TxnKind.EXPENSE, amount, account, "فلوس خرجت من ${account.name}: اتصرفت في إيه؟").copy(categoryId = cat("أخرى")))
                            Outcome(toCheck = "${account.name} ${fmt(amount)}")
                        }
                    }
                }
            }
            return out.copy(mismatch = checkBalance(account, r.balance))
        }

        /** Messages of البنك الأهلي، CIB والأهلي الكويتي, read without teaching. */
        suspend fun handleBuiltIn(bankKey: String): Outcome? {
            val accounts = dao.accountsNow()
            val acct = accounts.firstOrNull { it.note == "bank:$bankKey" } ?: return null
            val msg = EgyptBanks.read(bankKey, body)
            if (msg == null) {
                // A money message of a kind not known yet: ask you about it. Offers and notices are ignored.
                if (EgyptBanks.isNotice(body) || !LOOKS_LIKE_TXN.containsMatchIn(SmsParser.normalize(body))) return null
                insert(sms(TxnKind.EXPENSE, 0, acct, "رسالة من ${acct.name} مش فاهمها: راجعها واكتب المبلغ.").copy(categoryId = cat("أخرى")))
                return Outcome(toCheck = "رسالة جديدة من ${acct.name}")
            }
            if (msg.amount <= 0) return Outcome(mismatch = checkBalance(acct, msg.balance))
            val cash = accounts.firstOrNull { it.note == "cash" } ?: accounts.firstOrNull { it.kind == com.moneytracker.app.data.AccountKind.CASH }
            val day3 = 3 * 24 * 60 * MIN
            val out: Outcome = when (msg) {
                is EgyptBanks.Msg.Purchase ->
                    if (EgyptBanks.RECHARGE.containsMatchIn(msg.merchant)) {
                        insert(sms(TxnKind.EXPENSE, msg.amount, acct).copy(categoryId = cat(RECHARGE_CAT), merchant = msg.merchant, note = "شحن موبايل"))
                        Outcome()
                    } else purchase(acct, msg.amount, msg.merchant)
                is EgyptBanks.Msg.Cheque -> {
                    insert(sms(TxnKind.EXPENSE, msg.amount, acct).copy(categoryId = cat("شيكات"), note = "شيك رقم ${msg.number}"))
                    Outcome()
                }
                is EgyptBanks.Msg.Atm -> {
                    if (cash != null) insert(sms(TxnKind.TRANSFER, msg.amount, acct).copy(toAccountId = cash.id, note = "سحب كاش", merchant = msg.place))
                    else insert(sms(TxnKind.EXPENSE, msg.amount, acct, "سحب كاش: صرفته في إيه؟").copy(categoryId = cat("أخرى"), merchant = msg.place))
                    Outcome()
                }
                is EgyptBanks.Msg.AtmBack -> {
                    if (cash != null) insert(sms(TxnKind.TRANSFER, msg.amount, cash).copy(toAccountId = acct.id, note = "سحب كاش ما تمش واترد"))
                    else insert(sms(TxnKind.INCOME, msg.amount, acct).copy(note = "سحب كاش ما تمش واترد"))
                    Outcome()
                }
                is EgyptBanks.Msg.ToPerson -> {
                    // Same amount arrived in one of your other banks within 3 days: a move between your own accounts.
                    val mate = recent(day3).filter {
                        it.kind == TxnKind.INCOME && it.amount == msg.amount && it.accountId != acct.id && it.note.startsWith(FROM_NOTE)
                    }.minByOrNull { kotlin.math.abs(it.time - time) }
                    if (mate != null) {
                        dao.updateTxn(mate.copy(kind = TxnKind.TRANSFER, accountId = acct.id, toAccountId = mate.accountId, note = OWN_NOTE, review = null, categoryId = null))
                        Outcome()
                    } else {
                        val who = msg.name.ifBlank { "حد (إنستاباي)" }
                        insert(
                            sms(TxnKind.EXPENSE, msg.amount, acct, "اتحوّل ${fmt(msg.amount)} لـ $who: اتصرفوا في إيه؟")
                                .copy(categoryId = cat(TO_PERSON_CAT), note = TO_NOTE + who, merchant = msg.name.ifBlank { null }),
                        )
                        Outcome(toCheck = "تحويل ${fmt(msg.amount)} من ${acct.name}")
                    }
                }
                is EgyptBanks.Msg.FromPerson -> {
                    val mate = recent(day3).filter {
                        it.kind == TxnKind.EXPENSE && it.amount == msg.amount && it.accountId != acct.id && it.note.startsWith(TO_NOTE)
                    }.minByOrNull { kotlin.math.abs(it.time - time) }
                    if (mate != null) {
                        dao.updateTxn(mate.copy(kind = TxnKind.TRANSFER, toAccountId = acct.id, note = OWN_NOTE, review = null, categoryId = null, merchant = null))
                    } else {
                        insert(sms(TxnKind.INCOME, msg.amount, acct).copy(note = FROM_NOTE + msg.name, merchant = msg.name))
                    }
                    Outcome()
                }
                is EgyptBanks.Msg.Income -> {
                    insert(sms(TxnKind.INCOME, msg.amount, acct).copy(note = msg.label))
                    Outcome()
                }
            }
            return out.copy(mismatch = checkBalance(acct, msg.balance))
        }

        suspend fun failed(): Outcome? {
            val a = dao.accountsNow().firstOrNull() ?: return null
            dao.insertTxn(
                Txn(kind = TxnKind.EXPENSE, amount = 0, accountId = a.id, time = time, source = "SMS", review = "مقدرتش أقرا رسالة البنك دي: راجعها واكتب المبلغ.", smsText = body, smsSender = sender, categoryId = cat("أخرى")),
            )
            return Outcome(toCheck = "رسالة بنك مقدرتش أقراها")
        }

        suspend fun purchase(from: Account, amount: Long, merchant: String): Outcome {
            val rule = matchRule(merchant, dao.rulesNow())
            val known = rule != null && dao.categoriesNow().any { it.id == rule.categoryId && !it.archived }
            insert(
                sms(TxnKind.EXPENSE, amount, from, if (known) null else "محل جديد: اختار نوعه مرة واحدة وأنا هفتكره.")
                    .copy(categoryId = if (known) rule!!.categoryId else cat("أخرى"), merchant = merchant),
            )
            return if (known) Outcome() else Outcome(toCheck = "$merchant ${fmt(amount)}")
        }
    }

    fun fmt(p: Long): String = com.moneytracker.app.ui.egp(p)

    const val RECHARGE_CAT = "شحن موبايل وخطوط"
    const val TO_PERSON_CAT = "تحويل لحد تاني"
    const val TO_NOTE = "تحويل إلى "
    const val FROM_NOTE = "تحويل من "
    const val OWN_NOTE = "تحويل بين حساباتي"
    private val LOOKS_LIKE_TXN = Regex("^(?:يرجى العلم انه )?تم (?:خصم|سحب|تحويل|تنفيذ|إضافة|اضافة|اضافه|إيداع|ايداع|رد)|was (?:charged|credited)", RegexOption.IGNORE_CASE)
}
