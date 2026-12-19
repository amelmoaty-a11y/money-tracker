package com.moneytracker.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moneytracker.app.data.Account
import com.moneytracker.app.data.AccountKind
import com.moneytracker.app.data.Category
import com.moneytracker.app.data.CategoryLook
import com.moneytracker.app.data.MoneyDao
import com.moneytracker.app.data.Settings
import com.moneytracker.app.data.balances
import kotlinx.coroutines.launch

private const val TUTORIAL_PAGES = 5

/**
 * First start: a short tutorial, then currency, accounts, categories and bank SMS.
 * [tutorialOnly] shows just the tutorial (from Settings).
 */
@Composable
fun SetupScreen(dao: MoneyDao, tutorialOnly: Boolean, onFinish: (teachSms: Boolean) -> Unit) {
    val context = LocalContext.current
    val total = if (tutorialOnly) TUTORIAL_PAGES else TUTORIAL_PAGES + 4
    var page by remember { mutableIntStateOf(0) }
    val accounts by remember { dao.accounts() }.collectAsState(initial = emptyList())

    fun finish(teach: Boolean) {
        if (!tutorialOnly) Settings.setSetupDone(context, true)
        onFinish(teach)
    }

    Column(Modifier.fillMaxSize().background(C.bg).imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.weight(1f))
            if (page < TUTORIAL_PAGES) TextButton(onClick = { if (tutorialOnly) finish(false) else page = TUTORIAL_PAGES }) {
                Text(if (tutorialOnly) "اقفل" else "تخطّي الشرح")
            }
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            when (page) {
                0 -> TutorialPage(
                    "🧾", "أهلاً بيك في مصاريفي",
                    "اعرف فلوسك بتروح فين من غير كتابة كتير.\n\nكل حاجة بتفضل على الموبايل ده. البرنامج مش بيستخدم الإنترنت ومفيهوش إعلانات.",
                )
                1 -> TutorialPage(
                    "🎤", "سجّل مصروف في ثواني",
                    "دوس على المايك اللي تحت وقول المبلغ والحاجة والحساب، مثلاً \"٣٠ فطار كاش\". راجعه واحفظ.\n\nدوس مطوّل على المايك عشان تكتب بدل الكلام. وتقدر تحط ويدجت مصاريفي على الشاشة الرئيسية تسجّل من غير ما تفتح البرنامج.",
                )
                2 -> SmsTutorialPage()
                3 -> TutorialPage(
                    "✅", "محتاج مراجعة",
                    "لما البرنامج مش متأكد، بيحط العملية في \"محتاج مراجعة\" في الرئيسية: محل جديد، أو تحويل لحد، أو نفس المصروف متسجل مرتين.\n\nاختار نوع المحل الجديد مرة واحدة والبرنامج هيفتكره.",
                )
                4 -> TutorialPage(
                    "📊", "الميزانية والتقارير",
                    "حط حد شهري لأي نوع، وهيجيلك تنبيه عند ٨٠٪ و١٠٠٪. والرسوم بتوريك فلوسك راحت فين.\n\nمش محتاج حاجة؟ اقفلها من الإعدادات › المميزات.",
                )
                5 -> MoneyPage()
                6 -> AccountsPage(dao, accounts)
                7 -> CategoriesPage(dao)
                8 -> SmsSetupPage()
            }
        }
        // Page dots and buttons.
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.Center) {
            repeat(total) { i ->
                Box(Modifier.padding(3.dp).size(if (i == page) 9.dp else 7.dp).clip(CircleShape).background(if (i == page) C.teal else Color(0xFFCBD5E1)))
            }
        }
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (page > 0) OutlinedButton(onClick = { page-- }, modifier = Modifier.weight(1f)) { Text("رجوع") }
            val last = page == total - 1
            when {
                last && tutorialOnly -> Button(onClick = { finish(false) }, modifier = Modifier.weight(1f)) { Text("تمام") }
                last -> {
                    OutlinedButton(onClick = { finish(false) }, modifier = Modifier.weight(1f)) { Text("بعدين") }
                    Button(onClick = { finish(true) }, modifier = Modifier.weight(1f)) { Text("علّمه دلوقتي") }
                }
                else -> Button(
                    enabled = page != 6 || accounts.isNotEmpty(),
                    onClick = { page++ }, modifier = Modifier.weight(1f),
                ) { Text(if (page == 6 && accounts.isEmpty()) "ضيف حساب الأول" else "التالي") }
            }
        }
    }
}

