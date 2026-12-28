package app.shizutalk.search

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

class AskedTimeTest {
    private val zone = ZoneId.of("Asia/Jerusalem")
    private val now = LocalDate.of(2026, 12, 25).atTime(19, 0).atZone(zone).toInstant().toEpochMilli()

    private fun check(query: String, text: String, from: String?, to: String?) {
        val asked = AskedTime.of(query, now, zone, DayOfWeek.SUNDAY)
        fun day(ms: Long?) = ms?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate().toString() }
        assertEquals(query, listOf(text, from, to), listOf(asked.text, day(asked.fromMs), day(asked.toMs)))
    }

    @Test fun aTopicAfterTheLastMonth() = check("שיחה מהחודש האחרון לגבי שיעורי פסנתר", "שיעורי פסנתר", "2026-11-25", "2026-12-25")

    @Test fun hebrew() {
        check("שיעורי פסנתר בחודש שעבר", "שיעורי פסנתר", "2026-11-01", "2026-11-30")
        check("הזמנה מהשבוע שעבר", "הזמנה", "2026-12-13", "2026-12-19")
        check("מה הרופא אמר אתמול", "מה הרופא אמר", "2026-12-24", "2026-12-24")
        check("השליח מהיום", "השליח", "2026-12-25", "2026-12-25")
        check("ביטוח רכב לפני שבועיים", "ביטוח רכב", "2026-12-07", "2026-12-15")
        check("ביטוח רכב לפני 3 חודשים", "ביטוח רכב", "2026-09-11", "2026-10-11")
        check("החשבונית לפני כמה ימים", "החשבונית", "2026-12-17", "2026-12-23")
        check("טכנאי בשלושת השבועות האחרונים", "טכנאי", "2026-12-04", "2026-12-25")
        check("טכנאי בשבועיים האחרונים", "טכנאי", "2026-12-11", "2026-12-25")
        check("המוסך בחודש הקודם", "המוסך", "2026-11-01", "2026-11-30")
        check("ביטוח בשנה האחרונה", "ביטוח", "2025-12-25", "2026-12-25")
        check("המוסך השבוע", "המוסך", "2026-12-20", "2026-12-25")
        check("שיחות מאוגוסט על דירה", "דירה", "2026-08-01", "2026-08-31")
    }

    @Test fun english() {
        check("a call from the last month about a swimming class", "a swimming class", "2026-11-25", "2026-12-25")
        check("swimming class last month", "swimming class", "2026-11-01", "2026-11-30")
        check("refund from last week", "refund", "2026-12-13", "2026-12-19")
        check("the plumber two weeks ago", "the plumber", "2026-12-07", "2026-12-15")
        check("a couple of days ago the bank called", "the bank called", "2026-12-22", "2026-12-24")
        check("doctor a few months ago", "doctor", "2026-06-08", "2026-11-10")
        check("wallet in the past 10 days", "wallet", "2026-12-15", "2026-12-25")
        check("What did mom say yesterday?", "What did mom say", "2026-12-24", "2026-12-24")
        check("calls from November about rent", "rent", "2026-11-01", "2026-11-30")
    }

    @Test fun wordsAboutTheTopicAreNotDates() {
        for (query in listOf(
            "חופשה באוגוסט", "ארוחה בראש השנה", "היום הולדת של נועה", "מתנה לפני יום ההולדת", "שיחה עם מאיה", "פגישה מחר",
            "a trip in August", "the last invoice", "may I return it", "weekend plans", "מסיבת סוף שנה", "לפני הניתוח",
            "תוכניות לסוף השבוע", "ראש החודש", "פרשת השבוע", "סדר היום", "לפני יום כיפור", "לפני יום ראשון", "לפני חודש רמדאן",
            "לפני שנה חדשה", "שיחה מיוני על הרכב", "call from June about the car", "today's menu", "this month's bill", "the last week of school",
        )) check(query, query, null, null)
    }

    @Test fun openingWordsAreDropped() {
        check("שיחה לגבי שיעורי פסנתר", "שיעורי פסנתר", null, null)
        check("the call about the lost wallet", "the lost wallet", null, null)
        check("call mom", "call mom", null, null)
    }

    @Test fun sinceRunsUntilToday() {
        check("the plumber since yesterday", "the plumber", "2026-12-24", "2026-12-25")
        check("refund since last week", "refund", "2026-12-13", "2026-12-25")
        check("החבילה מאז אתמול", "החבילה", "2026-12-24", "2026-12-25")
    }

    @Test fun singleUnitsAndMonths() {
        check("לפני שבוע על הביטוח", "הביטוח", "2026-12-14", "2026-12-22")
        check("הביטוח לפני שנה", "הביטוח", "2025-08-27", "2026-04-24")
        check("שיחה ביוני על הרכב", "הרכב", "2026-06-01", "2026-06-30")
        check("שיחה מחודש יוני על הרכב", "הרכב", "2026-06-01", "2026-06-30")
        check("call in June about the car", "the car", "2026-06-01", "2026-06-30")
    }

    @Test fun capitalsWorkInTurkish() {
        val before = Locale.getDefault()
        Locale.setDefault(Locale.forLanguageTag("tr"))
        try {
            check("CALLS IN APRIL ABOUT RENT", "RENT", "2026-04-01", "2026-04-30")
            check("RENT SIX DAYS AGO", "RENT", "2026-12-18", "2026-12-20")
        } finally {
            Locale.setDefault(before)
        }
    }

    @Test fun onlyATimeLeavesNoText() = check("yesterday", "", "2026-12-24", "2026-12-24")
}
