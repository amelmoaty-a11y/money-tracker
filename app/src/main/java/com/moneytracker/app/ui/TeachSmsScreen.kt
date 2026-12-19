package com.moneytracker.app.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moneytracker.app.data.MoneyDao
import com.moneytracker.app.data.SmsTemplate
import com.moneytracker.app.data.TxnKind
import com.moneytracker.app.sms.InboxSms
import com.moneytracker.app.sms.SmsParser
import com.moneytracker.app.sms.SmsProcessor
import com.moneytracker.app.sms.SmsScanner
import com.moneytracker.app.sms.recentInbox
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Colour and name of each kind of word you can mark. */
private val ROLES = listOf(
    SmsParser.AMOUNT to ("المبلغ" to Color(0xFF16A34A)),
    SmsParser.MERCHANT to ("المحل / الشخص" to Color(0xFF2563EB)),
    SmsParser.BALANCE to ("الرصيد" to Color(0xFF9333EA)),
    SmsParser.VARIES to ("بتتغير كل مرة" to Color(0xFFF97316)),
)

private fun roleColor(r: Char?): Color? = ROLES.firstOrNull { it.first == r }?.second?.second

private val KINDS = listOf(
    TxnKind.EXPENSE to "مصروف",
    TxnKind.INCOME to "فلوس داخلة",
    TxnKind.TRANSFER to "تحويل بين حساباتي",
    SmsProcessor.BALANCE to "بتقول الرصيد بس",
)

/** The bank messages you taught, and a button to teach another. */
@Composable
fun SmsRulesScreen(dao: MoneyDao, onTeach: () -> Unit, onBack: () -> Unit) {
    val templates by remember { dao.templates() }.collectAsState(initial = emptyList())
    val accounts by remember { dao.accounts() }.collectAsState(initial = emptyList())
    val accName = accounts.associate { it.id to it.name }
    val scope = rememberCoroutineScope()
    var deleting by remember { mutableStateOf<SmsTemplate?>(null) }

    Column(Modifier.fillMaxSize()) {
        BackBar("رسايل البنك", onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                "الأهلي وCIB والأهلي الكويتي بيتقروا لوحدهم. لأي بنك تاني، وري البرنامج رسالة من كل نوع (شراء، فلوس داخلة، تحويل) وهيقرا اللي زيها بعد كده. أكواد التأكيد دايماً بيتجاهلها.",
                fontSize = 13.sp, color = C.grey,
            )
            Button(onClick = onTeach, modifier = Modifier.fillMaxWidth()) { Text("+ علّم رسالة جديدة") }
            if (templates.isNotEmpty()) Card {
                templates.forEachIndexed { i, t ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(t.name.ifBlank { t.sender }, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = C.text)
                            val kind = KINDS.firstOrNull { it.first == t.kind }?.second ?: t.kind
                            val acc = accName[t.accountId] ?: "?"
                            val to = t.toAccountId?.let { " → " + (accName[it] ?: "?") } ?: ""
                            Text("${t.sender} · $kind · $acc$to", fontSize = 12.sp, color = C.grey)
                            Text(t.sample, fontSize = 11.sp, color = C.grey, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(onClick = { deleting = t }) { Icon(Icons.Filled.Delete, contentDescription = "شيل", tint = C.owed) }
                    }
                    if (i < templates.lastIndex) HorizontalDivider(color = C.line)
                }
            }
        }
    }
    deleting?.let { t ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("تنسى الرسالة دي؟") },
            text = { Text("الرسايل اللي زيها مش هتتقري تاني.") },
            confirmButton = { TextButton(onClick = { scope.launch { dao.deleteTemplate(t) }; deleting = null }) { Text("انسى", color = C.owed) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("إلغاء") } },
        )
    }
}

