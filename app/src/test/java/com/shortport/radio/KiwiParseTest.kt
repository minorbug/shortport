package com.shortport.radio

import com.shortport.radio.kiwi.ImaAdpcm
import com.shortport.radio.kiwi.parseDirectory
import com.shortport.radio.kiwi.resample
import com.shortport.radio.kiwi.wfSampleToDbm
import com.shortport.radio.kiwi.wfSampleToUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KiwiParseTest {
    @Test fun dbmEndpoints() {
        assertEquals(-13, wfSampleToDbm(255))
        assertEquals(-268, wfSampleToDbm(0))
    }

    @Test fun unitClampsAndScales() {
        assertEquals(1f, wfSampleToUnit(255, -110, -20), 1e-4f) // -13 dBm > max → 1
        assertEquals(0f, wfSampleToUnit(0, -110, -20), 1e-4f)   // -268 dBm < min → 0
        assertTrue(wfSampleToUnit(180, -110, -20) in 0f..1f)
    }

    @Test fun resampleAveragesAndPreserves() {
        assertEquals(listOf(1f, 1f), resample(floatArrayOf(1f, 1f, 1f, 1f), 2).toList())
        assertEquals(listOf(0f, 1f), resample(floatArrayOf(0f, 0f, 1f, 1f), 2).toList())
        assertEquals(4, resample(floatArrayOf(1f, 2f, 3f, 4f), 4).size)
    }

    @Test fun directoryParse() {
        // mirrors rx-tx.info/map-sdr-points block structure
        fun entry(name: String, host: String, type: String) =
            "<h3>$name</h3>\n<a href=\"http://$host/\" rel=\"nofollow\">http://$host/</a><br />" +
                "<b>US</b>: City<br />$type</div>"
        val html = entry("Alpha | Town", "a.com:8073", "KiwiSDR") +
            entry("WebThing | NY", "web.example:8901", "WebSDR") +    // non-Kiwi → skip
            entry("Gamma", "g.com", "KiwiSDR")                        // no port → default :8073
        val s = parseDirectory(html)
        assertEquals(2, s.size)                       // WebSDR skipped
        assertEquals("Alpha", s[0].name)
        assertEquals("Town", s[0].location)
        assertEquals("a.com:8073", s[0].host)
        assertEquals("Gamma", s[1].name)
        assertEquals("g.com:8073", s[1].host)         // port defaulted
    }

    @Test fun adpcmLengthAndReset() {
        val d = ImaAdpcm()
        val out = d.decode(byteArrayOf(0x12, 0x34, 0x56))
        assertEquals(6, out.size)  // 2 samples per byte
        d.reset()
    }
}
