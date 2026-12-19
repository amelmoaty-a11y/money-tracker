package com.moneytracker.app

import com.moneytracker.app.sms.EgyptBanks
import com.moneytracker.app.sms.EgyptBanks.Msg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Built-in reading of البنك الأهلي، CIB and الأهلي الكويتي messages (example numbers, not real ones). */
class EgyptBanksTest {
    private fun nbe(s: String) = EgyptBanks.read(EgyptBanks.NBE, s)
    private fun cib(s: String) = EgyptBanks.read(EgyptBanks.CIB, s)
    private fun abk(s: String) = EgyptBanks.read(EgyptBanks.ABK, s)

    @Test fun senders() {
        assertEquals(EgyptBanks.NBE, EgyptBanks.bankOf("BanK-AlAhly"))
        assertEquals(EgyptBanks.CIB, EgyptBanks.bankOf("CIB"))
        assertEquals(EgyptBanks.ABK, EgyptBanks.bankOf("ABK-Egypt"))
        assertNull(EgyptBanks.bankOf("Vodafone"))
    }

    @Test fun nbeCardPurchaseWithBalance() {
        val m = nbe("تم خصم 155.00EGP من بطاقة الخصم المباشر رقم 1111 عند MONGINIS SWEETS يوم 08/05 الساعه 16:55 المتاح 17995.42 جم للمزيد إتصل ب 19623") as Msg.Purchase
        assertEquals(15500L, m.amount); assertEquals("MONGINIS SWEETS", m.merchant); assertEquals(1799542L, m.balance)
    }

    @Test fun nbeAtm() {
        val m = nbe("تم خصم 3000.00EGP من بطاقة الخصم المباشر رقم 1111 عند NBE ATM510 يوم 12/05 الساعه 11:40 المتاح 20295.42 جم للمزيد إتصل ب 19623")
        assertTrue(m is Msg.Atm); assertEquals(300000L, m!!.amount)
    }

    @Test fun nbeOldFormat() {
        val m = nbe("خصم 5499.00 EGP البطاقه 1111 الساعه 20:59 CARREFOUR MAADI EFT فى22/03") as Msg.Purchase
        assertEquals(549900L, m.amount); assertEquals("CARREFOUR MAADI EFT", m.merchant)
    }

    @Test fun nbeTransfers() {
        val out = nbe("تم تنفيذ تحويل لحظي من حسابكم رقم 0000 بمبلغ 1500 جم إلى MOHAMED A**** رقم مرجعي 123456 يوم 04-17 الساعة 22:30 للمزيد اتصل بـ 19623") as Msg.ToPerson
        assertEquals(150000L, out.amount); assertEquals("MOHAMED A****", out.name)
        val inn = nbe("تم إضافة تحويل لحظي لحسابكم رقم 0000 بمبلغ 3065 جم من TAREK GAMAL رقم مرجعي 123 يوم 06-01 الساعة 13:34 للمزيد اتصل بـ 19623") as Msg.FromPerson
        assertEquals(306500L, inn.amount)
        val salary = nbe("تم اضافه تحويل  24730 EGP   لحساب  0000  مرجع  599INAR252120IRL") as Msg.Income
        assertEquals(2473000L, salary.amount)
    }

    @Test fun nbeChequeAndBounced() {
        val c = nbe("تم خصم شيك1792 بمبلغ19500EGP من حساب 0000 يوم 2025/04/03 .") as Msg.Cheque
        assertEquals(1950000L, c.amount); assertEquals("1792", c.number)
        assertNull(nbe("تم رد شيك بدون دفع 1065 بمبلغ 47125 EGP مسحوب على حساب 0000 يوم 25/09/2025 .يرجى زيارة أقرب فرع"))
    }

    @Test fun nbeRefund() {
        assertTrue(nbe("تم رد مبلغ 2000.00EGP للبطاقه المنتهية برقم 1111 الساعه 16:57 بتاريخ 01/02 الذي تم خصمه من NBE ATM159") is Msg.AtmBack)
        assertTrue(nbe("تم رد مبلغ 4899.00EGP لبطاقه الخصم المباشر رقم 1111 الساعه 19:08 يوم 17/05 الذي تم خصمه من DREAM TELECOM") is Msg.Income)
    }

    @Test fun cibCardAndAtm() {
        val p = cib("تم خصم مبلغ  EGP 97.00 من بطاقة الخصم المباشر المنتهية بـ **2222 عند GEIDEAE Makhabez Galax في 21/11/24 08:38 ، الرصيد المتاح 1126.15 EGP") as Msg.Purchase
        assertEquals(9700L, p.amount); assertEquals("GEIDEAE Makhabez Galax", p.merchant); assertEquals(112615L, p.balance)
        val a = cib("تم سحب مبلغ  EGP 2000.00  من بطاقة الخصم المباشر المنتهية بـ **2222 من CIB Zahraa El Maadi BR في 02/01/26 11:09 ، الرصيد المتاح EGP 15152.95") as Msg.Atm
        assertEquals(200000L, a.amount); assertEquals(1515295L, a.balance)
    }

    @Test fun cibInstantAndSalary() {
        assertTrue(cib("يرجى العلم انه تم تنفيذ تحويل لحظي بمبلغ 200.00 جم من حسابك المنتهي بـ ********0000 برقم مرجعي abc بتاريخ 01-01-2026 06:45 للمزيد، برجاء الاتصال بـ 19666") is Msg.ToPerson)
        val buy = cib("يرجى العلم انه تم تنفيذ عملية شراء لحظي من حسابك المنتهي بـ ********0000 بمبلغ 142.86 جم من Mobile Recharge برقم مرجعي abc بتاريخ 03-01-2026 14:34 الرصيد المتاح 9992.05 جم للمزيد") as Msg.Purchase
        assertTrue(EgyptBanks.RECHARGE.containsMatchIn(buy.merchant)); assertEquals(999205L, buy.balance)
        val sal = cib("عميلنا العزيز لقد تم تحويل مبلغ EGP120,037.53 على حسابكم لدينا من جهة العمل") as Msg.Income
        assertEquals(12003753L, sal.amount)
        // A notice of money that will come later is not money yet.
        assertNull(cib("عميلنا العزيز سوف يتم تحويل مبلغ EGP120,037.53 على حسابكم لدينا من جهة العمل بتاريخ حق 01/06/2025"))
        assertNull(cib("تم رفض المعاملة على بطاقتك المنتهية بـ **2222 بقيمة 1800.00 EGP لعدم إدخال الرقم السري"))
    }

    @Test fun offersAreIgnored() {
        assertNull(cib("امتيازات حصرية بانتظارك! استمتع بخصم حصري ١٥٪ بحد أقصى ١,٠٠٠ جم"))
    }

    @Test fun abk() {
        val m = abk("Your ABK-Egypt Debit Card **3333 was charged EGP 9870.35 at HOMZMART CAIRO Egypt on 07/05/23.New avail. balance EGP 35366.26 .For queries call 19322") as Msg.Purchase
        assertEquals(987035L, m.amount); assertEquals("HOMZMART", m.merchant); assertEquals(3536626L, m.balance)
        assertTrue(abk("Your ABK-Egypt Debit Card **3333 was charged with 2000.00EGP at ABK EGY Maadi CAIRO Egypt on 30/07/22.New Balance 114829.95EGP.For queries call 19322") is Msg.Atm)
    }
}
