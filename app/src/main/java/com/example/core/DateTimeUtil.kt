package com.example.core

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Thread-safe UTC ISO-8601 storage & local display date utilities compatible with API 24+.
 */
object DateTimeUtil {
    private val utcTimeZone: TimeZone = TimeZone.getTimeZone("UTC")

    private fun threadLocalFormat(pattern: String, locale: Locale, tz: TimeZone? = null): ThreadLocal<SimpleDateFormat> =
        object : ThreadLocal<SimpleDateFormat>() {
            override fun initialValue(): SimpleDateFormat =
                SimpleDateFormat(pattern, locale).apply {
                    if (tz != null) timeZone = tz
                }
        }

    private val utcIsoTl = threadLocalFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US, utcTimeZone)
    private val utcIsoSecTl = threadLocalFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US, utcTimeZone)
    private val localDateTimeSecTl = threadLocalFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
    private val localMonthTl = threadLocalFormat("yyyy-MM", Locale.getDefault())
    private val localDayTl = threadLocalFormat("yyyy-MM-dd", Locale.getDefault())
    private val localTimeTl = threadLocalFormat("HH:mm", Locale.getDefault())
    private val localDateTimeTl = threadLocalFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
    private val monthDayCnTl = threadLocalFormat("MM月dd日", Locale.CHINA)
    private val monthDayWeekCnTl = threadLocalFormat("MM月dd日 EEEE", Locale.CHINA)
    private val backupTsTl = threadLocalFormat("yyyyMMdd_HHmmss", Locale.US)

    private fun utcIsoFormatter(): SimpleDateFormat = utcIsoTl.get()!!
    private fun utcIsoSecondsFormatter(): SimpleDateFormat = utcIsoSecTl.get()!!

    fun nowUtcIso(): String = formatUtcIso(System.currentTimeMillis())

    fun formatUtcIso(epochMillis: Long): String = utcIsoFormatter().format(Date(epochMillis))

    fun parseUtcIsoToMillis(iso: String?): Long {
        if (iso.isNullOrBlank()) return System.currentTimeMillis()
        val trimmed = iso.trim()
        return runCatching { utcIsoFormatter().parse(trimmed)?.time }.getOrNull()
            ?: runCatching { utcIsoSecondsFormatter().parse(trimmed)?.time }.getOrNull()
            ?: runCatching { localDateTimeSecTl.get()!!.parse(trimmed)?.time }.getOrNull()
            ?: runCatching { localDayTl.get()!!.parse(trimmed)?.time }.getOrNull()
            ?: System.currentTimeMillis()
    }

    fun currentMonthPeriod(): String = monthPeriodOf(System.currentTimeMillis())

    fun monthPeriodOf(epochMillis: Long): String =
        localMonthTl.get()!!.format(Date(epochMillis))

    fun monthRangeUtcIso(monthPeriod: String): Pair<String, String> {
        val parts = monthPeriod.split("-")
        val year = parts.getOrNull(0)?.toIntOrNull() ?: Calendar.getInstance().get(Calendar.YEAR)
        val month = (parts.getOrNull(1)?.toIntOrNull() ?: 1) - 1
        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month)
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val start = formatUtcIso(cal.timeInMillis)
        cal.add(Calendar.MONTH, 1)
        val end = formatUtcIso(cal.timeInMillis - 1)
        return start to end
    }

    fun shiftMonthPeriod(monthPeriod: String, deltaMonths: Int): String {
        val parts = monthPeriod.split("-")
        val year = parts.getOrNull(0)?.toIntOrNull() ?: Calendar.getInstance().get(Calendar.YEAR)
        val month = (parts.getOrNull(1)?.toIntOrNull() ?: 1) - 1
        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month)
            set(Calendar.DAY_OF_MONTH, 1)
            add(Calendar.MONTH, deltaMonths)
        }
        return monthPeriodOf(cal.timeInMillis)
    }

    fun formatMonthLabel(monthPeriod: String): String {
        val parts = monthPeriod.split("-")
        val year = parts.getOrNull(0)?.toIntOrNull() ?: return monthPeriod
        val month = parts.getOrNull(1)?.toIntOrNull() ?: return monthPeriod
        return "${year}年${month}月"
    }

    fun localDayKey(utcIso: String): String {
        val millis = parseUtcIsoToMillis(utcIso)
        return localDayTl.get()!!.format(Date(millis))
    }

    fun localDayOfMonth(utcIso: String): Int {
        val millis = parseUtcIsoToMillis(utcIso)
        val cal = Calendar.getInstance().apply { timeInMillis = millis }
        return cal.get(Calendar.DAY_OF_MONTH)
    }

    fun formatDayHeader(dayKey: String): String {
        val dayFmt = localDayTl.get()!!
        val date = runCatching { dayFmt.parse(dayKey) }.getOrNull() ?: return dayKey
        val cal = Calendar.getInstance()
        val today = dayFmt.format(cal.time)
        cal.add(Calendar.DAY_OF_YEAR, -1)
        val yesterday = dayFmt.format(cal.time)
        return when (dayKey) {
            today -> "今天 · ${monthDayCnTl.get()!!.format(date)}"
            yesterday -> "昨天 · ${monthDayCnTl.get()!!.format(date)}"
            else -> monthDayWeekCnTl.get()!!.format(date)
        }
    }

    fun formatLocalTime(utcIso: String): String {
        val millis = parseUtcIsoToMillis(utcIso)
        return localTimeTl.get()!!.format(Date(millis))
    }

    fun formatLocalDateTime(utcIso: String): String {
        val millis = parseUtcIsoToMillis(utcIso)
        return localDateTimeTl.get()!!.format(Date(millis))
    }

    fun formatLocalDate(utcIso: String): String {
        val millis = parseUtcIsoToMillis(utcIso)
        return localDayTl.get()!!.format(Date(millis))
    }

    fun formatBackupTimestamp(epochMillis: Long = System.currentTimeMillis()): String =
        backupTsTl.get()!!.format(Date(epochMillis))

    fun advanceDueUtcIso(currentDueUtcIso: String, rule: String, intervalDays: Int): String {
        val millis = parseUtcIsoToMillis(currentDueUtcIso)
        val cal = Calendar.getInstance().apply { timeInMillis = millis }
        when (rule) {
            "daily" -> cal.add(Calendar.DAY_OF_YEAR, 1)
            "weekly" -> cal.add(Calendar.WEEK_OF_YEAR, 1)
            "monthly" -> cal.add(Calendar.MONTH, 1)
            "yearly" -> cal.add(Calendar.YEAR, 1)
            "custom_days" -> cal.add(Calendar.DAY_OF_YEAR, intervalDays.coerceAtLeast(1))
            else -> cal.add(Calendar.MONTH, 1)
        }
        return formatUtcIso(cal.timeInMillis)
    }

    fun daysInMonth(monthPeriod: String): Int {
        val parts = monthPeriod.split("-")
        val year = parts.getOrNull(0)?.toIntOrNull() ?: Calendar.getInstance().get(Calendar.YEAR)
        val month = (parts.getOrNull(1)?.toIntOrNull() ?: 1) - 1
        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month)
            set(Calendar.DAY_OF_MONTH, 1)
        }
        return cal.getActualMaximum(Calendar.DAY_OF_MONTH)
    }

    fun currentCyclePeriod(startDay: Int = 1): String =
        cyclePeriodOf(System.currentTimeMillis(), startDay)

    fun cyclePeriodOf(epochMillis: Long, startDay: Int = 1): String {
        val safeDay = startDay.coerceIn(1, 28)
        if (safeDay == 1) return monthPeriodOf(epochMillis)
        val cal = Calendar.getInstance().apply { timeInMillis = epochMillis }
        val dayOfMonth = cal.get(Calendar.DAY_OF_MONTH)
        if (dayOfMonth < safeDay) {
            cal.set(Calendar.DAY_OF_MONTH, 1)
            cal.add(Calendar.MONTH, -1)
        }
        return monthPeriodOf(cal.timeInMillis)
    }

    fun cycleRangeUtcIso(period: String, startDay: Int = 1): Pair<String, String> {
        val safeDay = startDay.coerceIn(1, 28)
        if (safeDay == 1) return monthRangeUtcIso(period)
        val parts = period.split("-")
        val year = parts.getOrNull(0)?.toIntOrNull() ?: Calendar.getInstance().get(Calendar.YEAR)
        val month = (parts.getOrNull(1)?.toIntOrNull() ?: 1) - 1
        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month)
            set(Calendar.DAY_OF_MONTH, safeDay)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val start = formatUtcIso(cal.timeInMillis)
        cal.add(Calendar.MONTH, 1)
        val end = formatUtcIso(cal.timeInMillis - 1)
        return start to end
    }

    fun formatCycleLabel(period: String, startDay: Int = 1): String {
        val safeDay = startDay.coerceIn(1, 28)
        if (safeDay == 1) return formatMonthLabel(period)
        val parts = period.split("-")
        val year = parts.getOrNull(0)?.toIntOrNull() ?: return period
        val month = (parts.getOrNull(1)?.toIntOrNull() ?: 1) - 1
        val startCal = Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month)
            set(Calendar.DAY_OF_MONTH, safeDay)
        }
        val endCal = (startCal.clone() as Calendar).apply {
            add(Calendar.MONTH, 1)
            add(Calendar.DAY_OF_MONTH, -1)
        }
        val sm = startCal.get(Calendar.MONTH) + 1
        val sd = startCal.get(Calendar.DAY_OF_MONTH)
        val em = endCal.get(Calendar.MONTH) + 1
        val ed = endCal.get(Calendar.DAY_OF_MONTH)
        return "${sm}月${sd}日-${em}月${ed}日"
    }

    fun yearRangeUtcIso(year: Int): Pair<String, String> {
        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, Calendar.JANUARY)
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val start = formatUtcIso(cal.timeInMillis)
        cal.add(Calendar.YEAR, 1)
        val end = formatUtcIso(cal.timeInMillis - 1)
        return start to end
    }

    fun daysUntilDayOfMonth(targetDay: Int): Int {
        val safeDay = targetDay.coerceIn(1, 28)
        val today = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val target = (today.clone() as Calendar).apply {
            set(Calendar.DAY_OF_MONTH, safeDay)
        }
        if (target.timeInMillis < today.timeInMillis) {
            target.add(Calendar.MONTH, 1)
        }
        return ((target.timeInMillis - today.timeInMillis) / (24L * 3600L * 1000L)).toInt()
    }
}
