package com.example.relay

import android.content.Context
import android.util.Log
import com.example.companion.PairedDevice
import com.google.android.gms.tasks.Task
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.ChildEventListener
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ServerValue
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** [RelayBackend] on Firebase Auth (anonymous) and Realtime Database. Rules: firebase/database.rules.json. */
class FirebaseRelayBackend(databaseUrl: String) : RelayBackend {
    private val auth = FirebaseAuth.getInstance()
    private val db = FirebaseDatabase.getInstance(databaseUrl)
    @Volatile private var offsetMs = 0L
    private val offsetListener = db.getReference(".info/serverTimeOffset").addValueEventListener(object : ValueEventListener {
        override fun onDataChange(snapshot: DataSnapshot) {
            offsetMs = (snapshot.value as? Number)?.toLong() ?: 0L
        }

        override fun onCancelled(error: DatabaseError) = Unit
    })

    private fun tv(id: String) = db.getReference("relay/tvs/$id")

    override suspend fun signIn(): String =
        (auth.currentUser ?: auth.signInAnonymously().await().user)?.uid
            ?: throw IllegalStateException("No user after anonymous sign-in")

    override suspend fun claim(tvId: String, uid: String): Boolean {
        val owner = tv(tvId).child("owner")
        // The rules let us create the owner once, and read it only when it is us.
        if (runCatching { owner.setValue(uid).await() }.isSuccess) return true
        return runCatching { owner.get().await().value == uid }.getOrDefault(false)
    }

    override suspend fun setPairing(tvId: String, code: String, expiresAt: Long) {
        tv(tvId).child("pairing").setValue(mapOf("code" to code, "expiresAt" to expiresAt)).await()
    }

    override suspend fun setOnline(tvId: String, online: Boolean) {
        val ref = tv(tvId).child("online")
        if (online) ref.onDisconnect().setValue(false).await() else ref.onDisconnect().cancel().await()
        ref.setValue(online).await()
    }

    override fun watchPhones(tvId: String, onChange: (List<PairedDevice>) -> Unit, onError: (String) -> Unit): AutoCloseable {
        val ref = tv(tvId).child("members")
        val listener = ref.addValueEventListener(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                onChange(snapshot.children.mapNotNull { child ->
                    val uid = child.key ?: return@mapNotNull null
                    PairedDevice(
                        id = uid,
                        name = (child.child("name").value as? String)?.take(40) ?: "Утас",
                        pairedAt = (child.child("pairedAt").value as? Number)?.toLong() ?: 0L,
                        secretHash = ""
                    )
                })
            }

            override fun onCancelled(error: DatabaseError) {
                Log.w(TAG, "Phones listener cancelled: ${error.message}")
                onError(RelayManager.CONNECT_FAILED)
            }
        })
        return AutoCloseable { ref.removeEventListener(listener) }
    }

    override fun watchInbox(
        tvId: String,
        onMessage: (key: String, raw: Map<String, Any?>) -> Unit,
        onError: (String) -> Unit
    ): AutoCloseable {
        val ref = tv(tvId).child("inbox")
        val listener = ref.addChildEventListener(object : ChildEventListener {
            override fun onChildAdded(snapshot: DataSnapshot, previousChildName: String?) {
                val key = snapshot.key ?: return
                val raw = (snapshot.value as? Map<*, *>)?.entries?.associate { (k, v) -> k.toString() to v } ?: emptyMap()
                onMessage(key, raw)
            }

            override fun onChildChanged(snapshot: DataSnapshot, previousChildName: String?) = Unit
            override fun onChildRemoved(snapshot: DataSnapshot) = Unit
            override fun onChildMoved(snapshot: DataSnapshot, previousChildName: String?) = Unit
            override fun onCancelled(error: DatabaseError) {
                Log.w(TAG, "Inbox listener cancelled: ${error.message}")
                onError(RelayManager.CONNECT_FAILED)
            }
        })
        return AutoCloseable { ref.removeEventListener(listener) }
    }

    override suspend fun deleteInbox(tvId: String, key: String) {
        tv(tvId).child("inbox").child(key).removeValue().await()
    }

    override suspend fun removePhone(tvId: String, uid: String) {
        tv(tvId).child("members").child(uid).removeValue().await()
    }

    override suspend fun pushOutbox(tvId: String, fromUser: Boolean, text: String) {
        val outbox = tv(tvId).child("outbox")
        outbox.push().setValue(mapOf("fromUser" to fromUser, "text" to text.take(1000), "createdAt" to ServerValue.TIMESTAMP)).await()
        val keys = outbox.get().await().children.mapNotNull { it.key }.sorted()
        keys.dropLast(RelayProtocol.MAX_OUTBOX).forEach { outbox.child(it).removeValue() }
    }

    override fun serverNow(): Long = System.currentTimeMillis() + offsetMs

    companion object {
        private const val TAG = "FirebaseRelayBackend"

        /** The relay config when Firebase is set up with a Realtime Database, else null. */
        fun configFor(context: Context): RelayConfig? = try {
            val app = FirebaseApp.getApps(context).firstOrNull()
            val projectId = app?.options?.projectId
            val databaseUrl = app?.options?.databaseUrl
            if (RelayProtocol.isValidProjectId(projectId) && RelayProtocol.isValidDbUrl(databaseUrl)) {
                RelayConfig(projectId!!, databaseUrl!!.trimEnd('/'))
            } else {
                null
            }
        } catch (e: Exception) {
            null
        }
    }
}

private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
    addOnCompleteListener { task ->
        if (task.isSuccessful) cont.resume(task.result)
        else cont.resumeWithException(task.exception ?: IllegalStateException("Firebase task failed"))
    }
}
