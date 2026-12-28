package app.shizutalk.data

enum class RecordMode {
    ALL, UNKNOWN, HIDDEN, MANUAL, SOME;

    fun records(number: String?, inContacts: Boolean?, hidden: Boolean = false): Boolean = when (this) {
        ALL -> true
        MANUAL, SOME -> false
        UNKNOWN -> hidden || number.isNullOrBlank() || inContacts != true
        HIDDEN -> hidden
    }

    companion object {
        fun isHidden(direction: Direction, number: String?, canSeeNumbers: Boolean): Boolean =
            direction == Direction.INCOMING && canSeeNumbers && number.isNullOrBlank()
    }
}

enum class Caller { CONTACT, OTHER, HIDDEN }

data class AutoRecord(
    val contactsIn: Boolean = false,
    val contactsOut: Boolean = false,
    val othersIn: Boolean = false,
    val othersOut: Boolean = false,
    val hiddenIn: Boolean = false,
) {
    fun records(caller: Caller, direction: Direction): Boolean = when (caller) {
        Caller.CONTACT -> if (direction == Direction.OUTGOING) contactsOut else contactsIn
        Caller.OTHER -> if (direction == Direction.OUTGOING) othersOut else othersIn
        Caller.HIDDEN -> hiddenIn
    }

    val any: Boolean get() = contactsIn || contactsOut || othersIn || othersOut || hiddenIn
    val everything: Boolean get() = contactsIn && contactsOut && othersIn && othersOut && hiddenIn

    fun needsContactLookup(direction: Direction): Boolean =
        if (direction == Direction.OUTGOING) contactsOut != othersOut else contactsIn != othersIn

    val needsOutgoingNumber: Boolean get() = contactsOut != othersOut

    val usesContacts: Boolean get() = contactsIn != othersIn || contactsOut != othersOut

    val mode: RecordMode get() = when {
        everything -> RecordMode.ALL
        !any -> RecordMode.MANUAL
        this == from(RecordMode.HIDDEN) -> RecordMode.HIDDEN
        this == from(RecordMode.UNKNOWN) -> RecordMode.UNKNOWN
        else -> RecordMode.SOME
    }

    companion object {
        fun from(mode: RecordMode): AutoRecord = when (mode) {
            RecordMode.ALL -> AutoRecord(contactsIn = true, contactsOut = true, othersIn = true, othersOut = true, hiddenIn = true)
            RecordMode.UNKNOWN -> AutoRecord(othersIn = true, othersOut = true, hiddenIn = true)
            RecordMode.HIDDEN -> AutoRecord(hiddenIn = true)
            RecordMode.MANUAL, RecordMode.SOME -> AutoRecord()
        }

        fun classify(number: String?, inContacts: Boolean?, hidden: Boolean): Caller = when {
            hidden -> Caller.HIDDEN
            !number.isNullOrBlank() && inContacts == true -> Caller.CONTACT
            else -> Caller.OTHER
        }
    }
}
