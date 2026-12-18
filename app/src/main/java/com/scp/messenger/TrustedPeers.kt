package com.scp.messenger

import android.content.Context
import org.json.JSONObject

data class TrustedPeer(val id: String, val username: String)

/** Explicitly approved public-key fingerprints, scoped to the local account.
 * Discovery alone never adds a contact or replaces a trusted key.
 */
class TrustedPeers(context: Context, accountId: String) {
    private val prefs = context.applicationContext.getSharedPreferences("scp_trust_" + accountId, Context.MODE_PRIVATE)

    @Synchronized fun list(): List<TrustedPeer> = prefs.all.mapNotNull { (id, value) ->
        val name = value as? String ?: return@mapNotNull null
        if (!id.matches(Regex("[0-9a-f]{64}"))) return@mapNotNull null
        TrustedPeer(id, name)
    }.sortedBy { it.username.lowercase() }

    @Synchronized fun approve(peer: NearbyPeer) = approveIdentity(TrustedPeer(peer.id,peer.username))

    @Synchronized fun approveIdentity(peer: TrustedPeer) {
        require(peer.id.matches(Regex("[0-9a-f]{64}")))
        require(peer.username.matches(Regex("[a-zA-Z0-9_]{3,32}")))
        require(list().none { it.id != peer.id && it.username.equals(peer.username, true) }) { "Никнейм уже связан с другим ключом" }
        check(prefs.edit().putString(peer.id, peer.username).remove("global_forget_"+peer.id).remove("global_block_"+peer.id).commit()) { "Не удалось сохранить контакт" }
    }

    @Synchronized fun isBlocked(id: String): Boolean = prefs.getBoolean("global_block_"+id,false) || prefs.getBoolean("global_forget_"+id,false)

    @Synchronized fun addIncoming(peer: TrustedPeer): Boolean {
        if (isBlocked(peer.id)) return false
        if (list().any { it.id != peer.id && it.username.equals(peer.username,true) }) return false
        if (list().any { it.id == peer.id }) return true
        require(peer.id.matches(Regex("[0-9a-f]{64}")) && peer.username.matches(Regex("[a-zA-Z0-9_]{3,32}")))
        return prefs.edit().putString(peer.id,peer.username).commit()
    }

    @Synchronized fun pendingGlobalRemovals(): Set<String> = prefs.all.keys.filter { it.startsWith("global_forget_") }.map { it.removePrefix("global_forget_") }.filter { it.matches(Regex("[0-9a-f]{64}")) }.toSet()

    @Synchronized fun finishGlobalRemoval(id: String) { prefs.edit().remove("global_forget_"+id).commit() }

    @Synchronized fun rejectGlobal(id: String) { require(id.matches(Regex("[0-9a-f]{64}"))); check(prefs.edit().putBoolean("global_forget_"+id,true).putBoolean("global_block_"+id,true).commit()) }

    @Synchronized fun remove(id: String) {
        check(prefs.edit().remove(id).putBoolean("global_forget_"+id,true).putBoolean("global_block_"+id,true).commit()) { "Не удалось удалить контакт" }
    }
}