/**
 * Teach one kind of bank message: pick an example, tap the words that are the amount, shop and
 * balance, say what it means. [fromTxnId] opens it with a message from To check.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TeachSmsScreen(dao: MoneyDao, fromTxnId: Long, onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val accounts by remember { dao.accounts() }.collectAsState(initial = emptyList())
    val cats by remember { dao.categories() }.collectAsState(initial = emptyList())

    var sender by remember { mutableStateOf("") }
    var sample by remember { mutableStateOf("") }
    var picked by remember { mutableStateOf(false) }
    var pasteMode by remember { mutableStateOf(false) }
    var pickSender by remember { mutableStateOf<String?>(null) }
    var inbox by remember { mutableStateOf<List<InboxSms>?>(null) }
    var hasPerm by remember { mutableStateOf(SmsScanner.hasPermission(context)) }
    var fromTime by remember { mutableLongStateOf(0L) }

    val marks = remember { mutableStateMapOf<Int, Char>() }
    var role by remember { mutableStateOf(SmsParser.AMOUNT) }
    var kind by remember { mutableStateOf(TxnKind.EXPENSE) }
    var accountId by remember { mutableLongStateOf(0L) }
    var toAccountId by remember { mutableLongStateOf(0L) }
    var categoryId by remember { mutableLongStateOf(0L) }
    var name by remember { mutableStateOf("") }
    var matchedOthers by remember { mutableIntStateOf(-1) }

    val perms = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        hasPerm = SmsScanner.hasPermission(context)
        if (hasPerm) SmsScanner.startFromNow(context)
    }

    LaunchedEffect(fromTxnId) {
        if (fromTxnId != 0L) dao.txn(fromTxnId)?.let { t ->
            sender = t.smsSender ?: ""
            sample = t.smsText ?: ""
            accountId = t.accountId
            fromTime = t.time
            picked = sample.isNotBlank() && sender.isNotBlank()
            pasteMode = !picked
        }
    }
    LaunchedEffect(hasPerm) {
        if (hasPerm) inbox = withContext(Dispatchers.IO) { runCatching { recentInbox(context) }.getOrDefault(emptyList()) }
    }
    LaunchedEffect(accounts) { if (accountId == 0L && accounts.isNotEmpty()) accountId = accounts.first().id }

    Column(Modifier.fillMaxSize().imePadding()) {
        BackBar("علّم رسالة بنك") { if (picked && fromTxnId == 0L) { picked = false; marks.clear() } else onDone() }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!picked) {
                // Step 1: choose an example message.
                StepTitle("1", "اختار رسالة من البنك")
                if (!pasteMode && !hasPerm) {
                    Text("اسمح بالرسايل عشان البرنامج يعرضها هنا. بتفضل على موبايلك.", fontSize = 13.sp, color = C.grey)
                    Button(onClick = { perms.launch(arrayOf(Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS)) }) { Text("اسمح بالرسايل") }
                }
                if (!pasteMode && hasPerm) {
                    val list = inbox
                    when {
                        list == null -> Text("بجيب رسايلك…", color = C.grey)
                        pickSender == null -> {
                            Text("البنك بتاعك مين؟ دوس على اسمه.", fontSize = 13.sp, color = C.grey)
                            val senders = list.groupBy { it.sender }.entries.sortedByDescending { it.value.size }
                            Card {
                                senders.take(40).forEachIndexed { i, (s, msgs) ->
                                    Column(Modifier.fillMaxWidth().clickable { pickSender = s }.padding(vertical = 8.dp)) {
                                        Text(s, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = C.text)
                                        Text(msgs.first().body, fontSize = 12.sp, color = C.grey, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    if (i < senders.size - 1 && i < 39) HorizontalDivider(color = C.line)
                                }
                            }
                        }
                        else -> {
                            Text("دوس على رسالة فيها فلوس اتحركت (شراء، فلوس داخلة، تحويل).", fontSize = 13.sp, color = C.grey)
                            TextButton(onClick = { pickSender = null }) { Text("‹ مرسل تاني") }
                            Card {
                                val msgs = list.filter { it.sender == pickSender }.take(30)
                                msgs.forEachIndexed { i, m ->
                                    Text(
                                        m.body, fontSize = 13.sp, color = C.text,
                                        modifier = Modifier.fillMaxWidth().clickable {
                                            sender = m.sender; sample = m.body; picked = true; marks.clear()
                                        }.padding(vertical = 8.dp),
                                    )
                                    if (i < msgs.lastIndex) HorizontalDivider(color = C.line)
                                }
                            }
                        }
                    }
                }
                if (pasteMode) {
                    OutlinedTextField(sender, { sender = it }, label = { Text("اسم المرسل زي ما هو في الرسالة") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(sample, { sample = it }, label = { Text("الزق الرسالة") }, modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp))
                    Button(enabled = sender.isNotBlank() && sample.isNotBlank() && !SmsParser.isOtp(sample), onClick = { picked = true; marks.clear() }) { Text("التالي") }
                    if (SmsParser.isOtp(sample)) Text("دي شكلها كود تأكيد، والأكواد مش بتتقري.", fontSize = 12.sp, color = C.owed)
                }
                TextButton(onClick = { pasteMode = !pasteMode }) { Text(if (pasteMode) "اختار من رسايلي" else "أو الزق رسالة") }
            } else {
                val words = remember(sample) { SmsParser.words(sample) }
                // Step 2: tap the words.
                StepTitle("2", "دوس على الكلمات")
                Text("اختار لون وبعدين دوس على الكلمات. المبلغ لازم. علّم اسم المحل أو الشخص لو موجود، والرصيد لو مكتوب. والكلمات اللي بتتغير كل مرة (زي اسم أو مكان) علّمها \"بتتغير كل مرة\". التواريخ والأرقام البرنامج بيتعامل معاها.", fontSize = 13.sp, color = C.grey)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ROLES.forEach { (r, info) ->
                        FilterChip(selected = role == r, onClick = { role = r }, label = { Text(info.first, color = if (role == r) info.second else C.text) })
                    }
                    FilterChip(selected = role == ' ', onClick = { role = ' ' }, label = { Text("امسح") })
                }
                FlowRow(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color.White).padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    words.forEachIndexed { i, w ->
                        val c = roleColor(marks[i])
                        Text(
                            w, fontSize = 15.sp, color = if (c != null) Color.White else C.text,
                            fontWeight = if (c != null) FontWeight.Bold else FontWeight.Normal,
                            modifier = Modifier.clip(RoundedCornerShape(6.dp))
                                .background(c ?: Color(0xFFF1F5F9))
                                .border(1.dp, c ?: Color(0xFFE2E8F0), RoundedCornerShape(6.dp))
                                .clickable {
                                    matchedOthers = -1
                                    if (role == ' ' || marks[i] == role) marks.remove(i)
                                    else {
                                        // Only one amount and one balance word.
                                        if (role == SmsParser.AMOUNT || role == SmsParser.BALANCE) marks.keys.filter { marks[it] == role }.forEach { marks.remove(it) }
                                        marks[i] = role
                                    }
                                }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                        )
                    }
                }

                // Step 3: what it means.
                StepTitle("3", "الرسالة دي معناها إيه؟")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    KINDS.forEach { (k, label) -> FilterChip(selected = kind == k, onClick = { kind = k; matchedOthers = -1 }, label = { Text(label) }) }
                }
                Label(if (kind == TxnKind.TRANSFER) "من حساب" else if (kind == TxnKind.INCOME) "على حساب" else "الحساب")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    accounts.forEach { a -> FilterChip(selected = accountId == a.id, onClick = { accountId = a.id }, label = { Text(a.name) }) }
                }
                if (accounts.isEmpty()) Text("ضيف حساب الأول (من الحسابات).", color = C.owed, fontSize = 13.sp)
                if (kind == TxnKind.TRANSFER) {
                    Label("إلى حساب")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        accounts.filter { it.id != accountId }.forEach { a -> FilterChip(selected = toAccountId == a.id, onClick = { toAccountId = a.id }, label = { Text(a.name) }) }
                    }
                }
                if (kind == TxnKind.EXPENSE && marks.values.none { it == SmsParser.MERCHANT }) {
                    Label("النوع (لما الرسالة مفيهاش محل)")
                    FilterChip(selected = categoryId == 0L, onClick = { categoryId = 0L }, label = { Text("اسألني كل مرة") })
                    CategoryPicker(cats, categoryId) { categoryId = it }
                }
                OutlinedTextField(name, { name = it }, label = { Text("اسم للرسالة (اختياري)، مثلاً: شراء بالكارت") }, singleLine = true, modifier = Modifier.fillMaxWidth())

                // Check what the app reads.
                val needsAmount = kind != SmsProcessor.BALANCE
                val hasAmount = marks.values.any { it == SmsParser.AMOUNT }
                val hasBalance = marks.values.any { it == SmsParser.BALANCE }
                val template = SmsTemplate(
                    sender = sender.trim(), sample = SmsParser.normalize(sample), marks = SmsParser.marksText(marks),
                    kind = kind, accountId = accountId,
                    toAccountId = if (kind == TxnKind.TRANSFER && toAccountId != 0L) toAccountId else null,
                    categoryId = if (kind == TxnKind.EXPENSE && categoryId != 0L) categoryId else null,
                    name = name.trim(),
                )
                val reading = if (hasAmount || hasBalance) SmsParser.readWith(template, sample) else null
                Card {
                    SectionTitle("البرنامج بيقرا")
                    if (reading == null) Text(if (needsAmount) "دوس على المبلغ الأول." else "دوس على الرصيد الأول.", fontSize = 13.sp, color = C.owed)
                    else {
                        reading.amount?.let { Text("المبلغ: ${egp(it)}", fontSize = 14.sp, color = C.text) }
                        reading.merchant?.let { Text("المحل / الشخص: $it", fontSize = 14.sp, color = C.text) }
                        reading.balance?.let { Text("الرصيد: ${egp(it)}", fontSize = 14.sp, color = C.text) }
                    }
                    if (matchedOthers >= 0) Text("وكمان بيقرا $matchedOthers من رسايلك التانية من $sender.", fontSize = 12.sp, color = C.grey, modifier = Modifier.padding(top = 4.dp))
                    if (reading != null && hasPerm && inbox != null) TextButton(onClick = {
                        val others = inbox.orEmpty().filter { SmsParser.normSender(it.sender) == SmsParser.normSender(sender) && it.body != sample }
                        matchedOthers = others.count { SmsParser.readWith(template, it.body) != null }
                    }) { Text("جرّبها على رسايلي التانية") }
                }
                val ok = reading != null && accountId != 0L && (!needsAmount || hasAmount) && (kind != TxnKind.TRANSFER || toAccountId != 0L)
                Button(enabled = ok, modifier = Modifier.fillMaxWidth(), onClick = {
                    scope.launch {
                        dao.insertTemplate(template)
                        com.moneytracker.app.data.Settings.setSmsEnabled(context, true)
                        if (hasPerm) SmsScanner.startFromNow(context)
                        // A message from To check: read it again with what you just taught.
                        if (fromTxnId != 0L) {
                            dao.txn(fromTxnId)?.let { t ->
                                dao.deleteTxn(t)
                                SmsProcessor.process(context, sender, sample, if (fromTime > 0) fromTime else t.time, again = true)
                            }
                        }
                        onDone()
                    }
                }) { Text("حفظ") }
                OutlinedButton(onClick = onDone, modifier = Modifier.fillMaxWidth()) { Text("إلغاء") }
            }
        }
    }
}

@Composable
private fun StepTitle(n: String, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(n, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.clip(RoundedCornerShape(50)).background(C.teal).padding(horizontal = 9.dp, vertical = 3.dp))
        Text("  $text", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = C.text)
    }
}

@Composable
private fun Label(text: String) = Text(text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = C.grey)

@Composable
fun BackBar(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع") }
        Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = C.text)
    }
}
