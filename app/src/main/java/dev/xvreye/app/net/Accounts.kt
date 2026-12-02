package dev.xvreye.app.net

import dev.xvreye.app.R
import dev.xvreye.app.t

import org.json.JSONArray
import org.json.JSONObject

// Accounts and groups (messages 1470-1489, docs/protocol/ACCOUNT_MANAGEMENT.md).
// CONFIRMED live: the three reads, add user (1482) and delete user (1486). NOT run live: modify user/group, add/delete group, change password (1488) -
// so the app offers only add user, delete user and a change of the logged-in account's own password (see the UI), and reads groups.
// Password hashes returned by the user list are never copied into the model.

data class UserInfo(val name: String, val group: String, val memo: String, val rights: List<String>, val reserved: Boolean, val sharable: Boolean)
data class GroupInfo(val name: String, val memo: String, val rights: List<String>)
data class Accounts(val users: List<UserInfo>, val groups: List<GroupInfo>, val allRights: List<String>)

private fun strings(a: JSONArray?): List<String> = a?.let { (0 until it.length()).map { i -> it.optString(i) } } ?: emptyList()

fun Session.loadAccounts(): Accounts {
    val all = strings(request(1470, "").optJSONArray("AuthorityList"))
    val groups = request(1474, "").optJSONArray("Groups")?.let { a ->
        (0 until a.length()).map { val o = a.getJSONObject(it); GroupInfo(o.optString("Name"), o.optString("Memo"), strings(o.optJSONArray("AuthorityList"))) }
    } ?: emptyList()
    val users = request(1472, "").optJSONArray("Users")?.let { a ->
        (0 until a.length()).map { val o = a.getJSONObject(it)       // Password / PasswordV2 are deliberately not read
            UserInfo(o.optString("Name"), o.optString("Group"), o.optString("Memo"), strings(o.optJSONArray("AuthorityList")), o.optBoolean("Reserved"), o.optBoolean("Sharable", true))
        }
    } ?: emptyList()
    return Accounts(users, groups, all)
}

private fun Session.retOf(msg: Int, body: JSONObject): Int { send(msg, body.put("SessionID", sidStr)); return recvJson().optInt("Ret", -1) }

/** Add a user. [rights] must be a subset of the group's list (otherwise the recorder answers Ret 101). Returns the Ret code. */
fun Session.addUser(name: String, password: String, group: String, rights: List<String>, memo: String, sharable: Boolean): Int =
    retOf(1482, JSONObject().put("Name", "User").put("User", JSONObject()
        .put("AuthorityList", JSONArray(rights)).put("Group", group).put("Memo", memo).put("Name", name)
        .put("Password", sofiaHash(password)).put("Reserved", false).put("Sharable", sharable)))

fun Session.deleteUser(name: String): Int = retOf(1486, JSONObject().put("Name", name))

/** Change the password of the account this session is logged in as (the old password is checked by the recorder). */
fun Session.changeOwnPassword(user: String, old: String, new: String): Int =
    retOf(1488, JSONObject().put("EncryptType", "MD5").put("UserName", user).put("PassWord", sofiaHash(old)).put("NewPassWord", sofiaHash(new)))

fun accountRetText(ret: Int): String = when (ret) {
    100 -> t(R.string.acc_ok)
    101 -> t(R.string.acc_101)
    104 -> t(R.string.acc_104)
    106 -> t(R.string.acc_106)
    107 -> t(R.string.acc_107)
    117 -> t(R.string.acc_117)
    else -> "Ret $ret"
}
