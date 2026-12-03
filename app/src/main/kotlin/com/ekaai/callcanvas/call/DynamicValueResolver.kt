package com.ekaai.callcanvas.call

import com.ekaai.callcanvas.contacts.CallerInfo
import com.ekaai.callcanvas.contacts.MatchedContact
import com.ekaai.callcanvas.contacts.Presentation
import com.ekaai.callcanvas.render.DynamicValues

/** Fills dynamic elements for a real call, with readable fallbacks for hidden, unknown and unsaved callers. */
object DynamicValueResolver {
    fun resolve(
        caller: CallerInfo,
        contact: MatchedContact?,
        formattedNumber: String,
        unknownLabel: String,
        privateLabel: String,
    ): DynamicValues {
        val number = formattedNumber.trim()
        return when {
            caller.presentation == Presentation.RESTRICTED -> DynamicValues(callerName = privateLabel, phoneNumber = "")
            caller.presentation == Presentation.UNKNOWN || number.isEmpty() && contact == null -> DynamicValues(
                callerName = unknownLabel,
                phoneNumber = "",
            )
            contact != null && contact.displayName.isNotBlank() -> DynamicValues(
                callerName = contact.displayName,
                phoneNumber = number,
                numberLabel = contact.numberLabel,
                photoUri = contact.photoUri,
            )
            // Unsaved number: show it as the name and leave the number element empty to avoid repeating it.
            else -> DynamicValues(
                callerName = number.ifEmpty { unknownLabel },
                phoneNumber = "",
                photoUri = contact?.photoUri,
            )
        }
    }
}
