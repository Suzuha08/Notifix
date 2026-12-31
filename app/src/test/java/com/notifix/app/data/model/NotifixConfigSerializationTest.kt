package com.notifix.app.data.model

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class NotifixConfigSerializationTest {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Test
    fun roundTripsSyncPayloadAndNormalizesMissingStrategies() {
        val original = NotifixSyncPayload(
            config = NotifixConfig(
                strategies = listOf(StrategyItem(FixStrategyType.ANIP_LIBRARY, enabled = false)),
                forceMonochromeSmallIcon = true,
                anipSystemVariant = SystemVariantOption.MIOS
            ),
            appRules = mapOf(
                "com.tencent.mm" to AppRule(
                    packageName = "com.tencent.mm",
                    expandHeadsUp = true
                )
            ),
            anipTimestamp = 1760000000000L
        )

        val encoded = json.encodeToString(NotifixSyncPayload.serializer(), original)
        val decoded = json.decodeFromString(NotifixSyncPayload.serializer(), encoded)

        assertEquals(SystemVariantOption.MIOS, decoded.config.anipSystemVariant)
        assertEquals(true, decoded.appRules["com.tencent.mm"]?.expandHeadsUp)
        assertEquals(3, decoded.config.normalizedStrategies().size)
        assertEquals(FixStrategyType.ANIP_LIBRARY, decoded.config.normalizedStrategies().first().type)
        assertEquals(false, decoded.config.normalizedStrategies().first().enabled)
    }
}
