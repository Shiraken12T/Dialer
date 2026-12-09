package dev.shiraken.aura.core.perf

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.view.Display
import dev.shiraken.aura.core.design.MotionLevel
import kotlin.math.roundToInt

enum class DeviceTier { LOW, MID, HIGH }

enum class RefreshMode(val label: String) { AUTO("Auto"), HIGHEST("Highest"), STANDARD("60 Hz") }

enum class MotionPref(val label: String) { AUTO("Auto"), FULL("Full"), REDUCED("Reduced"), OFF("Off") }

/**
 * Classifies the device from its hardware so motion and effects can scale with the processor.
 */
data class PerformanceProfile(
    val tier: DeviceTier,
    val cores: Int,
    val totalRamGb: Double,
    val performanceClass: Int,
    val lowRam: Boolean,
) {
    val summary: String
        get() = buildString {
            append(tier.name.lowercase().replaceFirstChar { it.uppercase() })
            append(" tier · $cores cores · ")
            append("%.1f GB RAM".format(totalRamGb))
            if (performanceClass > 0) append(" · class $performanceClass")
        }

    companion object {
        fun detect(context: Context): PerformanceProfile {
            val am = context.getSystemService(ActivityManager::class.java)
            val mem = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
            val ramGb = mem.totalMem / (1024.0 * 1024 * 1024)
            val cores = Runtime.getRuntime().availableProcessors()
            val pc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Build.VERSION.MEDIA_PERFORMANCE_CLASS else 0
            val lowRam = am.isLowRamDevice
            val tier = when {
                lowRam || ramGb < 3.2 || cores <= 4 -> DeviceTier.LOW
                pc >= Build.VERSION_CODES.S || (cores >= 8 && ramGb >= 5.5) -> DeviceTier.HIGH
                else -> DeviceTier.MID
            }
            return PerformanceProfile(tier, cores, ramGb, pc, lowRam)
        }
    }
}

fun resolveMotion(pref: MotionPref, profile: PerformanceProfile, context: Context): MotionLevel {
    val power = context.getSystemService(PowerManager::class.java)
    val animatorScale = android.provider.Settings.Global.getFloat(
        context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f,
    )
    return when (pref) {
        MotionPref.FULL -> MotionLevel.FULL
        MotionPref.REDUCED -> MotionLevel.REDUCED
        MotionPref.OFF -> MotionLevel.OFF
        MotionPref.AUTO -> when {
            animatorScale == 0f -> MotionLevel.OFF
            power?.isPowerSaveMode == true -> MotionLevel.REDUCED
            profile.tier == DeviceTier.LOW -> MotionLevel.REDUCED
            else -> MotionLevel.FULL
        }
    }
}

/**
 * Chooses a display mode for the window. All app animation is frame-clock driven, so whatever
 * mode is picked here is the rate the UI actually renders at.
 */
object DisplayTuner {
    @Suppress("DEPRECATION")
    private fun display(activity: Activity): Display? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) activity.display else activity.windowManager.defaultDisplay

    fun supportedRates(activity: Activity): List<Int> {
        val d = display(activity) ?: return emptyList()
        val current = d.mode
        return d.supportedModes
            .filter { it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight }
            .map { it.refreshRate.roundToInt() }
            .distinct()
            .sorted()
    }

    fun currentRate(activity: Activity): Int = display(activity)?.refreshRate?.roundToInt() ?: 60

    fun apply(activity: Activity, mode: RefreshMode) {
        val d = display(activity) ?: return
        val current = d.mode
        val sameRes = d.supportedModes.filter {
            it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight
        }
        val power = activity.getSystemService(PowerManager::class.java)
        val target: Display.Mode? = when (mode) {
            // Let the system and the panel's own policy decide (adaptive / battery-friendly).
            RefreshMode.AUTO -> if (power?.isPowerSaveMode == true) null else sameRes.maxByOrNull { it.refreshRate }
            RefreshMode.HIGHEST -> sameRes.maxByOrNull { it.refreshRate }
            RefreshMode.STANDARD -> sameRes.minByOrNull { kotlin.math.abs(it.refreshRate - 60f) }
        }
        val attrs = activity.window.attributes
        val newId = target?.modeId ?: 0
        val newRate = target?.refreshRate ?: 0f
        if (attrs.preferredDisplayModeId != newId || attrs.preferredRefreshRate != newRate) {
            attrs.preferredDisplayModeId = newId
            attrs.preferredRefreshRate = newRate
            activity.window.attributes = attrs
        }
    }
}
