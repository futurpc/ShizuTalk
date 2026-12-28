package app.shizutalk.search

import app.shizutalk.data.CallRecord
import app.shizutalk.data.Direction
import app.shizutalk.data.Folder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId

class AskedSearchTest {
    private val zone = ZoneId.of("Asia/Jerusalem")
    private val now = LocalDate.of(2026, 12, 25).atTime(19, 0).atZone(zone).toInstant().toEpochMilli()

    private fun call(number: String, name: String?, custom: String? = null, app: String? = null) =
        CallRecord(id = number, startedAt = 1, endedAt = 2, number = number, name = name, customName = custom, appPackage = app, audioFile = "a.ogg")

    private val calls = listOf(
        call("1", "אמא"), call("2", "אמא של יונתן"), call("3", "דנה כהן"), call("4", "Mom"), call("5", "Dr. Levi Cohen"), call("6", "ביטוח לאומי"),
        call("7", "גבי"), call("8", null, custom = "Kitchen renovation"), call("9", "יוסי הטכנאי"), call("10", "Dana", app = "com.whatsapp"), call("11", null), call("12", "Mike Brown"),
    )
    private val known = Known(calls, listOf(Folder("w", "עבודה", 1), Folder("f", "Family", 2)))

    private fun ask(query: String, skip: Set<AskedKind> = emptySet()) = AskedSearch.of(query, known, skip, now, zone, DayOfWeek.SUNDAY)

    private fun check(query: String, text: String, vararg kinds: AskedKind, filters: (SearchFilters) -> Unit = {}) {
        val asked = ask(query)
        assertEquals(query, text to kinds.toSet(), asked.text to asked.kinds)
        filters(asked.filters)
    }

    private fun people(query: String, text: String, vararg numbers: String) {
        val asked = ask(query)
        assertEquals(query, text to numbers.toSet(), asked.text to asked.filters.people.orEmpty())
    }

    @Test fun everythingTogether() {
        check("שיחה ארוכה עם אמא מהחודש שעבר על הביטוח", "הביטוח", AskedKind.TIME, AskedKind.LENGTH, AskedKind.CONTACT) {
            assertEquals(600_000L, it.minMs)
            assertEquals(setOf("1"), it.people)
            assertEquals(LocalDate.of(2026, 11, 1).atStartOfDay(zone).toInstant().toEpochMilli(), it.fromMs)
        }
        check("a long incoming call from Mom last week about the car", "the car", AskedKind.TIME, AskedKind.LENGTH, AskedKind.CONTACT, AskedKind.DIRECTION) {
            assertEquals(Direction.INCOMING, it.direction)
            assertEquals(setOf("4"), it.people)
        }
    }

    @Test fun contactsInHebrew() {
        people("שיחה עם אמא של יונתן על יום ההולדת", "יום ההולדת", "2")
        people("דיברתי עם דנה על החוזה", "דיברתי על החוזה", "3")
        people("שיחה מאמא", "", "1")
        people("מה הטכנאי אמר על המזגן", "מה אמר על המזגן", "9")
        people("אמא התקשרה אליי לגבי ארוחת שישי", "ארוחת שישי", "1")
        people("התקשרתי לדנה בקשר לדירה", "בקשר לדירה", "3")
        people("הטופס של ביטוח לאומי", "הטופס", "6")
    }

    @Test fun aFirstNameMeansEveryoneWithIt() {
        val some = Known(listOf(call("1", "דנה"), call("2", "דנה כהן"), call("3", "אמא"), call("4", "אמא יונתן"), call("5", "דנה של יוסי")), emptyList())
        fun who(query: String) = AskedSearch.of(query, some, emptySet(), now, zone, DayOfWeek.SUNDAY).let { it.filters.people to it.labels[AskedKind.CONTACT] }
        assertEquals(setOf("1", "2") to "דנה", who("שיחה עם דנה"))
        assertEquals(setOf("2") to "דנה כהן", who("שיחה עם דנה כהן"))
        assertEquals(setOf("3") to "אמא", who("שיחה עם אמא"))
    }

    @Test fun contactsInEnglish() {
        people("call with Mom about rent", "rent", "4")
        people("what did Mom say about the wedding", "what did say about the wedding", "4")
        people("what did Dr Cohen say about the results", "what did say about the results", "5")
        people("Mom called me about the keys", "the keys", "4")
        people("I called Mike about the invoice", "the invoice", "12")
        people("Mike Brown invoice", "invoice", "12")
    }

    @Test fun wordsAboutTheTopicAreNotPeople() {
        for (query in listOf("ביטוח רכב", "בעיה עם ביטוח הרכב", "kitchen renovation costs", "שיחה לגבי הדירה", "גבי", "mom and dad jokes", "talk to someone", "לדבר עם מישהו")) {
            assertEquals(query, null, ask(query).filters.people)
        }
    }

    @Test fun length() {
        check("calls over 20 minutes about the budget", "the budget", AskedKind.LENGTH) { assertEquals(1_200_000L, it.minMs) }
        check("short calls about delivery", "delivery", AskedKind.LENGTH) { assertEquals(120_000L, it.maxMs) }
        check("calls longer than half an hour", "", AskedKind.LENGTH) { assertEquals(1_800_000L, it.minMs) }
        check("calls under an hour about tax", "tax", AskedKind.LENGTH) { assertEquals(3_600_000L, it.maxMs) }
        check("שיחות מעל 10 דקות על המשכנתא", "המשכנתא", AskedKind.LENGTH) { assertEquals(600_000L, it.minMs) }
        check("שיחה ארוכה מ-5 דקות על המשכנתא", "המשכנתא", AskedKind.LENGTH) { assertEquals(300_000L, it.minMs) }
        check("שיחות של יותר מחצי שעה על טיסה", "טיסה", AskedKind.LENGTH) { assertEquals(1_800_000L, it.minMs) }
        check("שיחות קצרות על משלוח", "משלוח", AskedKind.LENGTH) { assertEquals(120_000L, it.maxMs) }
        check("he was more than 10 minutes late", "he was more than 10 minutes late")
        check("a long trip", "a long trip")
    }

