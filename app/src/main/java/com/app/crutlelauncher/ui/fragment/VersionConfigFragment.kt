package com.app.crutlelauncher.ui.fragment
import com.app.crutlelauncher.utils.anim.CrutleTransitions

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.widget.doAfterTextChanged
import com.app.anim.AnimPlayer
import com.app.anim.animations.Animations
import com.app.crutlelauncher.R
import com.app.crutlelauncher.databinding.FragmentVersionConfigBinding
import com.app.crutlelauncher.event.sticky.FileSelectorEvent
import com.app.crutlelauncher.feature.customprofilepath.ProfilePathManager
import com.app.crutlelauncher.feature.version.NoVersionException
import com.app.crutlelauncher.feature.version.Version
import com.app.crutlelauncher.feature.version.VersionConfig
import com.app.crutlelauncher.feature.version.VersionConfig.CREATOR.getIsolationString
import com.app.crutlelauncher.feature.version.VersionConfig.IsolationType
import com.app.crutlelauncher.feature.version.VersionsManager.getCurrentVersion
import com.app.crutlelauncher.feature.version.utils.VersionIconUtils
import com.app.crutlelauncher.plugins.driver.DriverPluginManager
import com.app.crutlelauncher.renderer.Renderers
import com.app.crutlelauncher.setting.AllSettings.Companion.versionIsolation
import com.app.crutlelauncher.task.Task
import com.app.crutlelauncher.task.TaskExecutors.Companion.getAndroidUI
import com.app.crutlelauncher.ui.dialog.TipDialog
import com.app.crutlelauncher.ui.subassembly.adapter.ObjectSpinnerAdapter
import com.app.crutlelauncher.utils.ZHTools
import com.app.crutlelauncher.utils.file.FileTools.Companion.copyFileInBackground
import com.skydoves.powerspinner.OnSpinnerItemSelectedListener
import com.skydoves.powerspinner.PowerSpinnerView
import net.endiq.launcher.Tools
import com.app.crutlelauncher.launch.horizon.HorizonUtils
import net.endiq.launcher.multirt.MultiRTUtils
import net.endiq.launcher.multirt.Runtime
import org.greenrobot.eventbus.EventBus
import kotlin.enums.EnumEntries

class VersionConfigFragment : FragmentWithAnim(R.layout.fragment_version_config), View.OnClickListener {
    private lateinit var binding: FragmentVersionConfigBinding
    private lateinit var currentVersion: Version
    private lateinit var mVersionIconUtils: VersionIconUtils
    private var mBackupConfig: VersionConfig? = null
    private var mTempConfig: VersionConfig? = null

    private val resetIconAnimPlayer = AnimPlayer()
    private val openDocumentLauncher = registerForActivityResult<Array<String>, Uri>(ActivityResultContracts.OpenDocument()) { result: Uri? ->
        result?.let {
            val dialog = ZHTools.showTaskRunningDialog(requireActivity())
            Task.runTask {
                copyFileInBackground(requireActivity(), it, mVersionIconUtils.getIconFile())
            }.ended(getAndroidUI()) { refreshIcon(false) }
             .finallyTask(getAndroidUI()) { dialog.dismiss() }
             .onThrowable { Tools.showErrorRemote(it) }
             .execute()
        }
    }
    private var mSelectPathMark = ""

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val fileSelectorEvent = EventBus.getDefault().getStickyEvent(FileSelectorEvent::class.java)

        fileSelectorEvent?.path?.let { path ->
            when (mSelectPathMark) {
                SELECT_CONTROL -> mTempConfig?.setControl(path)
                SELECT_CUSTOM_PATH -> mTempConfig?.setCustomPath(path)
                else -> {}
            }
        }

        fileSelectorEvent?.let { EventBus.getDefault().removeStickyEvent(it) }

        binding = FragmentVersionConfigBinding.inflate(layoutInflater)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val version = getCurrentVersion()
        version ?: run {
            Tools.showError(requireActivity(), getString(R.string.version_manager_no_installed_version), NoVersionException("There is no installed version"))
            ZHTools.onBackPressed(requireActivity())
            return
        }
        currentVersion = version

