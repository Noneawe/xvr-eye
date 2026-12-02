@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package dev.xvreye.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import dev.xvreye.app.Device
import dev.xvreye.app.R
import dev.xvreye.app.t
import dev.xvreye.app.connect
import dev.xvreye.app.net.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

// ---------------------------------------------------------------- what the tab offers
private class GroupSpec(val name: String, val title: String, val hint: String? = null, val advanced: Boolean = false)
private class Category(val title: String, val icon: androidx.compose.ui.graphics.vector.ImageVector, val note: String?, val groups: List<GroupSpec>)

// Groups that hold passwords of other systems or password-recovery answers (General.PwdSafety, General.AutoLogin, NetWork.RemoteDevice*, MobileWatch,
// XMHeartBeat) are deliberately not offered.
private val CATEGORIES get() = listOf(
    Category(t(R.string.cat_system), Icons.Default.Schedule, null, listOf(
        GroupSpec("General.General", t(R.string.g_general), t(R.string.g_general_h)),
        GroupSpec("General.Location", t(R.string.g_location), t(R.string.g_location_h)),
        GroupSpec("System.TimeZone", t(R.string.g_tz)),
        GroupSpec("General.AutoMaintain", t(R.string.g_maintain), t(R.string.g_maintain_h)),
        GroupSpec("Storage.StoragePosition", t(R.string.g_storage)),
    )),
    Category(t(R.string.cat_net), Icons.Default.Cloud, null, listOf(
        GroupSpec("NetWork.NetNTP", t(R.string.g_ntp)),
        GroupSpec("NetWork.NetDDNS", "DDNS", t(R.string.g_ddns_h)),
        GroupSpec("NetWork.NetEmail", t(R.string.g_email), t(R.string.g_email_h)),
        GroupSpec("NetWork.NetFTP", "FTP", t(R.string.g_ftp_h)),
        GroupSpec("NetWork.RTSP", "RTSP"),
        GroupSpec("NetWork.Upnp", "UPnP"),
        GroupSpec("NetWork.OnvifPwdCheckout", t(R.string.g_onvif)),
        GroupSpec("NetWork.NetIPFilter", t(R.string.g_ipfilter), t(R.string.g_ipfilter_h), advanced = true),
    )),
    Category(t(R.string.cat_ports), Icons.Default.Lan, t(R.string.cat_ports_note), listOf(
        GroupSpec("NetWork.NetCommon", t(R.string.g_netcommon), advanced = true),
        GroupSpec("NetWork.NetDNS", t(R.string.g_dns), advanced = true),
        GroupSpec("NetWork.NetDHCP", "DHCP", t(R.string.g_dhcp_h), advanced = true),
    )),
    Category(t(R.string.cat_events), Icons.Default.NotificationsActive, null, listOf(
        GroupSpec("Storage.StorageFailure", t(R.string.g_diskfail)),
        GroupSpec("Storage.StorageLowSpace", t(R.string.g_lowspace)),
        GroupSpec("Storage.StorageNotExist", t(R.string.g_nodisk)),
        GroupSpec("Alarm.NetAbort", t(R.string.g_netabort)),
        GroupSpec("Alarm.NetIPConflict", t(R.string.g_ipconflict)),
    )),
)

