package com.bairwamatrimony.app.data

import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Columns
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/** Minimal view of the signed-in user's own profile row (RLS: you only ever see your own). */
@Serializable
data class MyProfile(
    val id: String,
    val status: String,
    @SerialName("full_name") val fullName: String? = null
)

object ProfileRepository {

    /** Returns null when the user has no profile row yet (brand-new account). */
    suspend fun loadMine(): MyProfile? {
        val uid = Supa.client.auth.currentUserOrNull()?.id ?: return null
        return Supa.client.from("profiles")
            .select(columns = Columns.list("id", "status", "full_name")) {
                filter { eq("id", uid) }
            }
            .decodeSingleOrNull<MyProfile>()
    }

    /** Name and email that Google gave us at sign-in (used to pre-fill onboarding). */
    fun googleDisplayName(): String? {
        val meta = Supa.client.auth.currentUserOrNull()?.userMetadata ?: return null
        return (meta["full_name"] ?: meta["name"])?.jsonPrimitive?.contentOrNull
    }

    fun email(): String? = Supa.client.auth.currentUserOrNull()?.email

    suspend fun signOut() {
        Supa.client.auth.signOut()
    }
}
