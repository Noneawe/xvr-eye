@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package dev.xvreye.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import dev.xvreye.app.Device
import dev.xvreye.app.R
import dev.xvreye.app.t
import dev.xvreye.app.connect
import dev.xvreye.app.net.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val NAME_OK = Regex("[A-Za-z0-9_-]{1,31}")

/** Users and groups of the recorder: list, add user, delete user, change the password of the account the app uses. Groups are read-only. */
@Composable
fun AccountsSheet(d: Device, onOwnPasswordChanged: (String) -> Unit = {}, onClose: () -> Unit) {
    var data by remember { mutableStateOf<Accounts?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var adding by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<UserInfo?>(null) }
    var changingPw by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf<String?>(null) }
    var noRights by remember { mutableStateOf(false) }

    LaunchedEffect(reload) {
        error = null
        withContext(Dispatchers.IO) {
            try { d.connect().use { data = it.loadAccounts() } }
            catch (e: DvripError) { noRights = e.ret == 107; error = if (e.ret == 107) t(R.string.ac_no_rights) else e.userMessage() }
            catch (e: Exception) { error = t(R.string.no_conn_dev, d.name) }
        }
    }
    /** Run one account operation on its own session, then show the result and reload. */
    suspend fun run(op: (Session) -> Int): Int {
        busy = true
        val ret = withContext(Dispatchers.IO) { try { d.connect().use(op) } catch (e: DvripError) { e.ret } catch (e: Exception) { -1 } }
        busy = false; return ret
    }
    val scope = rememberCoroutineScope()

    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        val a = data
        when {
            error != null && a == null -> Column(Modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                note?.let { Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) { Text(it, Modifier.padding(12.dp)) } }
                Text(error!!, color = MaterialTheme.colorScheme.error)
                // an account without the right to list accounts can still change its own password
                if (noRights) OutlinedButton({ changingPw = true }, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !busy) { Icon(Icons.Default.Key, null); Spacer(Modifier.width(8.dp)); Text(t(R.string.ac_change_pw, d.user)) }
            }
            a == null -> Box(Modifier.fillMaxWidth().padding(48.dp), Alignment.Center) { CircularProgressIndicator() }
            else -> Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(t(R.string.accounts_title), style = MaterialTheme.typography.titleLarge)
                note?.let { Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) { Text(it, Modifier.padding(12.dp)) } }
                Text(t(R.string.ac_users), style = MaterialTheme.typography.titleMedium)
                a.users.forEach { u ->
                    val own = u.name == d.user
                    Card(Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(if (u.group == "admin") Icons.Default.AdminPanelSettings else Icons.Default.Person, null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(u.name + if (own) t(R.string.ac_own) else "", style = MaterialTheme.typography.titleSmall)
                                Text(t(R.string.ac_group_line, u.group, u.rights.size) + if (u.reserved) t(R.string.ac_builtin) else "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (u.memo.isNotBlank()) Text(u.memo, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton({ deleting = u }, enabled = !own && !u.reserved && !busy) { Icon(Icons.Default.Delete, t(R.string.ac_del_cd, u.name)) }
                        }
                    }
                }
                FilledTonalButton({ adding = true }, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !busy) { Icon(Icons.Default.PersonAdd, null); Spacer(Modifier.width(8.dp)); Text(t(R.string.ac_add_user)) }
                OutlinedButton({ changingPw = true }, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !busy) { Icon(Icons.Default.Key, null); Spacer(Modifier.width(8.dp)); Text(t(R.string.ac_change_pw, d.user)) }
                Text(t(R.string.ac_groups), style = MaterialTheme.typography.titleMedium)
                a.groups.forEach { g ->
                    Card(onClick = { expanded = if (expanded == g.name) null else g.name }, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(g.name, style = MaterialTheme.typography.titleSmall)
                            Text(t(R.string.ac_group_line2, g.rights.size, a.users.count { it.group == g.name }) + if (g.memo.isNotBlank()) " · ${g.memo}" else "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (expanded == g.name) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { g.rights.forEach { SuggestionChip({}, label = { Text(it, style = MaterialTheme.typography.labelSmall) }) } }
                        }
                    }
                }
                Text(t(R.string.ac_note_edit),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClose, Modifier.align(Alignment.End)) { Text(t(R.string.close)) }
            }
        }

        if (changingPw) ChangePasswordDialog(d.user, onDismiss = { changingPw = false }) { old, new ->
            changingPw = false
            scope.launch2 {
                val ret = run { it.changeOwnPassword(d.user, old, new) }
                if (ret == 100) { onOwnPasswordChanged(new); note = t(R.string.ac_pw_changed, d.user) }
                else note = t(R.string.ac_pw_not, accountRetText(ret))
            }
        }
        data?.let { a ->
            if (adding) AddUserDialog(a, onDismiss = { adding = false }) { name, pw, group, rights, memo ->
                adding = false
                scope.launch2 {
                    val ret = run { it.addUser(name, pw, group, rights, memo, true) }
                    note = if (ret == 100) t(R.string.ac_added, name) else t(R.string.ac_not_added, name, accountRetText(ret)); reload++
                }
            }
            deleting?.let { u ->
                AlertDialog(onDismissRequest = { deleting = null }, title = { Text(t(R.string.ac_del_q, u.name)) },
                    text = { Text(t(R.string.ac_del_body)) },
                    confirmButton = { TextButton({
                        deleting = null
                        scope.launch2 { val ret = run { it.deleteUser(u.name) }; note = if (ret == 100) t(R.string.ac_deleted, u.name) else t(R.string.ac_not_deleted, u.name, accountRetText(ret)); reload++ }
                    }) { Text(t(R.string.delete)) } },
                    dismissButton = { TextButton({ deleting = null }) { Text(t(R.string.cancel)) } })
            }
        }
    }
}

