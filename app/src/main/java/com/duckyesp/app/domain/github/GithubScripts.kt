package com.duckyesp.app.domain.github

import com.duckyesp.app.domain.script.ScriptLimits

data class GithubRepoRef(val owner: String, val repo: String, val branch: String?, val path: String) {
    val slug: String get() = "$owner/$repo"

    companion object {
        private val ownerPattern = Regex("[A-Za-z0-9-]+")
        private val repoPattern = Regex("[A-Za-z0-9._-]+")

        fun parse(input: String): GithubRepoRef? {
            var text = input.trim().trimEnd('/')
            text = text.removePrefix("https://").removePrefix("http://")
            text = text.removePrefix("www.")

            if (text.startsWith("github.com/", ignoreCase = true)) {
                text = text.substring("github.com/".length)
            }

            val parts = text.split('/').filter { it.isNotEmpty() }
            if (parts.size < 2) return null

            val owner = parts[0]
            val repo = parts[1].removeSuffix(".git")

            if (!ownerPattern.matches(owner) || !repoPattern.matches(repo) || repo == "." || repo == "..") {
                return null
            }

            var branch: String? = null
            var path = ""

            if (parts.size >= 4 && parts[2] == "tree") {
                branch = parts[3]
                path = parts.drop(4).joinToString("/")
            } else if (parts.size > 2) {
                return null
            }

            return GithubRepoRef(owner, repo, branch, path)
        }
    }
}

data class GithubScriptEntry(
    val path: String,
    val name: String,
    val folder: String,
    val size: Int
)

object GithubScriptFilter {
    private val extensions = listOf(".txt", ".ducky", ".duck")

    private val ignoredStems = setOf(
        "readme",
        "license",
        "licence",
        "changelog",
        "contributing",
        "notice",
        "authors",
        "code_of_conduct",
        "security",
        "requirements",
        "credits",
        "todo",
        "manifest"
    )

    private val genericStems = setOf("payload", "script", "main", "run", "inject")

    fun fileName(path: String): String = path.substringAfterLast('/')

    fun stem(path: String): String {
        val name = fileName(path)
        val dot = name.lastIndexOf('.')
        return if (dot > 0) name.substring(0, dot) else name
    }

    fun isScriptPath(path: String, size: Int): Boolean {
        if (size < 1 || size > ScriptLimits.MAX_BYTES) return false

        val name = fileName(path).lowercase()
        if (extensions.none { name.endsWith(it) }) return false

        val stem = stem(path).lowercase()
        return stem !in ignoredStems && !stem.startsWith("readme")
    }

    fun displayName(path: String): String {
        val stem = stem(path)
        val folder = path.substringBeforeLast('/', "")

        if (stem.lowercase() in genericStems && folder.isNotEmpty()) {
            return folder.substringAfterLast('/')
        }

        return stem
    }

    fun entries(files: List<Pair<String, Int>>, pathPrefix: String): List<GithubScriptEntry> {
        val prefix = pathPrefix.trim('/')

        return files
            .filter { (path, size) ->
                (prefix.isEmpty() || path == prefix || path.startsWith("$prefix/")) &&
                    isScriptPath(path, size)
            }
            .map { (path, size) ->
                GithubScriptEntry(
                    path = path,
                    name = displayName(path),
                    folder = path.substringBeforeLast('/', ""),
                    size = size
                )
            }
            .sortedWith(compareBy({ it.name.lowercase() }, { it.path }))
    }

    fun search(entries: List<GithubScriptEntry>, query: String): List<GithubScriptEntry> {
        val q = query.trim()
        if (q.isEmpty()) return entries

        return entries.filter {
            it.name.contains(q, ignoreCase = true) ||
                it.path.contains(q, ignoreCase = true)
        }
    }

    fun normalizeContent(raw: String): String =
        raw.removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace('\r', '\n')
}