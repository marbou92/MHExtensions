package eu.kanade.tachiyomi.extension.en.toonz

import android.content.SharedPreferences
import androidx.preference.ListPreference
import androidx.preference.PreferenceScreen
import androidx.preference.SwitchPreferenceCompat
import eu.kanade.tachiyomi.source.ConfigurableSource
import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.source.model.FilterList
import keiyoushi.annotation.Source
import keiyoushi.network.Fetch
import keiyoushi.network.call
import keiyoushi.network.get
import keiyoushi.network.rateLimit
import keiyoushi.source.KeiSource
import keiyoushi.source.model.MangasPage
import keiyoushi.source.model.Page
import keiyoushi.source.model.SChapter
import keiyoushi.source.model.SManga
import keiyoushi.source.model.SMangaUpdate
import keiyoushi.utils.asJsoup
import keiyoushi.utils.firstInstanceOrNull
import keiyoushi.utils.getPreferencesLazy
import keiyoushi.utils.parseAs
import kotlinx.serialization.Serializable
import okhttp3.Headers
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

@Source
abstract class Toonz :
    KeiSource(),
    ConfigurableSource {

    private val preferences: SharedPreferences by getPreferencesLazy()

    override fun OkHttpClient.Builder.configureClient() = apply {
        connectTimeout(30, TimeUnit.SECONDS)
        readTimeout(60, TimeUnit.SECONDS)
        rateLimit(3)
    }

    // No forced UA: a stored clearance is bound to the UA that solved it.
    override fun Headers.Builder.configureHeaders() = apply {
        removeAll("User-Agent")
    }

    override fun getFilterList(data: kotlinx.serialization.json.JsonElement?): FilterList = FilterList(SortSelect())

    // ========================= Popular & Latest ==========================

    override suspend fun getPopularMangaList(page: Int): MangasPage = browse(page, "popular")

    override suspend fun getLatestMangaList(page: Int): MangasPage = browse(page, "latest")

    private suspend fun browse(page: Int, sort: String): MangasPage {
        val section = catalogPref()
        val document = client.get("$baseUrl/$section/browse?sort=$sort&page=$page", Fetch.DOCUMENT).asJsoup()
        val mangas = document.select("a.block[href^=/$section/]")
            .mapNotNull { a ->
                val href = a.attr("href")
                if (!SERIES_PATH.matches(href)) return@mapNotNull null
                SManga(
                    url = href,
                    title = a.selectFirst("img")?.attr("alt")?.trim().orEmpty()
                        .ifBlank { href.substringAfterLast('/').replace('-', ' ') },
                    thumbnailUrl = a.selectFirst("img")?.attr("abs:src")
                        ?.takeIf { it.contains("/uploads/covers/") },
                )
            }
            .distinctBy { it.url }

        if (mangas.isEmpty()) {
            // The adult catalog now 301s to toonx.to, whose browse grid renders
            // client-side - no SSR cards. The RSC flight payload still carries
            // every card, so recover them from there.
            return toonxFlightParse(document)
        }
        return MangasPage(mangas, mangas.size >= 12)
    }

    /** Parses the toonx.to RSC flight data into browse cards.
     *
     * Card shape in the payload (after unescaping): each card starts with
     * `["$","div","<comicId>",{"className":"group relative"` and contains
     * `"href":"/comic/<slug>","className":"block"`, a cover at
     * `"src":"/uploads/covers/<slug>_thumb.webp"` and the title as the h3's
     * `"children":"<title>"`. */
    private fun toonxFlightParse(document: Document): MangasPage {
        val flight = document.select("script").joinToString("\n") { it.data() }
            .replace("\\\"", "\"")
        val anchor = Regex("""\["\$","div","(\d+)",\{"className":"group relative"""")
        val marks = anchor.findAll(flight).toList()

        val mangas = marks.mapIndexedNotNull { index, match ->
            val start = match.range.last + 1
            val end = marks.getOrNull(index + 1)?.range?.first ?: flight.length
            val card = flight.substring(start, end)

            val slug = Regex("\"href\":\"/comic/([a-z0-9-]+)\",\"className\":\"block\"")
                .find(card)?.groupValues?.get(1) ?: return@mapIndexedNotNull null
            val title = Regex("\"h3\",null,[{]\"className\":\"mt-1\\.5[^\"]*\",\"children\":\"([^\"]+)\"")
                .find(card)?.groupValues?.get(1)
                ?: slug.replace('-', ' ')
            val cover = Regex("\"src\":\"/uploads/covers/([^\"]+)\"")
                .find(card)?.groupValues?.get(1)

            SManga(
                // Absolute url: adult entries live on toonx.to under /adult/.
                url = "https://toonx.to/adult/$slug#${match.groupValues[1]}",
                title = htmlUnescape(title).trim(),
                thumbnailUrl = cover?.let { "https://toonx.to/uploads/$it" },
            )
        }.distinctBy { it.url }

        return MangasPage(mangas, mangas.size >= 12)
    }

    private fun htmlUnescape(text: String): String = org.jsoup.parser.Parser.unescapeEntities(text, false)

    // ============================== Search ===============================

    override suspend fun getSearchMangaList(page: Int, query: String, filters: FilterList): MangasPage {
        if (query.isNotBlank()) {
            return client.get("$baseUrl/api/search?q=${query.trim()}", Fetch.XHR)
                .parseAs<SearchResponse>().toMangasPage()
        }
        return browse(page, filters.firstInstanceOrNull<SortSelect>()?.selected ?: "popular")
    }

    override suspend fun getMangaByUrl(url: okhttp3.HttpUrl): SManga? {
        val path = url.encodedPath
        if (!SERIES_PATH.matches(path)) return null
        val document = client.get("$baseUrl$path", Fetch.DOCUMENT).asJsoup()
        return parseDetails(document, document.location().toHttpUrl().encodedPath)
    }

    // ============================== Details ==============================

    /** Series urls may be absolute (adult entries live on toonx.to). */
    private fun seriesUrl(seriesPath: String): String = if (seriesPath.startsWith("http")) seriesPath else "$baseUrl$seriesPath"

    private suspend fun fetchDetails(manga: SManga): SManga {
        val document = client.get(seriesUrl(manga.url.substringBefore('#')), Fetch.DOCUMENT).asJsoup()
        return parseDetails(document, document.location().toHttpUrl().encodedPath)
    }

    private fun parseDetails(document: Document, path: String): SManga {
        val rawHtml = document.outerHtml()

        val ldJson = document.select("script[type=application/ld+json]")
            .map(Element::data)
            .firstOrNull { it.contains("aggregateRating") || it.contains("creativeWorkStatus") }
        var author: String? = null
        var statusText: String? = null
        var ratingValue: Double? = null
        var ratingCount: Int? = null
        var country: String? = null
        if (ldJson != null) {
            runCatching {
                val ld = ldJson.parseAs<BookSchema>()
                author = ld.author?.mapNotNull { it.name }?.joinToString(", ")?.ifBlank { null }
                statusText = ld.creativeWorkStatus
                ratingValue = ld.aggregateRating?.ratingValue
                ratingCount = ld.aggregateRating?.ratingCount
                country = ld.countryOfOrigin?.name
            }
        }

        // RSC flight data: comicId (needed by the chapters API). The site now
        // exposes it as data-comic-id on the page root; the flight payload is
        // kept as a fallback.
        val comicId = Regex("""data-comic-id="(\d+)"""").find(rawHtml)?.groupValues?.get(1)
            ?: Regex(""""comicId":(\d+),""").find(rawHtml)?.groupValues?.get(1)

        val title = document.selectFirst("h1")?.text()?.trim().orEmpty()

        // Genres from the genre tab links.
        val genres = document.select("a[href^=/genre/]").mapNotNull {
            it.text().trim().takeIf(String::isNotBlank)
        }.distinct()

        val synopsis = document.selectFirst("p.mt-2")?.text()?.trim().orEmpty()
            .ifBlank {
                document.select("p").mapNotNull { it.text() }
                    .firstOrNull { it.length > 120 }
                    .orEmpty()
            }

        val cover = document.selectFirst("img[src*=/uploads/covers/]")?.attr("abs:src")
            ?: document.selectFirst("link[rel=preload][imageSrcSet*=covers]")?.attr("href")
                ?.substringBefore(' ')

        val latestChapter = Regex(""""latest":\{"id":\d+,"chapterNumber":"([0-9.]+)"""")
            .find(rawHtml)?.groupValues?.get(1)
            ?.trimEnd('0')?.trimEnd('.')

        val stars = ratingValue?.let { toStars(it) }
        val infoLine = if (showExtraInfoPref()) {
            buildList {
                country?.let { add("**Origin:** $it") }
                latestChapter?.takeIf { it.isNotBlank() }?.let { add("**Chapters:** $it") }
                ratingCount?.takeIf { it > 0 }?.let { add("**$it ratings**") }
                statusText?.let {
                    add("**Status:** ${it.replaceFirstChar { c -> c.uppercase(Locale.ROOT) }}")
                }
            }.joinToString(" · ")
        } else {
            ""
        }

        val desc = buildString {
            val position = scorePositionPref()
            if (position == "top" && stars != null) {
                append(stars, "\n")
                if (infoLine.isNotEmpty()) append(infoLine, "\n\n")
            }
            if (position == "none" && infoLine.isNotEmpty()) append(infoLine, "\n\n")

            append(synopsis)

            if (showAltNamesPref()) {
                val alt = Regex(""""alternateName":"([^"]{2,120})"""").find(rawHtml)
                    ?.groupValues?.get(1)
                if (!alt.isNullOrBlank() && !alt.equals(title, ignoreCase = true)) {
                    if (isNotEmpty()) append("\n\n")
                    append("Alternative names:\n")
                    alt.split(';').mapNotNull { it.trim().takeIf(String::isNotBlank) }
                        .forEach { append("• $it\n") }
                }
            }

            if (position == "end" && stars != null) {
                if (isNotEmpty()) append("\n\n")
                append(stars)
                if (infoLine.isNotEmpty()) append("\n", infoLine)
            }
        }.trim()

        val status = when (statusText?.lowercase(Locale.ROOT)) {
            "ongoing", "releasing" -> SManga.Status.ONGOING
            "completed", "finished" -> SManga.Status.COMPLETED
            "hiatus" -> SManga.Status.ON_HIATUS
            "cancelled", "canceled", "discontinued" -> SManga.Status.CANCELLED
            else -> SManga.Status.UNKNOWN
        }

        return SManga(
            url = if (comicId != null) "$path#$comicId" else path,
            title = title,
            author = author,
            artist = null,
            genres = genres,
            status = status,
            thumbnailUrl = cover,
            description = desc.ifBlank { null },
        )
    }

    override suspend fun getMangaUpdate(
        manga: SManga,
        chapters: List<SChapter>,
        fetchDetails: Boolean,
        fetchChapters: Boolean,
    ): SMangaUpdate = SMangaUpdate(
        manga = { if (fetchDetails) fetchDetails(manga) else manga },
        chapters = { if (fetchChapters) fetchChapterList(manga) else chapters },
    )

    override fun getMangaUrl(manga: SManga): String = seriesUrl(manga.url.substringBefore('#'))

    // ============================= Chapters ==============================

    private suspend fun fetchChapterList(manga: SManga): List<SChapter> {
        val seriesPath = manga.url.substringBefore('#')
        // The chapters API needs the numeric comic id. NEVER depend on
        // mangaDetailsParse having run first: on the very first open from
        // Browse the url is a bare path (Mihon does not copy the details url
        // back onto the entry it fetches chapters with), which throws
        // "Open the manga details once to refresh this entry" - reported as
        // "chapter list not loading". Resolve the id from the series page
        // itself whenever the fragment is missing.
        val fragment = manga.url.substringAfter('#', "")
        val comicId = fragment.takeIf { it.isNotEmpty() && it.all(Char::isDigit) }
            ?: resolveComicId(seriesPath)
            ?: throw Exception("Could not resolve the series id — open the manga details once and try again")
        // Both hosts share the same chapters API path.
        val apiHost = if (seriesPath.startsWith("http")) {
            "https://" + seriesPath.removePrefix("https://").substringBefore('/')
        } else {
            baseUrl
        }
        val data = client.get("$apiHost/api/comics/$comicId/chapters", Fetch.XHR).parseAs<ChaptersResponse>()
        return data.chapters.map { dto ->
            // The slug IS the page segment ("chapter-12", "chapter-15.01") -
            // the reader page lives at {series}/{slug}. The old
            // "$seriesPath/chapter/{slug}" produced /chapter/chapter-12,
            // which 404s on the site and killed every page fetch.
            SChapter(
                url = "$seriesPath/${dto.slug}",
                name = buildChapterName(dto),
                number = dto.chapterNumber.toDoubleOrNull(),
                dateUpload = dto.date?.parseDate() ?: 0L,
            )
        }
    }

    private suspend fun resolveComicId(seriesPath: String): String? {
        val document = client.get(seriesUrl(seriesPath), Fetch.DOCUMENT).asJsoup()
        run {
            document.selectFirst("[data-comic-id]")?.attr("data-comic-id")
                ?: Regex(""""comicId":(\d+),""").find(document.outerHtml())?.groupValues?.get(1)
        }
    }

    private fun buildChapterName(dto: ChapterDto): String = buildString {
        val number = dto.chapterNumber.trimEnd('0').trimEnd('.')
        append("Chapter ", number)
        dto.title?.takeIf(String::isNotBlank)?.let { append(": ", it) }
    }

    // =============================== Pages ===============================
    //
    // The reader server-renders only the first handful of <img> tags and
    // lazy-loads the rest, and the site's own pageCount metadata overshoots
    // (its value would produce dead links). So: take the image URL pattern
    // from the embedded tags, then binary-probe how far the file sequence
    // actually goes (~10 HEAD requests per chapter, not one per page).

    override suspend fun getPageList(chapter: SChapter): List<Page> {
        val chapterUrl = if (chapter.url.startsWith("http")) chapter.url else "$baseUrl${chapter.url}"
        val response = client.get(chapterUrl, Fetch.DOCUMENT)
        val raw = response.use { it.body.string() }
        val document = raw.asJsoup(chapterUrl)

        val embedded = (
            document.select("img[src^=/uploads/chapters/]").map { it.attr("src") } +
                document.select("link[rel=preload][href^=/uploads/chapters/]").map { it.attr("href") }
            )
            .map { it.substringBefore(' ') }
            .distinct()

        val scanned = if (embedded.isEmpty()) {
            // Flight/JSON payloads escape " as \" and / as \/. Normalize
            // before scanning, and strip srcset-style trailing descriptors.
            CHAPTER_IMAGE_REGEX.findAll(raw.replace("\\/", "/").replace("\\\"", "\""))
                .map { it.groupValues[1].substringBefore(' ').trim() }
                .filter { it.isNotBlank() }
                .distinct()
                .toList()
        } else {
            emptyList()
        }

        val harvested = if (embedded.isEmpty() && scanned.isEmpty()) {
            ToonzWebViewHarvest.runWebViewPages(chapterUrl)
        } else {
            emptyList()
        }

        val urls = (embedded + scanned + harvested)
            .map { it.substringBefore(' ') }
            .distinct()
            .sorted()
        if (urls.isEmpty()) throw Exception("No page images found — the chapter may be unavailable")

        val first = urls.first()
        val prefix = first.substringBeforeLast('/') + '/'
        val ext = first.substringAfterLast('.', "webp")
        val firstIndex = first.substringAfterLast('/').substringBeforeLast('.').toIntOrNull() ?: 1
        val width = first.substringAfterLast('/').substringBeforeLast('.').length.coerceAtLeast(1)

        fun pageUrl(n: Int): String = "$prefix${n.toString().padStart(width, '0')}.$ext"

        suspend fun exists(n: Int): Boolean = runCatching {
            val request = Request.Builder()
                .url(pageUrl(n))
                .headers(headers)
                .head()
                .build()
            client.call(request).use { it.isSuccessful }
        }.getOrDefault(false)

        // Exponential probe for the first missing index, then binary descent.
        var hi = 1
        while (hi <= MAX_PAGES && exists(hi)) hi *= 2
        val last = if (hi > MAX_PAGES) {
            MAX_PAGES
        } else {
            var lo = hi / 2
            while (hi - lo > 1) {
                val mid = (lo + hi) / 2
                if (exists(mid)) lo = mid else hi = mid
            }
            lo
        }

        if (last < firstIndex) {
            // Pattern probing found nothing beyond the embedded tags - use
            // those directly rather than showing an empty reader.
            return urls.mapIndexed { index, url ->
                Page(index, imageUrl = if (url.startsWith("http")) url else "$baseUrl$url")
            }
        }

        val pageOrigin = chapterUrl.toHttpUrl().let { "${it.scheme}://${it.host}" }
        return (1..last).mapIndexed { index, _ -> Page(index, imageUrl = "$pageOrigin${pageUrl(index + 1)}") }
    }

    // ============================ Preferences ============================

    private fun catalogPref(): String = preferences.getString(PREF_CATALOG, "manhwa") ?: "manhwa"
    private fun showExtraInfoPref() = preferences.getBoolean(PREF_EXTRA_INFO, true)
    private fun showAltNamesPref() = preferences.getBoolean(PREF_ALT_NAMES, true)
    private fun scorePositionPref() = preferences.getString(PREF_SCORE_POSITION, "top") ?: "top"

    override fun setupPreferenceScreen(screen: PreferenceScreen) {
        ListPreference(screen.context).apply {
            key = PREF_CATALOG
            title = "Browse section"
            summary = "%s"
            entries = arrayOf("Manhwa", "Manga", "Adult")
            entryValues = arrayOf("manhwa", "manga", "adult")
            setDefaultValue("manhwa")
        }.let(screen::addPreference)

        SwitchPreferenceCompat(screen.context).apply {
            key = PREF_EXTRA_INFO
            title = "Show extra info in description"
            summary = "Origin, chapter count and ratings below the score"
            setDefaultValue(true)
        }.let(screen::addPreference)

        SwitchPreferenceCompat(screen.context).apply {
            key = PREF_ALT_NAMES
            title = "Show alternative names"
            summary = "Append alternative titles to the description when available"
            setDefaultValue(true)
        }.let(screen::addPreference)

        ListPreference(screen.context).apply {
            key = PREF_SCORE_POSITION
            title = "Score position"
            summary = "%s"
            entries = arrayOf("Top of description", "Bottom of description", "Hidden")
            entryValues = arrayOf("top", "end", "none")
            setDefaultValue("top")
        }.let(screen::addPreference)
    }

    // ============================= Helpers ===============================

    private fun toStars(rating: Double): String {
        val full = (rating / 2).toInt().coerceIn(0, 5)
        return "★".repeat(full) + "☆".repeat(5 - full) + " $rating"
    }

    private fun String?.parseDate(): Long = runCatching {
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)
        fmt.timeZone = TimeZone.getTimeZone("UTC")
        fmt.parse(this.orEmpty().substringBefore('.'))?.time ?: 0L
    }.getOrDefault(0L)

    companion object {
        /** Matches /uploads/chapters/… image paths in any markup shape. */
        private val CHAPTER_IMAGE_REGEX = Regex(
            """(?:https?://[^\s"'<>\\]+)?/uploads/chapters/[^\s"'<>\\]+\.(?:webp|jpg|jpeg|png|avif|gif)""",
            RegexOption.IGNORE_CASE,
        )

        /** Cap for the binary page-count probe (defensive: no chapter is 500 pages). */
        private const val MAX_PAGES = 500

        private val SERIES_PATH = Regex("""^/(manga|manhwa|adult)/[a-z0-9-]+$""")

        private const val PREF_CATALOG = "pref_catalog"
        private const val PREF_EXTRA_INFO = "pref_extra_info"
        private const val PREF_ALT_NAMES = "pref_alt_names"
        private const val PREF_SCORE_POSITION = "pref_score_position"
    }
}

// ================================ DTOs ==================================

@Serializable
internal class SearchResponse(
    val total: Int = 0,
    val results: List<SearchResult> = emptyList(),
) {
    fun toMangasPage() = MangasPage(
        mangas = results.map { r ->
            SManga(
                url = "/${r.type}/${r.slug}",
                title = r.title,
                thumbnailUrl = r.coverThumb?.let { "https://toonz.to/uploads/$it" },
                author = r.authors?.joinToString(", ")?.ifBlank { null },
            )
        },
        hasNextPage = false,
    )
}

@Serializable
internal class SearchResult(
    val id: Long,
    val title: String,
    val slug: String,
    @kotlinx.serialization.SerialName("cover_thumb") val coverThumb: String? = null,
    val type: String = "manhwa",
    val authors: List<String>? = null,
)

@Serializable
internal class ChaptersResponse(val chapters: List<ChapterDto> = emptyList())

@Serializable
internal class ChapterDto(
    val id: Long,
    @kotlinx.serialization.SerialName("chapterNumber") val chapterNumber: String,
    val title: String? = null,
    val slug: String,
    @kotlinx.serialization.SerialName("pageCount") val pageCount: Int = 0,
    val date: String? = null,
)

@Serializable
internal class BookSchema(
    val author: List<SchemaPerson>? = null,
    @kotlinx.serialization.SerialName("creativeWorkStatus") val creativeWorkStatus: String? = null,
    @kotlinx.serialization.SerialName("countryOfOrigin") val countryOfOrigin: SchemaCountry? = null,
    @kotlinx.serialization.SerialName("aggregateRating") val aggregateRating: SchemaRating? = null,
)

@Serializable
internal class SchemaPerson(val name: String? = null)

@Serializable
internal class SchemaCountry(val name: String? = null)

@Serializable
internal class SchemaRating(
    @kotlinx.serialization.SerialName("ratingValue") val ratingValue: Double? = null,
    @kotlinx.serialization.SerialName("ratingCount") val ratingCount: Int? = null,
)

// =============================== Filters ================================

internal class SortSelect(state: Int = 0) :
    Filter.Select<String>(
        "Sort",
        arrayOf("Popular", "Latest", "Top rated", "Trending", "Most favorited"),
        state,
    ) {
    val selected: String
        get() = when (state) {
            1 -> "latest"
            2 -> "top-rated"
            3 -> "trending"
            4 -> "most-favorited"
            else -> "popular"
        }
}
