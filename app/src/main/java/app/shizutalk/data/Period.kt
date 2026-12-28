package app.shizutalk.data

object Period {
    const val DAY = 1
    const val WEEK = 7
    const val MONTH = 30
    const val YEAR = 365
    const val MAX_DAYS = 100 * YEAR

    val UNITS = listOf(DAY, WEEK, MONTH, YEAR)

    fun unitOf(days: Int): Int = when {
        days <= 0 -> DAY
        days % YEAR == 0 -> YEAR
        days % MONTH == 0 -> MONTH
        days % WEEK == 0 -> WEEK
        else -> DAY
    }

    fun amountOf(days: Int): Int = if (days <= 0) 0 else days / unitOf(days)

    fun days(amount: Int, unit: Int): Int? =
        if (amount <= 0 || unit !in UNITS) null else (amount.toLong() * unit).coerceAtMost(MAX_DAYS.toLong()).toInt()
}
