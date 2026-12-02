package dev.xvreye.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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

private class StreamState(init: JSONObject?, val resolutions: List<String>) {
    val resolution = mutableStateOf(init?.optJSONObject("Video")?.optString("Resolution") ?: "")
    val fps = mutableStateOf(init?.optJSONObject("Video")?.optInt("FPS")?.toString() ?: "")
    val gop = mutableStateOf(init?.optJSONObject("Video")?.optInt("GOP")?.toString() ?: "")
    val bitrate = mutableStateOf(init?.optJSONObject("Video")?.optInt("BitRate")?.toString() ?: "")
    val rc = mutableStateOf(init?.optJSONObject("Video")?.optString("BitRateControl") ?: "")
    val codec = mutableStateOf(init?.optJSONObject("Video")?.optString("Compression") ?: "")
    val audio = mutableStateOf(init?.optBoolean("AudioEnable") ?: false)
}

private fun hexBool(v: String?) = (v?.removePrefix("0x")?.toLongOrNull(16) ?: 0L) != 0L
private fun boolHex(b: Boolean) = if (b) "0x00000001" else "0x00000000"

/**
 * Editor for the settings of one channel that a real test showed the recorder stores (CONFIG_CHANNEL_WRITE.md).
 * Nothing is written until the user confirms; every field is read back afterwards and the result is shown per field, with an undo.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ChannelEditor(d: Device, ch: Int, onClose: (changed: Boolean) -> Unit) {
    var cfg by remember { mutableStateOf<ChannelConfig?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(ch) {
        withContext(Dispatchers.IO) {
            try { d.connect().use { cfg = it.loadChannelConfig(ch) } }
            catch (e: DvripError) { loadError = e.userMessage() } catch (e: Exception) { loadError = t(R.string.no_conn_dev2) }
        }
    }
    var changedAny by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = { onClose(changedAny) }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        val c = cfg
        when {
            loadError != null -> Text(loadError!!, Modifier.padding(24.dp), color = MaterialTheme.colorScheme.error)
            c == null -> Box(Modifier.fillMaxWidth().padding(48.dp), Alignment.Center) { CircularProgressIndicator() }
            else -> EditorBody(d, c, onChanged = { changedAny = true }, onClose = { onClose(changedAny) })
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditorBody(d: Device, c: ChannelConfig, onChanged: () -> Unit, onClose: () -> Unit) {
    val ch = c.ch
    val (mainRes, subRes) = remember(c) { resolutionChoices(c.ability) }
    val enc0 = c.encode?.optJSONObject(0)
    val main = remember(c) { StreamState(enc0?.optJSONObject("MainFormat"), mainRes) }
    val sub = remember(c) { StreamState(enc0?.optJSONObject("ExtraFormat"), subRes) }
    val name = remember(c) { mutableStateOf(c.widget?.optJSONObject("ChannelTitle")?.optString("Name") ?: "") }
    val pre = remember(c) { mutableStateOf(c.record?.optInt("PreRecord")?.toString() ?: "") }
    val subRec = remember(c) { mutableStateOf(c.extRecord?.optJSONObject(ch)?.optString("RecordMode") == "ConfigRecord") }
    val flip = remember(c) { mutableStateOf(hexBool(c.camera?.optString("PictureFlip"))) }
    val mirror = remember(c) { mutableStateOf(hexBool(c.camera?.optString("PictureMirror"))) }
    val motion = remember(c) { mutableStateOf(c.motion?.optBoolean("Enable") ?: false) }
    val level = remember(c) { mutableStateOf(c.motion?.optInt("Level")?.toString() ?: "") }
    val gopMax = gopMax(c.ability); val brMax = maxBitrate(c.ability)

    fun streamChanges(st: StreamState, key: String, label: String): List<Change> {
        val base = listOf<Any>(0, key)
        val orig = enc0?.optJSONObject(key) ?: return emptyList()
        val v = orig.optJSONObject("Video") ?: return emptyList()
        val out = ArrayList<Change>()
        fun add(path: List<Any>, what: String, new: Any, old: Any?) { if (old?.toString() != new.toString()) out += Change(c.encodeName, base + path, "$label: $what", new, old) }
        add(listOf("Video", "Resolution"), t(R.string.ce_w_res), st.resolution.value, v.optString("Resolution"))
        st.fps.value.toIntOrNull()?.let { add(listOf("Video", "FPS"), t(R.string.ce_w_fps), it, v.optInt("FPS")) }
        st.gop.value.toIntOrNull()?.let { add(listOf("Video", "GOP"), "GOP (s)", it, v.optInt("GOP")) }
        st.bitrate.value.toIntOrNull()?.let { add(listOf("Video", "BitRate"), t(R.string.ce_w_bitrate), it, v.optInt("BitRate")) }
        add(listOf("Video", "BitRateControl"), t(R.string.ce_w_bitctl), st.rc.value, v.optString("BitRateControl"))
        add(listOf("Video", "Compression"), t(R.string.ce_w_codec), st.codec.value, v.optString("Compression"))
        if (key == "ExtraFormat") add(listOf("AudioEnable"), t(R.string.ce_w_audio), st.audio.value, orig.optBoolean("AudioEnable"))
        return out
    }
    val changes: List<Change> = buildList {
        addAll(streamChanges(main, "MainFormat", t(R.string.ce_l_main))); addAll(streamChanges(sub, "ExtraFormat", t(R.string.ce_sub)))
        c.widget?.let { w -> val o = w.optJSONObject("ChannelTitle")?.optString("Name"); if (name.value.isNotBlank() && name.value != o) add(Change(c.widgetName, listOf("ChannelTitle", "Name"), t(R.string.ce_name), name.value, o)) }
        c.record?.let { r -> pre.value.toIntOrNull()?.let { if (it != r.optInt("PreRecord")) add(Change(c.recordName, listOf("PreRecord"), t(R.string.ce_pre), it, r.optInt("PreRecord"))) } }
        c.extRecord?.optJSONObject(ch)?.let { e ->
            val cur = e.optString("RecordMode") == "ConfigRecord"
            if (subRec.value != cur) add(Change("ExtRecord", listOf(ch, "RecordMode"), t(R.string.ce_subrec_short), if (subRec.value) "ConfigRecord" else "ClosedRecord", e.optString("RecordMode")))
        }
        c.camera?.let { cam ->
            if (flip.value != hexBool(cam.optString("PictureFlip"))) add(Change(c.cameraName, listOf("PictureFlip"), t(R.string.ce_flip), boolHex(flip.value), cam.optString("PictureFlip")))
            if (mirror.value != hexBool(cam.optString("PictureMirror"))) add(Change(c.cameraName, listOf("PictureMirror"), t(R.string.ce_mirror_short), boolHex(mirror.value), cam.optString("PictureMirror")))
        }
        c.motion?.let { m ->
            if (motion.value != m.optBoolean("Enable")) add(Change(c.motionName, listOf("Enable"), t(R.string.ce_motion_short), motion.value, m.optBoolean("Enable")))
            level.value.toIntOrNull()?.let { if (it != m.optInt("Level")) add(Change(c.motionName, listOf("Level"), t(R.string.ce_sens), it, m.optInt("Level"))) }
        }
    }
    val invalid = listOf(main to t(R.string.ce_n_main), sub to t(R.string.ce_n_sub)).firstNotNullOfOrNull { (s, n) ->
        when {
            s.fps.value.toIntOrNull()?.let { it in 1..30 } == false -> t(R.string.ce_err_fps, n)
            s.gop.value.toIntOrNull()?.let { it in 1..gopMax } == false -> t(R.string.ce_err_gop, n, gopMax)
            s.bitrate.value.toIntOrNull()?.let { it in 32..brMax } == false -> t(R.string.ce_err_br, n, brMax)
            else -> null
        }
    }

    var confirm by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<ChangeResult>?>(null) }
    var pending by remember { mutableStateOf<List<Change>>(emptyList()) }
    var runKey by remember { mutableIntStateOf(0) }

    LaunchedEffect(runKey) {
        if (runKey == 0) return@LaunchedEffect
        busy = true
        val r = withContext(Dispatchers.IO) {
            try { d.connect().use { it.applyChanges(pending) } }
            catch (e: Exception) { pending.map { ChangeResult(it, false, t(R.string.no_conn_dev2)) } }
        }
        results = r; busy = false; if (r.any { it.ok }) onChanged()
    }

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(t(R.string.ce_title, ch + 1), style = MaterialTheme.typography.titleLarge)
        Text(t(R.string.ce_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (c.widget != null) OutlinedTextField(name.value, { name.value = it.take(31) }, label = { Text(t(R.string.ce_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        if (enc0 != null) {
            StreamEditor(t(R.string.ce_main), main, brMax, gopMax, withAudio = false)
            StreamEditor(t(R.string.ce_sub), sub, brMax, gopMax, withAudio = true)
        }
        if (c.record != null) NumField(t(R.string.ce_pre), pre, 0..30)
        if (c.extRecord?.optJSONObject(ch) != null) SwitchRow(t(R.string.ce_subrec), subRec)
        if (c.camera != null) { SwitchRow(t(R.string.ce_flip), flip); SwitchRow(t(R.string.ce_mirror), mirror) }
        if (c.motion != null) { SwitchRow(t(R.string.ce_motion), motion); NumField(t(R.string.ce_sens), level, 0..10) }
        invalid?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button({ pending = changes; confirm = true }, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = changes.isNotEmpty() && invalid == null && !busy) {
            if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Text(if (changes.isEmpty()) t(R.string.no_changes) else t(R.string.save_changes, changes.size))
        }
        TextButton(onClose, Modifier.align(Alignment.End)) { Text(t(R.string.close)) }
    }

    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text(t(R.string.confirm_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                pending.forEach { Text("• ${it.label}: ${it.old ?: "?"} → ${it.value}", style = MaterialTheme.typography.bodyMedium) }
                if (pending.any { it.group.startsWith("NetUse.DigitalEncode") })
                    Text(t(R.string.ce_enc_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton({ confirm = false; runKey++ }) { Text(t(R.string.save)) } }, dismissButton = { TextButton({ confirm = false }) { Text(t(R.string.cancel)) } })

    results?.let { r ->
        AlertDialog(onDismissRequest = { results = null }, title = { Text(if (r.all { it.ok }) t(R.string.result_saved) else t(R.string.result_title)) },
            text = { Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { r.forEach { Text("${if (it.ok) "✓" else "✗"} ${it.change.label}: ${it.detail}", style = MaterialTheme.typography.bodyMedium) }
                if (r.any { it.detail == t(R.string.cfg_saved_restart) }) Text(t(R.string.restart_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } },
            confirmButton = { TextButton({ results = null; onClose() }) { Text(t(R.string.ok)) } },
            dismissButton = if (r.any { it.ok }) {
                { TextButton({ pending = inverse(r.filter { it.ok }.map { it.change }); results = null; runKey++ }) { Text(t(R.string.undo_changes)) } }
            } else null)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StreamEditor(title: String, st: StreamState, brMax: Int, gopMax: Int, withAudio: Boolean) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            val res = (st.resolutions + st.resolution.value).filter { it.isNotBlank() }.distinct()
            if (res.isNotEmpty()) { Text(t(R.string.ce_res), style = MaterialTheme.typography.labelMedium); FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { res.forEach { FilterChip(st.resolution.value == it, { st.resolution.value = it }, label = { Text(it) }) } } }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumField(t(R.string.ce_fps), st.fps, 1..30, Modifier.weight(1f)); NumField("GOP (s)", st.gop, 1..gopMax, Modifier.weight(1f)); NumField("kb/s", st.bitrate, 32..brMax, Modifier.weight(1f))
            }
            Text(t(R.string.ce_bitctl), style = MaterialTheme.typography.labelMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("VBR", "CBR").forEach { FilterChip(st.rc.value == it, { st.rc.value = it }, label = { Text(it) }) } }
            Text(t(R.string.ce_codec), style = MaterialTheme.typography.labelMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("H.265", "H.264").forEach { FilterChip(st.codec.value == it, { st.codec.value = it }, label = { Text(it) }) } }
            if (withAudio) SwitchRow(t(R.string.ce_sub_audio), st.audio)
            else Text(t(R.string.ce_main_audio_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun NumField(label: String, state: MutableState<String>, range: IntRange, modifier: Modifier = Modifier) {
    val v = state.value.toIntOrNull()
    OutlinedTextField(state.value, { state.value = it.filter(Char::isDigit).take(6) }, label = { Text(label) }, singleLine = true, modifier = modifier.fillMaxWidth(),
        isError = v == null || v !in range, supportingText = { Text("${range.first}–${range.last}") })
}

@Composable
private fun SwitchRow(label: String, state: MutableState<Boolean>) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f)); Switch(state.value, { state.value = it })
    }
}
