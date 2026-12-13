package io.github.avithegod.laptopmonitor.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.DeveloperBoard
import androidx.compose.material.icons.filled.Laptop
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import io.github.avithegod.laptopmonitor.data.Sensors
import java.util.Locale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.avithegod.laptopmonitor.data.Disk
import io.github.avithegod.laptopmonitor.data.HistorySample
import io.github.avithegod.laptopmonitor.data.Network
import io.github.avithegod.laptopmonitor.data.StatusResponse
import kotlin.math.roundToInt

@Composable
fun DashboardScreen(
    state: MonitorUiState,
    onRefresh: () -> Unit,
    onAction: (String, String?) -> Unit,
) {
    val status = state.status
    var pending by remember { mutableStateOf<Pair<String, String?>?>(null) }
    val haptics = LocalAppHaptics.current

    if (status == null) {
        if (state.loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            EmptyState(state.error, onRefresh)
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item { DashboardHeader(state, onRefresh) }

        state.error?.let { message ->
            item { ErrorBanner(message) }
        }

        if (status.activeAlerts.isNotEmpty()) {
            item { AttentionCard(status) }
        }

        item { BatteryCard(status) }

        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MetricCard(
                    title = "CPU",
                    value = "${status.cpu.percent.roundToInt()}%",
                    icon = Icons.Filled.Memory,
                    modifier = Modifier.weight(1f),
                    subtitle = buildString {
                        append("${status.cpu.cores} threads")
                        status.cpu.freqMhz?.let { append(" · ${it.roundToInt()} MHz") }
                    },
                    progress = (status.cpu.percent / 100.0).toFloat(),
                )
                MetricCard(
                    title = "Memory",
                    value = "${status.memory.usedGb.oneDecimal()} / ${status.memory.totalGb.oneDecimal()} GB",
                    icon = Icons.Filled.DeveloperBoard,
                    modifier = Modifier.weight(1f),
                    subtitle = "${status.memory.percent.roundToInt()}% used",
                    progress = (status.memory.percent / 100.0).toFloat(),
                )
            }
        }

        item {
            val hottest = status.temperatures.maxByOrNull { it.celsius }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MetricCard(
                    title = "Temperature",
                    value = hottest?.let { "${it.celsius.roundToInt()}°C" } ?: "—",
                    icon = Icons.Filled.Thermostat,
                    modifier = Modifier.weight(1f),
                    subtitle = hottest?.name ?: "No sensor",
                    accent = if ((hottest?.celsius ?: 0.0) > 85.0) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                    progress = hottest?.let { (it.celsius / 100.0).toFloat() },
                )
                MetricCard(
                    title = "Uptime",
                    value = formatUptime(status.uptimeSeconds),
                    icon = Icons.Filled.Schedule,
                    modifier = Modifier.weight(1f),
                    subtitle = status.os ?: "",
                )
            }
        }

        if (status.sensors.available) {
            item { SensorsCard(status.sensors) }
        }

        if (status.disks.isNotEmpty()) {
            item { SectionTitle("Storage") }
            items(status.disks) { disk -> DiskCard(disk) }
        }

        item { SectionTitle("Network") }
        item { NetworkCard(status.network) }

        if (status.services.any { it.status != "not_found" }) {
            item { SectionTitle("Services") }
            item {
                ServicesCard(status) { name ->
                    haptics?.toggle()
                    pending = "restart_service" to name
                }
            }
        }

        item { SectionTitle("Last 24 hours") }
        item { HistoryCard(state.history) }

        item { SectionTitle("Actions") }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ActionTile(
                    label = "Sleep",
                    icon = Icons.Filled.Bedtime,
                    container = MaterialTheme.colorScheme.surfaceVariant,
                    content = MaterialTheme.colorScheme.onSurface,
                    onClick = {
                        haptics?.toggle()
                        pending = "sleep" to null
                    },
                    modifier = Modifier.weight(1f),
                )
                ActionTile(
                    label = "Reboot",
                    icon = Icons.Filled.RestartAlt,
                    container = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                    content = MaterialTheme.colorScheme.primary,
                    onClick = {
                        haptics?.toggle()
                        pending = "reboot" to null
                    },
                    modifier = Modifier.weight(1f),
                )
                ActionTile(
                    label = "Shut down",
                    icon = Icons.Filled.PowerSettingsNew,
                    container = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                    content = MaterialTheme.colorScheme.error,
                    onClick = {
                        haptics?.toggle()
                        pending = "shutdown" to null
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }

    pending?.let { pair ->
        ConfirmDialog(
            action = pair.first,
            target = pair.second,
            onDismiss = {
                haptics?.reject()
                pending = null
            },
            onConfirm = {
                haptics?.confirm()
                pending = null
                onAction(pair.first, pair.second)
            },
        )
    }
}

