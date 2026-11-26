package com.app.crutlelauncher.ui.fragment

import com.app.crutlelauncher.utils.anim.CrutleTransitions
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.viewpager2.adapter.FragmentStateAdapter
import androidx.viewpager2.widget.ViewPager2
import androidx.viewpager2.widget.ViewPager2.OnPageChangeCallback
import com.app.anim.AnimPlayer
import com.app.anim.animations.Animations
import com.app.crutlelauncher.R
import com.app.crutlelauncher.databinding.FragmentDownloadBinding
import com.app.crutlelauncher.event.value.DownloadPageEvent
import com.app.crutlelauncher.event.value.DownloadPageEvent.PageSwapEvent.Companion.IN
import com.app.crutlelauncher.event.value.DownloadPageEvent.PageSwapEvent.Companion.OUT
import com.app.crutlelauncher.ui.fragment.download.resource.ModDownloadFragment
import com.app.crutlelauncher.ui.fragment.download.resource.ModPackDownloadFragment
import com.app.crutlelauncher.ui.fragment.download.resource.ResourcePackDownloadFragment
import com.app.crutlelauncher.ui.fragment.download.resource.ShaderPackDownloadFragment
import com.app.crutlelauncher.ui.fragment.download.resource.WorldDownloadFragment
import org.greenrobot.eventbus.EventBus


class DownloadFragment : FragmentWithAnim(R.layout.fragment_download) {
    companion object {
        const val TAG = "DownloadFragment"
        /** Bundle key: which ViewPager tab to open on (defaults to 0/Mods if absent). */
        const val ARG_INITIAL_TAB = "initial_tab"
        /** Bundle key: forwarded to the target tab fragment's own initialSearchQuery(). */
        const val ARG_INITIAL_QUERY = "initial_query"
    }

    private lateinit var binding: FragmentDownloadBinding

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        binding = FragmentDownloadBinding.inflate(layoutInflater)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        com.app.crutlelauncher.ui.subassembly.nav.NavRailHelper.setup(this, binding.navRail, com.app.crutlelauncher.ui.subassembly.nav.NavRailHelper.NavTab.MODS)
        initViewPager()

        binding.classifyTab.observeIndexChange { _, toIndex, reselect, fromUser ->
            if (reselect) return@observeIndexChange
            if (fromUser) binding.downloadViewpager.setCurrentItem(toIndex, false)
        }

        val initialTab = arguments?.getInt(ARG_INITIAL_TAB, -1) ?: -1
        if (initialTab >= 0) {
            binding.downloadViewpager.setCurrentItem(initialTab, false)
            binding.classifyTab.onPageSelected(initialTab)
        }
    }

    private fun initViewPager() {
        binding.downloadViewpager.apply {
            adapter = ViewPagerAdapter(this@DownloadFragment)
            orientation = ViewPager2.ORIENTATION_HORIZONTAL
            offscreenPageLimit = 1
            isUserInputEnabled = false
            registerOnPageChangeCallback(object: OnPageChangeCallback() {
                override fun onPageSelected(position: Int) {
                    super.onPageSelected(position)
                    onFragmentSelect(position)
                    EventBus.getDefault().post(DownloadPageEvent.PageSwapEvent(position, IN))
                }
            })
        }
    }

    private fun onFragmentSelect(position: Int) {
        binding.classifyTab.onPageSelected(position)
    }

    override fun slideIn(animPlayer: AnimPlayer) {
        animPlayer.apply(AnimPlayer.Entry(binding.classifyLayout, CrutleTransitions.enter()))
    }

    override fun slideOut(animPlayer: AnimPlayer) {
        animPlayer.apply(AnimPlayer.Entry(binding.classifyLayout, CrutleTransitions.exit()))
        EventBus.getDefault().post(DownloadPageEvent.PageSwapEvent(binding.classifyTab.currentItemIndex, OUT))
    }

    override fun onDestroyView() {
        EventBus.getDefault().post(DownloadPageEvent.PageDestroyEvent())
        super.onDestroyView()
    }

    private inner class ViewPagerAdapter(private val hostFragment: Fragment): FragmentStateAdapter(hostFragment.requireActivity()) {
        override fun getItemCount(): Int = 5
        override fun createFragment(position: Int): Fragment {
            return when(position) {
                1 -> ModPackDownloadFragment(hostFragment).apply {
                    val query = this@DownloadFragment.arguments?.getString(ARG_INITIAL_QUERY)
                    this.arguments = Bundle().apply {
                        query?.let { putString(ModPackDownloadFragment.ARG_INITIAL_QUERY, it) }
                    }
                }
                2 -> ResourcePackDownloadFragment(hostFragment)
                3 -> WorldDownloadFragment(hostFragment)
                4 -> ShaderPackDownloadFragment(hostFragment)
                else -> ModDownloadFragment(hostFragment)
            }
        }
    }
}
