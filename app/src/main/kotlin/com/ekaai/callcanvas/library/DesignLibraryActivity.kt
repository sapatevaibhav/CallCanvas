package com.ekaai.callcanvas.library

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.recyclerview.widget.GridLayoutManager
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
import org.fossify.commons.extensions.viewBinding
import org.fossify.commons.helpers.ContactsHelper
import org.fossify.commons.helpers.NavigationIcon
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.commons.models.contacts.Contact
import org.fossify.phone.R
import org.fossify.phone.activities.SimpleActivity
import org.fossify.phone.databinding.ActivityDesignLibraryBinding
import org.fossify.phone.dialogs.SelectContactDialog

/**
 * Lists presets and user designs. Opened from the main menu to manage designs, or for one contact (Custom Call
 * Screen) to create, preview, assign, replace or remove that contact's design.
 */
@Suppress("TooManyFunctions")
class DesignLibraryActivity : SimpleActivity() {
    private val binding by viewBinding(ActivityDesignLibraryBinding::inflate)
    private val repository by lazy { DesignRepository.get(this) }
    private val assetRepository by lazy { AssetRepository.get(this) }
    private val prefs by lazy { CallCanvasPrefs(this) }
    private lateinit var adapter: DesignLibraryAdapter

    private var contactId: Long = -1
    private var contactName = ""
    private var contactNumbers: List<String> = emptyList()
    private var contactPhoto: String? = null
    private var contactRef: ContactRef? = null
    private var currentDesignId: String? = null
    private val isContactMode get() = contactId >= 0

    /** Contact whose design the editor result should be assigned to. */
    private var assignAfterEdit: ContactRef? = null

    private val editorLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val savedId = result.data?.getStringExtra(DesignEditorActivity.EXTRA_DESIGN_ID)
        val target = assignAfterEdit
        assignAfterEdit = null
        if (result.resultCode == Activity.RESULT_OK && savedId != null && target != null) {
            assign(target, savedId, showToast = true)
        } else {
            reload()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(binding.root)
        setupEdgeToEdge(padBottomSystem = listOf(binding.libraryList))
        setupMaterialScrollListener(binding.libraryList, binding.libraryAppbar)

        contactId = intent.getLongExtra(EXTRA_CONTACT_ID, -1)
        contactName = intent.getStringExtra(EXTRA_CONTACT_NAME).orEmpty()
        contactNumbers = intent.getStringArrayListExtra(EXTRA_CONTACT_NUMBERS).orEmpty()
        contactPhoto = intent.getStringExtra(EXTRA_CONTACT_PHOTO)
        if (isContactMode) binding.libraryToolbar.setTitle(R.string.cc_custom_call_screen)

        val columns = if (resources.configuration.screenWidthDp >= WIDE_SCREEN_DP) WIDE_COLUMNS else COLUMNS
        adapter = DesignLibraryAdapter(
            getProperTextColor(),
            getProperPrimaryColor(),
            screenAspect(),
            previewValues(),
            !isContactMode,
            ::openBlank,
            ::onDesignClicked,
        )
        binding.libraryList.layoutManager = GridLayoutManager(
            this,
            columns,
        ).apply { spanSizeLookup = adapter.spanLookup(columns) }
        binding.libraryList.adapter = adapter
    }

    override fun onResume() {
        super.onResume()
        setupTopAppBar(binding.libraryAppbar, NavigationIcon.Arrow)
        reload()
    }

    private fun previewValues() = if (isContactMode) {
        DynamicValues(
            callerName = contactName,
            phoneNumber = contactNumbers.firstOrNull().orEmpty(),
            photoUri = contactPhoto,
        )
    } else {
        DynamicValues.SAMPLE
    }