        val listener = this
        binding.apply {
            cancelButton.setOnClickListener(listener)
            saveButton.setOnClickListener(listener)
            iconLayout.setOnClickListener(listener)
            iconReset.setOnClickListener(listener)

            controlName.setOnClickListener(listener)
            resetControl.setOnClickListener(listener)
            customPath.setOnClickListener(listener)
            resetCustomPath.setOnClickListener(listener)

            customInfoEdit.doAfterTextChanged { text ->
                mTempConfig?.setCustomInfo(getEditableValue(text))
            }
            jvmArgsEdit.doAfterTextChanged { text ->
                mTempConfig?.setJavaArgs(getEditableValue(text))
            }
            cpuCoreOverrideEdit.doAfterTextChanged { text ->
                val cores = getEditableValue(text).toIntOrNull()
                mTempConfig?.setCpuCoreOverride(if (cores == null || cores <= 0) -1 else cores)
            }

            initSpinners(isolationType, rendererSpinner, driverSpinner, runtimeSpinner)
        }

        val versionConfig = currentVersion.getVersionConfig()
        if (mTempConfig == null) mTempConfig = versionConfig
        if (mBackupConfig == null) mBackupConfig = versionConfig.copy()
        mVersionIconUtils = VersionIconUtils(currentVersion)

        disableCustomPath(versionConfig.isIsolation())

