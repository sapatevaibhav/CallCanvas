package com.ekaai.callcanvas.contacts

import com.ekaai.callcanvas.data.AssignmentEntity

enum class Presentation { ALLOWED, RESTRICTED, UNKNOWN }

data class CallerInfo(val number: String?, val presentation: Presentation = Presentation.ALLOWED)

/** A device contact matched to a phone number. */
data class MatchedContact(
    val contactId: Long,
    val lookupKey: String,
    val displayName: String,
    val photoUri: String?,
    val numberLabel: String = "",
)

interface ContactSource {
    /** All contacts with this number. Empty for unknown numbers and deleted contacts. */
    fun findByNumber(number: String): List<MatchedContact>
}

interface AssignmentSource {
    fun byLookupKey(lookupKey: String): AssignmentEntity?
    fun all(): List<AssignmentEntity>
}

enum class ResolutionReason {
    CONTACT_ASSIGNMENT,
    NUMBER_FALLBACK,
    DEFAULT_DESIGN,
    HIDDEN_NUMBER,
    NO_CONTACT,
    NO_ASSIGNMENT,
}

data class Resolution(val designId: String?, val reason: ResolutionReason, val contact: MatchedContact? = null)

/**
 * Picks the design for an incoming call. Contacts are matched by lookup key first; if the key changed (for example
 * after an account sync) the stored normalised numbers of an assignment are used, but only while a contact with that
 * number still exists, so deleted contacts fall back to the default.
 */
class ContactDesignResolver(
    private val contacts: ContactSource,
    private val assignments: AssignmentSource,
    private val numbers: PhoneNumbers,
    private val defaultDesignId: () -> String?,
) {
    fun resolve(caller: CallerInfo): Resolution {
        val number = caller.number?.trim().orEmpty()
        if (caller.presentation != Presentation.ALLOWED || number.isEmpty()) {
            val reason = if (caller.presentation == Presentation.ALLOWED) {
                ResolutionReason.NO_CONTACT
            } else {
                ResolutionReason.HIDDEN_NUMBER
            }
            return Resolution(defaultDesignId(), reason)
        }

        val matches = try {
            contacts.findByNumber(number)
        } catch (_: Exception) {
            emptyList()
        }
        if (matches.isEmpty()) return fallback(ResolutionReason.NO_CONTACT)
        return byLookupKey(matches)
            ?: byStoredNumber(matches, number)
            ?: fallback(ResolutionReason.NO_ASSIGNMENT, matches.first())
    }

    /** Duplicate contacts can share a number; the most recently assigned one wins. */
    private fun byLookupKey(matches: List<MatchedContact>): Resolution? {
        val best = matches.mapNotNull { contact -> assignments.byLookupKey(contact.lookupKey)?.let { contact to it } }
            .maxByOrNull { it.second.assignedAt }
            ?: return null
        return Resolution(best.second.designId, ResolutionReason.CONTACT_ASSIGNMENT, best.first)
    }

    private fun byStoredNumber(matches: List<MatchedContact>, number: String): Resolution? {
        val assignment = assignments.all().filter { candidate ->
            matches.any { it.isSamePerson(candidate) } && candidate.numberList().any { numbers.matches(it, number) }
        }.maxByOrNull { it.assignedAt } ?: return null
        val contact = matches.firstOrNull { it.isSamePerson(assignment) }
        return Resolution(assignment.designId, ResolutionReason.NUMBER_FALLBACK, contact)
    }

    /** Contact ids can change when contacts are re-aggregated, so a matching name also counts. */
    private fun MatchedContact.isSamePerson(assignment: AssignmentEntity) =
        contactId == assignment.contactId || (displayName.isNotBlank() && displayName == assignment.displayName)

    private fun fallback(reason: ResolutionReason, contact: MatchedContact? = null): Resolution {
        val default = defaultDesignId()
        return Resolution(default, if (default != null) ResolutionReason.DEFAULT_DESIGN else reason, contact)
    }
}
