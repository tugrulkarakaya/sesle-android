package app.sesle.speech

import java.util.Base64

internal const val AUDIO_SLOT = "__SESLE_AUDIO_BYTES__"

// Base64 has no JSON escapes. Avoid building multiple 12.8 MB strings on a five-minute clip.
internal fun inlineAudio(template: String, wav: ByteArray): ByteArray {
    val slot = template.indexOf(AUDIO_SLOT)
    check(slot >= 0 && slot == template.lastIndexOf(AUDIO_SLOT))
    val prefix = template.substring(0, slot).toByteArray()
    val suffix = template.substring(slot + AUDIO_SLOT.length).toByteArray()
    val encoded = Base64.getEncoder().encode(wav)
    return ByteArray(prefix.size + encoded.size + suffix.size).also {
        prefix.copyInto(it)
        encoded.copyInto(it, prefix.size)
        suffix.copyInto(it, prefix.size + encoded.size)
    }
}
