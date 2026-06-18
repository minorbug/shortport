package com.shortport.radio.kiwi

/**
 * Stateful IMA ADPCM decoder. KiwiSDR streams 4-bit IMA ADPCM (low nibble first)
 * which decodes to 16-bit signed PCM at 12 kHz. Predictor/index carry across frames,
 * so keep one instance per audio WebSocket. ~standard algorithm.
 */
class ImaAdpcm {
    private var predictor = 0
    private var index = 0

    fun reset() { predictor = 0; index = 0 }

    /** Decode ADPCM bytes → PCM16. Output length = input length * 2 (two nibbles per byte). */
    fun decode(input: ByteArray, offset: Int = 0, len: Int = input.size - offset): ShortArray {
        val out = ShortArray(len * 2)
        var o = 0
        for (i in offset until offset + len) {
            val b = input[i].toInt() and 0xFF
            out[o++] = step(b and 0x0F)
            out[o++] = step((b shr 4) and 0x0F)
        }
        return out
    }

    private fun step(code: Int): Short {
        val s = STEP[index]
        var diff = s shr 3
        if (code and 4 != 0) diff += s
        if (code and 2 != 0) diff += s shr 1
        if (code and 1 != 0) diff += s shr 2
        predictor = if (code and 8 != 0) (predictor - diff) else (predictor + diff)
        predictor = predictor.coerceIn(-32768, 32767)
        index = (index + INDEX[code]).coerceIn(0, 88)
        return predictor.toShort()
    }

    companion object {
        private val INDEX = intArrayOf(-1, -1, -1, -1, 2, 4, 6, 8, -1, -1, -1, -1, 2, 4, 6, 8)
        private val STEP = intArrayOf(
            7, 8, 9, 10, 11, 12, 13, 14, 16, 17, 19, 21, 23, 25, 28, 31, 34, 37, 41, 45,
            50, 55, 60, 66, 73, 80, 88, 97, 107, 118, 130, 143, 157, 173, 190, 209, 230, 253,
            279, 307, 337, 371, 408, 449, 494, 544, 598, 658, 724, 796, 876, 963, 1060, 1166,
            1282, 1411, 1552, 1707, 1878, 2066, 2272, 2499, 2749, 3024, 3327, 3660, 4026, 4428,
            4871, 5358, 5894, 6484, 7132, 7845, 8630, 9493, 10442, 11487, 12635, 13899, 15289,
            16818, 18500, 20350, 22385, 24623, 27086, 29794, 32767,
        )
    }
}
