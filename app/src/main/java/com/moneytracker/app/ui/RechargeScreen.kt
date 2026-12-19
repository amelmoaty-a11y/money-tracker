package com.moneytracker.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moneytracker.app.data.MoneyDao
import com.moneytracker.app.data.Txn
import com.moneytracker.app.data.TxnKind
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

private val OPERATORS = listOf("فودافون", "اورانج", "اتصالات", "وي")
private const val RECHARGE = "شحن موبايل وخطوط"

/** Mobile top-ups: the ones paid from the bank come by SMS; add cash or wallet ones here. Totals per period and network. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RechargeScreen(dao: MoneyDao, onOpenTxn: (Long) -> Unit, onBack: () -> Unit) {
    val txns by remember { dao.transactions() }.collectAsState(initial = emptyList())
    val cats by remember { dao.allCategories() }.collectAsState(initial = emptyList())
    val accounts by remember { dao.accounts() }.collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()

    val main = cats.firstOrNull { it.name == RECHARGE && it.parentId == null }
    val ids = cats.filter { it.id == main?.id || (main != null && it.parentId == main.id) }.map { it.id }.toSet()
    var period by remember { mutableIntStateOf(0) }
    val today = LocalDate.now()
    val from = when (period) {
        0 -> today.withDayOfMonth(1)
        1 -> today.minusMonths(2).withDayOfMonth(1)
        2 -> today.withDayOfYear(1)
        else -> LocalDate.of(2000, 1, 1)
    }
    val fromMs = from.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    val list = txns.filter { it.kind == TxnKind.EXPENSE && it.categoryId in ids && it.time >= fromMs }
    val total = list.sumOf { it.amount }
    fun opOf(t: Txn): String = OPERATORS.firstOrNull { (t.note + " " + (t.merchant ?: "")).contains(it) }
        ?: if (Regex("vodafone", RegexOption.IGNORE_CASE).containsMatchIn(t.merchant ?: "")) "فودافون" else "من غير شبكة"

    var amount by remember { mutableStateOf("") }
    var op by remember { mutableStateOf(OPERATORS.first()) }
    var phone by remember { mutableStateOf("") }
    var accountId by remember { mutableLongStateOf(0L) }
    val accId = accountId.takeIf { id -> accounts.any { it.id == id } }
        ?: (accounts.firstOrNull { it.note == "cash" } ?: accounts.firstOrNull())?.id ?: 0L
    var msg by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع") }
            Text("شحن الموبايل", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = C.text)
        }
        LazyColumn(Modifier.weight(1f).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Card {
                    Text("سجّل شحن", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = C.text)
                    Text("الشحن اللي بيتدفع من البنك بيتسجل لوحده من الرسايل.", fontSize = 13.sp, color = C.grey)
                    OutlinedTextField(
                        amount, { amount = it }, label = { Text("المبلغ") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth(),
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OPERATORS.forEach { o -> FilterChip(selected = op == o, onClick = { op = o }, label = { Text(o) }) }
                    }
                    OutlinedTextField(
                        phone, { phone = it.filter { c -> c.isDigit() } }, label = { Text("الرقم (اختياري)") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth(),
                    )
                    Text("اتدفع من", fontSize = 13.sp, color = C.grey)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        accounts.forEach { a -> FilterChip(selected = accId == a.id, onClick = { accountId = a.id }, label = { Text(a.name) }) }
                    }
                    Button(
                        onClick = {
                            val p = parseAmount(amount)
                            if (p == null || main == null || accId == 0L) { msg = "اكتب المبلغ"; return@Button }
                            scope.launch {
                                dao.insertTxn(
                                    Txn(
                                        kind = TxnKind.EXPENSE, amount = p, accountId = accId, categoryId = main.id,
                                        note = "شحن $op" + if (phone.isNotBlank()) " $phone" else "", time = System.currentTimeMillis(),
                                    ),
                                )
                                amount = ""; msg = "اتسجّل ✓"
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("سجّل الشحن") }
                    msg?.let { Text(it, fontSize = 13.sp, color = C.teal) }
                }
            }
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("الشهر ده", "آخر ٣ شهور", "السنة دي", "كل الفترة").forEachIndexed { i, l ->
                        FilterChip(selected = period == i, onClick = { period = i }, label = { Text(l, fontSize = 13.sp) })
                    }
                }
            }
            item {
                Card {
                    Text("الإجمالي", fontSize = 13.sp, color = C.grey)
                    Text(egp(total), fontSize = 28.sp, fontWeight = FontWeight.Bold, color = C.text)
                    Text("${list.size} مرة", fontSize = 13.sp, color = C.grey)
                    list.groupBy { opOf(it) }.mapValues { (_, l) -> l.sumOf { it.amount } }.entries.sortedByDescending { it.value }.forEach { (o, v) ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(o, fontSize = 14.sp, color = C.text)
                            Text(egp(v), fontSize = 14.sp, color = C.text)
                        }
                    }
                }
            }
            if (list.isNotEmpty()) item {
                Card {
                    val am = accounts.associateBy { it.id }
                    val cm = cats.associateBy { it.id }
                    list.take(100).forEachIndexed { i, t -> TxnRow(t, am, cm, showDivider = i < list.size - 1) { onOpenTxn(t.id) } }
                }
            }
        }
    }
}
