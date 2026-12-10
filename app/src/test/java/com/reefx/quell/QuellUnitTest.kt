package com.reefx.quell

import com.reefx.quell.data.local.SizeUnit
import com.reefx.quell.data.local.TempUnit
import com.reefx.quell.ui.FormatUtils
import org.junit.Assert.assertEquals
import org.junit.Test

class QuellUnitTest {

    @Test
    fun formatBytesRespectsUnits() {
        assertEquals("1.0 MiB", FormatUtils.formatBytes(1024L * 1024L, SizeUnit.BINARY_MIB))
        assertEquals("1.0 MB", FormatUtils.formatBytes(1000L * 1000L, SizeUnit.METRIC_MB))
    }

    @Test
    fun formatTempConvertsCelsiusAndFahrenheit() {
        assertEquals("35.0°C", FormatUtils.formatTemp(35f, TempUnit.CELSIUS))
        assertEquals("95.0°F", FormatUtils.formatTemp(35f, TempUnit.FAHRENHEIT))
    }
}
