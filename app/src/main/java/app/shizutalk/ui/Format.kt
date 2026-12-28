package app.shizutalk.ui

import android.content.Context
import android.icu.text.MeasureFormat
import android.icu.text.NumberFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import android.icu.util.ULocale
import android.text.format.DateFormat
import android.text.format.DateUtils
import app.shizutalk.R
import java.util.Calendar
import java.util.Locale
import kotlin.math.floor

fun formatDuration(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    val locale = Locale.getDefault()
    return if (h > 0) String.format(locale, "%d:%02d:%02d", h, m, s) else String.format(locale, "%d:%02d", m, s)
}

fun formatTime(context: Context, at: Long): String = DateFormat.getTimeFormat(context).format(at)

fun formatDateTime(context: Context, at: Long): String =
    DateUtils.formatDateTime(context, at, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_YEAR)

fun dayLabel(context: Context, at: Long, now: Long = System.currentTimeMillis()): String {
    val day = Calendar.getInstance().apply { timeInMillis = at }
    val today = Calendar.getInstance().apply { timeInMillis = now }
    fun sameDay(a: Calendar, b: Calendar) = a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
    if (sameDay(day, today)) return context.getString(R.string.day_today)
    today.add(Calendar.DAY_OF_YEAR, -1)
    if (sameDay(day, today)) return context.getString(R.string.day_yesterday)
    return DateUtils.formatDateTime(context, at, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_ALL)
}

fun formatBytes(bytes: Long): String = formatMegabytes(bytes / (1024.0 * 1024.0), binary = true)

fun formatSize(bytes: Long): String {
    if (bytes >= 1024 * 1024) return formatBytes(bytes)
    val locale = Locale.getDefault()
    val numbers = NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 0 }
    val kilobytes = if (bytes <= 0) 0 else (bytes / 1024).coerceAtLeast(1)
    return MeasureFormat.getInstance(ULocale.forLocale(locale), MeasureFormat.FormatWidth.SHORT, numbers).format(Measure(kilobytes, MeasureUnit.KILOBYTE))
}

fun formatMegabytes(mb: Double, binary: Boolean = false): String {
    val locale = Locale.getDefault()
    val giga = mb >= 1000
    val numbers = NumberFormat.getNumberInstance(locale).apply {
        maximumFractionDigits = if (giga) 1 else 0
        minimumFractionDigits = if (giga) 1 else 0
    }
    val value = if (giga) mb / (if (binary) 1024.0 else 1000.0) else mb
    val unit = if (giga) MeasureUnit.GIGABYTE else MeasureUnit.MEGABYTE
    return MeasureFormat.getInstance(ULocale.forLocale(locale), MeasureFormat.FormatWidth.SHORT, numbers).format(Measure(value, unit))
}

fun formatPercent(fraction: Float): String =
    NumberFormat.getPercentInstance(Locale.getDefault()).format(floor(fraction.coerceIn(0f, 1f) * 100.0) / 100.0)

fun formatDecimal(value: Float): String =
    NumberFormat.getNumberInstance(Locale.getDefault()).apply { maximumFractionDigits = 2 }.format(value.toDouble())

fun withPercent(context: Context, label: String, fraction: Float?): String =
    if (fraction == null) label else context.getString(R.string.progress_percent, label, formatPercent(fraction))
