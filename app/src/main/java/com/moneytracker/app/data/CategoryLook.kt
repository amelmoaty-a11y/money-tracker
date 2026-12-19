package com.moneytracker.app.data

/** Colours, icons and starter subcategories for categories. */
object CategoryLook {
    /** Colours you can pick from (0xAARRGGBB). */
    val PALETTE: List<Long> = listOf(
        0xFF16A34A, 0xFFF97316, 0xFF2563EB, 0xFFDC2626, 0xFF4F46E5, 0xFF9333EA,
        0xFF0D9488, 0xFF64748B, 0xFFDB2777, 0xFF78716C, 0xFFCA8A04, 0xFF0891B2,
        0xFF65A30D, 0xFFE11D48, 0xFF7C3AED, 0xFF0F766E, 0xFFEA580C, 0xFF1E3A8A,
    )

    /** Icons you can pick from. */
    val ICONS: List<String> = listOf(
        "🛒", "🍔", "☕", "🍕", "🛵", "🍰", "🚕", "🚌", "🚇", "⛽", "🚗", "🅿️",
        "🔧", "🏠", "💡", "💧", "🔥", "🌐", "📅", "📱", "📞", "🏦", "💳", "💸",
        "👨‍👩‍👧", "👶", "🎁", "❤️", "💊", "🏥", "🎓", "📚", "👕", "💇", "🏋️", "⚽",
        "🎬", "🎮", "✈️", "🏖️", "🐾", "🧾", "🛠️", "🧴", "🧹", "💼", "🕌", "📦",
        "🍎", "🥖", "🥩", "🧃", "🍦", "🍽️", "🚿", "📶", "🏷️",
    )

    /** Starting category name -> (icon, colour). */
    val STARTER: List<Pair<String, Pair<String, Long>>> = listOf(
        "سوبر ماركت وبقالة" to ("🛒" to 0xFF16A34A),
        "أكل ومطاعم" to ("🍔" to 0xFFF97316),
        "مواصلات" to ("🚕" to 0xFF2563EB),
        "بنزين وعربية" to ("⛽" to 0xFFDC2626),
        "فواتير البيت" to ("🏠" to 0xFF4F46E5),
        "أقساط" to ("📅" to 0xFF9333EA),
        "شحن موبايل وخطوط" to ("📱" to 0xFF0D9488),
        "رسوم بنك" to ("🏦" to 0xFF64748B),
        "العيلة" to ("👨‍👩‍👧" to 0xFFDB2777),
        "أخرى" to ("📦" to 0xFF78716C),
        "شيكات" to ("🧾" to 0xFF1E3A8A),
        "صحة وأدوية" to ("💊" to 0xFFE11D48),
        "لبس وتسوق" to ("👕" to 0xFF7C3AED),
        "ترفيه وخروج" to ("🎬" to 0xFFCA8A04),
        "بيت وتصليحات" to ("🛠️" to 0xFF0891B2),
        "تعليم" to ("🎓" to 0xFF65A30D),
        "إكراميات وهدايا" to ("🎁" to 0xFFEA580C),
        "تحويل لحد تاني" to ("💸" to 0xFF0F766E),
    )

    /** Main category -> starter subcategories (name, icon). */
    val STARTER_SUBS: List<Pair<String, List<Pair<String, String>>>> = listOf(
        "سوبر ماركت وبقالة" to listOf("سوبر ماركت" to "🛒", "خضار وفاكهة" to "🍎", "عيش ومخبوزات" to "🥖", "لحمة وفراخ" to "🥩"),
        "أكل ومطاعم" to listOf("مطاعم" to "🍽️", "قهوة وكافيهات" to "☕", "دليفري" to "🛵", "حلويات" to "🍰"),
        "مواصلات" to listOf("تاكسي وأوبر" to "🚕", "مترو وأتوبيس" to "🚇", "ركنة وسايس" to "🅿️"),
        "بنزين وعربية" to listOf("بنزين" to "⛽", "صيانة العربية" to "🔧", "غسيل العربية" to "🚿"),
        "فواتير البيت" to listOf("كهرباء" to "💡", "مياه" to "💧", "غاز" to "🔥", "إنترنت" to "🌐", "إيجار" to "🏠"),
        "شحن موبايل وخطوط" to listOf("كارت شحن" to "📱", "باقات نت" to "📶"),
        "رسوم بنك" to listOf("رسوم تحويل" to "💸", "رسوم كارت" to "💳"),
        "العيلة" to listOf("الأولاد" to "👶"),
        "صحة وأدوية" to listOf("صيدلية" to "💊", "دكاترة وتحاليل" to "🏥"),
        "إكراميات وهدايا" to listOf("إكراميات" to "💸", "هدايا" to "🎁"),
    )

    /** A colour for a new category: the first palette colour not used yet. */
    fun nextColor(used: Collection<Long>): Long = PALETTE.firstOrNull { it !in used } ?: PALETTE[used.size % PALETTE.size]
}
