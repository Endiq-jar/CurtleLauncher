package com.app.crutlelauncher.ui.subassembly.nav

import android.graphics.Color
import android.graphics.Typeface
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.fragment.app.Fragment
import com.app.crutlelauncher.R
import com.app.crutlelauncher.databinding.ViewNavRailBinding
import com.app.crutlelauncher.ui.fragment.AccountFragment
import com.app.crutlelauncher.ui.fragment.DownloadFragment
import com.app.crutlelauncher.ui.fragment.VersionsListFragment
import com.app.crutlelauncher.ui.fragment.settings.SettingsFragment
import com.app.crutlelauncher.utils.ZHTools
import net.endiq.launcher.fragments.MainMenuFragment

object NavRailHelper {

    enum class NavTab {
        HOME, VERSIONS, MODS, SETTINGS, PROFILE, DOWNLOADS
    }

    @JvmStatic
    fun setup(fragment: Fragment, binding: ViewNavRailBinding?, activeTab: NavTab) {
        if (binding == null) return

        resetTab(binding.railNavHome, binding.railHomeIcon, binding.railHomeLabel, activeTab == NavTab.HOME)
        resetTab(binding.railNavVersions, binding.railVersionsIcon, binding.railVersionsLabel, activeTab == NavTab.VERSIONS)
        resetTab(binding.railNavMods, binding.railModsIcon, binding.railModsLabel, activeTab == NavTab.MODS)
        resetTab(binding.railNavSettings, binding.railSettingsIcon, binding.railSettingsLabel, activeTab == NavTab.SETTINGS)
        resetTab(binding.railNavProfile, binding.railProfileIcon, binding.railProfileLabel, activeTab == NavTab.PROFILE)
        resetTab(binding.railNavDownloads, binding.railDownloadsIcon, binding.railDownloadsLabel, activeTab == NavTab.DOWNLOADS)

        binding.railNavHome.setOnClickListener {
            if (activeTab != NavTab.HOME) {
                ZHTools.swapFragmentWithAnim(fragment, MainMenuFragment::class.java, MainMenuFragment.TAG, null)
            }
        }
        binding.railNavVersions.setOnClickListener {
            if (activeTab != NavTab.VERSIONS) {
                ZHTools.swapFragmentWithAnim(fragment, VersionsListFragment::class.java, VersionsListFragment.TAG, null)
            }
        }
        binding.railNavMods.setOnClickListener {
            if (activeTab != NavTab.MODS) {
                ZHTools.swapFragmentWithAnim(fragment, DownloadFragment::class.java, DownloadFragment.TAG, null)
            }
        }
        binding.railNavSettings.setOnClickListener {
            if (activeTab != NavTab.SETTINGS) {
                ZHTools.swapFragmentWithAnim(fragment, SettingsFragment::class.java, SettingsFragment.TAG, null)
            }
        }
        binding.railNavProfile.setOnClickListener {
            if (activeTab != NavTab.PROFILE) {
                ZHTools.swapFragmentWithAnim(fragment, AccountFragment::class.java, AccountFragment.TAG, null)
            }
        }
        binding.railNavDownloads.setOnClickListener {
            if (activeTab != NavTab.DOWNLOADS) {
                ZHTools.swapFragmentWithAnim(fragment, DownloadFragment::class.java, DownloadFragment.TAG, null)
            }
        }
    }

    private fun resetTab(container: View, icon: ImageView, label: TextView, isActive: Boolean) {
        if (isActive) {
            container.setBackgroundResource(R.drawable.bg_nav_pill_active)
            icon.setColorFilter(Color.parseColor("#0B0F12"))
            label.setTextColor(Color.parseColor("#0B0F12"))
            label.setTypeface(null, Typeface.BOLD)
        } else {
            container.setBackgroundResource(R.drawable.bg_nav_pill_inactive)
            icon.setColorFilter(Color.parseColor("#A0A0A0"))
            label.setTextColor(Color.parseColor("#A0A0A0"))
            label.setTypeface(null, Typeface.NORMAL)
        }
    }
}
