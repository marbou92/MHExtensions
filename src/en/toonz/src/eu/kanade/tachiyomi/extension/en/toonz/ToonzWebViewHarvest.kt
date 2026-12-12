package eu.kanade.tachiyomi.extension.en.toonz

import android.webkit.WebResourceResponse
import keiyoushi.utils.runWebView
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okio.Buffer
import kotlin.time.Duration.Companion.seconds

internal object ToonzWebViewHarvest {

    /**
     * Last-resort page harvest: run the reader URL in the repo's
     * window-attached WebView (one Cloudflare pass, then the site's own
     * script renders the pages) and collect every /uploads/chapters/ img
     * source it produces. Resolves once the set stops growing.
     */
    fun runWebViewPages(chapterUrl: String): List<String> {
        val emptyResponse = WebResourceResponse("text/plain", "utf-8", Buffer().inputStream())
        return runCatching {
            runBlocking {
                runWebView<List<String>>(timeout = 90.seconds) {
                    blockImages = true

                    interceptRequest { request ->
                        val url = request.url?.toString() ?: return@interceptRequest emptyResponse
                        val allowed = url.contains("toonz.to") ||
                            url.contains("toonx.to") ||
                            url.contains("challenges.cloudflare.com") ||
                            url.endsWith(".cloudflare.com") ||
                            url.contains("/uploads/chapters/")
                        if (allowed) null else emptyResponse
                    }

                    val collected = LinkedHashSet<String>()
                    var lastSize = 0
                    var stable = 0

                    poll(1.seconds) {
                        evaluateJs(
                            """
                            (function() {
                                var out = [];
                                var nodes = document.querySelectorAll('img[src], img[data-src], link[rel=preload][href]');
                                for (var i = 0; i < nodes.length; i++) {
                                    var u = nodes[i].getAttribute('src') || nodes[i].getAttribute('data-src') || nodes[i].getAttribute('href') || '';
                                    if (u.indexOf('/uploads/chapters/') >= 0) out.push(u.split(' ')[0]);
                                }
                                return JSON.stringify(out);
                            })()
                            """.trimIndent(),
                        ) { value ->
                            runCatching {
                                val payload = Json.decodeFromString<String>(value)
                                val urls = Json.decodeFromString<List<String>>(payload)
                                synchronized(collected) {
                                    urls.forEach { collected.add(it) }
                                    val size = collected.size
                                    stable = if (size > lastSize && size > 0) 0 else stable + 1
                                    lastSize = size
                                    if (size > 0 && stable >= 3) {
                                        resolve(collected.toList())
                                    }
                                }
                            }
                        }
                    }

                    loadUrl(chapterUrl)
                }
            }
        }.getOrElse { emptyList() }
    }
}