@Composable
private fun DashboardHeader(state: MonitorUiState, onRefresh: () -> Unit) {
    val status = state.status ?: return
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(
                    "LAPTOP MONITOR",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    letterSpacing = 1.6.sp,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    status.hostname ?: "Laptop",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    status.os.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusPill(online = state.error == null)
                RefreshButton(loading = state.loading, onClick = onRefresh)
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            state.lastUpdated?.let { "Updated ${relativeTime(it)} ago" } ?: "Waiting for data",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun RefreshButton(loading: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(enabled = !loading, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.primary,
            )
        } else {
            Icon(
                Icons.Filled.Refresh,
                contentDescription = "Refresh",
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ErrorBanner(message: String) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Filled.CloudOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun AttentionCard(status: StatusResponse) {
    val stopped = status.services.filter { it.status in setOf("stopped", "stop_pending", "paused") }
    val detail = when {
        stopped.isNotEmpty() -> {
            val names = stopped.joinToString(", ") { it.displayName ?: it.name }
            names + if (stopped.size == 1) " is stopped" else " are stopped"
        }
        else -> status.activeAlerts.joinToString(" · ") { alertLabel(it) }
    }
    if (detail.isBlank()) return

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.3f)),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.tertiary.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Filled.Warning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.size(19.dp),
                )
            }
            Spacer(Modifier.width(11.dp))
            Column {
                Text(
                    "Needs attention",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                )
                Text(
                    detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.82f),
                )
            }
        }
    }
}

@Composable
private fun BatteryCard(status: StatusResponse) {
    val battery = status.battery
    val percent = battery.percent ?: 0.0
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            BatteryRing(
                percent = percent,
                plugged = battery.plugged == true,
                modifier = Modifier.size(132.dp),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Battery",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    HealthBadge(battery.healthPercent)
                }
                InfoRow("Health", battery.healthPercent?.let { "${it.roundToInt()}%" } ?: "—")
                InfoRow("Design", battery.designCapacityMwh?.let { "$it mWh" } ?: "—")
                InfoRow("Full charge", battery.fullChargeCapacityMwh?.let { "$it mWh" } ?: "—")
                InfoRow(
                    "Time left",
                    battery.secondsLeft?.let { formatUptime(it) }
                        ?: if (battery.plugged == true) "Plugged in" else "—",
                )
            }
        }
    }
}

@Composable
private fun HealthBadge(health: Double?) {
    if (health == null) return
    val good = health >= 80.0
    val color = if (good) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary
    Text(
        "${health.roundToInt()}% health",
        style = MaterialTheme.typography.labelSmall,
        color = color,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.12f))
            .padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