@Composable
private fun TutorialPage(icon: String, title: String, text: String) {
    Spacer(Modifier.height(24.dp))
    Text(icon, fontSize = 64.sp, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
    Text(title, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = C.text, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
    Text(text, fontSize = 16.sp, color = C.grey, lineHeight = 23.sp)
}

/** How teaching a bank SMS works, with a coloured example. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SmsTutorialPage() {
    Spacer(Modifier.height(8.dp))
    Text("✉️", fontSize = 56.sp, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
    Text("علّمه رسايل البنك", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = C.text, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
    Text("كل بنك بيكتب رسايله بشكل مختلف، فبتوري البرنامج مثال واحد من كل نوع، وبعدها بيقراهم لوحده.", fontSize = 15.sp, color = C.grey, lineHeight = 21.sp)
    Card {
        Text("مثال: دوس على الكلمات كده", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = C.grey)
        Spacer(Modifier.height(6.dp))
        val green = Color(0xFF16A34A); val blue = Color(0xFF2563EB); val purple = Color(0xFF9333EA); val orange = Color(0xFFF97316)
        val example: List<Pair<String, Color?>> = listOf(
            "Your" to null, "card" to null, "**1234" to null, "was" to null, "charged" to null, "EGP250.00" to green, "at" to null,
            "SPINNEYS" to blue, "MAADI" to blue, "on" to null, "12/03." to null, "Balance:" to null, "4,120.50" to purple,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            example.forEach { (w, c) ->
                Text(
                    w, fontSize = 14.sp, color = if (c != null) Color.White else C.text, fontWeight = if (c != null) FontWeight.Bold else FontWeight.Normal,
                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(c ?: Color(0xFFF1F5F9)).padding(horizontal = 6.dp, vertical = 3.dp),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Legend(green, "المبلغ (لازم)")
        Legend(blue, "المحل أو الشخص")
        Legend(purple, "الرصيد بعدها (لو مكتوب)")
        Legend(orange, "كلمة بتتغير كل مرة (زي فرع أو اسم)")
    }
    Steps(
        "الإعدادات › رسايل البنك › علّم رسالة جديدة.",
        "اختار اسم البنك، وبعدين رسالة واحدة، زي شراء بالكارت.",
        "دوس على الكلمات بالألوان زي ما فوق.",
        "قول معناها (مصروف، فلوس داخلة، تحويل بين حساباتك) وأنهي حساب. واحفظ.",
        "اعمل كده مرة لكل نوع رسالة: شراء، فلوس داخلة، تحويلات.",
    )
    Text("أكواد التأكيد دايماً بيتجاهلها ومش بيحفظها.", fontSize = 13.sp, color = C.teal, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun Legend(c: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
        Box(Modifier.size(14.dp).clip(RoundedCornerShape(4.dp)).background(c))
        Text("  $text", fontSize = 13.sp, color = C.text)
    }
}

@Composable
private fun Steps(vararg steps: String) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        steps.forEachIndexed { i, s ->
            Row {
                Text("${i + 1}.", fontWeight = FontWeight.Bold, color = C.teal, fontSize = 14.sp, modifier = Modifier.width(22.dp))
                Text(s, fontSize = 14.sp, color = C.text)
            }
        }
    }
}

@Composable
private fun SetupTitle(title: String, sub: String) {
    Spacer(Modifier.height(8.dp))
    Text(title, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = C.text)
    Text(sub, fontSize = 14.sp, color = C.grey)
}

@Composable
private fun MoneyPage() {
    val context = LocalContext.current
    var currency by remember { mutableStateOf(Settings.currency(context)) }
    var payday by remember { mutableStateOf(Settings.payday(context).takeIf { it > 0 }?.toString() ?: "") }
    SetupTitle("فلوسك", "تقدر تغيّر ده بعدين من الإعدادات › المميزات.")
    OutlinedTextField(
        currency, { currency = it.take(6); Settings.setCurrency(context, currency) },
        label = { Text("العملة، مثلاً: ج.م") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        payday, { v -> payday = v.filter { it.isDigit() }.take(2); payday.toIntOrNull()?.takeIf { it in 1..31 }?.let { Settings.setPayday(context, it) } },
        label = { Text("يوم القبض: اليوم اللي المرتب بينزل فيه (اختياري)") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
    Text("شهر الميزانية بيبدأ يوم القبض. سيبه فاضي عشان يبدأ يوم ١.", fontSize = 13.sp, color = C.grey)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AccountsPage(dao: MoneyDao, accounts: List<Account>) {
    val txns by remember { dao.transactions() }.collectAsState(initial = emptyList())
    val bal = balances(accounts, txns)
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Account?>(null) }
    SetupTitle("حساباتك", "ضيف كل مكان فيه فلوسك: بنوك، كروت، كاش، محافظ. واكتب في كل واحد كام النهارده.")
    Card {
        if (accounts.isEmpty()) Text("مفيش لسه.", fontSize = 14.sp, color = C.grey, modifier = Modifier.padding(vertical = 6.dp))
        accounts.forEachIndexed { i, a ->
            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable { editing = a }, verticalAlignment = Alignment.CenterVertically) {
                IconTile(accountIcon(a.kind), accountColor(a.kind), size = 32.dp)
                Text("  ${a.name}", fontSize = 15.sp, color = C.text, modifier = Modifier.weight(1f))
                val b = bal[a.id] ?: 0L
                Text(money(if (a.kind == AccountKind.CARD) -b else b), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = C.text)
            }
            if (i < accounts.lastIndex) HorizontalDivider(color = C.line)
        }
    }
    Button(onClick = { adding = true }, modifier = Modifier.fillMaxWidth()) { Text("+ إضافة حساب") }
    if (adding) AccountDialog(dao, null, 0L, null) { adding = false }
    editing?.let { a -> AccountDialog(dao, a, bal[a.id] ?: 0L, null) { editing = null } }
}

@Composable
private fun CategoriesPage(dao: MoneyDao) {
    val all by remember { dao.allCategories() }.collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    var newName by remember { mutableStateOf("") }
    val mains = all.filter { it.parentId == null }.sortedWith(compareBy({ it.sortOrder }, { it.name }))
    SetupTitle("الأنواع بتاعتك", "شيل العلامة من اللي مش محتاجه وضيف بتاعك. بعدين تقدر تغيّر الأيقونات والألوان من الإعدادات › الأنواع.")
    Card {
        mains.forEachIndexed { i, c ->
            Row(Modifier.fillMaxWidth().clickable { scope.launch { toggle(dao, all, c) } }, verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = !c.archived, onCheckedChange = { scope.launch { toggle(dao, all, c) } })
                CategoryIcon(c, size = 30.dp)
                Text("  ${c.name}", fontSize = 15.sp, color = if (c.archived) C.grey else C.text)
            }
            if (i < mains.lastIndex) HorizontalDivider(color = C.line)
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(newName, { newName = it }, label = { Text("نوع جديد") }, singleLine = true, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        Button(enabled = newName.isNotBlank(), onClick = {
            val n = newName.trim(); newName = ""
            scope.launch {
                dao.insertCategory(Category(name = n, sortOrder = dao.maxCategoryOrder() + 1, color = CategoryLook.nextColor(all.map { it.color }), icon = "🏷️"))
            }
        }) { Text("إضافة") }
    }
}

/** Untick = hide the category and its subcategories; tick = bring them back. */
private suspend fun toggle(dao: MoneyDao, all: List<Category>, c: Category) {
    if (!c.archived) dao.archiveCategory(c.id)
    else all.filter { it.id == c.id || it.parentId == c.id }.forEach { dao.updateCategory(it.copy(archived = false)) }
}

@Composable
private fun SmsSetupPage() {
    SetupTitle("رسايل البنك", "عايز البرنامج يقرا رسايل البنك لوحده؟")
    Text("بتوريه رسالة من البنك وتدوس على المبلغ والمحل. بتاخد حوالي دقيقة لكل نوع.", fontSize = 15.sp, color = C.text, lineHeight = 21.sp)
    Text("لو البنك مش بيبعت رسايل مفيش مشكلة: سجّل بالصوت أو بالكتابة.", fontSize = 14.sp, color = C.grey)
    Text("تقدر تعمل ده بعدين من الإعدادات › رسايل البنك.", fontSize = 14.sp, color = C.grey)
}
