package com.notifix.app.hook

import com.notifix.app.data.model.AppRule
import com.notifix.app.data.model.FixStrategyType
import com.notifix.app.data.model.NotifixConfig
import com.notifix.app.data.model.StrategyItem
import org.junit.Assert.assertEquals
import org.junit.Test

class StrategyResolverTest {

    @Test
    fun respectsConfiguredStrategyPriority() {
        val config = NotifixConfig(
            strategies = listOf(
                StrategyItem(FixStrategyType.ANIP_LIBRARY, enabled = true),
                StrategyItem(FixStrategyType.CUSTOM, enabled = true),
                StrategyItem(FixStrategyType.AUTO_MONOCHROME, enabled = true)
            )
        )
        val input = ResolutionInput(
            packageName = "com.tencent.mm",
            opPackageName = "com.tencent.mm",
            isOriginalGrayscale = false,
            hasCustomIcon = true,
            hasAnipIcon = true,
            anipOverlay = false,
            hasLegacyIcon = false
        )

        val decision = StrategyResolver.resolve(config, null, input)
        assertEquals(ResolutionDecision.Apply(FixStrategyType.ANIP_LIBRARY), decision)
    }

    @Test
    fun whitelistedAppSkipsDirectNotificationButHandlesProxyWhenEnabled() {
        val rule = AppRule(packageName = "com.example.app", noHandle = true)
        val directInput = ResolutionInput(
            packageName = "com.example.app",
            opPackageName = "com.example.app",
            isOriginalGrayscale = false,
            hasCustomIcon = false,
            hasAnipIcon = true,
            anipOverlay = false,
            hasLegacyIcon = false
        )
        val proxyInput = directInput.copy(opPackageName = "com.huawei.hwid")

        val enabledConfig = NotifixConfig(alwaysHandleProxyNotice = true)
        assertEquals(ResolutionDecision.Skip, StrategyResolver.resolve(enabledConfig, rule, directInput))
        assertEquals(
            ResolutionDecision.Apply(FixStrategyType.ANIP_LIBRARY),
            StrategyResolver.resolve(enabledConfig, rule, proxyInput)
        )

        val disabledConfig = NotifixConfig(alwaysHandleProxyNotice = false)
        assertEquals(ResolutionDecision.Skip, StrategyResolver.resolve(disabledConfig, rule, proxyInput))
    }

    @Test
    fun skipGrayscaleHonorsAnipOverlayOverride() {
        val input = ResolutionInput(
            packageName = "com.example.gray",
            opPackageName = "com.example.gray",
            isOriginalGrayscale = true,
            hasCustomIcon = false,
            hasAnipIcon = true,
            anipOverlay = true,
            hasLegacyIcon = false
        )

        val respectOverlay = NotifixConfig(skipGrayscale = true, respectAnipOverlay = true)
        assertEquals(
            ResolutionDecision.Apply(FixStrategyType.ANIP_LIBRARY),
            StrategyResolver.resolve(respectOverlay, null, input)
        )

        val ignoreOverlay = NotifixConfig(skipGrayscale = true, respectAnipOverlay = false)
        assertEquals(
            ResolutionDecision.Skip,
            StrategyResolver.resolve(ignoreOverlay, null, input)
        )
    }

    @Test
    fun fallsBackToLegacyIconWhenAnipMissing() {
        val input = ResolutionInput(
            packageName = "com.example.legacy",
            opPackageName = "com.example.legacy",
            isOriginalGrayscale = false,
            hasCustomIcon = false,
            hasAnipIcon = false,
            anipOverlay = false,
            hasLegacyIcon = true
        )
        val decision = StrategyResolver.resolve(NotifixConfig(), null, input)
        assertEquals(
            ResolutionDecision.Apply(FixStrategyType.ANIP_LIBRARY, useLegacyFallback = true),
            decision
        )
    }
}
