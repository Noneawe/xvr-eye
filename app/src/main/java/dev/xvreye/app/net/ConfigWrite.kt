package dev.xvreye.app.net

import dev.xvreye.app.R
import dev.xvreye.app.t

import org.json.JSONArray
import org.json.JSONObject

// Per-channel configuration writes. Only fields that docs/protocol/CONFIG_CHANNEL_WRITE.md lists as "persisted" are offered by the UI.
// A write is message 1040 with the WHOLE group object; success is only reported after a read-back shows the new value (Ret 100 alone is not enough:
// the recorder silently drops settings that live inside the camera).

/** One field of one config group. [path] indexes into the group value (object keys as String, list positions as Int). */
data class Change(val group: String, val path: List<Any>, val label: String, val value: Any, val old: Any?)

data class ChangeResult(val change: Change, val ok: Boolean, val detail: String)

/** Everything the channel editor needs, read in one session. Parts the account cannot read are null. */
class ChannelConfig(
    val ch: Int, val encode: JSONArray?, val widget: JSONObject?, val camera: JSONObject?, val record: JSONObject?,
    val extRecord: JSONArray?, val motion: JSONObject?, val ability: JSONObject?,
) {
    val encodeName get() = "NetUse.DigitalEncode.[$ch]"
    val widgetName get() = "AVEnc.VideoWidget.[$ch]"
    val cameraName get() = "Camera.Param.[$ch]"
    val recordName get() = "Record.[$ch]"
    val motionName get() = "Detect.MotionDetect.[$ch]"
}

fun Session.loadChannelConfig(ch: Int): ChannelConfig {
    fun <T> tryGet(name: String): T? = try { @Suppress("UNCHECKED_CAST") (configGet(name) as? T) } catch (e: DvripError) { null }
    return ChannelConfig(
        ch, tryGet("NetUse.DigitalEncode.[$ch]"), tryGet("AVEnc.VideoWidget.[$ch]"), tryGet("Camera.Param.[$ch]"), tryGet("Record.[$ch]"),
        tryGet("ExtRecord"), tryGet("Detect.MotionDetect.[$ch]"), tryGet("NetUse.DigitalAbility.[$ch]"),
    )
}

private fun deepCopy(v: Any): Any = when (v) { is JSONObject -> JSONObject(v.toString()); is JSONArray -> JSONArray(v.toString()); else -> v }

fun getPath(root: Any?, path: List<Any>): Any? {
    var cur = root
    for (p in path) cur = when (p) { is String -> (cur as? JSONObject)?.opt(p); is Int -> (cur as? JSONArray)?.opt(p); else -> null } ?: return null
    return cur
}

private fun setPath(root: Any, path: List<Any>, value: Any) {
    val parent = getPath(root, path.dropLast(1)) ?: error("path ${path.joinToString("/")} not found")
    when (val k = path.last()) { is String -> (parent as JSONObject).put(k, value); is Int -> (parent as JSONArray).put(k, value); else -> error("bad path") }
}

private fun same(a: Any?, b: Any?) = a != null && b != null && a.toString() == b.toString()

/**
 * Apply [changes] (any number of groups), one group per write: read, change fields, write the whole object, wait, read back, compare.
 * Returns one result per change. Does not retry and does not touch fields that are not in [changes].
 */
fun Session.applyChanges(changes: List<Change>): List<ChangeResult> {
    val out = ArrayList<ChangeResult>()
    for ((group, list) in changes.groupBy { it.group }) {
        try {
            val whole = configGet(group)
            if (whole == null) { list.forEach { out += ChangeResult(it, false, t(R.string.cfg_cant_read)) }; continue }
            val obj = deepCopy(whole)
            for (c in list) setPath(obj, c.path, c.value)
            val ret = request1040(group, obj)
            // 150, 602 and 603 mean "stored, takes effect after a restart" (CONFIRMED for 603 on a RTSP port: the value changed, and restoring it also answered 603)
            val restart = ret == 150 || ret == 602 || ret == 603
            if (ret != 100 && !restart) { list.forEach { out += ChangeResult(it, false, t(R.string.cfg_rejected, ret)) }; continue }
            Thread.sleep(if (group.startsWith("NetUse.DigitalEncode")) 4000 else 2000)
            val back = configGet(group)
            for (c in list) {
                val got = getPath(back, c.path)
                out += if (same(got, c.value)) ChangeResult(c, true, if (restart) t(R.string.cfg_saved_restart) else t(R.string.cfg_saved))
                else ChangeResult(c, false, t(R.string.cfg_ignored, got.toString()))
            }
        } catch (e: DvripError) {
            list.forEach { out += ChangeResult(it, false, e.userMessage()) }
        }
    }
    return out
}

private fun Session.request1040(name: String, value: Any): Int {
    send(1040, JSONObject().put("Name", name).put("SessionID", sidStr).put(name, value))
    return recvJson().optInt("Ret", -1)
}

/** The same fields set back to the values they had before (for an "undo" after [applyChanges]). */
fun inverse(changes: List<Change>): List<Change> =
    changes.filter { it.old != null }.map { Change(it.group, it.path, it.label, it.old!!, it.value) }

// ---- capability helpers (docs/protocol/CONFIG_CHANNEL_WRITE.md; bit-to-name mapping INFERRED from the SDK size enum, checked on 720P/1080P/3M/4M and D1/CIF/VGA) ----
private val SIZE_BITS = mapOf(0 to "D1", 1 to "HD1", 3 to "CIF", 5 to "VGA", 11 to "720P", 14 to "1080P", 17 to "3M", 20 to "4M")

private fun hex(s: String?): Long = s?.removePrefix("0x")?.toLongOrNull(16) ?: 0

private fun names(mask: Long) = SIZE_BITS.filter { (bit, _) -> mask shr bit and 1L == 1L }.values.toList()

/** Resolution names the channel offers for the main stream and the sub stream; empty when unknown. */
fun resolutionChoices(ability: JSONObject?): Pair<List<String>, List<String>> {
    val a = ability?.optJSONObject("ability") ?: return emptyList<String>() to emptyList()
    val main = hex(a.optJSONArray("ImageSizePerChannel")?.optString(0))
    val sub = hex(a.optJSONArray("ExImageSizePerChannelEx")?.optJSONArray(0)?.optString(0))
    return names(main) to names(sub)
}

fun gopMax(ability: JSONObject?): Int = ability?.optJSONObject("IFrameRange")?.optInt("main_max", 12)?.takeIf { it > 0 } ?: 12
fun maxBitrate(ability: JSONObject?): Int = ability?.optJSONObject("ability")?.optInt("MaxBitrate", 8192)?.takeIf { it > 0 } ?: 8192
