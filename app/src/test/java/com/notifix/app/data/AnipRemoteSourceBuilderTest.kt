package com.notifix.app.data

import com.notifix.app.data.model.AnipSourceMode
import com.notifix.app.data.model.NotifixConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnipRemoteSourceBuilderTest {

    @Test
    fun buildsOfficialGitHubSource() {
        val source = AnipRemoteSourceBuilder.build(
            NotifixConfig(anipSourceMode = AnipSourceMode.GITHUB_OFFICIAL)
        )
        assertTrue(source.manifestUrl.contains("BetterAndroid/android-notification-icon-project"))
        assertNull(source.urlResolver)
    }

    @Test
    fun buildsMirrorSourceWithNormalizedTrailingSlash() {
        val source = AnipRemoteSourceBuilder.build(
            NotifixConfig(
                anipSourceMode = AnipSourceMode.GITHUB_MIRROR,
                anipMirrorPrefix = "https://gh-proxy.org"
            )
        )
        val resolver = source.urlResolver
        assertNotNull(resolver)
        val resolved = resolver!!.resolve(
            sourceUrl = "https://github.com/BetterAndroid/android-notification-icon-project/releases/latest/download/anip-release.json",
            tag = null,
            assetName = "anip-release.json"
        )
        assertEquals(
            "https://gh-proxy.org/https://github.com/BetterAndroid/android-notification-icon-project/releases/latest/download/anip-release.json",
            resolved
        )
    }

    @Test
    fun buildsCustomManifestSourceAndFallsBackWhenInvalid() {
        val valid = AnipRemoteSourceBuilder.build(
            NotifixConfig(
                anipSourceMode = AnipSourceMode.CUSTOM_MANIFEST,
                anipCustomManifestUrl = "https://cdn.example.com/anip-release.json"
            )
        )
        assertEquals("https://cdn.example.com/anip-release.json", valid.manifestUrl)

        val fallback = AnipRemoteSourceBuilder.build(
            NotifixConfig(
                anipSourceMode = AnipSourceMode.CUSTOM_MANIFEST,
                anipCustomManifestUrl = "not-a-url"
            )
        )
        assertTrue(fallback.manifestUrl.contains("BetterAndroid/android-notification-icon-project"))
    }
}
