package dev.xvreye.app.net

import dev.xvreye.app.R
import dev.xvreye.app.t

import org.json.JSONArray
import org.json.JSONObject
import java.time.Duration
import java.time.LocalDateTime

// Read-only management data. Message ids and shapes: docs/protocol/COMMAND_CATALOG.md, VMS_CONFIG_NAMES.md, CAMERA_MODES.md (all CONFIRMED on real recorders).
// Nothing here writes to the recorder. Serial numbers, MAC and client addresses are deliberately not read into the model.

data class StreamFmt(val enabled: Boolean, val codec: String, val resolution: String, val fps: Int, val kbps: Int, val audio: Boolean)
data class ChannelInfo(
    val index: Int, val title: String?, val recording: Boolean?, val main: StreamFmt?, val sub: StreamFmt?,
    val subRecorded: Boolean?, val recordMode: String?, val schedule: String?,
)
data class Disk(val totalMb: Long, val remainMb: Long, val current: Boolean)
data class OnlineUser(val name: String, val kind: String)
data class LogEntry(val time: String, val user: String, val type: String, val data: String)

data class Management(
    val model: String?, val firmware: String?, val build: String?, val channelCount: Int, val clients: Int?,
    val deviceTime: LocalDateTime?, val clockDiffSec: Long?, val disks: List<Disk>, val overwrite: String?,
    val channels: List<ChannelInfo>, val users: List<OnlineUser>, val notes: List<String>,
)

/** One request, reply as JSON; throws [DvripError] unless Ret is 100. */
fun Session.request(msg: Int, name: String, extra: JSONObject? = null): JSONObject {
    val body = JSONObject().put("Name", name).put("SessionID", sidStr)
    extra?.keys()?.forEach { body.put(it, extra.get(it)) }
    send(msg, body)
    val r = recvJsonTimed(name)
    val ret = r.optInt("Ret", -1)
    if (ret != 100) throw DvripError(ret, name)
    return r
}

/** Config group read (message 1042). Per-channel groups need the suffix `.[channel]`. */
fun Session.configGet(name: String): Any? = request(1042, name).opt(name)

private fun fmt(o: JSONObject?): StreamFmt? {
    o ?: return null
    val v = o.optJSONObject("Video") ?: return null
    return StreamFmt(o.optBoolean("VideoEnable", true), v.optString("Compression"), v.optString("Resolution"), v.optInt("FPS"), v.optInt("BitRate"), o.optBoolean("AudioEnable", false))
}

/** "1 00:00:00-24:00:00" sections of one day -> enabled ranges. */
private fun daySections(day: JSONArray?): List<String> {
    day ?: return emptyList()
    return (0 until day.length()).mapNotNull { i ->
        val s = day.optString(i)
        if (s.startsWith("1 ") && s.length > 2) s.substring(2).split("-").let { p -> if (p.size == 2) "${p[0].take(5)}–${p[1].take(5)}" else null } else null
    }
}

/** Short Polish summary of the weekly record schedule (config Record.[ch], key TimeSection: 7 days x 6 sections). */
internal fun scheduleSummary(ts: JSONArray?): String? {
    ts ?: return null
    val days = (0 until ts.length()).map { daySections(ts.optJSONArray(it)) }
    if (days.isEmpty()) return null
    if (days.all { it.isEmpty() }) return "bez nagrywania"
    fun show(l: List<String>) = if (l == listOf("00:00–24:00")) t(R.string.sched_all_day) else l.joinToString(", ")
    return if (days.all { it == days[0] }) t(R.string.sched_daily, show(days[0])) else t(R.string.sched_varies)
}

fun modeText(m: String?) = when (m) { "ConfigRecord" -> dev.xvreye.app.t(dev.xvreye.app.R.string.mode_sched); "ManualRecord" -> dev.xvreye.app.t(dev.xvreye.app.R.string.mode_manual); "ClosedRecord" -> dev.xvreye.app.t(dev.xvreye.app.R.string.mode_off); null -> "?"; else -> m }

/**
 * Read everything the Stan tab shows. A request the recorder ignores (older firmware: the online-user list) ends that part only; the session is then
 * closed by the timeout, so the next part opens a fresh one through [reconnect]. The last session is closed here.
 */
fun loadManagement(first: Session, reconnect: () -> Session): Management {
    var cur = first
    fun sess(): Session { if (cur.closed) cur = reconnect(); return cur }
    try { return loadManagementWith(::sess) } finally { cur.close() }
}

