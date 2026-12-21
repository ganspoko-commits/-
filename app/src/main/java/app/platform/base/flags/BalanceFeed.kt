package app.platform.base.flags

import android.util.AtomicFile
import app.platform.base.core.SupabaseHttp
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

/** Only the main process writes this private inbox. Godot owns validation and its two cache slots. */
class BalanceFeed(private val http: SupabaseHttp, directory: File, private val channel: String) {
    private val inbox = AtomicFile(File(directory, "balance-inbox.json"))

    suspend fun refresh(token: String) = withContext(Dispatchers.IO) {
        val path = "/rest/v1/pupu_balance?select=version,parameters,characters" +
            "&channel=eq.$channel&order=version.desc&limit=1"
        val payload = http.call(http.request(path, token).get().build()) { response ->
            if (!response.isSuccessful) throw IOException("Balance HTTP ${response.code}")
            val body = response.peekBody(65537).bytes()
            balanceEnvelope(body)
        }
        val stream = inbox.startWrite()
        try {
            stream.write(payload.encodeToByteArray())
            inbox.finishWrite(stream)
        } catch (error: Exception) {
            inbox.failWrite(stream)
            throw error
        }
    }
}

internal fun balanceEnvelope(body: ByteArray): String {
    require(body.size in 1..65536)
    val row = Json.parseToJsonElement(body.decodeToString(throwOnInvalidSequence = true)).jsonArray.single().jsonObject
    require(row.keys == setOf("version", "parameters", "characters"))
    require(row.getValue("parameters") is kotlinx.serialization.json.JsonObject)
    require(row.getValue("characters") is kotlinx.serialization.json.JsonObject)
    return row.toString()
}
