package com.moneytracker.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import com.moneytracker.app.data.Account
import com.moneytracker.app.data.AccountKind
import com.moneytracker.app.data.MoneyDao
import com.moneytracker.app.data.balances
import com.moneytracker.app.data.bankExpected
import kotlinx.coroutines.launch

val ACCOUNT_KINDS = listOf(
    AccountKind.BANK to "حساب بنك",
    AccountKind.CARD to "كريدت كارد",
    AccountKind.CASH to "كاش",
    AccountKind.WALLET to "محفظة / تطبيق",
)

@Composable
fun AccountsScreen(dao: MoneyDao) {
    val accounts by remember { dao.accounts() }.collectAsState(initial = emptyList())
    val txns by remember { dao.transactions() }.collectAsState(initial = emptyList())
    val bal = balances(accounts, txns)
    var editing by remember { mutableStateOf<Account?>(null) }
    var adding by remember { mutableStateOf(false) }

    val have = accounts.filter { it.kind != AccountKind.CARD }.sumOf { bal[it.id] ?: 0 }
    val owes = accounts.filter { it.kind == AccountKind.CARD }.sumOf { -(bal[it.id] ?: 0) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { ScreenTitle("الحسابات", "معاك ${money(have)} · على الكروت ${money(owes)} · الصافي ${money(have - owes)}") }
        item {
            Card {
                if (accounts.isEmpty()) Text("مفيش حسابات لسه. ضيف حساب من تحت.", fontSize = 14.sp, color = C.grey, modifier = Modifier.padding(vertical = 8.dp))
                accounts.forEachIndexed { i, a ->
                    val b = bal[a.id] ?: 0
                    val isCard = a.kind == AccountKind.CARD
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 60.dp).clickable { editing = a }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconTile(accountIcon(a.kind), accountColor(a.kind), size = 34.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(a.name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = C.text)
                            if (a.note.isNotBlank()) Text(a.note, fontSize = 12.sp, color = C.grey)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(money(if (isCard) -b else b), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = if (isCard && b < 0) C.owed else C.text)
                            val bank = bankExpected(a, txns)
                            val (label, color) = when {
                                isCard -> "عليك · دوس عشان تغيّر" to C.owed
                                bank == null -> "دوس عشان تغيّر" to C.teal
                                bank == b -> "مطابق لرسالة البنك" to C.teal
                                else -> "البنك بيقول ${money(bank)}" to C.owed
                            }
                            Text(label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = color)
                        }
                    }
                    if (i < accounts.lastIndex) HorizontalDivider(color = C.line)
                }
            }
        }
        item { Button(onClick = { adding = true }, modifier = Modifier.fillMaxWidth()) { Text("+ إضافة حساب") } }
        item {
            Text(
                "دوس على أي حساب تغيّر اسمه أو رصيده أو تشيله. تغيير الرصيد مش بيمسح مصاريفك، بيغيّر نقطة البداية بس.",
                fontSize = 12.sp, color = C.grey, modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }

    if (adding) AccountDialog(dao, null, 0L, null) { adding = false }
    editing?.let { a -> AccountDialog(dao, a, bal[a.id] ?: 0L, bankExpected(a, txns)) { editing = null } }
}

/** Add an account (account = null) or change one. Used by the Accounts tab and first-run setup. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AccountDialog(dao: MoneyDao, account: Account?, current: Long, bank: Long?, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(account?.name ?: "") }
    var kind by remember { mutableStateOf(account?.kind ?: AccountKind.BANK) }
    var note by remember { mutableStateOf(account?.note ?: "") }
    var words by remember { mutableStateOf(account?.voiceWords ?: "") }
    val isCard = kind == AccountKind.CARD
    val bankDiffers = account != null && !isCard && bank != null && bank != current
    var text by remember {
        val start = if (bankDiffers) bank!! else if (account?.kind == AccountKind.CARD) -current else current
        mutableStateOf(amountInput(start).let { if (it == "0") "" else it })
    }
    var confirmDelete by remember { mutableStateOf(false) }
    var cantDelete by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(if (account == null) "حساب جديد" else account.name) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("الاسم، مثلاً: البنك") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ACCOUNT_KINDS.forEach { (k, label) -> FilterChip(selected = kind == k, onClick = { kind = k }, label = { Text(label) }) }
                }
                Text(if (isCard) "عليك كام على الكارت دلوقتي؟" else "فيه كام دلوقتي؟", fontSize = 14.sp)
                if (bankDiffers) Text("متكتب من آخر رسالة من البنك وكل اللي اتسجل بعدها. البرنامج كان شايف ${money(current)}.", fontSize = 12.sp, color = C.grey)
                OutlinedTextField(
                    value = text,
                    onValueChange = { v -> text = v.filter { it.isDigit() || it == '.' } },
                    label = { Text(Currency.symbol) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                OutlinedTextField(note, { note = it }, label = { Text("ملاحظة (اختياري)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(words, { words = it }, label = { Text("كلمات بالصوت (اختياري)") }, modifier = Modifier.fillMaxWidth())
                Text("كلمات تانية ممكن تقولها للحساب ده، بينهم فاصلة، مثلاً: فيزا، الأهلي.", fontSize = 12.sp, color = C.grey)
                if (account != null) TextButton(onClick = { confirmDelete = true }) { Text("شيل الحساب ده", color = C.owed) }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = {
                val entered = if (text.isBlank()) 0L else parseAmount(text) ?: return@TextButton
                val wanted = if (isCard) -entered else entered
                scope.launch {
                    if (account == null) {
                        dao.insertAccount(
                            Account(name = name.trim(), kind = kind, note = note.trim(), openingBalance = wanted, sortOrder = dao.maxAccountOrder() + 1, voiceWords = words.trim()),
                        )
                    } else {
                        // Keep recorded spending, change only the starting point.
                        val curSigned = current
                        dao.updateAccount(
                            account.copy(name = name.trim(), kind = kind, note = note.trim(), voiceWords = words.trim(), openingBalance = account.openingBalance + (wanted - curSigned)),
                        )
                    }
                }
                onClose()
            }) { Text("حفظ") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("إلغاء") } },
    )

    if (confirmDelete && account != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("تشيل ${account.name}؟") },
            text = { Text("رسايل البنك اللي علّمتها للحساب ده هتتشال كمان.") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        if (dao.txnCountFor(account.id) > 0) { cantDelete = true; confirmDelete = false } else {
                            dao.deleteTemplatesFor(account.id)
                            dao.deleteAccount(account)
                            confirmDelete = false
                            onClose()
                        }
                    }
                }) { Text("شيل", color = C.owed) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("إلغاء") } },
        )
    }
    if (cantDelete) {
        AlertDialog(
            onDismissRequest = { cantDelete = false },
            title = { Text("الحساب ده عليه عمليات") },
            text = { Text("امسح عملياته أو انقلها من العمليات الأول، وبعدين شيله.") },
            confirmButton = { TextButton(onClick = { cantDelete = false }) { Text("OK") } },
        )
    }
}
