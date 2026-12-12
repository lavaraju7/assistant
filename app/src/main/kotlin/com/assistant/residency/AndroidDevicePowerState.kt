package com.assistant.residency

import android.content.Context
import android.os.PowerManager
import com.assistant.domain.common.DevicePowerState
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Reads battery saver and the thermal status from Android each time it is asked. */
@Singleton
class AndroidDevicePowerState @Inject constructor(
    @ApplicationContext context: Context,
) : DevicePowerState {
    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager

    override val isConstrained: Boolean
        get() = powerManager.isPowerSaveMode ||
            powerManager.currentThermalStatus >= PowerManager.THERMAL_STATUS_MODERATE
}
