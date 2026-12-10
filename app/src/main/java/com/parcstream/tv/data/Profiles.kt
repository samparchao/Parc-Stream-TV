package com.parcstream.tv.data

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

/** Someone who watches on this TV, with their own sign-in, list, settings and remembered tracks. */
@Serializable
data class Profile(val id: String, val name: String, val color: Long)

/** The list of profiles and which one is open. Lives outside any one profile's storage. */
class Profiles(context: Context) {
    private val prefs = context.getSharedPreferences("parc_profiles", Context.MODE_PRIVATE)
    private val serializer = ListSerializer(Profile.serializer())

    var all: List<Profile> =
        prefs.getString("list", null)?.let { runCatching { StremioJson.decodeFromString(serializer, it) }.getOrNull() }
            ?.takeIf { it.isNotEmpty() } ?: listOf(Profile(DEFAULT_ID, "Main", COLORS[0]))
        private set

    var activeId: String = prefs.getString("active", null)?.takeIf { id -> all.any { it.id == id } } ?: all.first().id
        private set

    val active: Profile get() = all.first { it.id == activeId }

    private fun save() {
        prefs.edit().putString("list", StremioJson.encodeToString(serializer, all)).putString("active", activeId).apply()
    }

    fun activate(id: String) {
        if (all.any { it.id == id }) { activeId = id; save() }
    }

    fun add(name: String): Profile {
        val profile = Profile("p${System.currentTimeMillis()}", name.trim().ifBlank { "Profile ${all.size + 1}" }, COLORS[all.size % COLORS.size])
        all = all + profile
        save()
        return profile
    }

    fun rename(id: String, name: String) {
        all = all.map { if (it.id == id) it.copy(name = name.trim().ifBlank { it.name }) else it }
        save()
    }

    fun remove(id: String) {
        if (all.size <= 1) return
        all = all.filterNot { it.id == id }
        if (activeId == id) activeId = all.first().id
        save()
    }

    /** Storage name for a profile's preferences. The first profile keeps the original name so nothing is lost. */
    fun storeName(id: String) = if (id == DEFAULT_ID) "parc" else "parc_$id"

    /** Prefix for a profile's cached library and add-on files. */
    fun filePrefix(id: String) = if (id == DEFAULT_ID) "" else "${id}_"

    companion object {
        const val DEFAULT_ID = "main"
        val COLORS = listOf(0xFFF5A524, 0xFF4F9DFF, 0xFFE5484D, 0xFF30A46C, 0xFF8E4EC6, 0xFFE93D82)
    }
}