private fun kotlinx.coroutines.CoroutineScope.launch2(block: suspend () -> Unit) { this.launch { block() } }

@Composable
private fun AddUserDialog(a: Accounts, onDismiss: () -> Unit, onOk: (String, String, String, List<String>, String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var pw by remember { mutableStateOf("") }
    var pw2 by remember { mutableStateOf("") }
    var memo by remember { mutableStateOf("") }
    var group by remember { mutableStateOf(a.groups.firstOrNull { it.name != "admin" }?.name ?: a.groups.firstOrNull()?.name ?: "") }
    var narrow by remember { mutableStateOf(false) }
    val groupRights = a.groups.firstOrNull { it.name == group }?.rights ?: emptyList()
    val picked = remember(group) { mutableStateListOf<String>().also { it.addAll(groupRights) } }
    val err = when {
        !NAME_OK.matches(name) -> t(R.string.ac_err_name)
        a.users.any { it.name == name } -> t(R.string.ac_err_exists)
        pw.length < 6 -> t(R.string.ac_err_pw_short)
        pw != pw2 -> t(R.string.ac_err_pw_diff)
        group.isBlank() -> t(R.string.ac_err_group)
        picked.isEmpty() -> t(R.string.ac_err_rights)
        else -> null
    }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(t(R.string.ac_new_user)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it.trim() }, label = { Text(t(R.string.ac_username)) }, singleLine = true)
                OutlinedTextField(pw, { pw = it }, label = { Text(t(R.string.password)) }, singleLine = true, visualTransformation = PasswordVisualTransformation())
                OutlinedTextField(pw2, { pw2 = it }, label = { Text(t(R.string.ac_repeat)) }, singleLine = true, visualTransformation = PasswordVisualTransformation())
                OutlinedTextField(memo, { memo = it.take(31) }, label = { Text(t(R.string.ac_memo)) }, singleLine = true)
                Text(t(R.string.ac_group), style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { a.groups.forEach { g -> FilterChip(group == g.name, { group = g.name; narrow = false }, label = { Text("${g.name} (${g.rights.size})") }) } }
                if (group == "admin") Text(t(R.string.ac_admin_warn), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(t(R.string.ac_narrow), Modifier.weight(1f)); Switch(narrow, { narrow = it; if (!it) { picked.clear(); picked.addAll(groupRights) } })
                }
                if (narrow) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    groupRights.forEach { r -> FilterChip(r in picked, { if (r in picked) picked.remove(r) else picked.add(r) }, label = { Text(r, style = MaterialTheme.typography.labelSmall) }) }
                }
                err?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = { TextButton({ onOk(name, pw, group, picked.toList(), memo) }, enabled = err == null) { Text(t(R.string.ac_add)) } },
        dismissButton = { TextButton(onDismiss) { Text(t(R.string.cancel)) } })
}

@Composable
private fun ChangePasswordDialog(user: String, onDismiss: () -> Unit, onOk: (String, String) -> Unit) {
    var old by remember { mutableStateOf("") }
    var new by remember { mutableStateOf("") }
    var new2 by remember { mutableStateOf("") }
    val err = when { old.isEmpty() -> t(R.string.ac_err_old); new.length < 6 -> t(R.string.ac_err_new_short); new != new2 -> t(R.string.ac_err_new_diff); new == old -> t(R.string.ac_err_same); else -> null }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(t(R.string.ac_chpw_title, user)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(t(R.string.ac_chpw_body), style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(old, { old = it }, label = { Text(t(R.string.ac_old)) }, singleLine = true, visualTransformation = PasswordVisualTransformation())
                OutlinedTextField(new, { new = it }, label = { Text(t(R.string.ac_new)) }, singleLine = true, visualTransformation = PasswordVisualTransformation())
                OutlinedTextField(new2, { new2 = it }, label = { Text(t(R.string.ac_repeat_new)) }, singleLine = true, visualTransformation = PasswordVisualTransformation())
                err?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = { TextButton({ onOk(old, new) }, enabled = err == null) { Text(t(R.string.ac_change)) } }, dismissButton = { TextButton(onDismiss) { Text(t(R.string.cancel)) } })
}