private fun loadManagementWith(sess: () -> Session): Management {
    val notes = ArrayList<String>()
    fun <T> part(what: String, block: () -> T): T? = try { block() } catch (e: DvripError) {
        notes += if (e.ret == 107) t(R.string.note_no_rights, what) else "$what: ${e.message}"; null
    } catch (e: ResponseTimeout) { notes += t(R.string.note_no_reply, what); null
    } catch (e: java.io.IOException) { throw e } catch (e: Exception) { notes += "$what: ${e.message}"; null }

    val info = part(t(R.string.part_info)) { sess().request(1020, "SystemInfo").optJSONObject("SystemInfo") }
    val devInfo = part(t(R.string.part_disks)) { sess().request(2088, "DeviceInformation").optJSONObject("DeviceInformation") }
    val titles = part(t(R.string.part_titles)) { sess().request(1048, "ChannelTitle").optJSONArray("ChannelTitle") }
    val time = part(t(R.string.part_clock)) {
        val t0 = LocalDateTime.now()
        val dev = LocalDateTime.parse(sess().request(1452, "OPTimeQuery").getString("OPTimeQuery"), TS_FMT)
        dev to Duration.between(t0, dev).seconds
    }
    val general = part(t(R.string.part_general)) { sess().configGet("General.General") as? JSONObject }
    val extRec = part(t(R.string.part_extrec)) { sess().configGet("ExtRecord") as? JSONArray }

    val n = info?.optInt("DigChannel", 0)?.takeIf { it > 0 } ?: info?.optInt("VideoInChannel", 0) ?: titles?.length() ?: 0
    val rec = devInfo?.optJSONArray("RecordState")
    var encFail = 0; var recFail = 0
    val channels = (0 until n).map { ch ->
        val enc = try { (sess().configGet("NetUse.DigitalEncode.[$ch]") as? JSONArray)?.optJSONObject(0) } catch (e: DvripError) { encFail++; null } catch (e: ResponseTimeout) { encFail++; null }
        val rc = try { sess().configGet("Record.[$ch]") as? JSONObject } catch (e: DvripError) { recFail++; null } catch (e: ResponseTimeout) { recFail++; null }
        ChannelInfo(
            ch, titles?.optString(ch)?.takeIf { it.isNotBlank() }, rec?.optBoolean(ch),
            fmt(enc?.optJSONObject("MainFormat")), fmt(enc?.optJSONObject("ExtraFormat")),
            extRec?.optJSONObject(ch)?.optString("RecordMode")?.let { it == "ConfigRecord" },
            rc?.optString("RecordMode"), scheduleSummary(rc?.optJSONArray("TimeSection")),
        )
    }
    if (encFail > 0) notes += t(R.string.note_enc, encFail, n)
    if (recFail > 0) notes += t(R.string.note_sched, recFail, n)
    val users = part(t(R.string.part_users)) { sess().request(2280, "OPOnlineUsrList").optJSONObject("OPOnlineUsrList")?.optJSONArray("usrList") }
    val disks = devInfo?.optJSONArray("HardDisk")?.let { a -> (0 until a.length()).map { val o = a.getJSONObject(it); Disk(o.optLong("TotalSpace"), o.optLong("RemainSpace"), o.optBoolean("IsCurrent")) } } ?: emptyList()
    val ul = users?.let { a -> (0 until a.length()).map { val o = a.getJSONObject(it); OnlineUser(o.optString("usrName"), o.optString("loginType")) } } ?: emptyList()
    return Management(
        info?.optString("HardWare"), info?.optString("SoftWareVersion"), info?.optString("BuildTime"), n, devInfo?.optInt("ConnectNum"),
        time?.first, time?.second, disks, general?.optString("OverWrite")?.takeIf { it.isNotBlank() }, channels, ul, notes,
    )
}

/** Device log (message 1442), one page of up to 128 entries, newest window first as the recorder returns it. Entries name users: show only to the owner. */
fun Session.logs(begin: LocalDateTime, end: LocalDateTime, kind: String = "LogAll"): List<LogEntry> {
    val q = JSONObject().put("BeginTime", begin.format(TS_FMT)).put("EndTime", end.format(TS_FMT)).put("LogPosition", 0).put("Type", kind)
    val page = request(1442, "OPLogQuery", JSONObject().put("OPLogQuery", q)).optJSONArray("OPLogQuery") ?: return emptyList()
    return (0 until page.length()).map { val o = page.getJSONObject(it); LogEntry(o.optString("Time"), o.optString("User"), o.optString("Type"), o.optString("Data")) }
}
