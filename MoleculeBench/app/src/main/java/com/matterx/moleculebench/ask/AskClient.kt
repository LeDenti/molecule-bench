package com.matterx.moleculebench.ask

import com.matterx.moleculebench.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** What the relay returns: a short answer plus the atom indices Claude wants lit. */
data class Answer(val text: String, val atoms: List<Int>, val label: String)

/**
 * Sends one question about one bundled molecule to the Molecule Bench relay, which holds the API key
 * and calls Claude. Only the molecule id and the question leave the headset: the relay has its own copy
 * of the molecule data and checks every atom index before returning it.
 */
object AskClient {
    val enabled: Boolean get() = BuildConfig.RELAY_URL.isNotBlank()

    suspend fun ask(moleculeId: String, question: String): Result<Answer> = withContext(Dispatchers.IO) {
        runCatching {
            val connection = (URL(BuildConfig.RELAY_URL.trimEnd('/') + "/ask").openConnection() as HttpURLConnection)
            connection.requestMethod = "POST"
            connection.connectTimeout = 10_000
            connection.readTimeout = 60_000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            val body = JSONObject().put("molecule", moleculeId).put("question", question.take(300))
            connection.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = connection.responseCode
            val text = (if (code in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) error(JSONObject(text.ifBlank { "{}" }).optString("error", "relay error $code"))
            val json = JSONObject(text)
            val atoms = json.optJSONArray("atoms")?.let { a -> List(a.length()) { a.getInt(it) } } ?: emptyList()
            Answer(json.getString("answer"), atoms, json.optString("label", ""))
        }
    }
}
