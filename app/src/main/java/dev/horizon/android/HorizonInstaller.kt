package dev.horizon.android

import net.endiq.launcher.Architecture

// Ported from ashmeet-op/Hyper_Launcher_v3 (same package, same JNI contract, near-verbatim) -
// loads libhorizon_android.so (jniLibs/arm64-v8a) and drives its install-time native methods.
// The engine itself and this contract are external to TurtleLauncher; this is the thin Kotlin
// side of it, not something TurtleLauncher implements.
//
// One Crutle-specific deviation from the Hyper_Launcher_v3 original: there the library load sits
// in an `init {}` block, so the very first touch of this object throws UnsatisfiedLinkError and
// takes the whole process down. That is fine for a 64-bit-ARM-only build, but this launcher ships
// a *universal* APK: libhorizon_android.so exists in jniLibs/arm64-v8a only, so on armeabi-v7a /
// x86 / x86_64 devices the library is missing and every call into here would crash the launcher
// on a launch attempt instead of reporting that the engine cannot run there. Loading lazily and
// caching the outcome turns that into a plain `false` / error string the caller can show.
@Suppress("KotlinJniMissingFunction")
object HorizonInstaller {
    init {
        loadLibrary()
    }

    const val STAGE_COUNT: Int = 6

    private const val LIBRARY = "horizon_android"

    /** Set once [loadLibrary] has run, so a missing library is attempted (and logged) once. */
    @Volatile
    private var loaded: Boolean = false

    @Volatile
    private var loadFailure: String? = null

    /**
     * True when the device can run the bundled engine: the .so ships for arm64-v8a only, and a
     * 32-bit ARM process cannot dlopen a 64-bit ELF even if the APK happens to carry one.
     */
    @JvmStatic
    fun isSupportedDevice(): Boolean =
        Architecture.getDeviceArchitecture() == Architecture.ARCH_ARM64

    /** True when libhorizon_android.so is present and loaded in this process. */
    @JvmStatic
    fun isAvailable(): Boolean = loaded && loadFailure == null

    /** Why the engine cannot run here, or null when it can. */
    @JvmStatic
    fun unavailableReason(): String? = when {
        !isSupportedDevice() -> "The Horizon engine requires a 64-bit ARM device"
        else -> loadFailure
    }

    @Synchronized
    private fun loadLibrary(): Boolean {
        if (loaded) return true
        if (!isSupportedDevice()) {
            // Do not even try: the library is genuinely absent for these ABIs.
            loadFailure = "The Horizon engine requires a 64-bit ARM device (this one is " +
                Architecture.archAsString(Architecture.getDeviceArchitecture()) + ")"
            return false
        }
        return try {
            System.loadLibrary(LIBRARY)
            loaded = true
            loadFailure = null
            true
        } catch (e: Throwable) {
            // UnsatisfiedLinkError for a missing/corrupt lib, but a broken engine can also
            // fail its JNI_OnLoad - never let either escape into the launcher's UI thread.
            loadFailure = "Could not load lib$LIBRARY.so: ${e.message ?: e.javaClass.simpleName}"
            false
        }
    }

    fun isReady(home: String?): Boolean {
        if (!loadLibrary()) return false
        return nativeReady(home)
    }

    fun install(home: String?, cache: String?, listener: Listener?): String? {
        if (!loadLibrary()) return unavailableReason() ?: "Horizon engine is unavailable"
        return nativeInstall(home, cache, listener)
    }

    private external fun nativeReady(home: String?): Boolean

    private external fun nativeInstall(home: String?, cache: String?, listener: Listener?): String?

    interface Listener {
        fun onProgress(stageIndex: Int, label: String?, done: Long, total: Long)
    }
}
