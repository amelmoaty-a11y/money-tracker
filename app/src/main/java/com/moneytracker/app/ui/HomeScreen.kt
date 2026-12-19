package com.moneytracker.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moneytracker.app.R
import com.moneytracker.app.data.AccountKind
import com.moneytracker.app.data.HomeLayout
import com.moneytracker.app.data.MoneyDao
import com.moneytracker.app.data.TxnKind
import com.moneytracker.app.data.balances
import com.moneytracker.app.data.bankExpected

@Composable
fun HomeScreen(
    dao: MoneyDao,
    onOpenTxn: (Long) -> Unit,
    onSettings: () -> Unit,
    onAccounts: () -> Unit,
    onActivity: () -> Unit,
    smsOn: Boolean,
    onEnableSms: () -> Unit,
    onToCheck: () -> Unit,
    onTeachSms: () -> Unit = {},
) {
    val templates by remember { dao.templates() }.collectAsState(initial = null)
    // Progress of reading old bank messages (first start only).
    var importing by remember { androidx.compose.runtime.mutableStateOf<String?>(null) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        while (true) {
            val h = com.moneytracker.app.sms.HistoryImport
            importing = if (h.running) "خلصت ${h.done} من ${h.total} رسالة… سيب البرنامج مفتوح لحد ما يخلص." else null
            kotlinx.coroutines.delay(1000)
        }
    }
    val toCheck by remember { dao.toCheck() }.collectAsState(initial = emptyList())
    val budgets by remember { dao.budgets() }.collectAsState(initial = emptyList())
    val context = androidx.compose.ui.platform.LocalContext.current
    val payday = com.moneytracker.app.data.Settings.payday(context)
    val payMonth = com.moneytracker.app.data.BudgetMath.payMonth(payday)
    val accounts by remember { dao.accounts() }.collectAsState(initial = emptyList())
    val txns by remember { dao.transactions() }.collectAsState(initial = emptyList())
    val cats by remember { dao.allCategories() }.collectAsState(initial = emptyList())
    val bal = balances(accounts, txns)
    val today = startOfToday()
    val month = startOfMonth()
    val spentToday = txns.filter { it.kind == TxnKind.EXPENSE && it.time >= today }.sumOf { it.amount }
    val spentMonth = txns.filter { it.kind == TxnKind.EXPENSE && (if (payday > 0) payMonth.contains(it.time) else it.time >= month) }.sumOf { it.amount }
    val budgeted = budgets.sumOf { it.amount }
    val budgetSpent = com.moneytracker.app.data.BudgetMath.spent(budgets, txns, payMonth, com.moneytracker.app.data.BudgetMath.parentsOf(cats)).values.sum()
    val needsSetup = accounts.isNotEmpty() && accounts.all { it.openingBalance == 0L } && txns.isEmpty()
    val accMap = accounts.associateBy { it.id }
    val catMap = cats.associateBy { it.id }
    val layout = HomeLayout.get(context)

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(todayHeader(), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = C.grey)
                    Text("مصاريفي", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = C.text)
                }
                Box(
                    Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(Color.White).clickable(onClick = onSettings),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(R.drawable.ic_sliders), contentDescription = "الإعدادات", tint = C.text, modifier = Modifier.size(22.dp))
                }
            }
        }
        if (toCheck.isNotEmpty()) {
            item {
                Banner(
                    badge = toCheck.size.toString(),
                    title = "${toCheck.size} محتاجين مراجعة",
                    text = "رسايل بنك مش متأكد منها. دوس تراجعها.",
                    onClick = onToCheck,
                )
            }
        }
        val mismatches = if (!com.moneytracker.app.data.Settings.balanceCheck(context)) emptyList() else accounts.filter { a -> a.kind != AccountKind.CARD && bankExpected(a, txns).let { it != null && it != (bal[a.id] ?: 0) } }
        if (mismatches.isNotEmpty()) {
            item {
                Banner(
                    badge = "≠",
                    title = "الرصيد مش مطابق للبنك",
                    text = mismatches.joinToString(" · ") { it.name } + ". دوس تصلّحه.",
                    onClick = onAccounts,
                )
            }
        }
        val smsFeature = com.moneytracker.app.data.Settings.smsEnabled(context)
        if (smsFeature && !smsOn) {
            item {
                Banner(
                    badge = "!",
                    title = "شغّل قراءة رسايل البنك",
                    text = "دوس هنا واسمح بالرسايل والإشعارات. هيقرا رسايل الأهلي وCIB والأهلي الكويتي لوحده، والقديمة كمان. أكواد التأكيد بيتجاهلها.",
                    onClick = onEnableSms,
                )
            }
        }
        if (importing != null) {
            item {
                Banner(
                    badge = "⏳",
                    title = "بقرا رسايل البنوك القديمة",
                    text = importing!!,
                    onClick = {},
                )
            }
        }
        if (needsSetup) {
            item {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(C.amberBg).clickable(onClick = onAccounts).padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(28.dp).clip(CircleShape).background(C.amber), contentAlignment = Alignment.Center) {
                        Text("!", fontWeight = FontWeight.Bold, color = C.text)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("حدد أرصدة البداية", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = C.amberText)
                        Text("دوس هنا وبعدين دوس على كل حساب واكتب فيه كام النهارده.", fontSize = 13.sp, color = C.amberText)
                    }
                }
            }
        }
        layout.filter { it.size != HomeLayout.HIDDEN }.forEach { sec ->
            val small = sec.size == HomeLayout.SMALL
            when (sec.key) {
                HomeLayout.SPENT -> item(key = sec.key) {
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(C.dark).padding(if (small) 14.dp else 18.dp),
                        verticalArrangement = Arrangement.spacedBy(if (small) 6.dp else 10.dp),
                    ) {
                        Text("صرفت النهارده", fontSize = 13.sp, color = Color(0xFFCBD5E1))
                        Text(
                            egp(spentToday), fontSize = if (small) 28.sp else 40.sp, lineHeight = if (small) 32.sp else 44.sp,
                            fontWeight = FontWeight.Bold, color = Color.White,
                        )
                        if (budgeted > 0 && !small) {
                            BudgetBar(budgetSpent, budgeted, track = C.darkBar)
                            Row {
                                Text("الميزانية: ${money(budgetSpent)} من ${money(budgeted)}", fontSize = 13.sp, color = Color(0xFFE2E8F0), modifier = Modifier.weight(1f))
                                Text("${budgetSpent * 100 / budgeted}%", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFE2E8F0))
                            }
                        }
                        Text((if (payday > 0) "شهر القبض ده: " else "الشهر ده لحد دلوقتي: ") + egp(spentMonth), fontSize = 13.sp, color = Color(0xFFE2E8F0))
                    }
                }
                HomeLayout.BALANCES -> item(key = sec.key) {
                    Card {
                        SectionTitle("الأرصدة")
                        accounts.forEachIndexed { i, a ->
                            val b = bal[a.id] ?: 0
                            val isCard = a.kind == AccountKind.CARD
                            val bank = bankExpected(a, txns)
                            val mismatch = !isCard && bank != null && bank != b
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = if (small) 32.dp else 48.dp).clickable(onClick = onAccounts).padding(vertical = if (small) 2.dp else 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (!small) {
                                    IconTile(accountIcon(a.kind), accountColor(a.kind), size = 34.dp)
                                    Spacer(Modifier.width(12.dp))
                                }
                                Column(Modifier.weight(1f)) {
                                    Text(a.name, fontSize = if (small) 13.sp else 14.sp, color = C.text)
                                    if (mismatch) Text("البنك بيقول ${money(bank!!)} · دوس تصلّح", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = C.owed)
                                }
                                Text(
                                    if (isCard) "عليك " + money(-b) else money(b),
                                    fontSize = if (small) 13.sp else 14.sp, fontWeight = FontWeight.SemiBold,
                                    color = if (isCard && b < 0) C.owed else C.text,
                                )
                            }
                            if (i < accounts.lastIndex) HorizontalDivider(color = C.line)
                        }
                    }
                }
                HomeLayout.CATEGORIES -> item(key = sec.key) {
                    val parents = com.moneytracker.app.data.BudgetMath.parentsOf(cats)
                    val top = txns.filter { it.kind == TxnKind.EXPENSE && it.amount > 0 && (if (payday > 0) payMonth.contains(it.time) else it.time >= month) }
                        .groupBy { t -> t.categoryId?.let { parents[it] ?: it } }
                        .mapValues { (_, l) -> l.sumOf { it.amount } }
                        .entries.sortedByDescending { it.value }
                        .take(if (small) 3 else 6)
                    Card {
                        SectionTitle(if (payday > 0) "أكتر الأنواع في شهر القبض ده" else "أكتر الأنواع الشهر ده")
                        if (top.isEmpty()) Text("مفيش مصاريف لسه.", fontSize = 14.sp, color = C.grey, modifier = Modifier.padding(vertical = 6.dp))
                        val max = top.maxOfOrNull { it.value } ?: 1L
                        top.forEach { (cid, sum) ->
                            val c = catMap[cid]
                            Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                                CategoryIcon(c, size = if (small) 28.dp else 34.dp)
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Row {
                                        Text(c?.name ?: "من غير نوع", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = C.text, modifier = Modifier.weight(1f))
                                        Text(money(sum), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = C.text)
                                    }
                                    if (!small) {
                                        Spacer(Modifier.height(4.dp))
                                        Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(C.line)) {
                                            Box(Modifier.fillMaxWidth(sum.toFloat() / max).height(6.dp).clip(RoundedCornerShape(3.dp)).background(catColor(c)))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                HomeLayout.RECENT -> item(key = sec.key) {
                    val n = if (small) 3 else 5
                    val recent = txns.take(n)
                    Card {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("آخر العمليات", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = C.text, modifier = Modifier.weight(1f))
                            if (txns.size > n) Text("الكل", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = C.teal, modifier = Modifier.clickable(onClick = onActivity).padding(8.dp))
                        }
                        if (recent.isEmpty()) {
                            Text("مفيش حاجة لسه. دوس على المايك تحت وسجّل أول مصروف.", fontSize = 14.sp, color = C.grey, modifier = Modifier.padding(vertical = 8.dp))
                        }
                        recent.forEachIndexed { i, t ->
                            TxnRow(t, accMap, catMap, showDivider = i < recent.lastIndex) { onOpenTxn(t.id) }
                        }
                    }
                }
            }
        }
    }
}

/** An icon for each kind of account. */
fun accountIcon(kind: String): String = when (kind) {
    AccountKind.CARD -> "💳"
    AccountKind.CASH -> "💵"
    AccountKind.WALLET -> "📲"
    else -> "🏦"
}

fun accountColor(kind: String): Color = when (kind) {
    AccountKind.CARD -> C.owed
    AccountKind.CASH -> Color(0xFF16A34A)
    AccountKind.WALLET -> Color(0xFFDC2626)
    else -> C.income
}

@Composable
private fun Banner(badge: String, title: String, text: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(C.amberBg).clickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(28.dp).clip(CircleShape).background(C.amber), contentAlignment = Alignment.Center) {
            Text(badge, fontWeight = FontWeight.Bold, color = C.text, fontSize = 14.sp)
        }
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = C.amberText)
            Text(text, fontSize = 13.sp, color = C.amberText)
        }
    }
}