@Composable
fun SettingsTab(d: Device, modifier: Modifier = Modifier, onOwnPasswordChanged: (String) -> Unit = {}) {
    var open by remember { mutableStateOf<GroupSpec?>(null) }
    var accounts by remember { mutableStateOf(false) }
    open?.let { GroupEditor(d, it) { open = null } }
    if (accounts) AccountsSheet(d, onOwnPasswordChanged) { accounts = false }
    LazyColumn(modifier, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Card(Modifier.fillMaxWidth().clickable { accounts = true }) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.People, null, tint = MaterialTheme.colorScheme.primary); Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) { Text(t(R.string.accounts_title), style = MaterialTheme.typography.titleMedium); Text(t(R.string.accounts_sub), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
                }
            }
        }
        CATEGORIES.forEach { cat ->
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(vertical = 8.dp)) {
                        Row(Modifier.padding(16.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(cat.icon, null, tint = MaterialTheme.colorScheme.primary); Spacer(Modifier.width(12.dp))
                            Text(cat.title, style = MaterialTheme.typography.titleMedium)
                        }
                        cat.note?.let { Text(it, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                        cat.groups.forEach { g ->
                            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { open = g }.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(g.title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
                            }
                        }
                    }
                }
            }
        }
        item {
            Text(t(R.string.settings_footer),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ---------------------------------------------------------------- generic group editor
private sealed interface Kind {
    data object Bool : Kind
    data object Number : Kind
    data object Text : Kind
    data object Secret : Kind
    data class Choice(val options: List<String>) : Kind
    data object ReadOnly : Kind
    data object Ip : Kind    // IPv4 stored as little-endian hex ("0x0100060A" = 10.6.0.1)
}

private class Field(val path: List<Any>, val label: String, val kind: Kind, val original: Any?, val intType: Boolean)

private val LABELS: Map<String, String> get() = mapOf(
    "Enable" to t(R.string.lbl_Enable),
    "Address" to t(R.string.lbl_Address),
    "Port" to t(R.string.lbl_Port),
    "UserName" to t(R.string.lbl_UserName),
    "Password" to t(R.string.lbl_Password),
    "Name" to t(R.string.lbl_Name),
    "Anonymity" to t(R.string.lbl_Anonymity),
    "Server" to t(R.string.lbl_Server),
    "UpdatePeriod" to t(R.string.lbl_UpdatePeriod),
    "TimeZone" to t(R.string.lbl_TimeZone),
    "MachineName" to t(R.string.lbl_MachineName),
    "OverWrite" to t(R.string.lbl_OverWrite),
    "AutoLogout" to t(R.string.lbl_AutoLogout),
    "ScreenAutoShutdown" to t(R.string.lbl_ScreenAutoShutdown),
    "ScreenSaveTime" to t(R.string.lbl_ScreenSaveTime),
    "FontSize" to t(R.string.lbl_FontSize),
    "VideoOutPut" to t(R.string.lbl_VideoOutPut),
    "DateFormat" to t(R.string.lbl_DateFormat),
    "TimeFormat" to t(R.string.lbl_TimeFormat),
    "DateSeparator" to t(R.string.lbl_DateSeparator),
    "Language" to t(R.string.lbl_Language),
    "VideoFormat" to t(R.string.lbl_VideoFormat),
    "DSTRule" to t(R.string.lbl_DSTRule),
    "DSTStart" to t(R.string.lbl_DSTStart),
    "DSTEnd" to t(R.string.lbl_DSTEnd),
    "Year" to t(R.string.lbl_Year),
    "Month" to t(R.string.lbl_Month),
    "Day" to t(R.string.lbl_Day),
    "Hour" to t(R.string.lbl_Hour),
    "Minute" to t(R.string.lbl_Minute),
    "Week" to t(R.string.lbl_Week),
    "WorkDay" to t(R.string.lbl_WorkDay),
    "timeMin" to t(R.string.lbl_timeMin),
    "FirstUserTimeZone" to t(R.string.lbl_FirstUserTimeZone),
    "AutoDeleteFilesDays" to t(R.string.lbl_AutoDeleteFilesDays),
    "AutoRebootDay" to t(R.string.lbl_AutoRebootDay),
    "AutoRebootHour" to t(R.string.lbl_AutoRebootHour),
    "HTTPPort" to t(R.string.lbl_HTTPPort),
    "HttpPort" to t(R.string.lbl_HttpPort),
    "SSLPort" to t(R.string.lbl_SSLPort),
    "TCPPort" to t(R.string.lbl_TCPPort),
    "UDPPort" to t(R.string.lbl_UDPPort),
    "MediaPort" to t(R.string.lbl_MediaPort),
    "MobilePort" to t(R.string.lbl_MobilePort),
    "TCPMaxConn" to t(R.string.lbl_TCPMaxConn),
    "MaxBps" to t(R.string.lbl_MaxBps),
    "MonMode" to t(R.string.lbl_MonMode),
    "TransferPlan" to t(R.string.lbl_TransferPlan),
    "UseHSDownLoad" to t(R.string.lbl_UseHSDownLoad),
    "GateWay" to t(R.string.lbl_GateWay),
    "Submask" to t(R.string.lbl_Submask),
    "HostIP" to t(R.string.lbl_HostIP),
    "HostName" to t(R.string.lbl_HostName),
    "Interface" to t(R.string.lbl_Interface),
    "Title" to t(R.string.lbl_Title),
    "SendAddr" to t(R.string.lbl_SendAddr),
    "UseSSL" to t(R.string.lbl_UseSSL),
    "MailServer" to t(R.string.lbl_MailServer),
    "Recievers" to t(R.string.lbl_Recievers),
    "Directory" to t(R.string.lbl_Directory),
    "MaxFileLen" to t(R.string.lbl_MaxFileLen),
    "IsServer" to t(R.string.lbl_IsServer),
    "IsClient" to t(R.string.lbl_IsClient),
    "Client" to t(R.string.lbl_Client),
    "SpareAddress" to t(R.string.lbl_SpareAddress),
    "Banned" to t(R.string.lbl_Banned),
    "Trusted" to t(R.string.lbl_Trusted),
    "State" to t(R.string.lbl_State),
    "Online" to t(R.string.lbl_Online),
    "SATA" to t(R.string.lbl_SATA),
    "SD" to t(R.string.lbl_SD),
    "USB" to t(R.string.lbl_USB),
    "DVD" to t(R.string.lbl_DVD),
    "EventHandler" to t(R.string.lbl_EventHandler),
    "AlarmOutEnable" to t(R.string.lbl_AlarmOutEnable),
    "BeepEnable" to t(R.string.lbl_BeepEnable),
    "LogEnable" to t(R.string.lbl_LogEnable),
    "MailEnable" to t(R.string.lbl_MailEnable),
    "FTPEnable" to t(R.string.lbl_FTPEnable),
    "MessageEnable" to t(R.string.lbl_MessageEnable),
    "MsgtoNetEnable" to t(R.string.lbl_MsgtoNetEnable),
    "RecordEnable" to t(R.string.lbl_RecordEnable),
    "SnapEnable" to t(R.string.lbl_SnapEnable),
    "EventLatch" to t(R.string.lbl_EventLatch),
    "AlarmOutLatch" to t(R.string.lbl_AlarmOutLatch),
    "CheckDiskInterval" to t(R.string.lbl_CheckDiskInterval),
    "EnableType" to t(R.string.lbl_EnableType),
    "HddNum" to t(R.string.lbl_HddNum),
    "RebootNum" to t(R.string.lbl_RebootNum),
    "LocalNo" to t(R.string.lbl_LocalNo),
    "BandWidthTips" to t(R.string.lbl_BandWidthTips),
    "IranCalendarEnable" to t(R.string.lbl_IranCalendarEnable),
    "DDNSKey" to t(R.string.lbl_DDNSKey),
)
private val CHOICES = mapOf(
    "OverWrite" to listOf("OverWrite", "StopRecord"), "TimeFormat" to listOf("24", "12"), "DateFormat" to listOf("YYMMDD", "MMDDYY", "DDMMYY"),
    "DSTRule" to listOf("On", "Off"), "VideoFormat" to listOf("PAL", "NTSC"),
)
private val HIDDEN = setOf("MAC", "SerialNo", "DevID", "DevKey", "CommunicateKey")
private val READONLY_KEYS = setOf("State", "Online", "RebootNum", "HddNum", "HostIP", "GateWay", "Submask", "BondMode", "EthernetAbility", "Interface", "LocalNo")

private fun hexFromIp(s: String): String? {
    val p = s.split(".")
    if (p.size != 4) return null
    val o = p.map { it.toIntOrNull()?.takeIf { v -> v in 0..255 } ?: return null }
    return "0x%08X".format(o[0] or (o[1] shl 8) or (o[2] shl 16) or (o[3] shl 24))
}

private fun ipFromHex(s: String): String? {
    val v = s.removePrefix("0x").toLongOrNull(16) ?: return null
    return "${v and 255}.${v shr 8 and 255}.${v shr 16 and 255}.${v shr 24 and 255}"
}

private fun flatten(v: Any?, path: List<Any>, out: MutableList<Field>) {
    val key = path.lastOrNull { it is String } as? String ?: ""
    fun label() = path.filterIsInstance<String>().filter { it != "EventHandler" || path.size == 1 }.joinToString(" › ") { LABELS[it] ?: it }
    when (v) {
        is JSONObject -> v.keys().asSequence().sorted().forEach { k -> if (k !in HIDDEN) flatten(v.opt(k), path + k, out) }
        is JSONArray -> if (v.length() > 0 && v.opt(0) is JSONObject) flatten(v.opt(0), path + 0, out)   // lists of objects: the first entry only
        is Boolean -> out += Field(path, label(), if (key in READONLY_KEYS) Kind.ReadOnly else Kind.Bool, v, false)
        is Int, is Long -> out += Field(path, label(), if (key in READONLY_KEYS) Kind.ReadOnly else Kind.Number, v, true)
        is String -> out += when {
            key in READONLY_KEYS -> Field(path, label(), Kind.ReadOnly, ipFromHex(v) ?: v, false)
            key == "Address" && Regex("0x[0-9A-Fa-f]{8}").matches(v) -> Field(path, label(), Kind.Ip, v, false)
            key.contains("password", true) || key == "DDNSKey" -> Field(path, label(), Kind.Secret, v, false)
            key in CHOICES && v in CHOICES.getValue(key) -> Field(path, label(), Kind.Choice(CHOICES.getValue(key)), v, false)
            else -> Field(path, label(), Kind.Text, v, false)
        }
        else -> {}
    }
}

@Composable
private fun GroupEditor(d: Device, spec: GroupSpec, onClose: () -> Unit) {
    var value by remember { mutableStateOf<Any?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(spec.name) {
        withContext(Dispatchers.IO) {
            try { d.connect().use { value = it.configGet(spec.name) ?: run { error = t(R.string.err_group); null } } }
            catch (e: DvripError) { error = e.userMessage() } catch (e: Exception) { error = t(R.string.no_conn_dev, d.name) }
        }
    }
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        val v = value
        when {
            error != null -> Text(error!!, Modifier.padding(24.dp), color = MaterialTheme.colorScheme.error)
            v == null -> Box(Modifier.fillMaxWidth().padding(48.dp), Alignment.Center) { CircularProgressIndicator() }
            else -> GroupEditorBody(d, spec, v, onClose)
        }
    }
}

@Composable
private fun GroupEditorBody(d: Device, spec: GroupSpec, value: Any, onClose: () -> Unit) {
    val fields = remember(value) { ArrayList<Field>().also { flatten(value, emptyList(), it) } }
    val states = remember(value) { fields.associate { f -> f.path to mutableStateOf(when (f.kind) { Kind.Secret -> ""; Kind.Ip -> ipFromHex(f.original as String) ?: ""; else -> f.original?.toString() ?: "" }) } }
    var confirm by remember { mutableStateOf(false) }
    var ack by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<List<Change>>(emptyList()) }
    var results by remember { mutableStateOf<List<ChangeResult>?>(null) }
    var runKey by remember { mutableIntStateOf(0) }

    fun typed(f: Field, s: String): Any? = when (f.kind) {
        Kind.Bool -> s.toBoolean()
        Kind.Number -> s.toLongOrNull()?.let { if (f.original is Int && it in Int.MIN_VALUE..Int.MAX_VALUE) it.toInt() else it }
        Kind.Ip -> hexFromIp(s)
        else -> s
    }
    val invalid = fields.firstOrNull { it.kind == Kind.Number && states.getValue(it.path).value.toLongOrNull() == null }?.let { t(R.string.err_number, it.label) }
        ?: fields.firstOrNull { it.kind == Kind.Ip && hexFromIp(states.getValue(it.path).value) == null }?.let { t(R.string.err_ipv4, it.label) }
    val changes = fields.mapNotNull { f ->
        if (f.kind == Kind.ReadOnly) return@mapNotNull null
        val cur = states.getValue(f.path).value
        when {
            f.kind == Kind.Secret -> if (cur.isNotEmpty()) Change(spec.name, f.path, f.label, cur, f.original) else null   // old value kept so "Cofnij" can restore it
            f.kind == Kind.Ip -> typed(f, cur)?.takeIf { it != f.original }?.let { Change(spec.name, f.path, f.label, it, f.original) }
            cur != (f.original?.toString() ?: "") -> typed(f, cur)?.let { Change(spec.name, f.path, f.label, it, f.original) }
            else -> null
        }
    }

    LaunchedEffect(runKey) {
        if (runKey == 0) return@LaunchedEffect
        busy = true
        val r = withContext(Dispatchers.IO) {
            try { d.connect().use { it.applyChanges(pending) } } catch (e: Exception) { pending.map { ChangeResult(it, false, t(R.string.no_conn_dev2)) } }
        }
        results = r; busy = false
    }

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(spec.title, style = MaterialTheme.typography.titleLarge)
        spec.hint?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        if (spec.advanced) Text(t(R.string.adv_warn), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        if (fields.isEmpty()) Text(t(R.string.no_fields))
        fields.forEach { f -> FieldRow(f, states.getValue(f.path)) }
        invalid?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button({ pending = changes; ack = false; confirm = true }, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = changes.isNotEmpty() && invalid == null && !busy) {
            if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Text(if (changes.isEmpty()) t(R.string.no_changes) else t(R.string.save_changes, changes.size))
        }
        TextButton(onClose, Modifier.align(Alignment.End)) { Text(t(R.string.close)) }
    }

    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text(t(R.string.confirm_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                pending.forEach { c -> val secret = fields.firstOrNull { f -> f.path == c.path }?.kind == Kind.Secret
                    val isIp = fields.firstOrNull { f -> f.path == c.path }?.kind == Kind.Ip
                    fun sh(v: Any?) = if (secret) "••••" else if (isIp) ipFromHex(v.toString()) ?: v.toString() else (v ?: "?").toString()
                    Text("• ${c.label}: ${sh(c.old)} → ${sh(c.value)}") }
                if (spec.advanced) Row(Modifier.fillMaxWidth().clickable { ack = !ack }, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(ack, { ack = it }); Text(t(R.string.adv_ack), style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = { TextButton({ confirm = false; runKey++ }, enabled = !spec.advanced || ack) { Text(t(R.string.save)) } }, dismissButton = { TextButton({ confirm = false }) { Text(t(R.string.cancel)) } })

    results?.let { r ->
        AlertDialog(onDismissRequest = { results = null }, title = { Text(if (r.all { it.ok }) t(R.string.result_saved) else t(R.string.result_title)) },
            text = { Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { r.forEach { Text("${if (it.ok) "✓" else "✗"} ${it.change.label}: ${it.detail}") }
                if (r.any { it.detail == t(R.string.cfg_saved_restart) }) Text(t(R.string.restart_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } },
            confirmButton = { TextButton({ results = null; onClose() }) { Text(t(R.string.ok)) } },
            dismissButton = if (r.any { it.ok && it.change.old != null }) {
                { TextButton({ pending = inverse(r.filter { it.ok }.map { it.change }); results = null; runKey++ }) { Text(t(R.string.undo_changes)) } }
            } else null)
    }
}

@Composable
private fun FieldRow(f: Field, state: MutableState<String>) {
    when (val k = f.kind) {
        Kind.Bool -> Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(f.label, Modifier.weight(1f)); Switch(state.value.toBoolean(), { state.value = it.toString() })
        }
        Kind.Number -> OutlinedTextField(state.value, { s -> state.value = s.filterIndexed { i, c -> c.isDigit() || (i == 0 && c == '-') }.take(11) }, label = { Text(f.label) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            isError = state.value.toLongOrNull() == null)
        Kind.Text -> OutlinedTextField(state.value, { state.value = it }, label = { Text(f.label) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Kind.Ip -> OutlinedTextField(state.value, { state.value = it.filter { c -> c.isDigit() || c == '.' }.take(15) }, label = { Text(f.label) }, singleLine = true, modifier = Modifier.fillMaxWidth(), isError = hexFromIp(state.value) == null, supportingText = { Text(t(R.string.ipv4_support)) })
        Kind.Secret -> OutlinedTextField(state.value, { state.value = it }, label = { Text(f.label) }, singleLine = true, visualTransformation = PasswordVisualTransformation(),
            placeholder = { Text(if ((f.original as? String).isNullOrEmpty()) t(R.string.ph_empty) else t(R.string.ph_set)) }, modifier = Modifier.fillMaxWidth())
        is Kind.Choice -> Column { Text(f.label, style = MaterialTheme.typography.labelMedium); FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { k.options.forEach { o -> FilterChip(state.value == o, { state.value = o }, label = { Text(o) }) } } }
        Kind.ReadOnly -> Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(f.label, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant); Text(f.original?.toString() ?: "", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
