package com.notifix.app.data

import com.highcapable.anip.sdk.config.RemoteSource
import com.notifix.app.data.model.AnipSourceMode
import com.notifix.app.data.model.NotifixConfig

object AnipRemoteSourceBuilder {

    val FALLBACK_MIRROR_PREFIXES: List<String> = listOf(
        "https://gh-proxy.org/",
        "https://gh-proxy.com/",
        "https://ghfast.top/",
        "https://ghproxy.net/"
    )

    fun build(config: NotifixConfig): RemoteSource {
        return when (config.anipSourceMode) {
            AnipSourceMode.GITHUB_OFFICIAL -> {
                RemoteSource.GitHub(RemoteSource.GITHUB_OFFICIAL_REPO_SLUG)
            }

            AnipSourceMode.GITHUB_MIRROR -> {
                val prefix = normalizeMirrorPrefix(config.anipMirrorPrefix)
                if (prefix == null) {
                    RemoteSource.GitHub(RemoteSource.GITHUB_OFFICIAL_REPO_SLUG)
                } else {
                    buildMirror(prefix)
                }
            }

            AnipSourceMode.CUSTOM_MANIFEST -> {
                val url = config.anipCustomManifestUrl.trim()
                if (url.startsWith("http://") || url.startsWith("https://")) {
                    runCatching { RemoteSource.Custom(url) }
                        .getOrElse { RemoteSource.GitHub(RemoteSource.GITHUB_OFFICIAL_REPO_SLUG) }
                } else {
                    RemoteSource.GitHub(RemoteSource.GITHUB_OFFICIAL_REPO_SLUG)
                }
            }
        }
    }

    fun buildMirror(rawPrefix: String): RemoteSource {
        val prefix = normalizeMirrorPrefix(rawPrefix)
            ?: return RemoteSource.GitHub(RemoteSource.GITHUB_OFFICIAL_REPO_SLUG)
        return RemoteSource.GitHub(
            repository = RemoteSource.GITHUB_OFFICIAL_REPO_SLUG,
            urlResolver = RemoteSource.UrlResolver { sourceUrl, _, _ ->
                "$prefix$sourceUrl"
            }
        )
    }

    fun buildFallbackCandidates(config: NotifixConfig): List<RemoteSource> {
        return when (config.anipSourceMode) {
            AnipSourceMode.GITHUB_OFFICIAL -> {
                FALLBACK_MIRROR_PREFIXES.map { buildMirror(it) }
            }

            AnipSourceMode.GITHUB_MIRROR -> {
                val currentPrefix = normalizeMirrorPrefix(config.anipMirrorPrefix)
                buildList {
                    add(RemoteSource.GitHub(RemoteSource.GITHUB_OFFICIAL_REPO_SLUG))
                    FALLBACK_MIRROR_PREFIXES
                        .filterNot { it == currentPrefix }
                        .forEach { add(buildMirror(it)) }
                }
            }

            AnipSourceMode.CUSTOM_MANIFEST -> emptyList()
        }
    }

    internal fun normalizeMirrorPrefix(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) return null
        return if (trimmed.endsWith("/")) trimmed else "$trimmed/"
    }
}
