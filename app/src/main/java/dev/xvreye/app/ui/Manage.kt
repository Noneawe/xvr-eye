package dev.xvreye.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.xvreye.app.Device
import dev.xvreye.app.connect
import dev.xvreye.app.R
import dev.xvreye.app.t
import dev.xvreye.app.net.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDateTime

private fun gb(mb: Long) = if (mb >= 1_000_000) "%.2f TB".format(mb / 1_048_576.0) else "%.0f GB".format(mb / 1024.0)

private fun StreamFmt.text() = if (!enabled) t(R.string.off_lc) else buildString {
    append(codec); if (resolution.isNotBlank()) append(" · $resolution"); if (fps > 0) append(" · " + t(R.string.fps_unit, fps)); if (kbps > 0) append(" · $kbps kb/s")
    if (audio) append(" · " + t(R.string.with_audio_lc))
}

/** Read-only management tab: device, disks, per-channel recording and encoding, who is logged in, device log. */
@Composable
fun ManageTab(d: Device, modifier: Modifier = Modifier) {
    var data by remember { mutableStateOf<Management?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var logs by remember { mutableStateOf<List<LogEntry>?>(null) }
    var logBusy by remember { mutableStateOf(false) }
    var logError by remember { mutableStateOf<String?>(null) }
    var logRequest by remember { mutableIntStateOf(0) }

    LaunchedEffect(d, reload) {
        error = null
        withContext(Dispatchers.IO) {
            try { data = loadManagement(d.connect()) { d.connect() } }
            catch (e: DvripError) { error = e.userMessage() } catch (e: Exception) { error = t(R.string.no_conn_dev, d.name) }
        }
    }
    LaunchedEffect(logRequest) {
        if (logRequest == 0) return@LaunchedEffect
        logBusy = true; logError = null
        withContext(Dispatchers.IO) {
            try {
                d.connect().use {
                    val now = LocalDateTime.now()
                    logs = it.logs(now.minusDays(7), now).sortedByDescending { e -> e.time }
                }
            } catch (e: DvripError) { logError = e.userMessage() } catch (e: Exception) { logError = t(R.string.no_conn_dev2) }
        }
        logBusy = false
    }

    var editing by remember { mutableStateOf<Int?>(null) }
    editing?.let { ch -> ChannelEditor(d, ch) { changed -> editing = null; if (changed) reload++ } }
    val m = data
    when {
        error != null && m == null -> Column(modifier.fillMaxWidth().padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
            Icon(Icons.Default.ErrorOutline, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.error)
            Spacer(Modifier.height(12.dp)); Text(error!!); Spacer(Modifier.height(12.dp))
            FilledTonalButton({ reload++ }) { Text(t(R.string.retry)) }
        }
        m == null -> Box(modifier.fillMaxWidth(), Alignment.Center) { CircularProgressIndicator() }
        else -> LazyColumn(modifier, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Section(t(R.string.sec_device), Icons.Default.Dns, trailing = { IconButton({ reload++ }) { Icon(Icons.Default.Refresh, t(R.string.refresh_data_cd)) } }) {
                    Row2(t(R.string.row_model), m.model); Row2(t(R.string.row_firmware), m.firmware); Row2(t(R.string.row_build), m.build)
                    Row2(t(R.string.tab_channels), m.channelCount.takeIf { it > 0 }?.toString()); Row2(t(R.string.row_clients), m.clients?.toString())
                    m.deviceTime?.let { t ->
                        val diff = m.clockDiffSec ?: 0
                        Row2(t(R.string.row_clock), t.toString().replace('T', ' ') + if (kotlin.math.abs(diff) >= 5) t(R.string.clock_diff, if (diff > 0) "+" else "", diff) else t(R.string.clock_ok))
                    }
                }
            }
            item {
                Section(t(R.string.sec_disks), Icons.Default.Storage) {
                    if (m.disks.isEmpty()) Text(t(R.string.no_disks), style = MaterialTheme.typography.bodyMedium)
                    m.disks.forEachIndexed { i, dk ->
                        val used = if (dk.totalMb > 0) 1f - dk.remainMb.toFloat() / dk.totalMb else 0f
                        Text(t(R.string.disk_line, i + 1, if (dk.current) t(R.string.disk_current) else "", gb(dk.totalMb), gb(dk.remainMb)), style = MaterialTheme.typography.bodyMedium)
                        LinearProgressIndicator(progress = { used }, Modifier.fillMaxWidth().padding(vertical = 4.dp))
                    }
                    m.overwrite?.let { Row2(t(R.string.when_full), if (it == "OverWrite") t(R.string.overwrite_lc) else if (it == "StopRecord") t(R.string.stop_lc) else it) }
                }
            }
            item { Text(t(R.string.tab_channels), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 4.dp)) }
            items(m.channels, key = { it.index }) { c ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.FiberManualRecord, if (c.recording == true) t(R.string.rec_on_cd) else t(R.string.rec_off_cd), Modifier.size(14.dp),
                                tint = if (c.recording == true) Color(0xFFFF5252) else MaterialTheme.colorScheme.outline)
                            Spacer(Modifier.width(8.dp))
                            Text("${c.index + 1} · ${c.title ?: t(R.string.ch_lc, c.index + 1)}", style = MaterialTheme.typography.titleSmall)
                            Spacer(Modifier.weight(1f))
                            if (c.main != null) TextButton({ editing = c.index }) { Text(t(R.string.edit)) }
                        }
                        if (c.main == null && c.sub == null) Text(if (c.recording == true) t(R.string.no_enc) else t(R.string.no_streams), style = MaterialTheme.typography.bodySmall)
                        c.main?.let { Text(t(R.string.main_fmt, it.text()), style = MaterialTheme.typography.bodySmall) }
                        c.sub?.let { Text(t(R.string.sub_fmt, it.text()) + when (c.subRecorded) { true -> t(R.string.sub_recorded); false -> t(R.string.sub_not_recorded); null -> "" }, style = MaterialTheme.typography.bodySmall) }
                        if (c.recordMode != null || c.schedule != null)
                            Text(t(R.string.rec_fmt, modeText(c.recordMode), c.schedule?.let { " · $it" } ?: ""), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            item {
                Section(t(R.string.sec_logged), Icons.Default.People) {
                    if (m.users.isEmpty()) Text(t(R.string.no_logged), style = MaterialTheme.typography.bodyMedium)
                    m.users.forEach { Text("${it.name} · ${it.kind}", style = MaterialTheme.typography.bodyMedium) }
                }
            }
            item {
                Section(t(R.string.sec_log), Icons.Default.History) {
                    Text(t(R.string.log_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FilledTonalButton({ logRequest++ }, enabled = !logBusy) { Text(if (logBusy) t(R.string.downloading) else t(R.string.get_log)) }
                    logError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    logs?.let { l ->
                        if (l.isEmpty()) Text(t(R.string.no_entries), style = MaterialTheme.typography.bodyMedium)
                        l.take(60).forEach { Text("${it.time}  ${it.user}  ${it.type}", style = MaterialTheme.typography.bodySmall) }
                        if (l.size > 60) Text(t(R.string.older_n, l.size - 60), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if (m.notes.isNotEmpty()) item {
                Section(t(R.string.sec_unread), Icons.Default.Info) { m.notes.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) } }
            }
            item {
                Text(t(R.string.manage_note), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 8.dp))
            }
        }
    }
}

@Composable
private fun Section(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector, trailing: @Composable () -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, tint = MaterialTheme.colorScheme.primary); Spacer(Modifier.width(8.dp))
                Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f)); trailing()
            }
            content()
        }
    }
}

@Composable
private fun Row2(label: String, value: String?) {
    if (value.isNullOrBlank()) return
    Row(Modifier.fillMaxWidth()) {
        Text(label, Modifier.weight(0.4f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, Modifier.weight(0.6f), style = MaterialTheme.typography.bodyMedium)
    }
}
