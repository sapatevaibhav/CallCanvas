package com.ekaai.callcanvas.contacts

import com.ekaai.callcanvas.call.DynamicValueResolver
import com.ekaai.callcanvas.data.AssignmentEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneNumbersTest {
    private val uk = PhoneNumbers("GB")
    private val india = PhoneNumbers("IN")

    @Test
    fun normalisesToE164() {
        assertEquals("+447700900123", uk.normalize("07700 900123"))
        assertEquals("+447700900123", uk.normalize("+44 (0)7700-900123"))
        assertEquals("+919876543210", india.normalize("098765 43210"))
        assertEquals("", uk.normalize("  "))
        assertEquals("", uk.normalize(null))
    }

    @Test
    fun matchesAcrossCountryCodeFormats() {
        assertTrue(uk.matches("+447700900123", "07700900123"))
        assertTrue(uk.matches("0044 7700 900123", "+44 7700 900123"))
        assertTrue(india.matches("+91 98765 43210", "9876543210"))
    }

    @Test
    fun differentNumbersDoNotMatch() {
        assertFalse(uk.matches("+447700900123", "+447700900124"))
        assertFalse(uk.matches("+447700900123", "+917700900123"))
        assertFalse(uk.matches("", "07700900123"))
        assertFalse(uk.matches("123", "+447700900123"))
    }

    @Test
    fun shortCodesFallBackToDigits() {
        assertEquals("121", uk.normalize("121"))
        assertEquals("+1", uk.normalize("+1"))
    }
}

class ContactDesignResolverTest {
    private val alice = MatchedContact(1, "key-alice", "Alice", "content://photo/1", "Mobile")
    private val aliceWork = MatchedContact(2, "key-alice-work", "Alice (work)", null)

    private class FakeContacts(val byNumber: Map<String, List<MatchedContact>>) : ContactSource {
        override fun findByNumber(number: String) = byNumber[number].orEmpty()
    }

    private class FakeAssignments(val list: List<AssignmentEntity>) : AssignmentSource {
        override fun byLookupKey(lookupKey: String) = list.firstOrNull { it.lookupKey == lookupKey }
        override fun all() = list
    }

    private fun assignment(
        key: String,
        contactId: Long,
        design: String,
        numbers: String = "",
        name: String = "Alice",
        at: Long = 1,
    ) =
        AssignmentEntity(key, contactId, name, numbers, design, at)

    private fun resolver(
        contacts: Map<String,
        List<MatchedContact>>,
        assignments: List<AssignmentEntity>,
        default: String? = null,
    ) =
        ContactDesignResolver(FakeContacts(contacts), FakeAssignments(assignments), PhoneNumbers("GB")) { default }

    @Test
    fun exactContactMatchUsesAssignment() {
        val r = resolver(
            mapOf("07700900123" to listOf(alice)),
            listOf(assignment("key-alice", 1, "design-a")),
        ).resolve(CallerInfo("07700900123"))
        assertEquals("design-a", r.designId)
        assertEquals(ResolutionReason.CONTACT_ASSIGNMENT, r.reason)
        assertEquals(alice, r.contact)
    }

    @Test
    fun changedLookupKeyFallsBackToStoredNumbers() {
        val renamed = alice.copy(lookupKey = "new-key")
        val r = resolver(
            mapOf("+447700900123" to listOf(renamed)),
            listOf(assignment("old-key", 1, "design-a", numbers = "+447700900123|+447700900999")),
        ).resolve(CallerInfo("+447700900123"))
        assertEquals("design-a", r.designId)
        assertEquals(ResolutionReason.NUMBER_FALLBACK, r.reason)
    }

    @Test
    fun numberFallbackHandlesCountryCodeDifferences() {
        val renamed = alice.copy(lookupKey = "new-key")
        val r = resolver(
            mapOf("07700900123" to listOf(renamed)),
            listOf(assignment("old-key", 1, "design-a", numbers = "+447700900123")),
        )
            .resolve(CallerInfo("07700900123"))
        assertEquals("design-a", r.designId)
    }

    @Test
    fun deletedContactUsesDefault() {
        val r = resolver(
            emptyMap(),
            listOf(assignment("key-alice", 1, "design-a", numbers = "+447700900123")),
            default = "fallback",
        )
            .resolve(CallerInfo("+447700900123"))
        assertEquals("fallback", r.designId)
        assertEquals(ResolutionReason.DEFAULT_DESIGN, r.reason)
    }