    @Test fun direction() {
        check("שיחה נכנסת ארוכה על דירה", "דירה", AskedKind.LENGTH, AskedKind.DIRECTION) { assertEquals(Direction.INCOMING, it.direction) }
        check("שיחות יוצאות על דירה", "דירה", AskedKind.DIRECTION) { assertEquals(Direction.OUTGOING, it.direction) }
        check("outgoing calls about parking", "parking", AskedKind.DIRECTION) { assertEquals(Direction.OUTGOING, it.direction) }
        check("השליח שהתקשר אליי", "השליח", AskedKind.DIRECTION) { assertEquals(Direction.INCOMING, it.direction) }
    }

    @Test fun categoryAndApp() {
        check("שיחות עבודה על התקציב", "התקציב", AskedKind.CATEGORY) { assertEquals("w", it.category) }
        check("family calls about dinner", "dinner", AskedKind.CATEGORY) { assertEquals("f", it.category) }
        check("dinner in the family category", "dinner", AskedKind.CATEGORY) { assertEquals("f", it.category) }
        check("ראיון עבודה", "ראיון עבודה")
        check("the family dinner", "the family dinner")
        check("WhatsApp call with Dana about the trip", "the trip", AskedKind.APP, AskedKind.CONTACT) { assertEquals(setOf("com.whatsapp"), it.apps) }
        check("שיחת וואטסאפ על הטיול", "הטיול", AskedKind.APP) { assertEquals(setOf("com.whatsapp"), it.apps) }
        check("the photo she sent on WhatsApp", "the photo she sent on WhatsApp")
        check("Telegram calls about work", "Telegram calls about work")
    }

    @Test fun appsAreTheOnesNamed() {
        val names = mapOf("us.zoom.videomeetings" to "Zoom", "org.telegram.messenger" to "Telegram", "com.whatsapp" to "WhatsApp", "com.whatsapp.w4b" to "WhatsApp Business", "com.google.android.apps.tachyon" to "Google Meet")
        val before = CallRecord.appNames
        CallRecord.appNames = { names[it] ?: it }
        try {
            val all = Known(names.keys.mapIndexed { i, id -> call("$i", null, app = id) }, emptyList())
            fun apps(query: String) = AskedSearch.of(query, all, emptySet(), now, zone, DayOfWeek.SUNDAY).let { it.filters.apps.orEmpty().map(names::getValue).toSet() to it.text }
            assertEquals(setOf("Google Meet") to "", apps("meet calls"))
            assertEquals(emptySet<String>() to "messenger calls", apps("messenger calls"))
            assertEquals(setOf("WhatsApp", "WhatsApp Business") to "the trip", apps("calls on WhatsApp about the trip"))
            assertEquals(setOf("WhatsApp Business") to "the order", apps("whatsapp business calls about the order"))
            assertEquals(setOf("Zoom") to "התקציב", apps("שיחות בזום על התקציב"))
        } finally {
            CallRecord.appNames = before
        }
    }

    @Test fun lookalikesAreLeftAlone() {
        for (query in listOf("a call with the kitchen contractor", "calls with kitchen guys")) assertEquals(query, null, ask(query).filters.people)
        for (query in listOf("I called in sick", "we called off the wedding", "he called me a taxi")) assertEquals(query, emptySet<AskedKind>(), ask(query).kinds)
        assertEquals(null, ask("calls over 2 hours ago about rent").filters.minMs)
        check("calls of more than ten minutes about rent", "rent", AskedKind.LENGTH) { assertEquals(600_000L, it.minMs) }
    }

    @Test fun withoutATopicEverythingIsListed() {
        for (query in listOf("calls from Mom yesterday", "כל השיחות מאתמול", "שיחות עם אמא", "yesterday", "find all long calls", "who called me yesterday")) assertTrue(query, ask(query).everything)
        for (query in listOf("calls", "שיחות", "rent", "calls about rent yesterday")) assertFalse(query, ask(query).everything)
    }

    @Test fun aRemovedHintGoesBackToTheWords() {
        val asked = ask("long call with Mom about rent", setOf(AskedKind.CONTACT))
        assertEquals("call with Mom about rent" to setOf(AskedKind.LENGTH), asked.text to asked.kinds)
        assertEquals("rent", ask("long call with Mom about rent", setOf(AskedKind.LENGTH)).let { if (it.filters.people == setOf("4")) "rent" else it.toString() })
        assertEquals(emptySet<AskedKind>(), ask("yesterday", setOf(AskedKind.TIME)).kinds)
    }

    @Test fun filtersPickedByHandWin() {
        val own = SearchFilters(direction = Direction.OUTGOING, contact = "9")
        val asked = ask("incoming calls from Mom last week about rent", AskedSearch.setIn(own))
        assertEquals(setOf(AskedKind.TIME), asked.kinds)
        assertEquals(Direction.OUTGOING, asked.over(own).direction)
        assertEquals(null, asked.over(own).people)
    }

    @Test fun peopleAndAppsFilterCalls() {
        assertEquals(listOf("1"), calls.filter(SearchFilters(people = setOf("1"))::accepts).map { it.id })
        assertEquals(listOf("10"), calls.filter(SearchFilters(apps = setOf("com.whatsapp"))::accepts).map { it.id })
    }
}
