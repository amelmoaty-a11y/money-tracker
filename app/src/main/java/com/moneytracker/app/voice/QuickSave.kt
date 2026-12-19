package com.moneytracker.app.voice

import com.moneytracker.app.data.Account
import com.moneytracker.app.data.MoneyDao
import com.moneytracker.app.data.Txn
import com.moneytracker.app.data.TxnKind
import com.moneytracker.app.data.matchRule

/** Saves several spendings said at once, e.g. "صرفت 30 فطار و10 اكرامية", without opening the form for each. */
object QuickSave {
    /** Returns a short line of what was saved, or null when nothing had an amount. */
    suspend fun save(dao: MoneyDao, heard: String, items: List<String>): String? {
        val accounts = dao.accountsNow()
        if (accounts.isEmpty()) return null
        val cats = dao.categoriesNow().filter { !it.archived }
        val names = cats.map { it.name }
        // An account said anywhere in the sentence counts for every item that names none.
        val said = VoiceParser.parse(heard, names, accounts).accountId
        val fallback: Account = accounts.firstOrNull { it.note == "cash" } ?: accounts.first()
        val other = cats.firstOrNull { it.name == "أخرى" && it.parentId == null }?.id ?: cats.first().id
        val rules = dao.rulesNow()
        val saved = mutableListOf<String>()
        val now = System.currentTimeMillis()
        items.forEachIndexed { i, text ->
            val d = VoiceParser.parse(text, names, accounts)
            val amount = d.amount ?: return@forEachIndexed
            val acc = d.accountId ?: said ?: fallback.id
            val cat = d.categoryName?.let { n -> cats.firstOrNull { it.name == n }?.id }
                ?: d.merchant.takeIf { it.isNotBlank() }?.let { m -> matchRule(m, rules)?.categoryId?.takeIf { c -> cats.any { it.id == c } } }
                ?: other
            dao.insertTxn(Txn(kind = TxnKind.EXPENSE, amount = amount, accountId = acc, categoryId = cat, note = d.merchant, time = now + i))
            saved += com.moneytracker.app.ui.money(amount) + (if (d.merchant.isNotBlank()) " " + d.merchant else "")
        }
        return if (saved.isEmpty()) null else saved.joinToString("، ")
    }
}