    @Test
    fun deletedContactWithoutDefaultShowsConventionalScreen() {
        val r = resolver(
            emptyMap(),
            listOf(assignment("key-alice", 1, "design-a", numbers = "+447700900123")),
        ).resolve(CallerInfo("+447700900123"))
        assertNull(r.designId)
        assertEquals(ResolutionReason.NO_CONTACT, r.reason)
    }

    @Test
    fun numberOfAnotherPersonDoesNotSteal() {
        val bob = MatchedContact(9, "key-bob", "Bob", null)
        val r = resolver(
            mapOf("+447700900123" to listOf(bob)),
            listOf(assignment("key-alice", 1, "design-a", numbers = "+447700900123")),
        )
            .resolve(CallerInfo("+447700900123"))
        assertNull(r.designId)
        assertEquals(ResolutionReason.NO_ASSIGNMENT, r.reason)
    }

    @Test
    fun privateAndUnknownCallersUseDefault() {
        val r = resolver(mapOf("x" to listOf(alice)), emptyList(), default = "d")
        assertEquals(ResolutionReason.HIDDEN_NUMBER, r.resolve(CallerInfo(null, Presentation.RESTRICTED)).reason)
        assertEquals("d", r.resolve(CallerInfo("123", Presentation.UNKNOWN)).designId)
        assertEquals("d", r.resolve(CallerInfo("")).designId)
    }

    @Test
    fun duplicateContactsPickMostRecentAssignment() {
        val r = resolver(
            mapOf("07700900123" to listOf(alice, aliceWork)),
            listOf(assignment("key-alice", 1, "older", at = 1), assignment("key-alice-work", 2, "newer", at = 5)),
        ).resolve(CallerInfo("07700900123"))
        assertEquals("newer", r.designId)
    }

    @Test
    fun multipleNumbersOfOneContactShareTheDesign() {
        val contacts = mapOf("07700900123" to listOf(alice), "02079460000" to listOf(alice))
        val r = resolver(contacts, listOf(assignment("key-alice", 1, "design-a")))
        assertEquals("design-a", r.resolve(CallerInfo("07700900123")).designId)
        assertEquals("design-a", r.resolve(CallerInfo("02079460000")).designId)
    }

    @Test
    fun contactSourceFailureFallsBack() {
        val failing = object : ContactSource {
            override fun findByNumber(number: String): List<MatchedContact> = throw SecurityException("no permission")
        }
        val r = ContactDesignResolver(failing, FakeAssignments(emptyList()), PhoneNumbers("GB")) {
            "d"
        }.resolve(CallerInfo("123"))
        assertEquals("d", r.designId)
    }
}

class DynamicValueResolverTest {
    private val alice = MatchedContact(1, "k", "Alice", "content://photo", "Mobile")

    private fun resolve(caller: CallerInfo, contact: MatchedContact?, number: String) =
        DynamicValueResolver.resolve(caller, contact, number, "Unknown caller", "Private number")

    @Test
    fun knownContact() {
        val v = resolve(CallerInfo("07700"), alice, "07700 900123")
        assertEquals("Alice", v.callerName)
        assertEquals("07700 900123", v.phoneNumber)
        assertEquals("Mobile", v.numberLabel)
        assertEquals("content://photo", v.photoUri)
        assertEquals("A", v.initials)
    }

    @Test
    fun unsavedNumberShowsNumberAsName() {
        val v = resolve(CallerInfo("07700"), null, "07700 900123")
        assertEquals("07700 900123", v.callerName)
        assertEquals("", v.phoneNumber)
    }

    @Test
    fun hiddenCallers() {
        assertEquals("Private number", resolve(CallerInfo(null, Presentation.RESTRICTED), null, "").callerName)
        assertEquals("Unknown caller", resolve(CallerInfo("1", Presentation.UNKNOWN), alice, "1").callerName)
        assertEquals("Unknown caller", resolve(CallerInfo(null), null, "").callerName)
    }

    @Test
    fun contactWithoutNameUsesNumber() {
        val v = resolve(CallerInfo("123"), alice.copy(displayName = ""), "123")
        assertEquals("123", v.callerName)
    }
}
