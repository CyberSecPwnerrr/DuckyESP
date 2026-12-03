package com.duckyesp.app.data.github

import com.duckyesp.app.domain.firmware.FirmwareRelease
import com.duckyesp.app.domain.firmware.FirmwareVersion
import com.duckyesp.app.domain.github.GithubRepoRef
import com.duckyesp.app.domain.github.GithubScriptEntry
import com.duckyesp.app.domain.github.GithubScriptFilter
import com.duckyesp.app.domain.script.ScriptLimits
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class GithubException(message: String) : Exception(message)

private class ReleaseNotFound : Exception()

data class GithubListing(
    val branch: String,
    val entries: List<GithubScriptEntry>,
    val truncated: Boolean
)

class GithubClient {

    suspend fun listScripts(ref: GithubRepoRef): GithubListing = withContext(Dispatchers.IO) {
        val branch = ref.branch ?: defaultBranch(ref)
        val body = get(
            "https://api.github.com/repos/${ref.owner}/${ref.repo}/git/trees/${encode(branch)}?recursive=1",
            TREE_LIMIT_BYTES
        )
        try {
            val json = JSONObject(String(body, Charsets.UTF_8))
            val tree = json.getJSONArray("tree")
            val files = ArrayList<Pair<String, Int>>()
            for (i in 0 until tree.length()) {
                val node = tree.getJSONObject(i)
                if (node.optString("type") != "blob") continue
                files.add(node.getString("path") to node.optInt("size", 0))
            }
            GithubListing(branch, GithubScriptFilter.entries(files, ref.path), json.optBoolean("truncated", false))
        } catch (e: JSONException) {
            throw GithubException("GitHub returned an unexpected response")
        }
    }

    suspend fun latestRelease(owner: String, repo: String): FirmwareRelease? = withContext(Dispatchers.IO) {
        val body = try {
            get(
                "https://api.github.com/repos/${encode(owner)}/${encode(repo)}/releases/latest",
                REPO_LIMIT_BYTES,
                notFoundIsError = false
            )
        } catch (e: ReleaseNotFound) {
            return@withContext null
        }
        try {
            val json = JSONObject(String(body, Charsets.UTF_8))
            val tag = json.getString("tag_name")
            val name = json.optString("name").ifBlank { tag }
            val url = json.optString("html_url").ifBlank { "https://github.com/$owner/$repo/releases/latest" }
            val version = FirmwareVersion.parse(tag) ?: FirmwareVersion.parse(name)
                ?: throw GithubException("The latest release has no version number")
            FirmwareRelease(version, tag, name, url)
        } catch (e: JSONException) {
            throw GithubException("GitHub returned an unexpected response")
        }
    }

    suspend fun download(ref: GithubRepoRef, branch: String, path: String): String = withContext(Dispatchers.IO) {
        val encodedPath = path.split('/').joinToString("/") { encode(it) }
        val body = get(
            "https://raw.githubusercontent.com/${ref.owner}/${ref.repo}/${encode(branch)}/$encodedPath",
            ScriptLimits.MAX_BYTES
        )
        if (body.any { it == 0.toByte() }) throw GithubException("That file is not a text script")
        GithubScriptFilter.normalizeContent(String(body, Charsets.UTF_8))
    }

    private fun defaultBranch(ref: GithubRepoRef): String {
        val body = get("https://api.github.com/repos/${ref.owner}/${ref.repo}", REPO_LIMIT_BYTES)
        return try {
            JSONObject(String(body, Charsets.UTF_8)).getString("default_branch")
        } catch (e: JSONException) {
            throw GithubException("GitHub returned an unexpected response")
        }
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    private fun get(url: String, limit: Int, notFoundIsError: Boolean = true): ByteArray {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            connection.requestMethod = "GET"
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            connection.setRequestProperty("User-Agent", "DuckyESP-App")
            val code = connection.responseCode
            if (code == 403 || code == 429) {
                throw GithubException("GitHub rate limit reached. Try again in a while.")
            }
            if (code == 404 && !notFoundIsError) {
                throw ReleaseNotFound()
            }
            if (code == 404) {
                throw GithubException("Repository, branch or file not found. Private repositories are not supported.")
            }
            if (code !in 200..299) {
                throw GithubException("GitHub answered with error $code")
            }
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            connection.inputStream.use { input ->
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    if (out.size() + read > limit) throw GithubException("The response is too large")
                    out.write(buffer, 0, read)
                }
            }
            return out.toByteArray()
        } catch (e: IOException) {
            throw GithubException("Network error. Check your connection and try again.")
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        const val TIMEOUT_MS = 15000
        const val TREE_LIMIT_BYTES = 16 * 1024 * 1024
        const val REPO_LIMIT_BYTES = 1024 * 1024
    }
}