@Composable
private fun SensorsCard(sensors: Sensors) {
    val rows = buildList {
        sensors.cpuTempC?.let { add("CPU" to it.roundToInt().toString() + " °C") }
        sensors.gpuTempC?.let { add("GPU" to it.roundToInt().toString() + " °C") }
        sensors.batteryTempC?.let { add("Battery" to it.roundToInt().toString() + " °C") }
        sensors.cpuPowerW?.let { add("CPU power" to String.format(Locale.US, "%.1f W", it)) }
        sensors.gpuPowerW?.let { add("GPU power" to String.format(Locale.US, "%.1f W", it)) }
        sensors.fans.forEach { fan -> add(fan.name to fan.rpm.toString() + " rpm") }
    }
    if (rows.isEmpty()) return
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                "Sensors",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                "Live from LibreHardwareMonitor",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
            rows.forEach { (label, value) ->
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        label,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        value,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
private fun DiskCard(disk: Disk) {
    val danger = disk.freeGb < 10.0
    val accent = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.Storage,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(17.dp),
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    disk.mount,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    "${disk.freeGb.oneDecimal()} GB free",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            LinearProgressIndicator(
                progress = { (disk.percent / 100.0).toFloat().coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(7.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = accent,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
            )
            Text(
                "${disk.usedGb.oneDecimal()} of ${disk.totalGb.oneDecimal()} GB · ${disk.fstype}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun NetworkCard(network: Network) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Filled.Wifi,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "Network",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            network.interfaces.forEach { iface ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        iface.name,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        iface.ip,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                RateStat(
                    icon = Icons.Filled.ArrowDownward,
                    label = "Download",
                    kbps = network.rxKbps,
                    modifier = Modifier.weight(1f),
                )
                RateStat(
                    icon = Icons.Filled.ArrowUpward,
                    label = "Upload",
                    kbps = network.txKbps,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun RateStat(icon: ImageVector, label: String, kbps: Double, modifier: Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(6.dp))
        Column {
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "${kbps.oneDecimal()} KB/s",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun ServicesCard(status: StatusResponse, onRestart: (String) -> Unit) {
    val installed = status.services.filter { it.status != "not_found" }
    val missing = status.services.count { it.status == "not_found" }
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            installed.forEachIndexed { index, service ->
                ServiceRow(service) { onRestart(service.name) }
                if (index != installed.lastIndex) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                }
            }
            if (missing > 0) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "$missing watched ${if (missing == 1) "service is" else "services are"} not installed",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun HistoryCard(samples: List<HistorySample>) {
    val battery = samples.mapNotNull { it.batteryPct?.toFloat() }
    val cpu = samples.mapNotNull { it.cpuPct?.toFloat() }
    val temperature = samples.mapNotNull { it.tempC?.toFloat() }
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (samples.size < 2) {
                Text(
                    "Collecting history — check back in a few minutes.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                ChartRow("Battery", battery, "%", MaterialTheme.colorScheme.primary, "No battery samples")
                ChartRow("CPU", cpu, "%", MaterialTheme.colorScheme.primary, "No CPU samples")
                ChartRow("Temperature", temperature, "°C", MaterialTheme.colorScheme.secondary, "No sensor data")
            }
            Text(
                "One sample per minute · last 24 hours",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ChartRow(
    label: String,
    values: List<Float>,
    unit: String,
    color: Color,
    emptyText: String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                values.lastOrNull()?.let { "${it.roundToInt()}$unit" } ?: "—",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
            )
        }
        if (values.size >= 2) {
            Sparkline(
                values = values,
                modifier = Modifier.fillMaxWidth().height(64.dp),
                color = color,
            )
        } else {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    emptyText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ConfirmDialog(
    action: String,
    target: String?,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val title = when (action) {
        "restart_service" -> "Restart service"
        "shutdown" -> "Shut down"
        "reboot" -> "Reboot"
        "sleep" -> "Sleep"
        else -> "Confirm"
    }
    val message = when (action) {
        "shutdown" -> "This will shut down the laptop. Remote access stops until it is powered on again."
        "reboot" -> "This will reboot the laptop. Access returns after it starts up."
        "sleep" -> "This will put the laptop to sleep. It may need a local keypress to wake."
        "restart_service" -> "Restart the ${target ?: "selected"} service?"
        else -> "Run ${action.replace('_', ' ')}?"
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text("Confirm") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun EmptyState(error: String?, onRefresh: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Filled.Laptop,
                contentDescription = null,
                modifier = Modifier.size(30.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
        Spacer(Modifier.height(16.dp))
        Text(
            "No data yet",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            error ?: "Add the laptop's URL and token in Settings, then refresh.",
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(20.dp))
        Button(onClick = onRefresh) {
            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Try again")
        }
    }
}

private fun relativeTime(epochMs: Long): String {
    val seconds = ((System.currentTimeMillis() - epochMs) / 1000).coerceAtLeast(0)
    return when {
        seconds < 60 -> "${seconds}s"
        seconds < 3600 -> "${seconds / 60}m"
        else -> "${seconds / 3600}h"
    }
}

private fun alertLabel(alert: String): String = when (alert) {
    "battery_low" -> "Battery low"
    "battery_critical" -> "Battery critical"
    "temp_high" -> "High temperature"
    "disk_low" -> "Low disk space"
    "service_down" -> "A service is down"
    "port_closed" -> "A port is unreachable"
    "reboot_pending" -> "Reboot pending"
    else -> alert.replace('_', ' ')
}
