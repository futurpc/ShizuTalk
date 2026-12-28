package app.shizutalk.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsMatchTest {
    private val docs = listOf(
        SettingDoc(0, "Recording", page = "Recording"),
        SettingDoc(1, "Contacts", "Numbers saved in your contacts", "Recording", "Record on their own"),
        SettingDoc(2, "Floating record button", "A small button over your phone app during calls.", "Recording", "Record by hand"),
        SettingDoc(3, "Recording quality", null, "Recording", "Audio and vibration", listOf("Format", "Mono", "Stereo")),
        SettingDoc(4, "Only on Wi-Fi", null, "Storage", "Google Drive"),
        SettingDoc(5, "Notification sounds", "Sounds and other options for each kind of notification", "Notifications"),
        SettingDoc(6, "Theme", "Follows the dark theme setting of your phone.", "Appearance", null, listOf("Light", "Dark")),
        SettingDoc(7, "App lock", "Ask for your fingerprint, face or screen lock to open ShizuTalk.", "Privacy and security"),
    )

    private fun ids(query: String, list: List<SettingDoc> = docs) = SettingsMatch.search(list, query).map { it.id }

    @Test
    fun anEmptyQueryFindsNothing() {
        assertEquals(emptyList<Int>(), ids(""))
        assertEquals(emptyList<Int>(), ids("   "))
    }

    @Test
    fun wordPrefixesMatchAndTitlesRankFirst() {
        val found = ids("rec")
        assertEquals(0, found.first())
        assertTrue(found.containsAll(listOf(1, 2, 3)))
        assertEquals(listOf(2), ids("float"))
    }

    @Test
    fun everyWordMustMatchSomewhere() {
        assertEquals(listOf(4), ids("drive wifi"))
        assertEquals(emptyList<Int>(), ids("drive theme"))
    }

    @Test
    fun keywordsAndSummariesAreSearched() {
        assertEquals(listOf(3), ids("stereo"))
        assertEquals(listOf(7), ids("fingerprint"))
        assertEquals(6, ids("dark").first())
    }

    @Test
    fun oneTypoIsForgiven() {
        assertEquals(listOf(2), ids("floting"))
        assertEquals(listOf(7), ids("fingreprint"))
        assertEquals(5, ids("notifcation").first())
        assertEquals(emptyList<Int>(), ids("xyzzy"))
    }

    @Test
    fun shortWordsNeedAnExactPrefix() {
        assertEquals(emptyList<Int>(), ids("tme"))
        assertEquals(6, ids("thme").first())
        assertEquals(listOf(6), ids("them"))
    }

    @Test
    fun caseAndAccentsAreIgnored() {
        val german = listOf(SettingDoc(0, "Schwebende Aufnahmetaste", page = "Aufnahme"), SettingDoc(1, "Größe", page = "Speicher"))
        assertEquals(listOf(0), ids("SCHWEBENDE", german))
        assertEquals(listOf(1), ids("grosse", german))
        assertEquals(listOf(1), ids("große", german))
        assertEquals(listOf(0), ids("aufnahmtaste", german))
    }

    @Test
    fun hebrewMatchesWithFinalLettersAndPrefixes() {
        val hebrew = listOf(
            SettingDoc(0, "כפתור הקלטה צף", page = "הקלטה"),
            SettingDoc(1, "נעילת האפליקציה", page = "פרטיות ואבטחה"),
            SettingDoc(2, "ערכת נושא", "לפי הגדרת העיצוב הכהה בטלפון", "מראה"),
        )
        assertEquals(listOf(0), ids("כפתו", hebrew))
        assertEquals(listOf(1), ids("אפליקציה", hebrew))
        assertEquals(listOf(1), ids("נעילה האפליקציה", hebrew).take(1))
        assertEquals(listOf(2), ids("כהה", hebrew))
        assertEquals(listOf(2), ids("עיצוב", hebrew))
        assertEquals(listOf(0), ids("כפתר", hebrew))
    }

    @Test
    fun hebrewConstructAndPluralFormsMatchWithoutWideningShortWords() {
        val hebrew = listOf(
            SettingDoc(0, "נעילה אחרי", page = "פרטיות ואבטחה"),
            SettingDoc(1, "נעילת האפליקציה", page = "פרטיות ואבטחה"),
            SettingDoc(2, "איכות ההקלטה", page = "הקלטה"),
            SettingDoc(3, "מיקום ההקלטות", page = "אחסון"),
            SettingDoc(4, "ערכת נושא", page = "מראה", keywords = listOf("בהיר", "כהה")),
        )
        assertEquals(listOf(0, 1), ids("נעילה", hebrew))
        assertEquals(listOf(4), ids("כהה", hebrew))
        assertTrue(ids("הקלטה", hebrew).containsAll(listOf(2, 3)))
        assertEquals(listOf(3), ids("הקלטות", hebrew))
    }

    @Test
    fun arabicMatchesWithTheArticleAndLetterForms() {
        val arabic = listOf(
            SettingDoc(0, "جودة التسجيل", page = "التسجيل"),
            SettingDoc(1, "قفل التطبيق", page = "الخصوصية والأمان"),
            SettingDoc(2, "اللغة", page = "المظهر"),
        )
        assertEquals(0, ids("تسجيل", arabic).first())
        assertEquals(listOf(1), ids("قفل", arabic))
        assertEquals(listOf(1), ids("الامان", arabic))
        assertEquals(listOf(0), ids("جوده", arabic))
        assertEquals(listOf(2), ids("لغة", arabic))
    }

    @Test
    fun japaneseMatchesInsideWords() {
        val japanese = listOf(SettingDoc(0, "通話を録音", page = "録音"), SettingDoc(1, "アプリのロック", page = "プライバシー"))
        assertEquals(listOf(0), ids("録音", japanese))
        assertEquals(listOf(1), ids("ロック", japanese))
    }

    @Test
    fun aTitleThatStartsWithTheWordComesFirst() {
        val list = listOf(
            SettingDoc(0, "Record button in the call notification", page = "Recording"),
            SettingDoc(1, "Notifications", page = "Settings"),
            SettingDoc(2, "One notification per call", page = "Notifications"),
        )
        assertEquals(1, ids("notif", list).first())
        assertEquals(1, ids("notfication", list).first())
    }

    @Test
    fun prefixDistanceCountsTranspositionsAsOneEdit() {
        assertEquals(1, SettingsMatch.prefixDistance("recrod", "recording", 1))
        assertEquals(0, SettingsMatch.prefixDistance("reco", "recording", 1))
        assertEquals(2, SettingsMatch.prefixDistance("abcd", "xyzw", 1))
    }
}
