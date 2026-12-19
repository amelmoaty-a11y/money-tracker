package com.moneytracker.app.sms

/**
 * Built-in reader for the messages of three Egyptian banks: البنك الأهلي (NBE), CIB and
 * الأهلي الكويتي (ABK). No teaching is needed for these: every known kind of message is read here.
 * All amounts are in piasters (1/100 of a pound).
 */
object EgyptBanks {
    const val NBE = "NBE"
    const val CIB = "CIB"
    const val ABK = "ABK"

    /** Sender name as it appears on the phone -> bank. Compared without spaces, dashes or case. */
    private val SENDERS = mapOf("BANKALAHLY" to NBE, "NBE" to NBE, "CIB" to CIB, "ABKEGYPT" to ABK)

    fun bankOf(sender: String): String? = SENDERS[SmsParser.normSender(sender)]

    /** What one bank message means. */
    sealed class Msg {
        abstract val amount: Long
        open val balance: Long? get() = null
        /** Paid at a shop (card or instant payment). */
        data class Purchase(override val amount: Long, val merchant: String, override val balance: Long? = null) : Msg()
        data class Cheque(override val amount: Long, val number: String) : Msg()
        /** Cash taken out at an ATM or a branch: money moves from the bank to your cash. */
        data class Atm(override val amount: Long, val place: String, override val balance: Long? = null) : Msg()
        /** An ATM withdrawal that didn't happen and was put back. */
        data class AtmBack(override val amount: Long) : Msg()
        /** Money sent to a person (could be one of your own accounts at another bank). */
        data class ToPerson(override val amount: Long, val name: String) : Msg()
        /** Money received from a person (could be one of your own accounts at another bank). */
        data class FromPerson(override val amount: Long, val name: String) : Msg()
        /** Salary, deposit or refund. */
        data class Income(override val amount: Long, val label: String, override val balance: Long? = null) : Msg()
    }

    private const val N = "([0-9][0-9,]*(?:\\.[0-9]+)?)"
    private fun m(s: String) = SmsParser.money(s)
    private fun clean(s: String) = s.split('~').first().trim().trim('.', '،', ',', ' ')

    /** Not money moving: notices, codes, declined payments, bounced cheques, statements, offers. */
    private val SKIP = Regex(
        "رد شيك بدون دفع|رد بدون دفع|هذا الكود|كود التفعيل|سوف يتم|سيتم خصم|تم رفض|كشف حساب|الرقم السر|الحد الأدنى|OTP|declined",
        RegexOption.IGNORE_CASE,
    )

    private val ATM_PLACE = Regex(
        "ATM|\\bBR\\b|branch|\\bCA\\b|_HELWAN|^BM |National Bank of Egypt|^AIB|^ALXB|^QNB|^BK AUDI|^FABMISR|\\bMF\\b|^CIB[- ]|^ABK EGY",
        RegexOption.IGNORE_CASE,
    )

    private fun r(p: String, ignoreCase: Boolean = false) = if (ignoreCase) Regex(p, RegexOption.IGNORE_CASE) else Regex(p)

    // ---- البنك الأهلي
    private val NBE_CARD = r("تم خصم $N ?EGP من (?:بطاقة الخصم المباشر رقم|البطاقه المنتهية برقم) ?\\d+ ?عند ?(.+?) يوم ?[\\d/]+ الساع[هة] ?[\\d:]+(?: المتاح ?$N)?")
    private val NBE_CARD_OLD = r("^خصم $N EGP البطاقه \\S+ الساعه [\\d:]+ (.+?) فى ?[\\d/]+")
    private val NBE_TO = r("تحويل لحظي من حسابكم رقم \\d+ بمبلغ $N جم إلى (.+?) رقم مرجعي")
    private val NBE_FROM = r("تم إضافة تحويل لحظي لحسابكم رقم \\d+ بمبلغ $N جم من (.+?) رقم مرجعي")
    private val NBE_IN = r("تم اضاف[هة] تحويل (?:بمبلغ )?$N ?(?:EGP|جني[هة] مصر[ىي])")
    private val NBE_CHEQUE = r("خصم شيك ?(?:رقم )?(\\d+) ?بمبلغ ?$N")
    private val NBE_IPN = r("تم خصم مبلغ $N جم لحظيا .*? عند (.+?) يوم")
    private val NBE_BACK = r("تم رد مبلغ $N ?EGP .*?الذي تم خصمه من (.+)$")
    private val NBE_DEPOSIT = r("تم إيداع $N ?جنيه")

