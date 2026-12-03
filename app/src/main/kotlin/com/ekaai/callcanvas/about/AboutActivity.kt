package com.ekaai.callcanvas.about

import android.content.Intent
import android.os.Bundle
import org.fossify.commons.activities.FAQActivity
import org.fossify.commons.activities.LicenseActivity
import org.fossify.commons.extensions.getAlertDialogBuilder
import org.fossify.commons.extensions.getProperPrimaryColor
import org.fossify.commons.extensions.launchViewIntent
import org.fossify.commons.extensions.setupDialogStuff
import org.fossify.commons.extensions.updateTextColors
import org.fossify.commons.extensions.viewBinding
import org.fossify.commons.helpers.APP_FAQ
import org.fossify.commons.helpers.APP_ICON_IDS
import org.fossify.commons.helpers.APP_LAUNCHER_NAME
import org.fossify.commons.helpers.APP_LICENSES
import org.fossify.commons.helpers.LICENSE_AUTOFITTEXTVIEW
import org.fossify.commons.helpers.LICENSE_EVENT_BUS
import org.fossify.commons.helpers.LICENSE_GLIDE
import org.fossify.commons.helpers.LICENSE_INDICATOR_FAST_SCROLL
import org.fossify.commons.helpers.NavigationIcon
import org.fossify.commons.models.FAQItem
import org.fossify.commons.views.MyTextView
import org.fossify.phone.BuildConfig
import org.fossify.phone.R
import org.fossify.phone.activities.SimpleActivity
import org.fossify.phone.databinding.ActivityAboutBinding

// Replaces the Commons About screen, which links to Fossify's own support, donation and social channels.
class AboutActivity : SimpleActivity() {
    private val binding by viewBinding(ActivityAboutBinding::inflate)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(binding.root)
        binding.apply {
            setupEdgeToEdge(padBottomSystem = listOf(aboutNestedScrollview))
            setupMaterialScrollListener(aboutNestedScrollview, aboutAppbar)
            aboutVersion.text = getString(R.string.version_placeholder, BuildConfig.VERSION_NAME)
            aboutFossifyPhone.setOnClickListener { launchViewIntent(FOSSIFY_PHONE_URL) }
            aboutSimpleDialer.setOnClickListener { launchViewIntent(SIMPLE_DIALER_URL) }
            aboutAppLicence.setOnClickListener { launchViewIntent(GPL_V3_URL) }
            aboutGoeistLicence.setOnClickListener { showGoeistLicence() }
            aboutLibphonenumberLicence.setOnClickListener { launchViewIntent(LIBPHONENUMBER_URL) }
            aboutThirdPartyLicences.setOnClickListener { launchThirdPartyLicences() }
            aboutFaq.setOnClickListener { launchFaq() }
        }
    }

    override fun onResume() {
        super.onResume()
        setupTopAppBar(binding.aboutAppbar, NavigationIcon.Arrow)
        updateTextColors(binding.aboutHolder)
        arrayOf(binding.aboutBasedOnLabel, binding.aboutLicencesLabel).forEach {
            it.setTextColor(getProperPrimaryColor())
        }
    }

    private fun showGoeistLicence() {
        val text = resources.openRawResource(R.raw.goeist_ofl).bufferedReader().use { it.readText() }
        val padding = resources.getDimensionPixelSize(R.dimen.activity_margin)
        val view = android.widget.ScrollView(this).apply {
            addView(MyTextView(this@AboutActivity).apply {
                this.text = text
                setPadding(padding, padding, padding, padding)
                setTextIsSelectable(true)
            })
        }
        getAlertDialogBuilder()
            .setPositiveButton(R.string.ok, null)
            .apply { setupDialogStuff(view, this, R.string.about_goeist_font) }
    }

    private fun launchThirdPartyLicences() {
        Intent(applicationContext, LicenseActivity::class.java).apply {
            putExtra(APP_ICON_IDS, getAppIconIDs())
            putExtra(APP_LAUNCHER_NAME, getAppLauncherName())
            putExtra(APP_LICENSES, LICENSES)
            startActivity(this)
        }
    }

    private fun launchFaq() {
        val faqItems = arrayListOf(
            FAQItem(R.string.faq_1_title, R.string.faq_1_text),
            FAQItem(R.string.faq_2_title, R.string.faq_2_text),
            FAQItem(R.string.faq_3_title, R.string.faq_3_text),
            FAQItem(R.string.faq_9_title_commons, R.string.faq_9_text_commons)
        )

        if (resources.getBoolean(R.bool.is_google_play_build)) {
            faqItems.add(FAQItem(R.string.faq_2_title_commons, R.string.faq_2_text_commons))
            faqItems.add(FAQItem(R.string.faq_6_title_commons, R.string.faq_6_text_commons))
        }

        Intent(applicationContext, FAQActivity::class.java).apply {
            putExtra(APP_ICON_IDS, getAppIconIDs())
            putExtra(APP_LAUNCHER_NAME, getAppLauncherName())
            putExtra(APP_FAQ, faqItems)
            startActivity(this)
        }
    }

    companion object {
        private const val LICENSES =
            LICENSE_GLIDE or LICENSE_INDICATOR_FAST_SCROLL or LICENSE_AUTOFITTEXTVIEW or LICENSE_EVENT_BUS
        private const val FOSSIFY_PHONE_URL = "https://github.com/FossifyOrg/Phone"
        private const val SIMPLE_DIALER_URL = "https://github.com/SimpleMobileTools/Simple-Dialer"
        private const val GPL_V3_URL = "https://www.gnu.org/licenses/gpl-3.0.html"
        private const val LIBPHONENUMBER_URL = "https://github.com/google/libphonenumber"
    }
}
