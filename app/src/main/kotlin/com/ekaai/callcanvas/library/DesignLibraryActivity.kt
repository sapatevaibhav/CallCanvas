package com.ekaai.callcanvas.library

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import com.ekaai.callcanvas.data.ContactRef
import org.fossify.commons.extensions.viewBinding
import org.fossify.commons.helpers.NavigationIcon
import org.fossify.commons.models.contacts.Contact
import org.fossify.phone.R
import org.fossify.phone.activities.SimpleActivity
import org.fossify.phone.databinding.ActivityDesignLibraryBinding

/**
 * Lists presets and user designs. Opened from the main menu to manage designs, or for one contact (Custom Call
 * Screen) to create, preview, assign, replace or remove that contact's design.
 */
class DesignLibraryActivity : SimpleActivity() {
    private val binding by viewBinding(ActivityDesignLibraryBinding::inflate)
    private lateinit var controller: DesignLibraryController
    private var assignAfterEdit: ContactRef? = null

    private val editorLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val target = assignAfterEdit
        assignAfterEdit = null
        controller.handleEditorResult(result.resultCode, result.data, target)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(binding.root)
        setupEdgeToEdge(padBottomSystem = listOf(binding.libraryList))
        setupMaterialScrollListener(binding.libraryList, binding.libraryAppbar)

        val contactId = intent.getLongExtra(EXTRA_CONTACT_ID, -1)
        val contactParams = if (contactId >= 0) {
            binding.libraryToolbar.setTitle(R.string.cc_custom_call_screen)
            DesignLibraryController.ContactParams(
                contactId = contactId,
                contactName = intent.getStringExtra(EXTRA_CONTACT_NAME).orEmpty(),
                contactNumbers = intent.getStringArrayListExtra(EXTRA_CONTACT_NUMBERS).orEmpty(),
                contactPhoto = intent.getStringExtra(EXTRA_CONTACT_PHOTO),
            )
        } else {
            null
        }
        controller = DesignLibraryController(
            activity = this,
            contactMode = contactParams,
            launchEditor = { editorIntent, ref ->
                assignAfterEdit = ref
                editorLauncher.launch(editorIntent)
            },
        )
        controller.attach(binding.libraryList)
    }

    override fun onResume() {
        super.onResume()
        setupTopAppBar(binding.libraryAppbar, NavigationIcon.Arrow)
        controller.reload()
    }

    companion object {
        private const val EXTRA_CONTACT_ID = "contact_id"
        private const val EXTRA_CONTACT_NAME = "contact_name"
        private const val EXTRA_CONTACT_NUMBERS = "contact_numbers"
        private const val EXTRA_CONTACT_PHOTO = "contact_photo"

        fun intent(context: Context) = Intent(context, DesignLibraryActivity::class.java)

        fun forContact(context: Context, contact: Contact) = Intent(context, DesignLibraryActivity::class.java).apply {
            putExtra(EXTRA_CONTACT_ID, contact.contactId.toLong())
            putExtra(EXTRA_CONTACT_NAME, contact.getNameToDisplay())
            putStringArrayListExtra(EXTRA_CONTACT_NUMBERS, ArrayList(contact.phoneNumbers.map { it.value }))
            putExtra(EXTRA_CONTACT_PHOTO, contact.photoUri)
        }
    }
}