    // ---- CIB
    private val CIB_CARD = r("تم خصم (?:مبلغ )?EGP $N من (?:بطاقة الخصم المباشر المنتهية|البطاقة المنتهية) بـ \\S+ عند (.+?) في [\\d/]+ [\\d:]+(?: ، الرصيد المتاح (?:EGP )?$N)?")
    private val CIB_ATM = r("تم سحب (?:مبلغ )?EGP $N .*? من (.+?) (?:في|يوم) [\\d/]+ [\\d:]+(?: ، الرصيد المتاح EGP $N)?")
    private val CIB_DEPOSIT = r("تم إيداع مبلغ $N EGP في (.+?) في بطاقتك")
    private val CIB_OUT = r("تحويل لحظي بمبلغ $N جم من حسابك")
    private val CIB_FROM = r("تحويل لحظي بمبلغ $N جم إلى حسابك .*? من (.+?) برقم")
    private val CIB_BUY = r("عملية شراء لحظي .*? بمبلغ $N جم من (.+?) برقم مرجعي")
    private val CIB_REFUND = r("استرداد نقدي .*? من التاجر (.+?) بمبلغ $N")
    private val CIB_SALARY = r("لقد تم تحويل مبلغ EGP ?$N على حسابكم لدينا من جهة العمل")
    private val CIB_IPN_OUT = r("charged with IPN Outward for EGP $N.*? to (.+?) with reference", true)
    private val CIB_IPN_IN = r("credited with IPN Inward for EGP $N.*? from (.+?) with reference", true)
    private val CIB_CREDIT = r("credit card#?\\d+ was charged for EGP $N at (.+?) on", true)
    private val CIB_ADDED = r("تم اضافة المعاملة من (.+?) بقيمة $N")
    private val AVAILABLE = r("الرصيد المتاح (?:EGP )?$N")

    // ---- الأهلي الكويتي
    private val ABK_CARD = r("charged (?:with )?(?:EGP ?)?$N ?(?:EGP)? at (.+?) (?:CAIRO |CAIR )?(?:Egypt )?on [\\d/]+", true)
    private val ABK_BAL = r("balance (?:EGP ?)?$N", true)

    /** A notice, code, declined payment or bounced cheque: never money that moved. */
    fun isNotice(rawBody: String): Boolean = SKIP.containsMatchIn(SmsParser.normalize(rawBody))

    /** Reads one message. Null = not a money message (or a kind not known yet). */
    fun read(bank: String, rawBody: String): Msg? {
        val s = SmsParser.normalize(rawBody).replace(Regex("[\\u200E\\u200F\\u202A-\\u202E]"), "")
        if (SKIP.containsMatchIn(s)) return null
        return when (bank) {
            NBE -> nbe(s)
            CIB -> cib(s)
            ABK -> abk(s)
            else -> null
        }
    }

    private fun cardOrAtm(amount: Long, place: String, bal: Long?): Msg =
        if (ATM_PLACE.containsMatchIn(place)) Msg.Atm(amount, place, bal) else Msg.Purchase(amount, place, bal)

