package com.parcstream.tv.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import okhttp3.OkHttpClient

class StremioApiException(message: String) : Exception(message)

@Serializable
data class StremioUser(val _id: String? = null, val email: String? = null)

@Serializable
data class Session(val authKey: String, val email: String?)

/**
 * The Stremio account API (api.strem.io): sign-in, the account's installed
 * add-ons (with their debrid settings in the add-on URLs), and the library,
 * which holds "Continue watching" and watch progress.
 */
class StremioApi(
    private val baseUrl: String = "https://api.strem.io/api",
    private val client: OkHttpClient = Http.client,
) {
    private suspend fun call(method: String, body: JsonObject): JsonElement {
        val text = Http.postJson("$baseUrl/$method", body.toString(), client)
        val json = StremioJson.parseToJsonElement(text).jsonObject
        json["error"]?.let { error ->
            val message = (error as? JsonObject)?.get("message")?.jsonPrimitive?.contentOrNull ?: error.toString()
            throw StremioApiException(friendly(message))
        }
        return json["result"] ?: throw StremioApiException("Stremio sent an empty answer.")
    }

    private fun friendly(message: String) = when {
        message.contains("password", ignoreCase = true) -> "That email and password don't match a Stremio account."
        message.contains("user not found", ignoreCase = true) -> "That email and password don't match a Stremio account."
        message.contains("session", ignoreCase = true) -> "You've been signed out. Please sign in again."
        else -> message
    }

    suspend fun login(email: String, password: String): Session {
        val result = call("login", buildJsonObject {
            put("type", "Login")
            put("email", email)
            put("password", password)
            put("facebook", false)
        }).jsonObject
        val authKey = result["authKey"]?.jsonPrimitive?.contentOrNull ?: throw StremioApiException("Stremio didn't return a session.")
        val user = result["user"]?.let { StremioJson.decodeFromJsonElement(StremioUser.serializer(), it) }
        return Session(authKey, user?.email ?: email)
    }

    suspend fun logout(authKey: String) {
        runCatching { call("logout", buildJsonObject { put("type", "Logout"); put("authKey", authKey) }) }
    }

    suspend fun addons(authKey: String): List<Addon> {
        val result = call("addonCollectionGet", buildJsonObject {
            put("type", "AddonCollectionGet")
            put("authKey", authKey)
            put("update", true)
        }).jsonObject
        val list = result["addons"] ?: return emptyList()
        // Skip any one add-on Stremio can't describe instead of failing the lot.
        return (list as? kotlinx.serialization.json.JsonArray).orEmpty().mapNotNull {
            runCatching { StremioJson.decodeFromJsonElement(Addon.serializer(), it) }.getOrNull()
        }
    }

    /** Replaces the account's add-on list (order matters: earlier add-ons are asked first). */
    suspend fun setAddons(authKey: String, addons: List<Addon>) {
        call("addonCollectionSet", buildJsonObject {
            put("type", "AddonCollectionSet")
            put("authKey", authKey)
            put("addons", StremioJson.encodeToJsonElement(ListSerializer(Addon.serializer()), addons))
        })
    }

    suspend fun library(authKey: String): List<LibraryItem> {
        val result = call("datastoreGet", buildJsonObject {
            put("authKey", authKey)
            put("collection", "libraryItem")
            putJsonArray("ids") {}
            put("all", true)
        })
        return (result as? kotlinx.serialization.json.JsonArray).orEmpty().mapNotNull {
            runCatching { StremioJson.decodeFromJsonElement(LibraryItem.serializer(), it) }.getOrNull()
        }
    }

    suspend fun putLibrary(authKey: String, items: List<LibraryItem>) {
        if (items.isEmpty()) return
        call("datastorePut", buildJsonObject {
            put("authKey", authKey)
            put("collection", "libraryItem")
            put("changes", StremioJson.encodeToJsonElement(ListSerializer(LibraryItem.serializer()), items))
        })
    }
}