    private fun screenAspect(): Float {
        val (w, h) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            windowManager.maximumWindowMetrics.bounds.let { it.width() to it.height() }
        } else {
            resources.displayMetrics.let { it.widthPixels to it.heightPixels }
        }
        return (minOf(w, h).toFloat() / maxOf(w, h)).takeIf { it in MIN_ASPECT..1f } ?: CanvasConfig().aspectRatio
    }

    private fun reload() {
        ensureBackgroundThread {
            if (isContactMode && contactRef == null) {
                contactRef = contactRefFor(this, contactId, contactName, contactNumbers)
            }
            val ref = contactRef
            currentDesignId = ref?.let { repository.getAssignment(it.lookupKey)?.designId }
                ?: repository.getAssignmentByContactId(contactId).takeIf { isContactMode }?.designId
            val defaultId = prefs.defaultDesignId
            val userItems = userItems(defaultId)
            val presetItems = presetItems(defaultId)
            val current = (userItems + presetItems).firstOrNull { it.document.id == currentDesignId }
            val items = buildList {
                if (isContactMode) add(contactCard(current?.document?.name))
                add(LibraryItem.Header(getString(R.string.cc_create_new)))
                add(LibraryItem.Blank)
                addAll(presetItems)
                if (userItems.isNotEmpty()) {
                    add(LibraryItem.Header(getString(R.string.cc_my_designs)))
                    addAll(userItems)
                }
            }
            runOnUiThread { if (!isDestroyed) adapter.items = items }
            // Housekeeping off the main thread: remove imported files no saved design uses any more.
            assetRepository.cleanUnused()
        }
    }

    private fun userItems(defaultId: String?) = repository.listDesigns().mapNotNull { summary ->
        val document = repository.getDesign(summary.id) ?: return@mapNotNull null
        val subtitle = buildList {
            if (summary.assignmentCount > 0) {
                val count = summary.assignmentCount
                add(resources.getQuantityString(R.plurals.cc_used_by_contacts, count, count))
            }
            if (summary.id == defaultId) add(getString(R.string.cc_default_badge))
        }.joinToString(", ")
        val assets = RenderAssets.resolve(document, assetRepository)
        LibraryItem.Design(document, assets, subtitle, false, summary.id == currentDesignId)
    }

    private fun presetItems(defaultId: String?) = PresetLibrary.all.map { preset ->
        val badge = if (preset.id == defaultId) R.string.cc_default_badge else R.string.cc_preset_badge
        LibraryItem.Design(preset, RenderAssets.EMPTY, getString(badge), true, preset.id == currentDesignId)
    }

    private fun contactCard(currentName: String?): LibraryItem.ContactCard {
        val currentId = currentDesignId
        return LibraryItem.ContactCard(
            contactName,
            currentName,
            onPreview = currentId?.let { id -> { previewById(id) } },
            onRemove = if (currentId != null) ({ removeAssignment() }) else null,
        )
    }

    private fun openBlank() {
        assignAfterEdit = contactRef
        editorLauncher.launch(DesignEditorActivity.intent(this, null, previewValues().takeIf { isContactMode }))
    }

    private fun onDesignClicked(item: LibraryItem.Design) {
        val doc = item.document
        val options = mutableListOf<Pair<String, () -> Unit>>()
        val ref = contactRef
        if (isContactMode && ref != null) {
            if (doc.id != currentDesignId) {
                options += getString(R.string.cc_assign_to, contactName) to { assign(ref, doc.id, showToast = true) }
            }
        } else if (isContactMode) {
            options += getString(R.string.cc_assign_to, contactName) to { toast(R.string.cc_contact_unavailable) }
        }
        val previewData = if (isContactMode) {
            previewValues()
        } else {
            DynamicValues.sampleForPreset(doc.sourcePresetId ?: doc.id)
        }
        options += getString(R.string.cc_preview) to { CallScreenPreviewActivity.start(this, doc, previewData) }
        options += getString(if (item.isPreset) R.string.cc_customise else R.string.cc_edit) to { edit(item) }
        options += getString(R.string.cc_duplicate) to { duplicate(doc) }
        if (!item.isPreset) {
            options += getString(R.string.cc_rename) to { rename(doc) }
            options += getString(R.string.cc_delete) to { confirmDelete(doc) }
        }
        if (!isContactMode) {
            options += getString(R.string.cc_assign_to_contact) to { pickContactAndAssign(doc.id) }
            options += if (prefs.defaultDesignId == doc.id) {
                getString(R.string.cc_clear_default) to {
                    prefs.defaultDesignId = null
                    reload()
                }
            } else {
                getString(R.string.cc_set_default) to {
                    prefs.defaultDesignId = doc.id
                    toast(R.string.cc_default_set)
                    reload()
                }
            }
        }
        getAlertDialogBuilder()
            .setTitle(doc.name)
            .setItems(options.map { it.first }.toTypedArray()) { _, which -> options[which].second() }
            .show()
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
            runOnUiThread {
                if (others.isEmpty()) {
                    openEditor(doc.id)
                } else {
                    getAlertDialogBuilder()
                        .setTitle(R.string.cc_shared_design)
                        .setMessage(
                            resources.getQuantityString(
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
        // In contact mode, a saved preset copy or edited design becomes this contact's design.
        assignAfterEdit = contactRef
        editorLauncher.launch(DesignEditorActivity.intent(this, designId, previewValues().takeIf { isContactMode }))
    }

    private fun duplicate(doc: DesignDocument, openAfter: Boolean = false) {
        ensureBackgroundThread {
            val copy = repository.duplicate(doc.id, getString(R.string.cc_copy_of, doc.name))
            runOnUiThread {
                if (copy == null) return@runOnUiThread
                if (openAfter) openEditor(copy.id) else reload()
            }
        }
    }

    private fun rename(doc: DesignDocument) {
        val input = android.widget.EditText(this).apply { setText(doc.name); setSelection(text.length) }
        val padding = resources.getDimensionPixelSize(R.dimen.activity_margin)
        val container = android.widget.FrameLayout(this).apply {
            setPadding(padding, padding / 2, padding, 0)
            addView(input)
        }
        getAlertDialogBuilder()
            .setTitle(R.string.cc_rename)
            .setView(container)
            .setPositiveButton(R.string.ok) { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty()) {
                    ensureBackgroundThread {
                        repository.rename(doc.id, name)
                        runOnUiThread { reload() }
                    }
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun confirmDelete(doc: DesignDocument) {
        ensureBackgroundThread {
            val count = repository.assignmentCount(doc.id)
            runOnUiThread {
                val message = if (count > 0) resources.getQuantityString(
                    R.plurals.cc_delete_assigned_message,
                    count,
                    count,
                ) else getString(R.string.cc_delete_message)
                getAlertDialogBuilder()
                    .setTitle(doc.name)
                    .setMessage(message)
                    .setPositiveButton(R.string.cc_delete) { _, _ ->
                        ensureBackgroundThread {
                            repository.delete(doc.id)
                            if (prefs.defaultDesignId == doc.id) prefs.defaultDesignId = null
                            runOnUiThread { reload() }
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
            runOnUiThread {
                if (showToast) toast(
                    if (ok) getString(
                        R.string.cc_assigned_to,
                        ref.displayName,
                    ) else getString(R.string.cc_assign_failed),
                )
                reload()
            }
        }
    }

    private fun removeAssignment() {
        val ref = contactRef ?: return
        ensureBackgroundThread {
            repository.unassign(ref.lookupKey)
            runOnUiThread {
                toast(R.string.cc_design_removed)
                reload()
            }
        }
    }

    private fun previewById(id: String) {
        ensureBackgroundThread {
            val doc = repository.getDesign(id) ?: return@ensureBackgroundThread
            runOnUiThread { CallScreenPreviewActivity.start(this, doc, previewValues()) }
        }
    }

    private fun pickContactAndAssign(designId: String) {
        ContactsHelper(this).getContacts(showOnlyContactsWithNumbers = true) { contacts ->
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                SelectContactDialog(this, contacts) { contact: Contact ->
                    ensureBackgroundThread {
                        val ref = contactRefFor(
                            this,
                            contact.contactId.toLong(),
                            contact.getNameToDisplay(),
                            contact.rawNumbers(),
                        )
                        runOnUiThread {
                            if (ref == null) {
                                toast(R.string.cc_contact_unavailable)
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
        private const val EXTRA_CONTACT_ID = "contact_id"
        private const val EXTRA_CONTACT_NAME = "contact_name"
        private const val EXTRA_CONTACT_NUMBERS = "contact_numbers"
        private const val EXTRA_CONTACT_PHOTO = "contact_photo"
        private const val WIDE_SCREEN_DP = 600
        private const val COLUMNS = 3
        private const val WIDE_COLUMNS = 4
        private const val MIN_ASPECT = 0.3f

        fun intent(context: Context) = Intent(context, DesignLibraryActivity::class.java)

        fun forContact(context: Context, contact: Contact) = Intent(context, DesignLibraryActivity::class.java).apply {
            putExtra(EXTRA_CONTACT_ID, contact.contactId.toLong())
            putExtra(EXTRA_CONTACT_NAME, contact.getNameToDisplay())
            putStringArrayListExtra(EXTRA_CONTACT_NUMBERS, ArrayList(contact.rawNumbers()))
            putExtra(EXTRA_CONTACT_PHOTO, contact.photoUri)
        }
    }
}