    private fun nbe(s: String): Msg? {
        NBE_CARD.find(s)?.let { x -> return cardOrAtm(m(x.groupValues[1]), clean(x.groupValues[2]), x.groupValues[3].takeIf { it.isNotEmpty() }?.let(::m)) }
        NBE_CARD_OLD.find(s)?.let { x -> return cardOrAtm(m(x.groupValues[1]), clean(x.groupValues[2]), null) }
        NBE_TO.find(s)?.let { x -> return Msg.ToPerson(m(x.groupValues[1]), clean(x.groupValues[2])) }
        NBE_FROM.find(s)?.let { x -> return Msg.FromPerson(m(x.groupValues[1]), clean(x.groupValues[2])) }
        NBE_IN.find(s)?.let { x ->
            val from = Regex(" من (\\S+)").find(s)?.groupValues?.get(1)
            return Msg.Income(m(x.groupValues[1]), if (from != null) "تحويل وارد من $from" else "تحويل وارد (مرتب/معاش)")
        }
        NBE_CHEQUE.find(s)?.let { x -> return Msg.Cheque(m(x.groupValues[2]), x.groupValues[1]) }
        NBE_IPN.find(s)?.let { x -> return Msg.Purchase(m(x.groupValues[1]), clean(x.groupValues[2])) }
        NBE_BACK.find(s)?.let { x ->
            val from = clean(x.groupValues[2])
            return if (ATM_PLACE.containsMatchIn(from)) Msg.AtmBack(m(x.groupValues[1])) else Msg.Income(m(x.groupValues[1]), "استرداد من $from")
        }
        NBE_DEPOSIT.find(s)?.let { x -> return Msg.Income(m(x.groupValues[1]), "إيداع في الفرع") }
        return null
    }

    private fun cib(s: String): Msg? {
        val bal = AVAILABLE.find(s)?.groupValues?.get(1)?.let(::m)
        CIB_CARD.find(s)?.let { x -> return Msg.Purchase(m(x.groupValues[1]), clean(x.groupValues[2]), bal) }
        CIB_ATM.find(s)?.let { x -> return Msg.Atm(m(x.groupValues[1]), clean(x.groupValues[2]), bal) }
        CIB_DEPOSIT.find(s)?.let { x -> return Msg.Income(m(x.groupValues[1]), "إيداع (${clean(x.groupValues[2])})", bal) }
        CIB_OUT.find(s)?.let { x -> return Msg.ToPerson(m(x.groupValues[1]), "") }
        CIB_FROM.find(s)?.let { x -> return Msg.FromPerson(m(x.groupValues[1]), clean(x.groupValues[2])) }
        CIB_BUY.find(s)?.let { x -> return Msg.Purchase(m(x.groupValues[1]), clean(x.groupValues[2]), bal) }
        CIB_REFUND.find(s)?.let { x -> return Msg.Income(m(x.groupValues[2]), "استرداد من ${clean(x.groupValues[1])}") }
        CIB_SALARY.find(s)?.let { x -> return Msg.Income(m(x.groupValues[1]), "مرتب") }
        CIB_IPN_OUT.find(s)?.let { x -> return Msg.ToPerson(m(x.groupValues[1]), clean(x.groupValues[2])) }
        CIB_IPN_IN.find(s)?.let { x -> return Msg.FromPerson(m(x.groupValues[1]), clean(x.groupValues[2])) }
        CIB_CREDIT.find(s)?.let { x -> return cardOrAtm(m(x.groupValues[1]), clean(x.groupValues[2]), null) }
        CIB_ADDED.find(s)?.let { x -> return Msg.Income(m(x.groupValues[2]), "استرداد من ${clean(x.groupValues[1])}") }
        return null
    }

    private fun abk(s: String): Msg? {
        if (!s.contains("ABK", ignoreCase = true)) return null
        val x = ABK_CARD.find(s) ?: return null
        val bal = ABK_BAL.find(s)?.groupValues?.get(1)?.let(::m)
        return cardOrAtm(m(x.groupValues[1]), clean(x.groupValues[2]), bal)
    }

    /** Shops whose spending is a mobile top-up. */
    val RECHARGE = Regex("mobile recharge|internet recharge|شحن موبايل|^mobile$|recharge", RegexOption.IGNORE_CASE)
}
