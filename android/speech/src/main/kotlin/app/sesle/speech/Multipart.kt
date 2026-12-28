package app.sesle.speech

import java.io.ByteArrayOutputStream
import java.util.UUID

internal fun transcribeMultipart(
    transport: Transport, key: String, model: Model, wav: ByteArray, language: SpokenLanguage
): String {
    val boundary = "sesle-${UUID.randomUUID()}"
    val body = ByteArrayOutputStream(wav.size + 1024)
    fun write(text: String) = body.write(text.toByteArray(Charsets.UTF_8))
    fun field(name: String, value: String) {
        write("--$boundary\r\nContent-Disposition: form-data; name=\"$name\"\r\n\r\n$value\r\n")
    }
    field("model", model.id)
    language.code?.let { field(if (model == Model.OPENAI_FULL) "languages[]" else "language", it) }
    if (model != Model.OPENAI_FULL) {
        field("response_format", "json")
        field("temperature", "0")
    }
    write("--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"ses.wav\"\r\n")
    write("Content-Type: audio/wav\r\n\r\n")
    body.write(wav)
    write("\r\n--$boundary--\r\n")
    val response = transport.request("audio/transcriptions", key, "multipart/form-data; boundary=$boundary",
        body.toByteArray())
    val raw = response.opt("text") as? String ?: throw UserError(SpeechIssue.INVALID_RESPONSE)
    return raw.trim()
}
