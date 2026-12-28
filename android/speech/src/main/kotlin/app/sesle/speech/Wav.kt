package app.sesle.speech

import java.nio.ByteBuffer
import java.nio.ByteOrder

const val SAMPLE_RATE = 16_000

fun pcmToWav(pcm: ShortArray, count: Int): ByteArray {
    require(count in 0..pcm.size)
    val buffer = ByteBuffer.allocate(44 + count * 2).order(ByteOrder.LITTLE_ENDIAN)
    buffer.put("RIFF".toByteArray()).putInt(36 + count * 2)
    buffer.put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
    buffer.putInt(SAMPLE_RATE).putInt(SAMPLE_RATE * 2).putShort(2).putShort(16)
    buffer.put("data".toByteArray()).putInt(count * 2)
    buffer.asShortBuffer().put(pcm, 0, count)
    return buffer.array()
}
