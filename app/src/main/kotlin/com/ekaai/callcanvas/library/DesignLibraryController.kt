package com.ekaai.callcanvas.library

import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.ekaai.callcanvas.ads.LibraryAdSlot
import com.ekaai.callcanvas.assets.AssetRepository
import com.ekaai.callcanvas.contacts.CallCanvasPrefs
import com.ekaai.callcanvas.contacts.contactRefFor
import com.ekaai.callcanvas.contacts.rawNumbers
import com.ekaai.callcanvas.data.ContactRef
import com.ekaai.callcanvas.data.DesignRepository
import com.ekaai.callcanvas.design.CanvasConfig
import com.ekaai.callcanvas.design.DesignDocument
import com.ekaai.callcanvas.design.PresetLibrary
import com.ekaai.callcanvas.editor.DesignEditorActivity
import com.ekaai.callcanvas.render.DynamicValues
import com.ekaai.callcanvas.render.RenderAssets
import org.fossify.commons.extensions.getAlertDialogBuilder
import org.fossify.commons.extensions.getProperPrimaryColor
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.commons.extensions.toast
import org.fossify.commons.helpers.ContactsHelper
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.commons.models.contacts.Contact
import org.fossify.phone.R
import org.fossify.phone.activities.SimpleActivity
import org.fossify.phone.dialogs.SelectContactDialog
import kotlin.math.roundToInt

/**
 * Shared controller for browsing, previewing, creating, editing, and assigning Call Screens. Used by both the
 * standalone [DesignLibraryActivity] (e.g. contact assignment mode) and the home screen Call Screens tab.
 */
