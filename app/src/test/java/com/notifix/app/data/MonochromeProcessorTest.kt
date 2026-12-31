package com.notifix.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MonochromeProcessorTest {

    @Test
    fun detectsGrayscaleAndColorPixelsCorrectly() {
        assertTrue(MonochromeProcessor.isGrayscalePixel(0x00FF0000)) // transparent
        assertTrue(MonochromeProcessor.isGrayscalePixel(0xFFFFFFFF.toInt())) // white
        assertTrue(MonochromeProcessor.isGrayscalePixel(0xFF7F7F7F.toInt())) // gray
        assertFalse(MonochromeProcessor.isGrayscalePixel(0xFF4F46E5.toInt())) // indigo
        assertFalse(MonochromeProcessor.isGrayscalePixel(0xFF2AAE67.toInt())) // wechat green
    }

    @Test
    fun extractsDarkGlyphOnWhiteBackgroundAsWhiteSilhouette() {
        val w = 5
        val h = 5
        val white = 0xFFFFFFFF.toInt()
        val dark = 0xFF101010.toInt()
        val pixels = IntArray(w * h) { white }
        // Place a 3x3 dark glyph in the center
        for (y in 1..3) {
            for (x in 1..3) {
                pixels[y * w + x] = dark
            }
        }

        val out = MonochromeProcessor.extractMonochromePixels(pixels, w, h)
        // Border should become transparent
        assertEquals(0, out[0])
        assertEquals(0, out[w - 1])
        // Center glyph should become solid white
        assertEquals(white, out[2 * w + 2])
    }

    @Test
    fun handlesTinyAndEmptyInputsWithoutCrashing() {
        assertEquals(0, MonochromeProcessor.extractMonochromePixels(IntArray(0), 0, 0).size)
        val onePx = MonochromeProcessor.extractMonochromePixels(intArrayOf(0xFF123456.toInt()), 1, 1)
        assertEquals(1, onePx.size)
    }
}
