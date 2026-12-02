@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package dev.xvreye.app.ui

import dev.xvreye.app.t
import dev.xvreye.app.R
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.xvreye.app.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private fun channelsText(n: Int) = t(R.string.ch_count, n)

private fun kindText(a: Address) = when (a.kind) {
    AddrKind.ALWAYS -> t(R.string.kind_always)
    AddrKind.WIFI -> t(R.string.kind_wifi, a.ssid)
    AddrKind.VPN -> t(R.string.kind_vpn)
    AddrKind.MOBILE -> t(R.string.kind_mobile)
}

/** Home page: the saved recorders, the network the phone is on, and which address each recorder would be reached on. */
@Composable
fun DeviceListScreen(devices: List<Device>, onOpen: (Device) -> Unit, onSave: (Device) -> Unit, onDelete: (Device) -> Unit) {
    val ctx = LocalContext.current
    var editing by remember { mutableStateOf<Device?>(null) }
    var adding by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Device?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    var appSettings by remember { mutableStateOf(false) }
    val askLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { Net.refresh(); tick++ }
    val net = Net.state

    Scaffold(
        topBar = { TopAppBar(title = { Text(t(R.string.devices_title)) }, actions = {
            IconButton({ Net.refresh(); tick++ }) { Icon(Icons.Default.Refresh, t(R.string.refresh_net_cd)) }
            IconButton({ appSettings = true }) { Icon(Icons.Default.Settings, t(R.string.app_settings)) }
        }) },
        floatingActionButton = { ExtendedFloatingActionButton(onClick = { adding = true }, icon = { Icon(Icons.Default.Add, null) }, text = { Text(t(R.string.add_device)) }) },
    ) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { NetworkBanner(net, Net.hasLocationPermission(ctx), devices.any { d -> d.addresses.any { it.kind == AddrKind.WIFI } }) { askLocation.launch(android.Manifest.permission.ACCESS_FINE_LOCATION) } }
            if (devices.isEmpty()) item {
                Column(Modifier.fillMaxWidth().padding(vertical = 48.dp, horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.Videocam, null, Modifier.size(64.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(16.dp))
                    Text(t(R.string.no_devices), style = MaterialTheme.typography.titleLarge)
                    Text(t(R.string.no_devices_hint),
                        style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            items(devices, key = { it.id }) { d ->
                var menu by remember { mutableStateOf(false) }
                var reach by remember(d.addresses, net, tick) { mutableStateOf<Reach?>(null) }
                var checked by remember(d.addresses, net, tick) { mutableStateOf(false) }
                LaunchedEffect(d.addresses, net, tick) { reach = withContext(Dispatchers.IO) { d.probe() }; checked = true }
                Card(onClick = { onOpen(d) }, Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Dns, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(d.name, style = MaterialTheme.typography.titleMedium)
                            Text(listOfNotNull(d.channels.takeIf { it > 0 }?.let(::channelsText), t(R.string.addr_count, d.addresses.size)).joinToString(" · "),
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            val r = reach
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                when {
                                    !checked -> CircularProgressIndicator(Modifier.size(12.dp), strokeWidth = 2.dp)
                                    r != null -> Icon(Icons.Default.Circle, t(R.string.available), Modifier.size(12.dp), tint = Color(0xFF4CAF50))
                                    else -> Icon(Icons.Default.Circle, t(R.string.unavailable), Modifier.size(12.dp), tint = MaterialTheme.colorScheme.error)
                                }
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    when {
                                        !checked -> t(R.string.checking)
                                        r != null -> t(R.string.reach_via, r.address.label, r.ms) + if (!r.matched) t(R.string.reach_off_rule) else ""
                                        else -> t(R.string.unreach)
                                    }, style = MaterialTheme.typography.bodySmall,
                                    color = if (checked && r == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Box {
                            IconButton({ menu = true }) { Icon(Icons.Default.MoreVert, t(R.string.more_for, d.name)) }
                            DropdownMenu(menu, { menu = false }) {
                                DropdownMenuItem({ Text(t(R.string.edit)) }, { menu = false; editing = d })
                                DropdownMenuItem({ Text(t(R.string.delete)) }, { menu = false; deleting = d })
                            }
                        }
                    }
                }
            }
        }
    }
    if (appSettings) AppSettingsSheet { appSettings = false }
    if (adding) DeviceEditor(null, { adding = false }) { onSave(it); adding = false }
    editing?.let { e -> DeviceEditor(e, { editing = null }) { onSave(it); editing = null } }
    deleting?.let { d ->
        AlertDialog(onDismissRequest = { deleting = null }, title = { Text(t(R.string.delete_q, d.name)) },
            text = { Text(t(R.string.delete_body)) },
            confirmButton = { TextButton({ onDelete(d); deleting = null }) { Text(t(R.string.delete)) } },
            dismissButton = { TextButton({ deleting = null }) { Text(t(R.string.cancel)) } })
    }
}

@Composable
private fun NetworkBanner(net: NetState, hasLocation: Boolean, needsSsid: Boolean, onAllow: () -> Unit) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val icon = when { net.vpn -> Icons.Default.VpnKey; net.wifi -> Icons.Default.Wifi; net.mobile -> Icons.Default.SignalCellularAlt; else -> Icons.Default.WifiOff }
                Icon(icon, null); Spacer(Modifier.width(10.dp))
                Column {
                    Text(t(R.string.current_net), style = MaterialTheme.typography.labelMedium)
                    Text(
                        buildList {
                            if (net.wifi) add(if (net.ssid != null) t(R.string.kind_wifi, net.ssid) else t(R.string.wifi_hidden))
                            if (net.mobile) add(t(R.string.kind_mobile))
                            if (net.vpn) add(t(R.string.vpn_active))
                            if (isEmpty()) add(t(R.string.no_conn))
                        }.joinToString(" + "), style = MaterialTheme.typography.bodyLarge)
                }
            }
            if (net.wifi && net.ssid == null && needsSsid) {
                Text(if (!hasLocation) t(R.string.loc_need) else t(R.string.loc_off),
                    style = MaterialTheme.typography.bodySmall)
                if (!hasLocation) TextButton(onAllow) { Text(t(R.string.grant_perm)) }
            }
        }
    }
}

