package app.shizutalk.data

object FolderRules {
    private fun isWith(contact: FolderContact, call: CallRecord, same: (String, String) -> Boolean): Boolean {
        val number = call.number?.takeIf { it.isNotBlank() }
        if (number != null) return contact.numbers.any { same(it, number) }
        val name = call.name?.trim()?.takeIf { it.isNotEmpty() && !call.appPackage.isNullOrBlank() } ?: return false
        return contact.name?.trim().equals(name, ignoreCase = true)
    }

    fun holds(folder: Folder, call: CallRecord, same: (String, String) -> Boolean): Boolean =
        folder.contacts.any { isWith(it, call, same) }

    fun folderFor(folders: List<Folder>, call: CallRecord, same: (String, String) -> Boolean): String? =
        folders.firstOrNull { holds(it, call, same) }?.id

    fun fits(rule: CategoryRule, call: CallRecord, same: (String, String) -> Boolean, said: () -> SaidWords?): Boolean {
        if (rule.empty || call.durationMs <= 0) return false
        if (rule.direction != null && call.direction != rule.direction) return false
        if (rule.minMs != null && call.durationMs < rule.minMs) return false
        if (rule.maxMs != null && call.durationMs > rule.maxMs) return false
        if (rule.apps.isNotEmpty() && (call.appPackage?.takeIf { it.isNotBlank() } ?: CategoryRule.PHONE.takeIf { call.importKey == null }) !in rule.apps) return false
        if (rule.people.isNotEmpty() && rule.people.none { isWith(it, call, same) }) return false
        return rule.words.isEmpty() || said()?.let { text -> rule.words.any(text::has) } == true
    }

    private fun ruled(folder: Folder, call: CallRecord, same: (String, String) -> Boolean, said: () -> SaidWords?): Boolean =
        folder.rules.any { fits(it, call, same, said) }

    fun filed(before: CallRecord?, next: CallRecord, folders: List<Folder>, same: (String, String) -> Boolean): CallRecord {
        if (before == null || !before.inProgress || next.inProgress || next.folderId != null) return next
        val id = before.folderId ?: folderFor(folders, next, same) ?: folders.firstOrNull { ruled(it, next, same) { null } }?.id
        return id?.let { next.copy(folderId = it) } ?: next
    }

    fun folderByWords(folders: List<Folder>, call: CallRecord, transcript: Transcript, same: (String, String) -> Boolean): String? {
        if (call.folderId != null || call.deletedAt != null || folders.none { f -> f.rules.any { it.words.isNotEmpty() } }) return null
        val said = SaidWords(transcript.text)
        return folders.firstOrNull { f -> f.rules.any { it.words.isNotEmpty() && fits(it, call, same) { said } } }?.id
    }

    fun rulesOf(folder: Folder): List<CategoryRule> =
        listOfNotNull(CategoryRule(contacts = folder.contacts).takeIf { folder.contacts.isNotEmpty() }) + folder.rules

    fun setRule(folders: List<Folder>, id: String, old: CategoryRule?, new: CategoryRule, same: (String, String) -> Boolean): List<Folder> {
        val swap = !new.empty && !new.onlyPeople
        val next = folders.map { f ->
            if (f.id != id) return@map f
            val stored = old != null && old in f.rules
            val rules = when {
                stored && swap -> f.rules.map { if (it == old) new else it }
                stored -> f.rules - old!!
                swap -> f.rules + new
                else -> f.rules
            }
            f.copy(rules = rules.distinct(), contacts = if (old != null && !stored) f.contacts - old.people.toSet() else f.contacts)
        }
        return if (new.onlyPeople) new.people.fold(next) { all, contact -> add(all, id, contact, same) } else next
    }

    fun joined(contacts: List<FolderContact>, more: List<FolderContact>, same: (String, String) -> Boolean): List<FolderContact> =
        more.fold(contacts) { all, contact -> if (contact.numbers.isEmpty()) all else with(all, contact, same) }

    private fun with(contacts: List<FolderContact>, contact: FolderContact, same: (String, String) -> Boolean): List<FolderContact> {
        val others = contacts.filterNot { c -> c.name == contact.name && c.numbers.any { n -> contact.numbers.any { same(it, n) } } }
        return (others + contact).sortedBy { (it.name ?: it.numbers.first()).lowercase() }
    }

    fun add(folders: List<Folder>, id: String, contact: FolderContact, same: (String, String) -> Boolean): List<Folder> {
        if (contact.numbers.isEmpty() || folders.none { it.id == id }) return folders
        return folders.map { f ->
            fun taken(n: String) = contact.numbers.any { same(it, n) }
            if (f.id == id) f.copy(contacts = with(f.contacts, contact, same))
            else f.copy(contacts = f.contacts.mapNotNull { c -> c.copy(numbers = c.numbers.filterNot(::taken)).takeIf { it.numbers.isNotEmpty() } })
        }
    }

    fun earlier(calls: List<CallRecord>, folder: Folder, same: (String, String) -> Boolean, transcript: (String) -> Transcript? = { null }): List<String> {
        if (folder.contacts.isEmpty() && folder.rules.isEmpty()) return emptyList()
        return calls.filter { call ->
            val said by lazy(LazyThreadSafetyMode.NONE) { transcript(call.id)?.let { SaidWords(it.text) } }
            !call.inProgress && call.folderId == null && (holds(folder, call, same) || ruled(folder, call, same) { said })
        }.map { it.id }
    }
}
