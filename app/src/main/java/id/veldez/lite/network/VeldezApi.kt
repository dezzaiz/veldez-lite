package id.veldez.lite.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object VeldezApi {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    suspend fun fetchModels(baseUrl: String, apiKey: String): Result<List<String>> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = baseUrl.trim().trimEnd('/')
            val models = mutableListOf<String>()

            if (clean.contains("veldez.eu.cc")) {
                val statsReq = Request.Builder().url("https://veldez.eu.cc/api/stats").get().build()
                client.newCall(statsReq).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val root = JSONObject(resp.body?.string().orEmpty())
                        val arr = root.optJSONArray("models")
                        if (arr != null) {
                            for (i in 0 until arr.length()) {
                                val item = arr.get(i)
                                val id = when (item) {
                                    is JSONObject -> item.optString("id", item.optString("name"))
                                    else -> item.toString()
                                }
                                if (id.isNotBlank()) models.add(id)
                            }
                        }
                    }
                }
            }

            if (models.isEmpty()) {
                val reqBuilder = Request.Builder().url("$clean/models").get()
                if (apiKey.isNotBlank()) reqBuilder.header("Authorization", "Bearer ${apiKey.trim()}")
                client.newCall(reqBuilder.build()).execute().use { resp ->
                    if (!resp.isSuccessful) error("HTTP ${resp.code}")
                    val arr = JSONObject(resp.body?.string().orEmpty()).optJSONArray("data")
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val id = arr.getJSONObject(i).optString("id")
                            if (id.isNotBlank()) models.add(id)
                        }
                    }
                }
            }
            models.distinct()
        }
    }

    suspend fun checkQuota(apiKey: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(apiKey.isNotBlank()) { "API Key kosong" }
            val req = Request.Builder()
                .url("https://veldez.eu.cc/api/me")
                .header("Authorization", "Bearer ${apiKey.trim()}")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("HTTP ${resp.code}: $raw")
                val obj = JSONObject(raw)
                val used = obj.optInt("used", obj.optInt("calls", -1))
                val limit = obj.optInt("limit", obj.optInt("maxCalls", -1))
                if (used >= 0 && limit >= 0) "Kuota: $used / $limit" else raw.take(120)
            }
        }
    }
}
