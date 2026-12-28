package ml.puredark.hviewer.http

import ml.puredark.hviewer.beans.Site
import java.util.concurrent.ConcurrentHashMap

/**
 * Rule-driven headers for image hosts that differ from the site's page host.
 *
 * A site rule opts in with flag tokens such as `imageHost:pximg.net`.
 * Its normal `header` / `cookie` fields are then replayed for matching image
 * hosts as well, so anti-hotlink CDNs no longer need hardcoded exceptions.
 */
object ImageHeaderRegistry {
    private data class Policy(val suffix: String, val headers: Map<String, String>)

    private val policies = ConcurrentHashMap<String, Policy>()

    @JvmStatic
    @Synchronized
    fun register(site: Site?) {
        if (site == null) return
        val flag = site.flag ?: return
        val suffixes = flag.split("|")
            .map { it.trim() }
            .filter { it.startsWith("imageHost:") }
            .map { it.substring("imageHost:".length).trim().lowercase() }
            .filter { it.isNotEmpty() }
        if (suffixes.isEmpty()) return

        val headers = LinkedHashMap<String, String>()
        if (!site.cookie.isNullOrEmpty()) headers["Cookie"] = site.cookie
        val header = site.header
        if (!header.isNullOrEmpty()) {
            for (line in header.split(Regex("\\r?\\n"))) {
                val idx = line.indexOf(':')
                if (idx <= 0) continue
                val name = line.substring(0, idx).trim()
                val value = line.substring(idx + 1).trim()
                if (name.isEmpty() || value.isEmpty()) continue
                if (name.equals("Cookie", ignoreCase = true)) {
                    headers["Cookie"] = HViewerHttpClient.mergeCookies(headers["Cookie"], value)
                } else {
                    headers[name] = value
                }
            }
        }
        for (suffix in suffixes) policies[suffix] = Policy(suffix, headers)
    }

    @JvmStatic
    fun headersFor(host: String?): Map<String, String> {
        if (host.isNullOrEmpty()) return emptyMap()
        val h = host.lowercase()
        var best: Policy? = null
        for (policy in policies.values) {
            if (h == policy.suffix || h.endsWith("." + policy.suffix)) {
                if (best == null || policy.suffix.length > best.suffix.length) best = policy
            }
        }
        return best?.headers ?: emptyMap()
    }
}
