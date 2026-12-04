package org.fossify.phone.fragments

import android.content.Context
import android.util.AttributeSet
import com.ekaai.callcanvas.library.DesignLibraryController
import org.fossify.phone.databinding.FragmentCallScreensBinding

class CallScreensFragment(context: Context, attributeSet: AttributeSet) :
    MyViewPagerFragment<CallScreensFragment.CallScreensInnerBinding>(context, attributeSet) {

    private lateinit var binding: FragmentCallScreensBinding
    private var controller: DesignLibraryController? = null

    override fun onFinishInflate() {
        super.onFinishInflate()
        binding = FragmentCallScreensBinding.bind(this)
        innerBinding = CallScreensInnerBinding(binding)
    }

    override fun setupFragment() {
        val hostActivity = activity ?: return
        val libController = DesignLibraryController(hostActivity)
        libController.attach(binding.callScreensList)
        controller = libController
        libController.reload()
    }

    override fun setupColors(textColor: Int, primaryColor: Int, properPrimaryColor: Int) {
        controller?.updateColors()
    }

    fun refreshItems() {
        controller?.reload()
    }

    override fun onSearchClosed() {
        controller?.filter("")
    }

    override fun onSearchQueryChanged(text: String) {
        controller?.filter(text)
    }

    class CallScreensInnerBinding(val binding: FragmentCallScreensBinding) : InnerBinding {
        override val fragmentList = null
        override val recentsList = null
    }
}
