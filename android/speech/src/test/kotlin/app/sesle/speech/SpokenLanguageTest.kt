package app.sesle.speech

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SpokenLanguageTest {
    private val mixed = "Bonjour, let's review 予算 غدًا."
    private val wav = pcmToWav(shortArrayOf(0, 42, -17), 3)

    @Test fun isoCodesAreStableAndAutoHasNoCode() {
        val expected = mapOf(
            "Auto" to null, "English" to "en", "Turkish" to "tr", "Spanish" to "es",
            "German" to "de", "French" to "fr", "Portuguese" to "pt", "Italian" to "it",
            "Dutch" to "nl", "Arabic" to "ar", "Russian" to "ru", "Hindi" to "hi",
            "Japanese" to "ja", "Korean" to "ko", "Chinese" to "zh",
            "Polish" to "pl", "Swedish" to "sv", "Norwegian" to "no", "Danish" to "da",
            "Finnish" to "fi", "Greek" to "el", "Czech" to "cs", "Hungarian" to "hu",
            "Romanian" to "ro", "Ukrainian" to "uk", "Bulgarian" to "bg", "Croatian" to "hr",
            "Serbian" to "sr", "Slovak" to "sk", "Catalan" to "ca", "Hebrew" to "he",
            "Indonesian" to "id", "Malay" to "ms", "Vietnamese" to "vi", "Thai" to "th",
            "Tamil" to "ta", "Urdu" to "ur"
        )
        assertEquals(expected, SpokenLanguage.entries.associate { it.englishName to it.code })
        assertNull(SpokenLanguage.AUTO.code)
    }

    @Test fun everyMultipartModelUsesItsOwnLanguageFieldOrOmitsItForAuto() {
        for (model in Model.entries.filter { it != Model.LIVE && it.provider !in listOf(Provider.GEMINI, Provider.OPENROUTER, Provider.CLOUDFLARE) }) {
            for (language in SpokenLanguage.entries) {
                val transport = Transport { path, _, _, bytes ->
                    assertEquals("audio/transcriptions", path)
                    val body = String(bytes!!, Charsets.UTF_8)
                    val field = if (model == Model.OPENAI_FULL) "languages[]" else "language"
                    val expected = language.code?.let { "name=\"$field\"\r\n\r\n$it\r\n" }
                    if (expected != null) assertTrue("$model / $language", body.contains(expected))
                    assertFalse("$model / $language", body.removeOnce(expected).contains("name=\"language"))
                    JSONObject().put("text", mixed)
                }
                val provider = adapter(model, transport, "fixture")
                assertEquals(mixed, provider.transcribe(wav, language))
            }
        }
    }

    private fun String.removeOnce(field: String?) = if (field == null) this else replaceFirst(field, "")

    @Test fun geminiReceivesOnlyARecognitionHintAndKeepsMixedScripts() {
        for (model in Model.entries.filter { it.provider == Provider.GEMINI }) {
            for (language in SpokenLanguage.entries) {
                val transport = Transport { path, _, _, bytes ->
                    assertEquals("models/${model.id}:generateContent", path)
                    val system = JSONObject(String(bytes!!)).getJSONObject("systemInstruction")
                        .getJSONArray("parts").getJSONObject(0).getString("text")
                    assertTrue(system.contains("do not translate", ignoreCase = true))
                    assertTrue(system.contains("language spoken"))
                    assertEquals(language == SpokenLanguage.AUTO, system.contains("Detect languages automatically"))
                    if (language == SpokenLanguage.AUTO) assertFalse(system.contains("Primary spoken language"))
                    else assertTrue(system.contains("${language.englishName} (${language.code})"))
                    val part = JSONObject().put("text", JSONObject().put("text", mixed).toString())
                    val content = JSONObject().put("parts", JSONArray().put(part))
                    JSONObject().put("candidates", JSONArray().put(
                        JSONObject().put("content", content).put("finishReason", "STOP")))
                }
                assertEquals(mixed, adapter(model, transport, "fixture").transcribe(wav, language))
            }
        }
    }
}
