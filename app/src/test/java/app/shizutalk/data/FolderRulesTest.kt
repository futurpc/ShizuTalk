package app.shizutalk.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class FolderRulesTest {
    private val same = { a: String, b: String -> a.filter(Char::isDigit).takeLast(7) == b.filter(Char::isDigit).takeLast(7) }
    private val mom = FolderContact("Mom", listOf("050-555-0100", "03-555-0101"))
    private val folders = listOf(Folder("family", "Family", 1, listOf(mom)), Folder("work", "Work", 2))

    private fun call(number: String?, endedAt: Long = 10, folder: String? = null) =
        CallRecord(id = "c", startedAt = 1, endedAt = endedAt, number = number, direction = Direction.INCOMING, audioFile = "c.ogg", folderId = folder)

    @Test
    fun aFinishedCallGoesToTheCategoryOfItsContact() {
        assertEquals("family", FolderRules.filed(call(null, 0), call("+972505550100"), folders, same).folderId)
        assertEquals("family", FolderRules.filed(call(null, 0), call("035550101"), folders, same).folderId)
        assertNull(FolderRules.filed(call(null, 0), call("0505559999"), folders, same).folderId)
        assertNull(FolderRules.filed(call(null, 0), call(null), folders, same).folderId)
    }

    @Test
    fun aRuleCanPickAppsOrPhoneCalls() {
        fun fits(call: CallRecord, vararg apps: String) = FolderRules.fits(CategoryRule(apps = apps.toList()), call.copy(durationMs = 5), same) { null }
        val whatsapp = call(null).copy(appPackage = "com.whatsapp")
        assertEquals(listOf(true, false, true), listOf(fits(whatsapp, "com.whatsapp"), fits(whatsapp, CategoryRule.PHONE), fits(whatsapp, CategoryRule.PHONE, "com.whatsapp")))
        assertEquals(listOf(true, false), listOf(fits(call("0505550100"), CategoryRule.PHONE), fits(call("0505550100"), "com.whatsapp")))
        assertEquals(false, fits(call(null).copy(importKey = "k"), CategoryRule.PHONE))
        assertEquals(false, CategoryRule(contacts = listOf(mom), apps = listOf("com.whatsapp")).onlyPeople)
        assertEquals(CategoryRule(), CategoryRule().withApp("a.b", true).withApp("a.b", false))
    }

    @Test
    fun appCallsMatchContactsByName() {
        val named = call(null).copy(appPackage = "com.whatsapp", name = "mom ")
        assertEquals("family", FolderRules.filed(call(null, 0), named, folders, same).folderId)
        assertNull(FolderRules.filed(call(null, 0), named.copy(appPackage = null), folders, same).folderId)
        assertNull(FolderRules.filed(call(null, 0), named.copy(number = "0505559999"), folders, same).folderId)
        assertNull(FolderRules.filed(call(null, 0), named.copy(name = "Mommy"), folders, same).folderId)
    }

    @Test
    fun aCategoryPickedByHandStays() {
        assertEquals("work", FolderRules.filed(call("0505550100", 0), call("0505550100", folder = "work"), folders, same).folderId)
        assertEquals("work", FolderRules.filed(call("0505550100", 0, "work"), call("0505550100"), folders, same).folderId)
        val moved = call("0505550100")
        assertSame(moved, FolderRules.filed(call("0505550100", folder = "family"), moved, folders, same))
    }

    @Test
    fun restoredAndRunningCallsAreLeftAlone() {
        assertNull(FolderRules.filed(null, call("0505550100"), folders, same).folderId)
        assertNull(FolderRules.filed(call("0505550100", 0), call("0505550100", 0), folders, same).folderId)
    }

    @Test
    fun aContactIsInOneCategory() {
        val next = FolderRules.add(folders, "work", FolderContact("Mom", listOf("0505550100")), same)
        assertEquals(listOf(FolderContact("Mom", listOf("03-555-0101"))), next[0].contacts)
        assertEquals(listOf(FolderContact("Mom", listOf("0505550100"))), next[1].contacts)
        assertEquals(1, FolderRules.add(folders, "family", mom, same)[0].contacts.size)
        assertEquals(folders, FolderRules.add(folders, "gone", mom, same))
        val home = FolderContact("Dad", listOf("03-555-0101"))
        assertEquals(listOf(home, mom), FolderRules.add(folders, "family", home, same)[0].contacts)
    }

    @Test
    fun earlierCallsAreTheOnesWithoutACategory() {
        val calls = listOf(
            call("0505550100").copy(id = "a"),
            call("0505550100", folder = "work").copy(id = "b"),
            call("0505559999").copy(id = "c"),
            call("0505550100", 0).copy(id = "d"),
        )
        assertEquals(listOf("a"), FolderRules.earlier(calls, folders[0], same))
        assertEquals(emptyList<String>(), FolderRules.earlier(calls, folders[1], same))
    }

    @Test
    fun categoriesSavedBeforeContactsStillLoad() {
        val old = CallStore.json.decodeFromString<List<Folder>>("""[{"id":"f1","name":"Work","createdAt":5}]""")
        assertEquals(listOf(Folder("f1", "Work", 5)), old)
    }

    private val long = CategoryRule(direction = Direction.INCOMING, minMs = 600_000)
    private val invoice = CategoryRule(words = listOf("invoice"))
    private val ruled = listOf(Folder("bills", "Bills", 1, rules = listOf(invoice)), Folder("family", "Family", 2, listOf(mom)), Folder("long", "Long", 3, rules = listOf(long)))
    private fun lasting(ms: Long, number: String? = "0505559999") = call(number).copy(durationMs = ms)
    private fun transcript(text: String) = Transcript("p", "en", listOf(Segment(0, 1, Speaker.ME, text)), 1)

    @Test
    fun aRuleNeedsEverythingItSays() {
        val rule = CategoryRule(listOf("invoice"), mom, Direction.INCOMING, 60_000, 300_000)
        val fitting = lasting(120_000, "0505550100")
        fun fits(call: CallRecord, text: String? = "the invoice") = FolderRules.fits(rule, call, same) { text?.let(::SaidWords) }
        assertEquals(true, fits(fitting))
        assertEquals(false, fits(fitting, "hello"))
        assertEquals(false, fits(fitting, null))
        assertEquals(false, fits(fitting.copy(direction = Direction.OUTGOING)))
        assertEquals(false, fits(fitting.copy(durationMs = 59_000)))
        assertEquals(false, fits(fitting.copy(durationMs = 301_000)))
        assertEquals(false, fits(fitting.copy(number = "0505559999")))
        assertEquals(false, fits(fitting.copy(number = null)))
        assertEquals(false, FolderRules.fits(CategoryRule(), fitting, same) { null })
        assertEquals(false, FolderRules.fits(CategoryRule(direction = Direction.INCOMING), lasting(0), same) { null })
    }

    @Test
    fun rulesWithoutWordsFileTheCallWhenItEnds() {
        assertEquals("long", FolderRules.filed(call(null, 0), lasting(700_000), ruled, same).folderId)
        assertNull(FolderRules.filed(call(null, 0), lasting(5_000), ruled, same).folderId)
        assertEquals("family", FolderRules.filed(call(null, 0), lasting(700_000, "0505550100"), ruled, same).folderId)
        assertEquals("bills", FolderRules.filed(call(null, 0, "bills"), lasting(700_000), ruled, same).folderId)
    }

    @Test
    fun wordsFileTheCallOnlyWhenItHasNoCategory() {
        assertEquals("bills", FolderRules.folderByWords(ruled, lasting(5_000), transcript("I got the invoices"), same))
        assertNull(FolderRules.folderByWords(ruled, lasting(700_000), transcript("hello"), same))
        assertNull(FolderRules.folderByWords(ruled, lasting(5_000).copy(folderId = "family"), transcript("invoice"), same))
        assertNull(FolderRules.folderByWords(ruled, lasting(5_000).copy(deletedAt = 5), transcript("invoice"), same))
        assertNull(FolderRules.folderByWords(folders, lasting(5_000), transcript("invoice"), same))
    }

    @Test
    fun earlierCallsCanFitARule() {
        val calls = listOf(lasting(5_000).copy(id = "a"), lasting(5_000).copy(id = "b"), lasting(700_000).copy(id = "c", folderId = "family"))
        assertEquals(listOf("a"), FolderRules.earlier(calls, ruled[0], same) { if (it == "a") transcript("an invoice") else null })
        assertEquals(emptyList<String>(), FolderRules.earlier(calls, ruled[2], same))
    }

    private fun set(folders: List<Folder>, id: String, old: CategoryRule?, new: CategoryRule) = FolderRules.setRule(folders, id, old, new, same)
    private val dad = FolderContact("Dad", listOf("0505550200"))

    @Test
    fun rulesAreAddedChangedAndRemoved() {
        val added = set(folders, "work", null, invoice)
        assertEquals(listOf(invoice), added[1].rules)
        assertEquals(emptyList<CategoryRule>(), added[0].rules)
        assertEquals(added, set(added, "work", null, invoice))
        val changed = set(added, "work", invoice, long)
        assertEquals(listOf(long), changed[1].rules)
        assertEquals(folders, set(changed, "work", long, CategoryRule()))
    }

    @Test
    fun aRuleWithOnlyContactsIsTheCategorysContacts() {
        val shown = FolderRules.rulesOf(folders[0]).single()
        assertEquals(listOf(mom), shown.people)
        val added = set(folders, "family", null, CategoryRule(contacts = listOf(dad)))
        assertEquals(listOf(dad, mom), added[0].contacts)
        assertEquals(emptyList<CategoryRule>(), added[0].rules)
        val both = FolderRules.rulesOf(added[0]).single()
        assertEquals(listOf(dad), set(added, "family", both, both.withPeople(listOf(dad)))[0].contacts)
        assertEquals(emptyList<FolderContact>(), set(added, "family", both, CategoryRule())[0].contacts)
        val moved = set(added, "work", null, CategoryRule(contacts = listOf(mom)))
        assertEquals(listOf(listOf(dad), listOf(mom)), moved.map { it.contacts })
    }

    @Test
    fun contactsBecomeARuleWhenMoreIsSetAndBack() {
        val shown = FolderRules.rulesOf(folders[0]).single()
        val narrowed = shown.copy(direction = Direction.INCOMING)
        val next = set(folders, "family", shown, narrowed)
        assertEquals(emptyList<FolderContact>(), next[0].contacts)
        assertEquals(listOf(narrowed), next[0].rules)
        assertEquals(folders, set(next, "family", narrowed, narrowed.copy(direction = null)))
    }

    @Test
    fun aRuleFitsAnyOfItsContacts() {
        val rule = CategoryRule(direction = Direction.INCOMING, contacts = listOf(mom, dad))
        fun fits(number: String?) = FolderRules.fits(rule, lasting(5_000, number), same) { null }
        assertEquals(listOf(true, true, false, false), listOf("0505550100", "0505550200", "0505559999", null).map(::fits))
        assertEquals(listOf(dad, mom), FolderRules.joined(listOf(mom), listOf(dad, mom), same))
    }

    @Test
    fun rulesSavedWithOneContactStillWork() {
        val saved = CallStore.json.decodeFromString<CategoryRule>("""{"contact":{"name":"Mom","numbers":["050-555-0100"]}}""")
        assertEquals("Mom", saved.people.single().name)
        assertEquals(true, FolderRules.fits(saved, lasting(5_000, "0505550100"), same) { null })
        val stored = listOf(Folder("work", "Work", 1, rules = listOf(saved)))
        val edited = set(stored, "work", saved, saved.withPeople(saved.people + dad))
        assertEquals(emptyList<CategoryRule>(), edited[0].rules)
        assertEquals(listOf("Dad", "Mom"), edited[0].contacts.map { it.name })
        assertEquals(emptyList<CategoryRule>(), set(stored, "work", saved, CategoryRule())[0].rules)
    }
}