@Suppress("TooManyFunctions")
class DesignLibraryController(
    private val activity: SimpleActivity,
    private val contactMode: ContactParams? = null,
    private val launchEditor: (Intent, ContactRef?) -> Unit = { intent, _ -> activity.startActivity(intent) },
) {
    data class ContactParams(
        val contactId: Long,
        val contactName: String,
        val contactNumbers: List<String>,
        val contactPhoto: String?,
    )

    private data class MenuOption(val icon: Int, val label: String, val onClick: () -> Unit)

    private val repository by lazy { DesignRepository.get(activity) }
    private val assetRepository by lazy { AssetRepository.get(activity) }
    private val prefs by lazy { CallCanvasPrefs(activity) }

    private lateinit var adapter: DesignLibraryAdapter
    private var attachedRecycler: RecyclerView? = null
    private var contactRef: ContactRef? = null
    private var currentDesignId: String? = null
    private var allUserItems: List<LibraryItem.Design> = emptyList()
    private var allPresetItems: List<LibraryItem.Design> = emptyList()
    private var searchQuery: String = ""

    private val isContactMode get() = contactMode != null

    fun attach(recycler: RecyclerView) {
        attachedRecycler = recycler
        val columns = if (activity.resources.configuration.screenWidthDp >= WIDE_SCREEN_DP) WIDE_COLUMNS else COLUMNS
        adapter = DesignLibraryAdapter(
            activity.getProperTextColor(),
            activity.getProperPrimaryColor(),
            screenAspect(),
            previewValues(),
            !isContactMode,
            ::openBlank,
            ::onDesignClicked,
        )
        recycler.layoutManager = GridLayoutManager(activity, columns).apply {
            spanSizeLookup = adapter.spanLookup(columns)
        }
        recycler.adapter = adapter
    }

    fun updateColors() {
        val recycler = attachedRecycler ?: return
        attach(recycler)
        reload()
    }

    fun filter(query: String) {
        searchQuery = query.trim()
        if (::adapter.isInitialized) publishItems()
    }

    fun reload() {
        ensureBackgroundThread {
            if (contactMode != null && contactRef == null) {
                contactRef = contactRefFor(
                    activity,
                    contactMode.contactId,
                    contactMode.contactName,
                    contactMode.contactNumbers,
                )
            }
            val ref = contactRef
            currentDesignId = ref?.let { repository.getAssignment(it.lookupKey)?.designId }
                ?: contactMode?.let { repository.getAssignmentByContactId(it.contactId)?.designId }
            val defaultId = prefs.defaultDesignId
            allUserItems = userItems(defaultId)
            allPresetItems = presetItems(defaultId)
            activity.runOnUiThread { if (!activity.isDestroyed) publishItems() }
            // Housekeeping off the main thread: remove imported files no saved design uses any more.
            assetRepository.cleanUnused()
        }
    }

    fun handleEditorResult(resultCode: Int, data: Intent?, target: ContactRef?) {
        val savedId = data?.getStringExtra(DesignEditorActivity.EXTRA_DESIGN_ID)
        if (resultCode == Activity.RESULT_OK && savedId != null && target != null) {
            assign(target, savedId, showToast = true)
        } else {
            reload()
        }
    }

    private fun publishItems() {
        val query = searchQuery
        val userItems = filterItems(allUserItems, query)
        val presetItems = filterItems(allPresetItems, query)
        val current = (allUserItems + allPresetItems).firstOrNull { it.document.id == currentDesignId }
        val items = buildList {
            if (isContactMode) add(contactCard(current?.document?.name))
            if (userItems.isNotEmpty()) {
                add(LibraryItem.Header(activity.getString(R.string.cc_my_designs)))
                addAll(userItems)
            }
            if (query.isEmpty() || presetItems.isNotEmpty()) {
                add(LibraryItem.Header(activity.getString(R.string.cc_create_new)))
                if (query.isEmpty()) add(LibraryItem.Blank)
                addAll(presetItems)
                if (query.isEmpty() && LibraryAdSlot.isEnabled) add(LibraryItem.Ad)
            }
        }
        adapter.items = items
    }

    private fun filterItems(items: List<LibraryItem.Design>, query: String): List<LibraryItem.Design> =
        if (query.isEmpty()) items else items.filter { it.document.name.contains(query, ignoreCase = true) }

    private fun previewValues() = if (contactMode != null) {
        DynamicValues(
            callerName = contactMode.contactName,
            phoneNumber = contactMode.contactNumbers.firstOrNull().orEmpty(),
            photoUri = contactMode.contactPhoto,
        )
    } else {
        DynamicValues.SAMPLE
    }

    private fun screenAspect(): Float {
        val (w, h) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            activity.windowManager.maximumWindowMetrics.bounds.let { it.width() to it.height() }
        } else {
            activity.resources.displayMetrics.let { it.widthPixels to it.heightPixels }
        }
        return (minOf(w, h).toFloat() / maxOf(w, h)).takeIf { it in MIN_ASPECT..1f } ?: CanvasConfig().aspectRatio
    }

    private fun userItems(defaultId: String?) = repository.listDesigns().mapNotNull { summary ->
        val document = repository.getDesign(summary.id) ?: return@mapNotNull null
        val subtitle = buildList {
            if (summary.assignmentCount > 0) {
                val count = summary.assignmentCount
                add(activity.resources.getQuantityString(R.plurals.cc_used_by_contacts, count, count))
            }
            if (summary.id == defaultId) add(activity.getString(R.string.cc_default_badge))
        }.joinToString(", ")
        val assets = RenderAssets.resolve(document, assetRepository)
        LibraryItem.Design(document, assets, subtitle, false, summary.id == currentDesignId)
    }

    private fun presetItems(defaultId: String?) = PresetLibrary.all.map { preset ->
        val badge = if (preset.id == defaultId) R.string.cc_default_badge else R.string.cc_preset_badge
        LibraryItem.Design(preset, RenderAssets.EMPTY, activity.getString(badge), true, preset.id == currentDesignId)
    }

    private fun contactCard(currentName: String?): LibraryItem.ContactCard {
        val currentId = currentDesignId
        return LibraryItem.ContactCard(
            contactMode?.contactName.orEmpty(),
            currentName,
            onPreview = currentId?.let { id -> { previewById(id) } },
            onRemove = if (currentId != null) ({ removeAssignment() }) else null,
        )
    }

    private fun openBlank() {
        launchEditor(DesignEditorActivity.intent(activity, null, previewValues().takeIf { isContactMode }), contactRef)
    }

    private fun onDesignClicked(item: LibraryItem.Design) {
        val doc = item.document
        val options = buildOptions(item, doc)
        val optionAdapter = buildOptionAdapter(options)
        activity.getAlertDialogBuilder()
            .setTitle(doc.name)
            .setAdapter(optionAdapter) { _, which -> options[which].onClick() }
            .show()
    }

    private fun buildOptions(item: LibraryItem.Design, doc: DesignDocument): List<MenuOption> {
        val options = mutableListOf<MenuOption>()
        val ref = contactRef
        if (contactMode != null && ref != null) {
            if (doc.id != currentDesignId) {
                options += MenuOption(
                    R.drawable.cc_ic_person_outline,
                    activity.getString(R.string.cc_assign_to, contactMode.contactName),
                ) { assign(ref, doc.id, showToast = true) }
            }
        } else if (contactMode != null) {
            options += MenuOption(
                R.drawable.cc_ic_person_outline,
                activity.getString(R.string.cc_assign_to, contactMode.contactName),
            ) { activity.toast(R.string.cc_contact_unavailable) }
        }
        val previewData = if (isContactMode) {
            previewValues()
        } else {
            DynamicValues.sampleForPreset(doc.sourcePresetId ?: doc.id)
        }
        options += MenuOption(R.drawable.cc_ic_preview, activity.getString(R.string.cc_preview)) {
            CallScreenPreviewActivity.start(activity, doc, previewData)
        }
        options += MenuOption(
            R.drawable.cc_ic_edit_outline,
            activity.getString(if (item.isPreset) R.string.cc_customise else R.string.cc_edit),
        ) { edit(item) }
        options += MenuOption(R.drawable.cc_ic_duplicate, activity.getString(R.string.cc_duplicate)) {
            duplicate(doc)
        }
        if (!item.isPreset) {
            options += MenuOption(R.drawable.cc_ic_rename, activity.getString(R.string.cc_rename)) { rename(doc) }
            options += MenuOption(R.drawable.cc_ic_delete_outline, activity.getString(R.string.cc_delete)) {
                confirmDelete(doc)
            }
        }
        if (!isContactMode) addNonContactOptions(options, doc)
        return options
    }

    private fun addNonContactOptions(options: MutableList<MenuOption>, doc: DesignDocument) {
        options += MenuOption(
            R.drawable.cc_ic_person_outline,
            activity.getString(R.string.cc_assign_to_contact),
        ) { pickContactAndAssign(doc.id) }
        options += if (prefs.defaultDesignId == doc.id) {
            MenuOption(R.drawable.cc_ic_group_outline, activity.getString(R.string.cc_clear_default)) {
                prefs.defaultDesignId = null
                reload()
            }
        } else {
            MenuOption(R.drawable.cc_ic_group_outline, activity.getString(R.string.cc_set_default)) {
                prefs.defaultDesignId = doc.id
                activity.toast(R.string.cc_default_set)
                reload()
            }
        }
    }

    private fun buildOptionAdapter(options: List<MenuOption>): ArrayAdapter<MenuOption> {
        val textColor = activity.getProperTextColor()
        val density = activity.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).roundToInt()
        return object : ArrayAdapter<MenuOption>(activity, 0, options) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val row = (convertView as? LinearLayout) ?: createOptionRow(::dp)
                val option = options[position]
                val icon = row.getChildAt(0) as ImageView
                val label = row.getChildAt(1) as TextView
                icon.setImageResource(option.icon)
                icon.imageTintList = ColorStateList.valueOf(textColor)
                label.text = option.label
                label.setTextColor(textColor)
                return row
            }
        }
    }

    private fun createOptionRow(dp: (Int) -> Int): LinearLayout = LinearLayout(activity).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(OPTION_HEIGHT_DP)
        setPadding(dp(OPTION_PADDING_H_DP), dp(OPTION_PADDING_V_DP), dp(OPTION_PADDING_H_DP), dp(OPTION_PADDING_V_DP))
        val icon = ImageView(activity).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        addView(icon, LinearLayout.LayoutParams(dp(OPTION_ICON_DP), dp(OPTION_ICON_DP)))
        val label = TextView(activity).apply {
            textSize = OPTION_TEXT_SP
            setPadding(dp(OPTION_ICON_GAP_DP), 0, 0, 0)
        }
        addView(label, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        layoutParams = ViewGroup.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
    }

    /** Editing a design shared by other contacts asks first, so changes never surprise. */
    private fun edit(item: LibraryItem.Design) {
        val doc = item.document
        if (item.isPreset) {
            openEditor(doc.id)
            return
        }
        ensureBackgroundThread {
            val others = repository.assignmentsForDesign(doc.id).filter { it.lookupKey != contactRef?.lookupKey }
            activity.runOnUiThread {
                if (others.isEmpty()) {
                    openEditor(doc.id)
                } else {
                    activity.getAlertDialogBuilder()
                        .setTitle(R.string.cc_shared_design)
                        .setMessage(
                            activity.resources.getQuantityString(
                                R.plurals.cc_shared_design_message,
                                others.size,
                                others.size,
                                others.joinToString { it.displayName },
                            ),
                        )
                        .setPositiveButton(R.string.cc_edit_for_all) { _, _ -> openEditor(doc.id) }
                        .setNegativeButton(R.string.cc_duplicate_and_edit) { _, _ -> duplicate(doc, openAfter = true) }
                        .setNeutralButton(R.string.cancel, null)
                        .show()
                }
            }
        }
    }

    private fun openEditor(designId: String) {
        launchEditor(
            DesignEditorActivity.intent(activity, designId, previewValues().takeIf { isContactMode }),
            contactRef,
        )
    }

    private fun duplicate(doc: DesignDocument, openAfter: Boolean = false) {
        ensureBackgroundThread {
            val copy = repository.duplicate(doc.id, activity.getString(R.string.cc_copy_of, doc.name))
            activity.runOnUiThread {
                if (copy == null) return@runOnUiThread
                if (openAfter) openEditor(copy.id) else reload()
            }
        }
    }

    private fun rename(doc: DesignDocument) {
        val input = EditText(activity).apply { setText(doc.name); setSelection(text.length) }
        val padding = activity.resources.getDimensionPixelSize(R.dimen.activity_margin)
        val container = FrameLayout(activity).apply {
            setPadding(padding, padding / 2, padding, 0)
            addView(input)
        }
        activity.getAlertDialogBuilder()
            .setTitle(R.string.cc_rename)
            .setView(container)
            .setPositiveButton(R.string.ok) { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty()) {
                    ensureBackgroundThread {
                        repository.rename(doc.id, name)
                        activity.runOnUiThread { reload() }
                    }
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun confirmDelete(doc: DesignDocument) {
        ensureBackgroundThread {
            val count = repository.assignmentCount(doc.id)
            activity.runOnUiThread {
                val message = if (count > 0) activity.resources.getQuantityString(
                    R.plurals.cc_delete_assigned_message,
                    count,
                    count,
                ) else activity.getString(R.string.cc_delete_message)
                activity.getAlertDialogBuilder()
                    .setTitle(doc.name)
                    .setMessage(message)
                    .setPositiveButton(R.string.cc_delete) { _, _ ->
                        ensureBackgroundThread {
                            repository.delete(doc.id)
                            if (prefs.defaultDesignId == doc.id) prefs.defaultDesignId = null
                            activity.runOnUiThread { reload() }
                        }
                    }
                    .setNegativeButton(R.string.cancel, null)
                    .show()
            }
        }
    }

    private fun assign(ref: ContactRef, designId: String, showToast: Boolean) {
        ensureBackgroundThread {
            val ok = repository.assign(ref, designId)
            activity.runOnUiThread {
                if (showToast) activity.toast(
                    if (ok) activity.getString(
                        R.string.cc_assigned_to,
                        ref.displayName,
                    ) else activity.getString(R.string.cc_assign_failed),
                )
                reload()
            }
        }
    }

    private fun removeAssignment() {
        val ref = contactRef ?: return
        ensureBackgroundThread {
            repository.unassign(ref.lookupKey)
            activity.runOnUiThread {
                activity.toast(R.string.cc_design_removed)
                reload()
            }
        }
    }

    private fun previewById(id: String) {
        ensureBackgroundThread {
            val doc = repository.getDesign(id) ?: return@ensureBackgroundThread
            activity.runOnUiThread { CallScreenPreviewActivity.start(activity, doc, previewValues()) }
        }
    }

    private fun pickContactAndAssign(designId: String) {
        ContactsHelper(activity).getContacts(showOnlyContactsWithNumbers = true) { contacts ->
            activity.runOnUiThread {
                if (activity.isDestroyed) return@runOnUiThread
                SelectContactDialog(activity, contacts) { contact: Contact ->
                    ensureBackgroundThread {
                        val ref = contactRefFor(
                            activity,
                            contact.contactId.toLong(),
                            contact.getNameToDisplay(),
                            contact.rawNumbers(),
                        )
                        activity.runOnUiThread {
                            if (ref == null) {
                                activity.toast(R.string.cc_contact_unavailable)
                            } else {
                                assign(ref, designId, showToast = true)
                            }
                        }
                    }
                }
            }
        }
    }

    companion object {
        private const val WIDE_SCREEN_DP = 600
        private const val COLUMNS = 3
        private const val WIDE_COLUMNS = 4
        private const val MIN_ASPECT = 0.3f
        private const val OPTION_HEIGHT_DP = 52
        private const val OPTION_PADDING_H_DP = 24
        private const val OPTION_PADDING_V_DP = 8
        private const val OPTION_ICON_DP = 22
        private const val OPTION_ICON_GAP_DP = 16
        private const val OPTION_TEXT_SP = 16f
    }
}
