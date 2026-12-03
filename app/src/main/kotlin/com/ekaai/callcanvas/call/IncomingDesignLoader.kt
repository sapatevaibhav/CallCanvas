package com.ekaai.callcanvas.call

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.telecom.Call
import android.telecom.TelecomManager
import android.util.Log
import com.ekaai.callcanvas.assets.AssetRepository
import com.ekaai.callcanvas.contacts.AndroidContactSource
import com.ekaai.callcanvas.contacts.CallCanvasPrefs
import com.ekaai.callcanvas.contacts.CallerInfo
import com.ekaai.callcanvas.contacts.ContactDesignResolver
import com.ekaai.callcanvas.contacts.PhoneNumbers
import com.ekaai.callcanvas.contacts.Presentation
import com.ekaai.callcanvas.contacts.RepositoryAssignmentSource
import com.ekaai.callcanvas.contacts.defaultRegion
import com.ekaai.callcanvas.data.DesignRepository
import com.ekaai.callcanvas.design.DesignDocument
import com.ekaai.callcanvas.design.DesignValidator
import com.ekaai.callcanvas.render.DynamicValues
import com.ekaai.callcanvas.render.RenderAssets
import org.fossify.commons.extensions.formatPhoneNumber
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.phone.R
import org.fossify.phone.extensions.config
import java.util.WeakHashMap

/** Everything the incoming call screen needs, resolved off the main thread. */
data class IncomingDesign(val document: DesignDocument, val assets: RenderAssets, val values: DynamicValues)

/**
 * Resolves the custom design for a ringing call: caller info, contact match, assignment, design, validation and
 * assets. Results are memoised per call, so [preload] from the InCallService warms it before the activity asks.
 * Any failure yields null, which means "show the conventional screen".
 */
object IncomingDesignLoader {
    private const val TAG = "CallCanvas"

    private sealed class Entry {
        class Loading(val waiters: MutableList<(IncomingDesign?) -> Unit>) : Entry()
        class Done(val result: IncomingDesign?) : Entry()
    }

    private val entries = WeakHashMap<Call, Entry>()

    fun preload(context: Context, call: Call) = load(context, call) {}

    /** [callback] runs on a background thread. */
    fun load(context: Context, call: Call, callback: (IncomingDesign?) -> Unit) {
        val start: Boolean
        synchronized(entries) {
            when (val entry = entries[call]) {
                is Entry.Done -> {
                    callback(entry.result)
                    return
                }

                is Entry.Loading -> {
                    entry.waiters += callback
                    return
                }

                null -> {
                    entries[call] = Entry.Loading(mutableListOf(callback))
                    start = true
                }
            }
        }
        if (!start) return
        val app = context.applicationContext
        ensureBackgroundThread {
            val result = resolveSafely(app, call)
            val waiters = synchronized(entries) {
                val waiting = (entries[call] as? Entry.Loading)?.waiters.orEmpty()
                entries[call] = Entry.Done(result)
                waiting.toList()
            }
            waiters.forEach { it(result) }
        }
    }

    fun forget(call: Call) {
        synchronized(entries) { entries.remove(call) }
    }

    // Anything going wrong here must only mean "show the conventional screen", never a crash.
    @Suppress("TooGenericExceptionCaught")
    private fun resolveSafely(context: Context, call: Call): IncomingDesign? = try {
        resolve(context, call)
    } catch (e: Throwable) {
        Log.w(TAG, "Custom call screen failed, using default", e)
        null
    }

    private fun resolve(context: Context, call: Call): IncomingDesign? {
        val begin = SystemClock.elapsedRealtime()
        val prefs = CallCanvasPrefs(context)
        if (!prefs.customScreensEnabled) return null

        val caller = callerInfo(call)
        val repository = DesignRepository.get(context)
        val numbers = PhoneNumbers(defaultRegion(context))
        val resolver = ContactDesignResolver(
            AndroidContactSource(context),
            RepositoryAssignmentSource(repository),
            numbers,
        ) { prefs.defaultDesignId }
        val resolution = resolver.resolve(caller)
        val designId = resolution.designId ?: return null

        val document = repository.getDesign(designId) ?: return null
        val loaded = SystemClock.elapsedRealtime()
        val assetRepository = AssetRepository.get(context)
        val validated = DesignValidator(assetRepository::exists).validate(document).document
        val assets = RenderAssets.resolve(validated, assetRepository)

        val number = caller.number.orEmpty()
        val formatted = if (context.config.formatPhoneNumbers) number.formatPhoneNumber() else number
        val values = DynamicValueResolver.resolve(
            caller, resolution.contact, formatted,
            context.getString(R.string.unknown_caller), context.getString(R.string.cc_private_number),
        )
        val total = SystemClock.elapsedRealtime() - begin
        Log.d(TAG, "Design ${resolution.reason}: retrieval ${loaded - begin} ms, total $total ms")
        return IncomingDesign(validated, assets, values)
    }

    fun callerInfo(call: Call): CallerInfo {
        val details = try {
            call.details
        } catch (_: Exception) {
            null
        }
        val handle = details?.handle
        val number = if (handle?.scheme == "tel") Uri.decode(handle.schemeSpecificPart) else null
        val presentation = when (details?.handlePresentation) {
            TelecomManager.PRESENTATION_RESTRICTED -> Presentation.RESTRICTED
            TelecomManager.PRESENTATION_UNKNOWN, TelecomManager.PRESENTATION_PAYPHONE -> Presentation.UNKNOWN
            else -> Presentation.ALLOWED
        }
        return CallerInfo(number, presentation)
    }
}
