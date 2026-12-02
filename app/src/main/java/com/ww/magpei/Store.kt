package com.ww.magpei

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.json.JSONArray
import org.json.JSONObject

/** 一个连接配置：网页版地址 + Web 密钥（管理全部功能），可选的网关地址 + 网关 Key（对话用）。 */
data class Conn(
    var name: String,
    var url: String,
    var webKey: String = "",
    var gatewayUrl: String = "",
    var gatewayKey: String = "",
) {
    fun base(): String = url.trim().trimEnd('/')
    fun gateway(): String = gatewayUrl.trim().trimEnd('/').ifEmpty { base() }

    fun toJson(): JSONObject = JSONObject()
        .put("name", name).put("url", url).put("webKey", webKey)
        .put("gatewayUrl", gatewayUrl).put("gatewayKey", gatewayKey)

    companion object {
        fun from(o: JSONObject) = Conn(
            o.optString("name"), o.optString("url"), o.optString("webKey"),
            o.optString("gatewayUrl"), o.optString("gatewayKey"),
        )
    }
}

object Store {
    private var prefs: SharedPreferences? = null

    fun init(ctx: Context) {
        if (prefs != null) return
        prefs = try {
            val mk = MasterKey.Builder(ctx).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
            EncryptedSharedPreferences.create(
                ctx, "magpei_secure", mk,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            )
        } catch (e: Throwable) {
            ctx.getSharedPreferences("magpei_plain", Context.MODE_PRIVATE)
        }
    }

    private fun p(): SharedPreferences = prefs ?: error("Store not initialised")

    fun conns(): MutableList<Conn> {
        val raw = p().getString("conns", null)
        if (raw.isNullOrEmpty()) {
            return mutableListOf()
        }
        return try {
            val a = JSONArray(raw)
            MutableList(a.length()) { Conn.from(a.getJSONObject(it)) }
        } catch (e: Exception) {
            mutableListOf()
        }
    }

    fun saveConns(list: List<Conn>) {
        val a = JSONArray()
        list.forEach { a.put(it.toJson()) }
        p().edit().putString("conns", a.toString()).apply()
    }

    var currentIndex: Int
        get() = p().getInt("current", 0)
        set(v) = p().edit().putInt("current", v).apply()

    fun current(): Conn? {
        val l = conns()
        if (l.isEmpty()) return null
        return l[currentIndex.coerceIn(0, l.size - 1)]
    }

    var chatModel: String
        get() = p().getString("chatModel", "") ?: ""
        set(v) = p().edit().putString("chatModel", v).apply()
}
