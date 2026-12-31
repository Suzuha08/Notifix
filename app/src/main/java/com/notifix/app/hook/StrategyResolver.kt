package com.notifix.app.hook

import com.notifix.app.data.model.AppRule
import com.notifix.app.data.model.FixStrategyType
import com.notifix.app.data.model.NotifixConfig

data class ResolutionInput(
    val packageName: String,
    val opPackageName: String,
    val isOriginalGrayscale: Boolean,
    val hasCustomIcon: Boolean,
    val hasAnipIcon: Boolean,
    val anipOverlay: Boolean,
    val hasLegacyIcon: Boolean
)

sealed interface ResolutionDecision {
    data object Skip : ResolutionDecision
    data class Apply(val strategy: FixStrategyType, val useLegacyFallback: Boolean = false) : ResolutionDecision
}

/**
 * Pure strategy resolver shared between SystemUI hooks and unit tests.
 */
object StrategyResolver {

    fun resolve(
        config: NotifixConfig,
        rule: AppRule?,
        input: ResolutionInput
    ): ResolutionDecision {
        // 1. Whitelist check (respecting alwaysHandleProxyNotice for HMS/MiPush/FCM proxy notifications)
        if (rule != null && rule.noHandle) {
            val isProxyPush = input.opPackageName.isNotEmpty() && input.opPackageName != input.packageName
            if (!isProxyPush || !config.alwaysHandleProxyNotice) {
                return ResolutionDecision.Skip
            }
        }

        // 2. Skip-grayscale check (unless ANIP explicitly marks this package as overlay=true and config honors it)
        val allowAnipOverlayOverride =
            config.respectAnipOverlay && input.hasAnipIcon && input.anipOverlay
        if (config.skipGrayscale && input.isOriginalGrayscale && !allowAnipOverlayOverride) {
            return ResolutionDecision.Skip
        }

        // 3. Walk enabled strategies in configured priority order
        for (item in config.normalizedStrategies()) {
            if (!item.enabled) continue
            when (item.type) {
                FixStrategyType.CUSTOM -> {
                    if (input.hasCustomIcon) {
                        return ResolutionDecision.Apply(FixStrategyType.CUSTOM)
                    }
                }

                FixStrategyType.ANIP_LIBRARY -> {
                    if (input.hasAnipIcon) {
                        return ResolutionDecision.Apply(FixStrategyType.ANIP_LIBRARY)
                    }
                    if (input.hasLegacyIcon) {
                        return ResolutionDecision.Apply(
                            strategy = FixStrategyType.ANIP_LIBRARY,
                            useLegacyFallback = true
                        )
                    }
                }

                FixStrategyType.AUTO_MONOCHROME -> {
                    if (!input.isOriginalGrayscale) {
                        return ResolutionDecision.Apply(FixStrategyType.AUTO_MONOCHROME)
                    }
                }
            }
        }

        return ResolutionDecision.Skip
    }
}
