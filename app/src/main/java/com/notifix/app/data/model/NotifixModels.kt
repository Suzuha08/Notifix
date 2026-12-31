package com.notifix.app.data.model

import com.highcapable.anip.sdk.type.SystemVariant
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class FixStrategyType {
    @SerialName("custom")
    CUSTOM,

    @SerialName("anip_library")
    ANIP_LIBRARY,

    @SerialName("auto_monochrome")
    AUTO_MONOCHROME
}

@Serializable
data class StrategyItem(
    val type: FixStrategyType,
    val enabled: Boolean = true
)

@Serializable
enum class SystemVariantOption {
    @SerialName("none")
    NONE,

    @SerialName("common")
    COMMON,

    @SerialName("mios")
    MIOS,

    @SerialName("coloros")
    COLOROS;

    fun toAnipVariant(): SystemVariant? = when (this) {
        NONE -> null
        COMMON -> SystemVariant.COMMON
        MIOS -> SystemVariant.MIOS
        COLOROS -> SystemVariant.COLOROS
    }
}

@Serializable
enum class AnipSourceMode {
    @SerialName("github_official")
    GITHUB_OFFICIAL,

    @SerialName("github_mirror")
    GITHUB_MIRROR,

    @SerialName("custom_manifest")
    CUSTOM_MANIFEST
}

@Serializable
data class NotifixConfig(
    val strategies: List<StrategyItem> = defaultStrategies(),
    val skipGrayscale: Boolean = false,
    val respectAnipOverlay: Boolean = true,
    val applyAnipColor: Boolean = true,
    val alwaysHandleProxyNotice: Boolean = true,
    val forceMonochromeSmallIcon: Boolean = true,
    val showColoredIcons: Boolean = false,
    val expandAllNotice: Boolean = false,
    val anipSystemVariant: SystemVariantOption = SystemVariantOption.COMMON,
    val anipSourceMode: AnipSourceMode = AnipSourceMode.GITHUB_OFFICIAL,
    val anipMirrorPrefix: String = "https://gh-proxy.org/",
    val anipCustomManifestUrl: String = ""
) {
    fun normalizedStrategies(): List<StrategyItem> {
        val seen = LinkedHashSet<FixStrategyType>()
        val result = mutableListOf<StrategyItem>()
        for (item in strategies) {
            if (seen.add(item.type)) {
                result += item
            }
        }
        for (type in FixStrategyType.entries) {
            if (seen.add(type)) {
                result += StrategyItem(type = type, enabled = true)
            }
        }
        return result
    }

    companion object {
        fun defaultStrategies(): List<StrategyItem> = listOf(
            StrategyItem(FixStrategyType.CUSTOM, enabled = true),
            StrategyItem(FixStrategyType.ANIP_LIBRARY, enabled = true),
            StrategyItem(FixStrategyType.AUTO_MONOCHROME, enabled = true)
        )
    }
}

@Serializable
data class AppRule(
    val packageName: String,
    val customIconBase64: String? = null,
    val noHandle: Boolean = false,
    val expandHeadsUp: Boolean = false,
    val expandStatusBar: Boolean = false
) {
    val hasCustomIcon: Boolean
        get() = !customIconBase64.isNullOrBlank()

    val isDefault: Boolean
        get() = !hasCustomIcon && !noHandle && !expandHeadsUp && !expandStatusBar
}

@Serializable
data class LegacyIconEntry(
    val packageName: String,
    val appName: String = "",
    val iconBase64: String,
    val iconColor: String? = null
)

@Serializable
data class NotifixSyncPayload(
    val version: Int = 2,
    val config: NotifixConfig = NotifixConfig(),
    val appRules: Map<String, AppRule> = emptyMap(),
    val legacyIcons: Map<String, LegacyIconEntry> = emptyMap(),
    val anipTimestamp: Long = 0L
)