        loadValues(view.context)
        refreshIcon(true)
    }

    private fun disableCustomPath(disable: Boolean) {
        binding.customPath.isEnabled = !disable
        binding.resetCustomPath.isEnabled = !disable
    }

    private fun initSpinners(vararg spinners: PowerSpinnerView) {
        spinners.forEach { spinner ->
            spinner.apply {
                setIsFocusable(true)
                lifecycleOwner = this@VersionConfigFragment
            }
        }
    }

    private fun closeSpinner() {
        binding.isolationType.dismiss()
        binding.rendererSpinner.dismiss()
        binding.driverSpinner.dismiss()
        binding.runtimeSpinner.dismiss()
    }

    override fun onClick(v: View?) {
        val activity = requireActivity()
        binding.apply {
            when (v) {
                cancelButton -> ZHTools.onBackPressed(activity)
                saveButton -> {
                    save()
                    Tools.backToMainMenu(requireActivity())
                }
                iconLayout -> openDocumentLauncher.launch(arrayOf("image/*"))
                iconReset -> resetIcon()

                controlName -> {
                    mSelectPathMark = SELECT_CONTROL
                    ZHTools.swapFragmentWithAnim(
                        this@VersionConfigFragment,
                        ControlButtonFragment::class.java, ControlButtonFragment.TAG,
                        Bundle().apply {
                            putBoolean(ControlButtonFragment.BUNDLE_SELECT_CONTROL, true)
                        }
                    )
                }
                resetControl -> {
                    controlName.text = ""
                    mTempConfig?.setControl("")
                }
                customPath -> {
                    mSelectPathMark = SELECT_CUSTOM_PATH
                    ZHTools.swapFragmentWithAnim(
                        this@VersionConfigFragment,
                        FilesFragment::class.java, FilesFragment.TAG,
                        Bundle().apply {
                            putBoolean(FilesFragment.BUNDLE_SELECT_FOLDER_MODE, true)
                            putBoolean(FilesFragment.BUNDLE_SHOW_FILE, false)
                            putBoolean(FilesFragment.BUNDLE_REMOVE_LOCK_PATH, false)
                            putBoolean(FilesFragment.BUNDLE_QUICK_ACCESS_PATHS, false)
                            putString(FilesFragment.BUNDLE_LOCK_PATH, ProfilePathManager.getCurrentPath())
                            putString(FilesFragment.BUNDLE_LIST_PATH, currentVersion.getVersionsFolder())
                        }
                    )
                }
                resetCustomPath -> {
                    customPath.text = ""
                    mTempConfig?.setCustomPath("")
                }
                else -> {}
            }
        }
    }

    override fun onPause() {
        closeSpinner()
        super.onPause()
    }

    override fun onDestroyView() {
        closeSpinner()
        super.onDestroyView()
    }

    override fun onBackPressed(): Boolean {
        val tempConfig = mTempConfig ?: return true
        val backupConfig = mBackupConfig ?: return true

        if (tempConfig.checkDifferent(backupConfig)) {
            TipDialog.Builder(requireActivity())
                .setTitle(R.string.generic_warning)
                .setMessage(R.string.pedit_unsaved_tip)
                .setWarning()
                .setConfirmClickListener { forceBack() }
                .showDialog()
            return false
        }
        return true
    }

    /**
     * Refresh the icon and animate the reset button in or out.
     * @param init on the first refresh the reset button should not animate
     */
    private fun refreshIcon(init: Boolean) {
        binding.apply {
            val isCustomIcon = mVersionIconUtils.start(icon)
            if (init) {
                iconReset.visibility = if (isCustomIcon) View.VISIBLE else View.GONE
            } else {
                resetIconAnimPlayer.clearEntries()
                resetIconAnimPlayer.apply(
                    AnimPlayer.Entry(iconReset, if (isCustomIcon) Animations.BounceEnlarge else Animations.BounceShrink)
                ).setOnStart {
                    iconReset.visibility = View.VISIBLE
                    iconReset.isEnabled = false
                }.setOnEnd {
                    iconReset.visibility = if (isCustomIcon) View.VISIBLE else View.GONE
                    iconReset.isEnabled = isCustomIcon
                }.start()
            }
        }
    }

    private fun resetIcon() {
        TipDialog.Builder(requireActivity())
            .setTitle(R.string.generic_warning)
            .setMessage(R.string.pedit_reset_icon)
            .setWarning()
            .setConfirmClickListener {
                mVersionIconUtils.resetIcon()
                refreshIcon(false)
            }.showDialog()
    }

    private fun loadValues(context: Context) {
        mTempConfig?.let { config ->
            binding.apply {
                // Version isolation.
                val isolationTypes: EnumEntries<IsolationType> = IsolationType.entries
                val isolationAdapter = ObjectSpinnerAdapter<IsolationType>(isolationType) { getIsolationString(requireActivity(), it) }
                isolationAdapter.setItems(isolationTypes)
                isolationType.setSpinnerAdapter(isolationAdapter)
                isolationType.selectItemByIndex(
                    isolationTypes.indexOf(config.getIsolationType())
                        .coerceAtLeast(0)
                        .coerceAtMost(isolationTypes.size - 1)
                )
                isolationType.setOnSpinnerItemSelectedListener(
                    OnSpinnerItemSelectedListener { _: Int, _: IsolationType?, _: Int, newItem: IsolationType ->
                        config.setIsolationType(newItem)
                        when (newItem) {
                            IsolationType.ENABLE -> disableCustomPath(true)
                            IsolationType.DISABLE -> disableCustomPath(false)
                            else -> disableCustomPath(versionIsolation.getValue())
                        }
                    })

                // Controls layout.
                controlName.text = config.getControl()
                // Custom path.
                customPath.text = config.getCustomPath().replaceFirst(ProfilePathManager.getCurrentPath().toRegex(), ".")

                // Renderer.
                val renderersList = Renderers.getCompatibleRenderers(context).first
                val rendererNames: MutableList<String> = ArrayList(renderersList.rendererIdentifier)
                val renderList: MutableList<String> = ArrayList(renderersList.rendererNames.size + 1)
                renderList.addAll(renderersList.rendererNames)
                renderList.add(context.getString(R.string.generic_default))
                var rendererIndex = renderList.size - 1
                if (config.getRenderer().isNotEmpty()) {
                    val index = rendererNames.indexOf(config.getRenderer())
                    if (index != -1) rendererIndex = index
                }
                val rendererAdapter = ObjectSpinnerAdapter<String>(rendererSpinner) { it }
                rendererAdapter.setItems(renderList)
                rendererSpinner.setSpinnerAdapter(rendererAdapter)
                rendererSpinner.selectItemByIndex(rendererIndex)
                rendererSpinner.setOnSpinnerItemSelectedListener(
                    OnSpinnerItemSelectedListener { _: Int, _: String?, i1: Int, _: String? ->
                        if (i1 == renderList.size - 1) config.setRenderer("")
                        else config.setRenderer(rendererNames[i1])
                    })

                // Driver.
                val driverNames = DriverPluginManager.getDriverNameList()
                val driverList = ArrayList(driverNames)
                driverList.add(context.getString(R.string.generic_default))
                var driverIndex = driverList.size - 1
                if (config.getDriver().isNotEmpty()) {
                    val index = driverNames.indexOf(config.getDriver())
                    if (index != -1) driverIndex = index
                }
                val driverAdapter = ObjectSpinnerAdapter<String>(driverSpinner) { it }
                driverAdapter.setItems(driverList)
                driverSpinner.setSpinnerAdapter(driverAdapter)
                driverSpinner.selectItemByIndex(driverIndex)
                driverSpinner.setOnSpinnerItemSelectedListener(
                    OnSpinnerItemSelectedListener { _: Int, _: String?, i1: Int, _: String? ->
                        if (i1 == driverList.size - 1) config.setDriver("")
                        else config.setDriver(driverNames[i1])
                    })

                // Custom info.
                customInfoEdit.setText(config.getCustomInfo())
                // JVM launch arguments.
                jvmArgsEdit.setText(config.getJavaArgs())
                //CrutleLauncher Phone Settings: per-instance CPU core override (blank/0 = follow global)
                cpuCoreOverrideEdit.setText(
                    config.getCpuCoreOverride().takeIf { it > 0 }?.toString() ?: ""
                )

                // Java runtime.
                val runtimes = MultiRTUtils.getRuntimes()
                val runtimeNames: MutableList<String> = ArrayList()
                runtimes.forEach { v: Runtime ->
                    runtimeNames.add(String.format("%s - %s", v.name, v.versionString ?: getString(R.string.multirt_runtime_corrupt)))
                }
                // Horizon (see HorizonUtils): a distinct runtime entry, not a real JRE - picking
                // it stores the HorizonUtils.HORIZON_RUNTIME sentinel instead of a
                // Tools.LAUNCHERPROFILES_RTPREFIX-prefixed runtime name.
                // The engine .so only ships for arm64-v8a, so the entry is only offered on
                // devices that can actually run it - except when this instance already points
                // at Horizon, where hiding it would silently reset the user's saved choice.
                val javaDir = config.getJavaDir()
                val horizonSelected = javaDir.equals(HorizonUtils.HORIZON_RUNTIME, ignoreCase = true)
                val horizonRuntimeIndex = if (HorizonUtils.isHorizonSupported() || horizonSelected) {
                    runtimeNames.size.also { runtimeNames.add(getString(R.string.horizon_native_runtime)) }
                } else -1
                runtimeNames.add(getString(R.string.install_auto_select))
                var jvmIndex = runtimeNames.size - 1
                if (horizonSelected && horizonRuntimeIndex >= 0) {
                    jvmIndex = horizonRuntimeIndex
                } else if (javaDir.startsWith(Tools.LAUNCHERPROFILES_RTPREFIX)) {
                    val selectedRuntime = javaDir.substring(Tools.LAUNCHERPROFILES_RTPREFIX.length)
                    val index = runtimes.indexOf(Runtime(selectedRuntime))
                    if (index != -1) jvmIndex = index
                }
                val runtimeAdapter = ObjectSpinnerAdapter<String>(runtimeSpinner) { it }
                runtimeAdapter.setItems(runtimeNames)
                runtimeSpinner.setSpinnerAdapter(runtimeAdapter)
                runtimeSpinner.selectItemByIndex(jvmIndex)
                runtimeSpinner.setOnSpinnerItemSelectedListener(
                    OnSpinnerItemSelectedListener { _: Int, _: String?, i1: Int, _: String? ->
                        // horizonRuntimeIndex is -1 when the entry was not added (devices that
                        // cannot run the arm64 engine), so the range check keeps that sentinel
                        // from ever matching a position and re-selecting Horizon there.
                        when {
                            i1 == runtimeNames.size - 1 -> config.setJavaDir("")
                            horizonRuntimeIndex >= 0 && i1 == horizonRuntimeIndex ->
                                config.setJavaDir(HorizonUtils.HORIZON_RUNTIME)
                            i1 in runtimes.indices -> {
                                val runtime = runtimes[i1]
                                config.setJavaDir(if (runtime.versionString == null) "" else Tools.LAUNCHERPROFILES_RTPREFIX + runtime.name)
                            }
                            else -> Unit
                        }
                    })
            }
        }
    }

    private fun save() {
        mTempConfig?.let {
            it.save()
            mBackupConfig = it
        }
        Toast.makeText(requireActivity(), getString(R.string.generic_saved), Toast.LENGTH_SHORT).show()
    }

    private fun getEditableValue(editable: Editable?): String {
        return editable?.toString() ?: ""
    }

    override fun slideIn(animPlayer: AnimPlayer) {
        animPlayer.apply(AnimPlayer.Entry(binding.editorLayout, CrutleTransitions.enter()))
            .apply(AnimPlayer.Entry(binding.operateLayout, CrutleTransitions.enter()))
            .apply(AnimPlayer.Entry(binding.iconLayout, Animations.Wobble))
    }

    override fun slideOut(animPlayer: AnimPlayer) {
        animPlayer.apply(AnimPlayer.Entry(binding.editorLayout, CrutleTransitions.exit()))
            .apply(AnimPlayer.Entry(binding.operateLayout, CrutleTransitions.exit()))
    }

    companion object {
        const val TAG: String = "VersionConfigFragment"
        private const val SELECT_CONTROL = "SELECT_CONTROL"
        private const val SELECT_CUSTOM_PATH = "SELECT_CUSTOM_PATH"
    }
}
