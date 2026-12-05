package com.app.crutlelauncher.launch.horizon

import android.content.Context
import android.content.Intent
import android.widget.Toast
import com.app.mcgui.ProgressLayout
import com.app.crutlelauncher.feature.accounts.AccountType
import com.app.crutlelauncher.feature.accounts.AccountsManager
import com.app.crutlelauncher.feature.log.Logging
import com.app.crutlelauncher.feature.version.Version
import com.app.crutlelauncher.utils.path.PathManager
import dev.horizon.android.HorizonActivity
import dev.horizon.android.HorizonInstaller
import net.endiq.launcher.progresskeeper.ProgressKeeper
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * Wires Horizon (github.com/ludovic111/horizon, Android port
 * github.com/Vasysik/horizon-android) into TurtleLauncher the same way
 * ashmeet-op/Hyper_Launcher_v3's own com.ashmeet.hyperlauncher.utils.horizon.HorizonUtils does:
 * a [Version] is "Horizon" via a sentinel instead of a real runtime (see [HORIZON_RUNTIME]),
 * launching skips the whole JVM/pojavexec path and starts [HorizonActivity] directly, passing
 * the current account over as Intent extras rather than a JVM launch-arg string.
 *
 * One real adaptation: Hyper_Launcher_v3 shows install progress via a raw Compose ComposeView
 * dialog (it's a Jetpack Compose app). TurtleLauncher dropped Compose app-wide back in Oct 2026
 * for performance, so this uses the launcher's own existing [ProgressLayout]/[ProgressKeeper]
 * download-progress bar (ProgressLayout.INSTALL_HORIZON_ENGINE) instead - same install/progress
 * contract against [HorizonInstaller], different UI plumbing.
 */
object HorizonUtils {
    private const val TAG = "HorizonUtils"

    /** Sentinel stored in [com.app.crutlelauncher.feature.version.VersionConfig]'s javaDir
     *  field in place of a real runtime folder name - see VersionConfigFragment's Runtime
     *  dropdown. Deliberately lowercase/unprefixed so it can never collide with a real
     *  Tools.LAUNCHERPROFILES_RTPREFIX-prefixed runtime value. */
    const val HORIZON_RUNTIME = "horizon"

    @JvmStatic
    fun isHorizonVersion(version: Version?): Boolean {
        if (version == null) return false
        if (version.getVersionName().equals(HORIZON_RUNTIME, ignoreCase = true)) return true
        return version.getJavaDir().lowercase().contains(HORIZON_RUNTIME)
    }

    /**
     * True when picking Horizon makes sense on this device at all. The engine `.so` ships for
     * arm64-v8a only (jniLibs/arm64-v8a/libhorizon_android.so) while the APK is universal, so
     * on 32-bit ARM / x86 devices a Horizon version can be configured but never started -
     * callers use this to explain that instead of letting the launch fail obscurely.
     */
    @JvmStatic
    fun isHorizonSupported(): Boolean = HorizonInstaller.isSupportedDevice()

    @JvmStatic
    @JvmOverloads
    fun launchHorizon(context: Context, version: Version, configureIntent: ((Intent) -> Unit)? = null) {
        // Checked before anything native is touched: on a non-arm64 device the library is not
        // in the APK, and loading it would be an UnsatisfiedLinkError on the launcher's thread.
        if (!HorizonInstaller.isSupportedDevice()) {
            val reason = HorizonInstaller.unavailableReason()
                ?: "The Horizon engine requires a 64-bit ARM device"
            Logging.e(TAG, "Cannot launch Horizon version: $reason")
            postToast(context, reason)
            return
        }

        val homeDir = File(context.filesDir, "horizon").absolutePath
        val cacheDir = context.cacheDir.absolutePath

        if (HorizonInstaller.isReady(homeDir)) {
            Logging.i(TAG, "Horizon engine is ready; launching activity instantly...")
            startHorizonActivity(context, version, configureIntent)
            return
        }

        ProgressKeeper.submitProgress(ProgressLayout.INSTALL_HORIZON_ENGINE, 0, -1, "Preparing Horizon engine...")

        Thread {
            try {
                // Re-checked here too: the engine load happens on this background thread, so a
                // failure surfaces as a toast instead of an uncaught error on the caller's.
                val reason = HorizonInstaller.unavailableReason()
                if (reason != null) {
                    Logging.e(TAG, "Horizon engine unavailable: $reason")
                    ProgressLayout.clearProgress(ProgressLayout.INSTALL_HORIZON_ENGINE)
                    postToast(context, reason)
                    return@Thread
                }
                val homeFile = File(homeDir)
                if (!homeFile.isDirectory && !homeFile.mkdirs()) {
                    throw IOException("Cannot create $homeFile")
                }
                if (!HorizonInstaller.isReady(homeDir)) {
                    Logging.i(TAG, "Copying engine data...")
                    copyEngineData(context, homeFile)
                }
                Logging.i(TAG, "Installing Horizon engine resources...")
                val installError = HorizonInstaller.install(homeDir, cacheDir, object : HorizonInstaller.Listener {
                    override fun onProgress(stageIndex: Int, label: String?, done: Long, total: Long) {
                        val stageName = label ?: "Stage ${stageIndex + 1}/${HorizonInstaller.STAGE_COUNT}"
                        val stageRatio = if (total > 0) (done.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                        val overallPercent = (((stageIndex.toFloat() + stageRatio) / HorizonInstaller.STAGE_COUNT.toFloat()) * 100f)
                            .coerceIn(0f, 100f).toInt()
                        ProgressKeeper.submitProgress(ProgressLayout.INSTALL_HORIZON_ENGINE, overallPercent, -1, "$stageName ($overallPercent%)")
                    }
                })

                ProgressLayout.clearProgress(ProgressLayout.INSTALL_HORIZON_ENGINE)

                if (installError != null) {
                    Logging.e(TAG, "Horizon engine installation failed: $installError")
                    postToast(context, "Horizon installation failed: $installError")
                } else {
                    Logging.i(TAG, "Horizon engine installed; launching...")
                    startHorizonActivity(context, version, configureIntent)
                }
            } catch (e: Throwable) {
                Logging.e(TAG, "Error installing/launching Horizon", e)
                ProgressLayout.clearProgress(ProgressLayout.INSTALL_HORIZON_ENGINE)
                postToast(context, "Failed to initialize Horizon engine: ${e.message}")
            }
        }.start()
    }

    private fun postToast(context: Context, message: String) {
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }

    private fun copyEngineData(context: Context, home: File) {
        val engineDataName = "engine-data.zip"
        val target = File(home, engineDataName)
        val partial = File(home, "$engineDataName.host-partial")
        context.assets.open(engineDataName).use { input ->
            FileOutputStream(partial).use { output ->
                val buffer = ByteArray(64 * 1024)
                var read: Int
                while (input.read(buffer).also { read = it } != -1) {
                    output.write(buffer, 0, read)
                }
            }
        }
        if (target.exists() && !target.delete()) {
            throw IOException("Cannot replace $target")
        }
        if (!partial.renameTo(target)) {
            throw IOException("Cannot write $target")
        }
    }

    private fun startHorizonActivity(context: Context, version: Version, configureIntent: ((Intent) -> Unit)?) {
        try {
            val intent = Intent(context, HorizonActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                putExtra(HorizonActivity.EXTRA_GAME_DIR, version.getGameDir().absolutePath)

                try {
                    val account = AccountsManager.currentAccount
                    if (account != null) {
                        if (!account.username.isNullOrBlank()) {
                            putExtra(HorizonActivity.EXTRA_ACCOUNT_NAME, account.username)
                        }
                        if (!account.profileId.isNullOrBlank()) {
                            putExtra(HorizonActivity.EXTRA_ACCOUNT_UUID, account.profileId)
                        }
                        if (!account.accessToken.isNullOrBlank()) {
                            putExtra(HorizonActivity.EXTRA_ACCOUNT_TOKEN, account.accessToken)
                        }
                        val type = if (account.accountType == AccountType.MICROSOFT.type) "msa" else "legacy"
                        putExtra(HorizonActivity.EXTRA_ACCOUNT_TYPE, type)

                        val skinFile = File(PathManager.DIR_USER_SKIN, account.getUniqueUUID() + ".png")
                        if (skinFile.exists()) {
                            putExtra(HorizonActivity.EXTRA_SKIN_PATH, skinFile.absolutePath)
                        }
                    }
                } catch (e: Throwable) {
                    Logging.w(TAG, "Failed to load current account for Horizon", e)
                }

                configureIntent?.invoke(this)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            Logging.e(TAG, "Failed to start HorizonActivity", e)
            postToast(context, "Failed to start Horizon: ${e.message}")
        }
    }
}
