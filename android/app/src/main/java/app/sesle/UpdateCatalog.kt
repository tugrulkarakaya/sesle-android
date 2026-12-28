package app.sesle

import app.sesle.speech.validRouterEditor
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.time.LocalDate
import java.util.Base64

/** Data only. Protocols, hosts, credentials and saved routes are never read from this feed. */
internal data class UpdateCatalog(
    val revision: Int,
    val ratesDate: LocalDate,
    val writers: Map<String, Pair<Double, Double>?>,
    val audio: Map<String, Pair<Double, Double>>
) {
    companion object {
        @Volatile var active: UpdateCatalog? = null
        private const val CATALOG_PUBLIC_PIN = "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAED8S3b+MF986auIBnzri5oelxckDs4SF3bOHFkHIVhvztWj6OZNwZhKZqlCsUh1ujBsLudEzQEL+sXB8IltBqQg=="

        fun verify(envelope: String, build: Int = BuildConfig.VERSION_CODE): UpdateCatalog {
            require(envelope.length <= 65536)
            val json = JSONObject(envelope)
            val raw = Base64.getDecoder().decode(json.getString("payload"))
            val signature = Base64.getDecoder().decode(json.getString("signature"))
            val key = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(CATALOG_PUBLIC_PIN)))
            val verifier = Signature.getInstance("SHA256withECDSA")
            verifier.initVerify(key)
            verifier.update(raw)
            require(verifier.verify(signature))
            return parse(JSONObject(raw.toString(Charsets.UTF_8)), build)
        }

        private fun JSONObject.supports(build: Int): Boolean {
            val range = optJSONObject("android") ?: return false
            val min = range.getInt("min")
            val max = if (range.has("max")) range.getInt("max") else Int.MAX_VALUE
            require(min in 1..max)
            return build in min..max
        }

        private fun JSONArray.pair(): Pair<Double, Double> {
            require(length() == 2)
            fun price(i: Int) = getDouble(i).also { require(it in 0.0..10000.0) }
            return price(0) to price(1)
        }

        internal fun parse(json: JSONObject, build: Int): UpdateCatalog {
            require(json.getInt("schema") == 1 && json.getJSONObject("builds").supports(build))
            val revision = json.getInt("revision")
            require(revision > 0)
            val writers = linkedMapOf<String, Pair<Double, Double>?>()
            val items = json.getJSONArray("openRouterWriters")
            require(items.length() in 1..64)
            val seen = mutableSetOf<String>()
            for (index in 0 until items.length()) {
                val row = items.getJSONObject(index)
                val id = row.getString("id")
                require(validRouterEditor(id) && seen.add(id))
                if (row.getString("capability") != "chat-v1") continue
                if (row.has("builds") && !row.getJSONObject("builds").supports(build)) continue
                writers[id] = if (row.has("usdPerMillion")) row.getJSONArray("usdPerMillion").pair() else null
            }
            require(writers.isNotEmpty())
            val audio = json.getJSONObject("audioUSDPerHour")
            val prices = audio.keys().asSequence().associateWith { id ->
                audio.getJSONArray(id).pair().also { require(it.first <= it.second) }
            }
            return UpdateCatalog(revision, LocalDate.parse(json.getString("ratesDate")), writers, prices)
        }
    }
}

internal object AndroidReleases {
    private val tag = Regex("""(?:android-)?v(0|[1-9][0-9]{0,7})\.(0|[1-9][0-9]{0,7})\.(0|[1-9][0-9]{0,7})""")
    private fun version(name: String) = tag.matchEntire(name)?.destructured?.let { (a, b, c) ->
        Triple(a.toInt(), b.toInt(), c.toInt())
    }
    private val order = compareBy<Triple<Int, Int, Int>>({ it.first }, { it.second }, { it.third })

    fun newer(name: String, installed: String = BuildConfig.VERSION_NAME): Boolean {
        val candidate = version(name) ?: return false
        val current = version("v$installed") ?: return false
        return order.compare(candidate, current) > 0
    }

    fun latest(body: String): String {
        val releases = JSONArray(body)
        var best = ""
        for (i in 0 until releases.length()) {
            val item = releases.getJSONObject(i)
            if (item.getBoolean("draft") || item.getBoolean("prerelease")) continue
            val name = item.getString("tag_name")
            val candidate = version(name) ?: continue
            if (best.isEmpty() || order.compare(candidate, checkNotNull(version(best))) > 0) best = name
        }
        return best
    }
}
