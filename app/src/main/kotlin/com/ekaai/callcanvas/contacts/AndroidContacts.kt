package com.ekaai.callcanvas.contacts

import android.content.Context
import android.net.Uri
import android.provider.ContactsContract
import android.telephony.TelephonyManager
import com.ekaai.callcanvas.data.AssignmentEntity
import com.ekaai.callcanvas.data.ContactRef
import com.ekaai.callcanvas.data.DesignRepository
import org.fossify.commons.models.contacts.Contact
import java.util.Locale

/** Contacts provider queries. All blocking; return empty results when the permission is missing. */
class AndroidContactSource(private val context: Context) : ContactSource {
    private companion object {
        // Column positions in the PhoneLookup projection below.
        const val COL_ID = 0
        const val COL_LOOKUP_KEY = 1
        const val COL_NAME = 2
        const val COL_PHOTO = 3
        const val COL_TYPE = 4
        const val COL_LABEL = 5
    }

    override fun findByNumber(number: String): List<MatchedContact> {
        val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
        val projection = arrayOf(
            ContactsContract.PhoneLookup._ID,
            ContactsContract.PhoneLookup.LOOKUP_KEY,
            ContactsContract.PhoneLookup.DISPLAY_NAME,
            ContactsContract.PhoneLookup.PHOTO_URI,
            ContactsContract.PhoneLookup.TYPE,
            ContactsContract.PhoneLookup.LABEL,
        )
        return try {
            context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        val key = cursor.getString(COL_LOOKUP_KEY) ?: continue
                        val label = ContactsContract.CommonDataKinds.Phone.getTypeLabel(
                            context.resources,
                            cursor.getInt(COL_TYPE),
                            cursor.getString(COL_LABEL),
                        ).toString()
                        val name = cursor.getString(COL_NAME).orEmpty()
                        add(MatchedContact(cursor.getLong(COL_ID), key, name, cursor.getString(COL_PHOTO), label))
                    }
                }.distinctBy { it.lookupKey }
            }.orEmpty()
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun lookupKey(contactId: Long): String? = try {
        context.contentResolver.query(
            ContactsContract.Contacts.CONTENT_URI,
            arrayOf(ContactsContract.Contacts.LOOKUP_KEY),
            "${ContactsContract.Contacts._ID} = ?",
            arrayOf(contactId.toString()),
            null,
        )?.use { if (it.moveToFirst()) it.getString(0) else null }
    } catch (_: Exception) {
        null
    }
}

class RepositoryAssignmentSource(private val repository: DesignRepository) : AssignmentSource {
    override fun byLookupKey(lookupKey: String): AssignmentEntity? = repository.getAssignment(lookupKey)
    override fun all(): List<AssignmentEntity> = repository.allAssignments()
}

/** Region for parsing numbers without a country code: SIM, then network, then locale. */
fun defaultRegion(context: Context): String {
    val telephony = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
    return listOfNotNull(telephony?.simCountryIso, telephony?.networkCountryIso, Locale.getDefault().country)
        .firstOrNull { it.length == 2 }?.uppercase(Locale.ROOT) ?: "US"
}

/** Builds the identity stored with an assignment. Blocking. Returns null for contacts without a lookup key. */
fun contactRefFor(context: Context, contactId: Long, displayName: String, rawNumbers: List<String>): ContactRef? {
    val lookupKey = AndroidContactSource(context).lookupKey(contactId) ?: return null
    val numbers = PhoneNumbers(defaultRegion(context))
    return ContactRef(
        lookupKey = lookupKey,
        contactId = contactId,
        displayName = displayName,
        normalizedNumbers = rawNumbers.map { numbers.normalize(it) }.filter { it.isNotEmpty() }.distinct(),
    )
}

fun Contact.rawNumbers() = phoneNumbers.map { it.normalizedNumber.ifEmpty { it.value } }

/** CallCanvas settings that are not part of a design. */
class CallCanvasPrefs(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("callcanvas_prefs", Context.MODE_PRIVATE)

    /** Design shown for callers without an assignment. Null keeps the conventional call screen. */
    var defaultDesignId: String?
        get() = prefs.getString(KEY_DEFAULT_DESIGN, null)
        set(value) = prefs.edit().putString(KEY_DEFAULT_DESIGN, value).apply()

    /** Master switch for custom incoming call screens. */
    var customScreensEnabled: Boolean
        get() = prefs.getBoolean(KEY_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_ENABLED, value).apply()

    companion object {
        private const val KEY_DEFAULT_DESIGN = "default_design_id"
        private const val KEY_ENABLED = "custom_screens_enabled"
    }
}
