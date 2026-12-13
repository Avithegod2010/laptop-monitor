package io.github.avithegod.laptopmonitor.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class Battery(
    val percent: Double? = null,
    val plugged: Boolean? = null,
    @SerialName("seconds_left") val secondsLeft: Long? = null,
    @SerialName("design_capacity_mwh") val designCapacityMwh: Long? = null,
    @SerialName("full_charge_capacity_mwh") val fullChargeCapacityMwh: Long? = null,
    @SerialName("health_percent") val healthPercent: Double? = null,
    @SerialName("temperature_c") val temperatureC: Double? = null,
)

@Serializable
data class Fan(
    val name: String = "",
    val rpm: Int = 0,
)

@Serializable
data class StorageTemp(
    val name: String = "",
    val celsius: Double = 0.0,
)

@Serializable
data class Sensors(
    val available: Boolean = false,
    @SerialName("cpu_temp_c") val cpuTempC: Double? = null,
    @SerialName("gpu_temp_c") val gpuTempC: Double? = null,
    @SerialName("battery_temp_c") val batteryTempC: Double? = null,
    @SerialName("cpu_power_w") val cpuPowerW: Double? = null,
    @SerialName("gpu_power_w") val gpuPowerW: Double? = null,
    val fans: List<Fan> = emptyList(),
    val storage: List<StorageTemp> = emptyList(),
)

@Serializable
data class Cpu(
    val percent: Double = 0.0,
    @SerialName("per_core") val perCore: List<Double> = emptyList(),
    val cores: Int = 0,
    @SerialName("physical_cores") val physicalCores: Int = 0,
    @SerialName("freq_mhz") val freqMhz: Double? = null,
)

@Serializable
data class Memory(
    val percent: Double = 0.0,
    @SerialName("used_gb") val usedGb: Double = 0.0,
    @SerialName("total_gb") val totalGb: Double = 0.0,
    @SerialName("swap_percent") val swapPercent: Double = 0.0,
)

@Serializable
data class Disk(
    val mount: String = "",
    val fstype: String = "",
    val percent: Double = 0.0,
    @SerialName("used_gb") val usedGb: Double = 0.0,
    @SerialName("free_gb") val freeGb: Double = 0.0,
    @SerialName("total_gb") val totalGb: Double = 0.0,
)

@Serializable
data class Temperature(
    val name: String = "",
    val celsius: Double = 0.0,
)

@Serializable
data class NetworkInterface(
    @SerialName("interface") val name: String = "",
    val ip: String = "",
)

@Serializable
data class Network(
    val interfaces: List<NetworkInterface> = emptyList(),
    @SerialName("rx_kbps") val rxKbps: Double = 0.0,
    @SerialName("tx_kbps") val txKbps: Double = 0.0,
)

@Serializable
data class ServiceInfo(
    val name: String = "",
    @SerialName("display_name") val displayName: String? = null,
    val status: String = "unknown",
)

@Serializable
data class PortCheck(
    val host: String = "",
    val port: Int = 0,
    val open: Boolean = false,
)

@Serializable
data class StatusResponse(
    val timestamp: Long = 0,
    val clock: String? = null,
    val hostname: String? = null,
    val os: String? = null,
    @SerialName("uptime_seconds") val uptimeSeconds: Long = 0,
    val battery: Battery = Battery(),
    val cpu: Cpu = Cpu(),
    val memory: Memory = Memory(),
    val disks: List<Disk> = emptyList(),
    val temperatures: List<Temperature> = emptyList(),
    val sensors: Sensors = Sensors(),
    val network: Network = Network(),
    val services: List<ServiceInfo> = emptyList(),
    val ports: List<PortCheck> = emptyList(),
    @SerialName("pending_reboot") val pendingReboot: Boolean = false,
    @SerialName("active_alerts") val activeAlerts: List<String> = emptyList(),
)

@Serializable
data class FsRoot(
    val name: String = "",
    val path: String = "",
    @SerialName("free_gb") val freeGb: Double = 0.0,
    @SerialName("total_gb") val totalGb: Double = 0.0,
)

@Serializable
data class FsRootsResponse(
    @SerialName("read_only") val readOnly: Boolean = true,
    val roots: List<FsRoot> = emptyList(),
)

@Serializable
data class FsEntry(
    val name: String = "",
    val path: String = "",
    @SerialName("is_dir") val isDir: Boolean = false,
    val size: Long = 0,
    val modified: Long = 0,
)

@Serializable
data class FsListing(
    val path: String = "",
    val parent: String? = null,
    val root: String? = null,
    val entries: List<FsEntry> = emptyList(),
    val truncated: Boolean = false,
)

@Serializable
data class HistorySample(
    val ts: Long = 0,
    @SerialName("battery_pct") val batteryPct: Double? = null,
    val charging: Int? = null,
    @SerialName("cpu_pct") val cpuPct: Double? = null,
    @SerialName("mem_pct") val memPct: Double? = null,
    @SerialName("temp_c") val tempC: Double? = null,
    @SerialName("disk_free_gb") val diskFreeGb: Double? = null,
)

@Serializable
data class HistoryResponse(
    val hours: Int = 24,
    val samples: List<HistorySample> = emptyList(),
)

@Serializable
data class ActionRequest(
    val action: String,
    val target: String? = null,
    val pin: String,
)

@Serializable
data class ActionResult(
    val ok: Boolean = false,
    val action: String? = null,
    val target: String? = null,
    val detail: String? = null,
)