private class AddrDraft(label: String, host: String, port: String, kind: AddrKind, ssid: String) {
    var label by mutableStateOf(label); var host by mutableStateOf(host); var port by mutableStateOf(port)
    var kind by mutableStateOf(kind); var ssid by mutableStateOf(ssid)
    fun toAddress() = Address(label.ifBlank { host }, host.trim(), port.toInt(), kind, ssid)
    fun error(): String? = when {
        host.isBlank() -> t(R.string.err_host)
        port.toIntOrNull()?.let { it in 1..65535 } != true -> t(R.string.err_port)
        kind == AddrKind.WIFI && ssid.isBlank() -> t(R.string.err_ssid)
        else -> null
    }
}

/** Add or edit a recorder: name, login and the list of addresses with the network rule of each (order = priority). */
@Composable
private fun DeviceEditor(initial: Device?, onDismiss: () -> Unit, onOk: (Device) -> Unit) {
    val ctx = LocalContext.current
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var user by remember { mutableStateOf(initial?.user ?: "admin") }
    var pass by remember { mutableStateOf(initial?.password ?: "") }
    val addrs = remember { mutableStateListOf<AddrDraft>().also { l -> (initial?.addresses ?: listOf(Address(t(R.string.addr_home), "", 34567))).forEach { l += AddrDraft(it.label, it.host, it.port.toString(), it.kind, it.ssid) } } }
    var wantSsidFor by remember { mutableStateOf<AddrDraft?>(null) }
    val askLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        Net.refresh()
        if (ok) Net.state.ssid?.let { s -> wantSsidFor?.ssid = s }
        wantSsidFor = null
    }
    val errors = addrs.mapIndexedNotNull { i, a -> a.error()?.let { t(R.string.addr_err, i + 1, it) } }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(if (initial == null) t(R.string.new_device) else t(R.string.edit_device), style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(name, { name = it }, label = { Text(t(R.string.name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(user, { user = it }, label = { Text(t(R.string.user)) }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(pass, { pass = it }, label = { Text(t(R.string.password)) }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.weight(1f))
            }
            Text(t(R.string.addresses), style = MaterialTheme.typography.titleMedium)
            Text(t(R.string.addresses_hint),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            addrs.forEachIndexed { i, a ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(t(R.string.addr_n, i + 1), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            IconButton({ addrs.add(i - 1, addrs.removeAt(i)) }, enabled = i > 0) { Icon(Icons.Default.ArrowUpward, t(R.string.addr_up, i + 1)) }
                            IconButton({ addrs.add(i + 1, addrs.removeAt(i)) }, enabled = i < addrs.size - 1) { Icon(Icons.Default.ArrowDownward, t(R.string.addr_down, i + 1)) }
                            IconButton({ addrs.removeAt(i) }, enabled = addrs.size > 1) { Icon(Icons.Default.Delete, t(R.string.addr_del, i + 1)) }
                        }
                        OutlinedTextField(a.label, { a.label = it }, label = { Text(t(R.string.addr_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(a.host, { a.host = it.trim() }, label = { Text(t(R.string.host_label)) }, singleLine = true, modifier = Modifier.weight(2f))
                            OutlinedTextField(a.port, { a.port = it.filter(Char::isDigit).take(5) }, label = { Text(t(R.string.port)) }, singleLine = true, modifier = Modifier.weight(1f))
                        }
                        Text(t(R.string.use_when), style = MaterialTheme.typography.labelMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(AddrKind.ALWAYS to t(R.string.chip_always), AddrKind.WIFI to t(R.string.chip_wifi), AddrKind.VPN to t(R.string.vpn_active), AddrKind.MOBILE to t(R.string.chip_mobile))
                                .forEach { (k, t) -> FilterChip(a.kind == k, { a.kind = k }, label = { Text(t) }) }
                        }
                        if (a.kind == AddrKind.WIFI) {
                            OutlinedTextField(a.ssid, { a.ssid = it }, label = { Text(t(R.string.ssid_label)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            TextButton({
                                val cur = Net.state.ssid
                                if (cur != null) a.ssid = cur
                                else if (!Net.hasLocationPermission(ctx)) { wantSsidFor = a; askLocation.launch(android.Manifest.permission.ACCESS_FINE_LOCATION) }
                            }) { Icon(Icons.Default.Wifi, null); Spacer(Modifier.width(6.dp)); Text(t(R.string.use_current)) }
                            if (Net.state.ssid == null) Text(t(R.string.ssid_unavail), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(t(R.string.rule_fmt, kindText(a.toAddressSafe()), if (a.toAddressSafe().matches(Net.state)) t(R.string.matches_now) else ""), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            OutlinedButton({ addrs += AddrDraft(t(R.string.addr_n, addrs.size + 1), "", "34567", AddrKind.ALWAYS, "") }, Modifier.fillMaxWidth()) { Icon(Icons.Default.Add, null); Spacer(Modifier.width(6.dp)); Text(t(R.string.add_addr)) }
            errors.firstOrNull()?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Button({
                val list = addrs.map { it.toAddress() }
                onOk((initial ?: Device(name = "", addresses = list)).copy(name = name.ifBlank { list.first().host }, addresses = list, user = user, password = pass))
            }, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = errors.isEmpty()) { Text(t(R.string.save)) }
            TextButton(onDismiss, Modifier.align(Alignment.End)) { Text(t(R.string.cancel)) }
        }
    }
}

private fun AddrDraft.toAddressSafe() = Address(label, host, port.toIntOrNull() ?: 34567, kind, ssid)

/** App-wide settings (not per recorder). */
@Composable
private fun AppSettingsSheet(onClose: () -> Unit) {
    val ctx = LocalContext.current
    var sd by remember { mutableStateOf(Prefs.defaultSd(ctx)) }
    var audio by remember { mutableStateOf(Prefs.recordAudio(ctx)) }
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(t(R.string.app_settings), style = MaterialTheme.typography.titleLarge)
            Text(t(R.string.default_stream), style = MaterialTheme.typography.titleMedium)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf("SD" to true, "HD" to false).forEachIndexed { i, (label, isSd) ->
                    SegmentedButton(sd == isSd, { sd = isSd; Prefs.setDefaultSd(ctx, isSd) }, SegmentedButtonDefaults.itemShape(i, 2)) { Text(label) }
                }
            }
            Text(if (sd) t(R.string.sd_hint_sd) else t(R.string.sd_hint_hd),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(t(R.string.grid_sd), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(t(R.string.rec_audio), Modifier.weight(1f)); Switch(audio, { audio = it; Prefs.setRecordAudio(ctx, it) })
            }
            val act = ctx as? dev.xvreye.app.MainActivity
            var lock by remember { mutableStateOf(Prefs.appLock(ctx)) }
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(t(R.string.app_lock))
                    Text(t(R.string.app_lock_hint),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(lock, { want ->
                    if (act == null) return@Switch
                    if (want && !act.lockAvailable()) { android.widget.Toast.makeText(ctx, t(R.string.need_screen_lock), android.widget.Toast.LENGTH_LONG).show(); return@Switch }
                    // changing the lock needs the phone's authentication too
                    act.authenticate(if (want) t(R.string.lock_enable) else t(R.string.lock_disable)) { ok ->
                        if (ok) { lock = want; Prefs.setAppLock(ctx, want) }
                    }
                })
            }
            Text(t(R.string.theme), style = MaterialTheme.typography.titleMedium)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf("SYSTEM" to t(R.string.theme_system), "LIGHT" to t(R.string.theme_light), "DARK" to t(R.string.theme_dark)).forEachIndexed { i, (v, label) ->
                    SegmentedButton(dev.xvreye.app.ThemeState.mode == v, { dev.xvreye.app.ThemeState.mode = v; Prefs.setTheme(ctx, v) }, SegmentedButtonDefaults.itemShape(i, 3)) { Text(label) }
                }
            }
            Text(t(R.string.language), style = MaterialTheme.typography.titleMedium)
            val cur = Prefs.lang(ctx)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (listOf(Lang("", "🌐", t(R.string.theme_system))) + Langs.all).forEach { l ->
                    FilterChip(cur == l.tag, { if (cur != l.tag) { Prefs.setLang(ctx, l.tag); (ctx as? android.app.Activity)?.recreate() } }, label = { Text(l.flag + "  " + l.name) })
                }
            }
            TextButton(onClose, Modifier.align(Alignment.End)) { Text(t(R.string.close)) }
        }
    }
}
