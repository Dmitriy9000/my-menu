package app.mymenu.data.backup

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream
import javax.inject.Inject
import javax.inject.Singleton

class BackupException(val httpCode: Int?, message: String) : Exception(message)

@Serializable
data class UploadResult(val id: Long, val createdAt: String, val unchanged: Boolean)

@Serializable
data class BackupInfo(
    val id: Long,
    val device: String,
    val createdAt: String,
    val lastSeenAt: String,
    val appVersion: String? = null,
    val sizeBytes: Int,
    val products: Int,
    val logEntries: Int,
    val bodyMeasurements: Int,
)

/** Talks to the My Menu backup server (see server/ in this repo). */
@Singleton
class BackupClient @Inject constructor(
    private val http: OkHttpClient,
    private val json: Json,
) {
    suspend fun upload(baseUrl: String, token: String, device: String, snapshotJson: String): UploadResult =
        withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url("$baseUrl/api/backups")
                .header("Authorization", "Bearer $token")
                .header("X-Device", device)
                .header("Content-Encoding", "gzip")
                .post(gzip(snapshotJson.toByteArray()).toRequestBody("application/json".toMediaType()))
                .build()
            json.decodeFromString<UploadResult>(execute(request))
        }

    /** The newest backup from any device, or null if the server has none. */
    suspend fun latestInfo(baseUrl: String, token: String): BackupInfo? = withContext(Dispatchers.IO) {
        val request = Request.Builder().url("$baseUrl/api/backups?limit=1").header("Authorization", "Bearer $token").build()
        json.decodeFromString<List<BackupInfo>>(execute(request)).firstOrNull()
    }

    suspend fun download(baseUrl: String, token: String, id: Long): String = withContext(Dispatchers.IO) {
        execute(Request.Builder().url("$baseUrl/api/backups/$id").header("Authorization", "Bearer $token").build())
    }

    private fun execute(request: Request): String = http.newCall(request).execute().use { response ->
        val body = response.body.string()
        when {
            response.isSuccessful -> body
            response.code == 401 -> throw BackupException(401, "wrong token")
            else -> throw BackupException(response.code, "HTTP ${response.code}")
        }
    }

    private fun gzip(bytes: ByteArray): ByteArray =
        ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(bytes) } }.toByteArray()
}
