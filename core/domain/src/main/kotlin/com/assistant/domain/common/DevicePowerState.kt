package com.assistant.domain.common

/** Whether the phone is asking apps to use less power, because of battery saver or heat. */
interface DevicePowerState {
    val isConstrained: Boolean

    /** Always unconstrained. For tests and tools that run without a device. */
    object Unconstrained : DevicePowerState {
        override val isConstrained: Boolean = false
    }
}

/**
 * CPU threads an engine should use. Halves [preferred] while the device is constrained, so
 * inference runs slower and cooler, and never goes below one.
 */
fun cpuThreadsFor(preferred: Int, power: DevicePowerState): Int {
    require(preferred >= 1) { "preferred threads must be at least 1" }
    return if (power.isConstrained) maxOf(1, preferred / 2) else preferred
}
