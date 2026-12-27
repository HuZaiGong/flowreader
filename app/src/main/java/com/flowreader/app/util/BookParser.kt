package com.flowreader.app.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.flowreader.app.domain.model.Book
import com.flowreader.app.domain.model.BookFormat
import com.flowreader.app.domain.model.Chapter
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import java.io.*
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import javax.inject.Inject
import javax.inject.Singleton

sealed class ParseProgress {
    object Starting : ParseProgress()
    data class Reading(val bytesRead: Long, val totalBytes: Long) : ParseProgress()
    object Parsing : ParseProgress()
    object Saving : ParseProgress()
    object Complete : ParseProgress()
    data class Error(val message: String) : ParseProgress()
}

data class BookParseResult(
    val book: Book,
    val chapters: List<Chapter>,
    val pdfPageCount: Int = 0,
    val pdfFilePath: String? = null
)

@Singleton
class BookParser @Inject constructor(
    @ApplicationContext private val context: Context
) {
    // Keep chapter rows safely below Android CursorWindow limits. Large TXT/Markdown
    // files without headings used to be stored as one huge chapter and could crash
    // when Room read the content back for the reader screen.
    private val maxChapterChars = 8_000

    /** Single EPUB XHTML entry cap; a pathological 100MB+ book must not blow up memory. */
    private val maxChapterReadBytes = 16L * 1024 * 1024

    /** Single embedded image cap; oversized art is skipped instead of loaded. */
    private val maxSingleImageBytes = 24L * 1024 * 1024

    /** Whole-document cap for TXT / Markdown / FB2 / MOBI single-file formats. */
    private val maxWholeFileBytes = 128L * 1024 * 1024

    /**
     * Cap for copying a whole container (EPUB / CBZ) or an arbitrary picked file into cache or
     * `filesDir/books`. Deliberately larger than [maxWholeFileBytes]: a legitimate comic archive
     * or image-heavy EPUB can exceed the single-document limit, but nothing should be allowed to
     * write until the disk is full.
     */
    private val maxContainerBytes = 256L * 1024 * 1024

    /**
     * Cap for EPUB structural metadata (`META-INF/container.xml`, the OPF). Both are a few KB in
     * any real book; the limit exists because they are attacker-controlled entries that used to be
     * read with an unbounded `readText()`.
     */
    private val maxMetadataBytes = 4L * 1024 * 1024

    /** EPUB image extraction limits: a zip bomb must not fill internal storage. */
    private val maxEpubImages = 1_000
    private val maxEpubTotalImageBytes = maxContainerBytes
    private val maxEpubTotalTextBytes = maxWholeFileBytes
    private val maxEpubChapters = 20_000
    private val maxEpubArchiveEntries = 50_000
    private val maxHtmlNestingDepth = 100

    private data class EpubManifestItem(
        val id: String,
        val href: String,
        val archivePath: String?,
        val mediaType: String,
        val properties: String
    )

    suspend fun parseBook(uri: Uri): Result<BookParseResult> = withContext(Dispatchers.IO) {
        try {
            val inputStream = context.contentResolver.openInputStream(uri)
                ?: return@withContext Result.failure(Exception("无法打开文件"))

            val fileName = getFileName(uri)
            val format = detectFormat(fileName)
            val fileSize = getFileSize(uri)

            when (format) {
                BookFormat.EPUB -> parseEpubStream(inputStream, fileName, fileSize)
                BookFormat.TXT -> parseTxtStream(inputStream, fileName, fileSize)
                BookFormat.MARKDOWN -> parseMarkdownStream(inputStream, fileName, fileSize)
                BookFormat.PDF -> {
                    val result = parsePdfStream(uri, fileName, fileSize)
                    result.map { it.copy(book = it.book.copy(coverPath = extractPdfCover(uri))) }
                }
                BookFormat.FB2 -> parseFb2Stream(inputStream, fileName, fileSize)
                BookFormat.MOBI -> parseMobiStream(inputStream, fileName, fileSize)
                BookFormat.COMIC -> parseComicImageStream(inputStream, fileName, fileSize)
                BookFormat.UNKNOWN -> {
                    if (fileName.endsWith(".zip", ignoreCase = true) || fileName.endsWith(".cbz", ignoreCase = true)) {
                        parseComicZipStream(inputStream, fileName, fileSize)
                    } else {
                        Result.failure(Exception("不支持的格式: $format"))
                    }
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun parseBookWithProgress(uri: Uri) = flow {
        emit(ParseProgress.Starting)

        try {
            context.contentResolver.openInputStream(uri)?.use { inputStream ->
                val fileName = getFileName(uri)
                val format = detectFormat(fileName)
                val fileSize = getFileSize(uri)

                when (format) {
                    BookFormat.EPUB -> {
                        emit(ParseProgress.Reading(0, fileSize))
                        val result = parseEpubStream(inputStream, fileName, fileSize)
                        emit(ParseProgress.Parsing)
                        result
                    }
                    BookFormat.TXT -> {
                        emit(ParseProgress.Reading(0, fileSize))
                        val result = parseTxtStream(inputStream, fileName, fileSize)
                        emit(ParseProgress.Parsing)
                        result
                    }
                    BookFormat.PDF -> {
                        emit(ParseProgress.Reading(0, fileSize))
                        inputStream.close()
                        val result = parsePdfStream(uri, fileName, fileSize)
                        emit(ParseProgress.Parsing)
                        result
                    }
                    BookFormat.MARKDOWN -> {
                        emit(ParseProgress.Reading(0, fileSize))
                        val result = parseMarkdownStream(inputStream, fileName, fileSize)
                        emit(ParseProgress.Parsing)
                        result
                    }
                    BookFormat.FB2 -> {
                        emit(ParseProgress.Reading(0, fileSize))
                        val result = parseFb2Stream(inputStream, fileName, fileSize)
                        emit(ParseProgress.Parsing)
                        result
                    }
                    BookFormat.MOBI -> {
                        emit(ParseProgress.Reading(0, fileSize))
                        val result = parseMobiStream(inputStream, fileName, fileSize)
                        emit(ParseProgress.Parsing)
                        result
                    }
                    BookFormat.COMIC -> {
                        emit(ParseProgress.Reading(0, fileSize))
                        val result = parseComicImageStream(inputStream, fileName, fileSize)
                        emit(ParseProgress.Parsing)
                        result
                    }
                    BookFormat.UNKNOWN -> {
                        emit(ParseProgress.Reading(0, fileSize))
                        val result = if (fileName.endsWith(".zip", ignoreCase = true) || fileName.endsWith(".cbz", ignoreCase = true)) {
                            parseComicZipStream(inputStream, fileName, fileSize)
                        } else {
                            Result.failure(Exception("不支持的格式: $format"))
                        }
                        emit(ParseProgress.Parsing)
                        result
                    }
                }.onSuccess {
                    emit(ParseProgress.Complete)
                }.onFailure {
                    emit(ParseProgress.Error(it.message ?: "解析失败"))
                }
            } ?: throw Exception("无法打开文件")
        } catch (e: Exception) {
            emit(ParseProgress.Error(e.message ?: "解析失败"))
        }
    }.flowOn(Dispatchers.IO)

    private fun detectFormat(fileName: String): BookFormat {
        return detectFormatStatic(fileName)
    }

    companion object {
        fun detectFormatStatic(fileName: String): BookFormat {
            return when {
                fileName.endsWith(".epub", ignoreCase = true) -> BookFormat.EPUB
                fileName.endsWith(".txt", ignoreCase = true) -> BookFormat.TXT
                fileName.endsWith(".pdf", ignoreCase = true) -> BookFormat.PDF
                fileName.endsWith(".md", ignoreCase = true) || fileName.endsWith(".markdown", ignoreCase = true) -> BookFormat.MARKDOWN
                fileName.endsWith(".fb2", ignoreCase = true) || fileName.endsWith(".fb2.zip", ignoreCase = true) -> BookFormat.FB2
                // .azw is DRM-free MOBI; an encrypted one is rejected by MobiParser, not decrypted.
                fileName.endsWith(".mobi", ignoreCase = true) ||
                    fileName.endsWith(".prc", ignoreCase = true) ||
                    fileName.endsWith(".azw", ignoreCase = true) -> BookFormat.MOBI
                isComicImageName(fileName) -> BookFormat.COMIC
                fileName.endsWith(".cbz", ignoreCase = true) -> BookFormat.UNKNOWN
                else -> BookFormat.UNKNOWN
            }
        }

        fun isComicImageName(fileName: String): Boolean {
            val lower = fileName.lowercase(Locale.ROOT)
            return lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") || lower.endsWith(".webp")
        }

        fun naturalComicSortKey(name: String): List<String> =
            Regex("\\d+|\\D+").findAll(name.lowercase(Locale.ROOT)).map { match ->
                val value = match.value
                value.toLongOrNull()?.toString()?.padStart(12, '0') ?: value
            }.toList()

        private const val BUFFER_SIZE = 8192

        private val RASTER_IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp")

        /**
         * Resolves an EPUB href against the archive directory containing the referring document.
         * Handles URL-encoded names, fragments/queries, `.`/`..` segments, and rejects paths that
         * escape the archive root. Manifest hrefs are relative to the OPF; chapter image `src`
         * values are relative to the XHTML file, which is why both used to fail to match.
         */
        internal fun resolveEpubPath(baseDir: String, href: String): String? {
            val decoded = decodeEpubHrefPath(href).replace('\\', '/')
            if (decoded.isBlank() || decoded.startsWith("/")) return null
            val normalizedBase = baseDir.replace('\\', '/').trim('/')
            val combined = if (normalizedBase.isEmpty()) decoded else "$normalizedBase/$decoded"
            return normalizeArchivePath(combined)
        }

        private fun decodeEpubHrefPath(href: String): String {
            val end = href.indexOfFirst { it == '#' || it == '?' }
            val raw = if (end >= 0) href.substring(0, end) else href
            if ('%' !in raw) return raw
            val result = StringBuilder(raw.length)
            val bytes = ByteArrayOutputStream()
            fun flushBytes() {
                if (bytes.size() > 0) {
                    result.append(String(bytes.toByteArray(), Charsets.UTF_8))
                    bytes.reset()
                }
            }
            var i = 0
            while (i < raw.length) {
                val ch = raw[i]
                if (ch == '%' && i + 2 < raw.length) {
                    val high = Character.digit(raw[i + 1], 16)
                    val low = Character.digit(raw[i + 2], 16)
                    if (high >= 0 && low >= 0) {
                        bytes.write((high shl 4) or low)
                        i += 3
                        continue
                    }
                }
                flushBytes()
                result.append(ch)
                i++
            }
            flushBytes()
            return result.toString()
        }

        private fun normalizeArchivePath(path: String): String? {
            val normalized = path.replace('\\', '/')
            if (normalized.isEmpty() || normalized.startsWith("/")) return null
            val segments = ArrayDeque<String>()
            for (segment in normalized.split('/')) {
                when (segment) {
                    "", "." -> Unit
                    ".." -> {
                        if (segments.isEmpty()) return null
                        segments.removeLast()
                    }
                    else -> segments.addLast(segment)
                }
            }
            return if (segments.isEmpty()) null else segments.joinToString("/")
        }

        internal fun epubImageExtension(href: String, mediaType: String): String {
            val path = decodeEpubHrefPath(href)
            val ext = path.substringAfterLast('.', "").lowercase(Locale.ROOT)
            if (ext in RASTER_IMAGE_EXTENSIONS) return ext
            return when (mediaType.substringBefore(';').trim().lowercase(Locale.ROOT)) {
                "image/jpeg", "image/jpg" -> "jpg"
                "image/png" -> "png"
                "image/webp" -> "webp"
                "image/gif" -> "gif"
                "image/bmp", "image/x-ms-bmp" -> "bmp"
                "image/svg+xml" -> "svg"
                else -> if (ext.length in 1..5 && ext.all { it.isLetterOrDigit() }) ext else "img"
            }
        }

        internal fun isRenderableEpubImage(href: String, mediaType: String): Boolean {
            val normalizedMediaType = mediaType.substringBefore(';').trim()
            val extension = epubImageExtension(href, mediaType)
            if (extension == "svg" || normalizedMediaType.equals("image/svg+xml", ignoreCase = true)) {
                return false
            }
            if (normalizedMediaType.startsWith("image/", ignoreCase = true)) return true
            return extension in RASTER_IMAGE_EXTENSIONS
        }

        /**
         * Reads the whole stream into memory up to [limit] bytes; null when the stream is larger
         * (the caller then skips the entry or fails the parse with a clear message).
         *
         * `internal` rather than private so `BookParserCapsTest` can drive the limit with a few
         * bytes instead of a 256MB fixture. The instance members of the same name delegate here;
         * they exist only so the ~10 call sites read unchanged.
         */
        internal fun readCappedBytes(stream: InputStream, limit: Long): ByteArray? {
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(BUFFER_SIZE)
            var total = 0L
            while (true) {
                val read = stream.read(buffer)
                if (read <= 0) break
                total += read
                if (total > limit) return null
                output.write(buffer, 0, read)
            }
            return output.toByteArray()
        }

        internal fun readCappedText(stream: InputStream, limit: Long): String? =
            readCappedBytes(stream, limit)?.toString(Charsets.UTF_8)

        /**
         * Streams [source] into [target], returning the byte count, or **-1** once more than [limit]
         * bytes have been read. The partial file is left on disk deliberately: every caller either
         * deletes it in a `finally` or, in `copyFileToInternal`'s case, deletes it explicitly — the
         * cap cannot know which. A caller that ignores -1 ships a truncated book.
         */
        internal fun copyCapped(source: InputStream, target: File, limit: Long): Long {
            var total = 0L
            val buffer = ByteArray(BUFFER_SIZE)
            FileOutputStream(target).use { output ->
                while (true) {
                    val read = source.read(buffer)
                    if (read <= 0) break
                    total += read
                    if (total > limit) return -1
                    output.write(buffer, 0, read)
                }
            }
            return total
        }
    }

    /**
     * The display name the picker reports, resolved off the main thread. Callers need this before
     * parsing to tell a book apart from a `.zip` of books.
     */
    suspend fun displayName(uri: Uri): String = withContext(Dispatchers.IO) { getFileName(uri) }

    /**
     * `ContentResolver.query` returns nothing for `file://` URIs, which is how batch-extracted ZIP
     * entries and OPDS downloads arrive. Falling back to the path keeps their titles and sizes
     * real instead of every one of them importing as "未知书籍" with size 0.
     */
    private fun getFileName(uri: Uri): String {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val displayNameIndex = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (displayNameIndex >= 0) {
                    cursor.getString(displayNameIndex)?.takeIf { it.isNotBlank() }?.let {
                        return ImportFileName.sanitize(it)
                    }
                }
            }
        }
        return ImportFileName.sanitize(uri.lastPathSegment?.substringAfterLast('/'))
    }

    private fun getFileSize(uri: Uri): Long {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val sizeIndex = cursor.getColumnIndex(android.provider.OpenableColumns.SIZE)
                if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                    val size = cursor.getLong(sizeIndex)
                    if (size > 0) return size
                }
            }
        }
        return uri.path?.let { path -> File(path).takeIf { it.isFile }?.length() } ?: 0L
    }

    private fun parseEpubStream(inputStream: InputStream, fileName: String, fileSize: Long): Result<BookParseResult> {
        val tempFile = File.createTempFile("temp_epub_parse_", ".zip", context.cacheDir)
        var imageDir: File? = null
        return try {
            // Capped copy: the per-entry limits below only apply once the archive is on disk, so an
            // unbounded copy here was the way to fill the disk regardless of them.
            val copied = inputStream.use { input -> copyCapped(input, tempFile, maxContainerBytes) }
            if (copied < 0) {
                return Result.failure(Exception("文件过大：EPUB 超过 ${maxContainerBytes / 1024 / 1024}MB 上限"))
            }

            val title = fileName.removeSuffixIgnoreCase(".epub")
            val chapters = mutableListOf<Chapter>()
            var author = "未知作者"
            var description = ""
            var coverPath: String? = null

            ZipFile(tempFile).use { zip ->
                // Index archive entries by a normalized path so hrefs can resolve case-insensitively
                // when unambiguous. Case-insensitive lookup is read-only; writes below always use
                // generated names inside our own directory.
                val entriesByPath = mutableMapOf<String, ZipEntry>()
                val entriesByLowerPath = mutableMapOf<String, ZipEntry>()
                val ambiguousLowerPaths = mutableSetOf<String>()
                var archiveEntryCount = 0
                zip.entries().asSequence().filter { !it.isDirectory }.forEach { entry ->
                    archiveEntryCount++
                    if (archiveEntryCount > maxEpubArchiveEntries) {
                        throw IllegalArgumentException("EPUB 条目过多")
                    }
                    val normalized = normalizeArchivePath(entry.name) ?: return@forEach
                    if (normalized !in entriesByPath) entriesByPath[normalized] = entry
                    val lower = normalized.lowercase(Locale.ROOT)
                    if (lower !in ambiguousLowerPaths) {
                        val existing = entriesByLowerPath[lower]
                        if (existing == null) {
                            entriesByLowerPath[lower] = entry
                        } else if (normalizeArchivePath(existing.name) != normalized) {
                            entriesByLowerPath.remove(lower)
                            ambiguousLowerPaths.add(lower)
                        }
                    }
                }
                fun findEntry(path: String): ZipEntry? {
                    entriesByPath[path]?.let { return it }
                    val lower = path.lowercase(Locale.ROOT)
                    return if (lower in ambiguousLowerPaths) null else entriesByLowerPath[lower]
                }

                val containerEntry = findEntry("META-INF/container.xml") ?: return@use
                // container.xml and the OPF are small by spec, but "by spec" is exactly what a
                // hostile archive ignores — both are entries an attacker fully controls.
                val containerText = zip.getInputStream(containerEntry).use {
                    readCappedText(it, maxMetadataBytes)
                } ?: return@use
                val containerXml = Jsoup.parse(containerText)
                val opfPath = resolveEpubPath(
                    "",
                    containerXml.select("rootfile").firstOrNull()?.attr("full-path").orEmpty()
                ) ?: return@use

                val opfEntry = findEntry(opfPath) ?: return@use
                val opfText = zip.getInputStream(opfEntry).use { readCappedText(it, maxMetadataBytes) } ?: return@use
                val opfDoc = Jsoup.parse(opfText)

                opfDoc.select("creator").firstOrNull()?.let { author = it.text() }
                opfDoc.select("description").firstOrNull()?.let { description = it.text() }

                val opfBaseDir = opfPath.substringBeforeLast('/', "")
                val manifestItems = opfDoc.select("manifest > item").map { item ->
                    val href = item.attr("href")
                    EpubManifestItem(
                        id = item.attr("id"),
                        href = href,
                        archivePath = resolveEpubPath(opfBaseDir, href),
                        mediaType = item.attr("media-type"),
                        properties = item.attr("properties")
                    )
                }
                val itemMap = mutableMapOf<String, String>()
                manifestItems.forEach { item ->
                    val path = item.archivePath
                    if (item.id.isNotEmpty() && path != null) itemMap[item.id] = path
                }
                val spineRefs = opfDoc.select("spine > itemref").mapNotNull { ref -> itemMap[ref.attr("idref")] }

                val savedImages = mutableMapOf<String, String>()
                val savedImagesByLowerPath = mutableMapOf<String, String>()
                val ambiguousSavedImages = mutableSetOf<String>()
                var imageCount = 0
                var totalImageBytes = 0L

                fun saveImage(archivePath: String, href: String, mediaType: String, entry: ZipEntry): String? {
                    savedImages[archivePath]?.let { return it }
                    if (imageCount >= maxEpubImages) return null
                    val remaining = maxEpubTotalImageBytes - totalImageBytes
                    if (remaining <= 0) return null
                    val limit = minOf(maxSingleImageBytes, remaining)
                    val bytes = zip.getInputStream(entry).use { readCappedBytes(it, limit) }
                    if (bytes == null) {
                        // Charge the attempted budget: repeated zip-bomb entries must exhaust the
                        // cap instead of each decompressing up to 24MB forever.
                        totalImageBytes += limit
                        return null
                    }
                    if (bytes.isEmpty()) return null
                    val directory = imageDir ?: run {
                        val parent = File(context.filesDir, "epub_images")
                        if (!parent.exists() && !parent.mkdirs() && !parent.isDirectory) return null
                        val created = File(parent, "book_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}")
                        if (!created.mkdirs() && !created.isDirectory) return null
                        imageDir = created
                        created
                    }
                    val extension = epubImageExtension(href, mediaType)
                    val target = File(directory, "img_${imageCount}.$extension")
                    try {
                        FileOutputStream(target).use { it.write(bytes) }
                    } catch (e: Exception) {
                        target.delete()
                        return null
                    }
                    imageCount++
                    totalImageBytes += bytes.size
                    val absolutePath = target.absolutePath
                    savedImages[archivePath] = absolutePath
                    val actualPath = normalizeArchivePath(entry.name)
                    if (actualPath != null && actualPath != archivePath) {
                        savedImages.putIfAbsent(actualPath, absolutePath)
                    }
                    listOfNotNull(archivePath, actualPath).distinct().forEach { key ->
                        val lower = key.lowercase(Locale.ROOT)
                        if (lower !in ambiguousSavedImages) {
                            val existing = savedImagesByLowerPath[lower]
                            if (existing == null) {
                                savedImagesByLowerPath[lower] = absolutePath
                            } else if (existing != absolutePath) {
                                savedImagesByLowerPath.remove(lower)
                                ambiguousSavedImages.add(lower)
                            }
                        }
                    }
                    return absolutePath
                }

                manifestItems.forEach { item ->
                    val archivePath = item.archivePath ?: return@forEach
                    if (!isRenderableEpubImage(item.href, item.mediaType)) return@forEach
                    val imageEntry = findEntry(archivePath) ?: return@forEach
                    saveImage(archivePath, item.href, item.mediaType, imageEntry)
                }

                // Prefer the EPUB3 cover-image property, then EPUB2 <meta name="cover">, then a
                // conventional cover id/href. All candidates share the same extracted image store.
                val coverMetaId = opfDoc.select("meta[name=cover]").firstOrNull()?.attr("content")
                val coverCandidates = listOf(
                    manifestItems.firstOrNull { item ->
                        item.properties.split(Regex("\\s+")).any { it == "cover-image" }
                    },
                    coverMetaId?.takeIf { it.isNotBlank() }?.let { id -> manifestItems.firstOrNull { it.id == id } },
                    manifestItems.firstOrNull { item ->
                        item.id.contains("cover", ignoreCase = true) || item.href.contains("cover", ignoreCase = true)
                    }
                )
                coverPath = coverCandidates.asSequence()
                    .filterNotNull()
                    .mapNotNull { item -> item.archivePath?.let { savedImages[it] } }
                    .firstOrNull()
                if (coverPath == null) {
                    val fallback = entriesByPath.entries.firstOrNull { (path, _) ->
                        path.contains("cover", ignoreCase = true) && isRenderableEpubImage(path, "")
                    }
                    if (fallback != null) {
                        val normalizedPath = normalizeArchivePath(fallback.key) ?: fallback.key
                        coverPath = saveImage(normalizedPath, fallback.key, "", fallback.value)
                    }
                }

                var chapterIndex = 0
                var totalChapterBytes = 0L
                for (chapterPath in spineRefs) {
                    if (chapters.size >= maxEpubChapters) break
                    val remainingText = maxEpubTotalTextBytes - totalChapterBytes
                    if (remainingText <= 0) break
                    val entry = findEntry(chapterPath) ?: continue
                    val limit = minOf(maxChapterReadBytes, remainingText)
                    val htmlBytes = zip.getInputStream(entry).use { readCappedBytes(it, limit) }
                    if (htmlBytes == null) {
                        totalChapterBytes += limit
                        continue
                    }
                    totalChapterBytes += htmlBytes.size
                    val htmlText = htmlBytes.toString(Charsets.UTF_8)
                    val htmlDoc = Jsoup.parse(htmlText)
                    htmlDoc.outputSettings().syntax(org.jsoup.nodes.Document.OutputSettings.Syntax.xml)
                    htmlDoc.select("script, style, nav").remove()

                    val chapterBaseDir = chapterPath.substringBeforeLast('/', "")
                    val bodyText = htmlToFormattedText(
                        element = htmlDoc.body(),
                        resolveImage = { archivePath ->
                            savedImages[archivePath]
                                ?: savedImagesByLowerPath[archivePath.lowercase(Locale.ROOT)]
                        },
                        baseDir = chapterBaseDir
                    ).trim()
                    if (bodyText.isBlank()) continue

                    val chapterTitle = htmlDoc.select("title").firstOrNull()?.text()
                        ?: "第 ${chapterIndex + 1} 章"

                    chapterIndex = appendChunkedChapter(
                        chapters = chapters,
                        title = chapterTitle,
                        content = bodyText,
                        startPosition = 0,
                        startIndex = chapterIndex
                    )
                }
            }

            if (chapters.isEmpty()) {
                imageDir?.deleteRecursively()
                imageDir = null
                return Result.failure(Exception("未找到可解析的章节内容"))
            }

            Result.success(
                BookParseResult(
                    book = Book(
                        title = title,
                        author = author,
                        filePath = "",
                        coverPath = coverPath,
                        description = description,
                        fileSize = fileSize,
                        format = BookFormat.EPUB,
                        totalChapters = chapters.size
                    ),
                    chapters = chapters
                )
            )
        } catch (e: Exception) {
            imageDir?.deleteRecursively()
            Result.failure(e)
        } finally {
            // Every exit path deletes it, including the early failure returns above. Before v56.6.2
            // only the success path did, so a malformed EPUB left its full-size copy in cacheDir on
            // each attempt.
            tempFile.delete()
        }
    }

    private fun extractPdfCover(uri: Uri): String? {
        return try {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    if (renderer.pageCount > 0) {
                        renderer.openPage(0).use { page ->
                            val bitmap = Bitmap.createBitmap(
                                page.width * 2,
                                page.height * 2,
                                Bitmap.Config.ARGB_8888
                            )
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                            val coversDir = File(context.filesDir, "covers")
                            if (!coversDir.exists()) {
                                coversDir.mkdirs()
                            }

                            val fileName = "pdf_cover_${System.currentTimeMillis()}.jpg"
                            val file = File(coversDir, fileName)

                            FileOutputStream(file).use { fos ->
                                bitmap.compress(Bitmap.CompressFormat.JPEG, 80, fos)
                            }

                            bitmap.recycle()
                            file.absolutePath
                        }
                    } else null
                }
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun htmlToFormattedText(
        element: Element,
        resolveImage: (String) -> String?,
        baseDir: String = "",
        depth: Int = 0
    ): String {
        if (depth > maxHtmlNestingDepth) return ""
        val sb = StringBuilder()
        for (node in element.childNodes()) {
            when (node) {
                is TextNode -> {
                    val text = node.text()
                    if (text.isNotBlank()) sb.append(text)
                }
                is Element -> {
                    val tag = node.tagName()
                    fun recurse(child: Element) = htmlToFormattedText(child, resolveImage, baseDir, depth + 1)
                    when {
                        tag == "br" -> sb.appendLine()
                        tag.startsWith("h") && tag.length == 2 && tag[1] in '1'..'6' -> {
                            sb.appendLine()
                            sb.append("## ")
                            sb.append(recurse(node))
                            sb.appendLine()
                        }
                        tag == "b" || tag == "strong" -> {
                            sb.append("**")
                            sb.append(recurse(node))
                            sb.append("**")
                        }
                        tag == "i" || tag == "em" -> {
                            sb.append("*")
                            sb.append(recurse(node))
                            sb.append("*")
                        }
                        tag == "img" || tag == "image" -> {
                            val src = if (tag == "img") {
                                node.attr("src")
                            } else {
                                node.attr("href").ifBlank { node.attr("xlink:href") }.ifBlank {
                                    node.attributes().firstOrNull { it.key.endsWith("href", ignoreCase = true) }?.value.orEmpty()
                                }
                            }
                            val savedPath = resolveEpubPath(baseDir, src)?.let(resolveImage)
                            if (savedPath != null) {
                                // Blank lines on both sides keep inline images as standalone
                                // paragraphs/blocks in both scroll and paged rendering.
                                sb.append("\n\n[IMG:$savedPath]\n\n")
                            }
                        }
                        tag == "p" || tag == "div" -> {
                            val inner = recurse(node).trim()
                            if (inner.isNotBlank()) {
                                sb.appendLine(inner)
                                sb.appendLine()
                            }
                        }
                        tag == "span" || tag == "a" || tag == "li" -> {
                            sb.append(recurse(node))
                        }
                        tag == "ul" || tag == "ol" -> {
                            sb.appendLine()
                            sb.append(recurse(node))
                            sb.appendLine()
                        }
                        else -> {
                            sb.append(recurse(node))
                        }
                    }
                }
            }
        }
        return sb.toString()
    }

    private fun parseTxtStream(inputStream: InputStream, fileName: String, fileSize: Long): Result<BookParseResult> {
        return try {
            val text = inputStream.readCappedTextNotNull(maxWholeFileBytes)

            val title = fileName.removeSuffix(".txt")
            val chapters = mutableListOf<Chapter>()

            val lines = text.lines()
            val chapterPattern = Regex("^(第[一二三四五六七八九十\\d]+[章节卷部分篇]|#|Chapter|CHAPTER)\\s*.*")

            var currentChapterTitle = "前言"
            var currentContent = StringBuilder()
            var chapterIndex = 0

            for (line in lines) {
                val trimmedLine = line.trim()
                if (chapterPattern.containsMatchIn(trimmedLine) && trimmedLine.length < 100) {
                    if (currentContent.isNotBlank()) {
                        chapterIndex = appendChunkedChapter(
                            chapters = chapters,
                            title = currentChapterTitle,
                            content = currentContent.toString().trim(),
                            startPosition = 0,
                            startIndex = chapterIndex
                        )
                    }
                    currentChapterTitle = trimmedLine
                    currentContent = StringBuilder()
                } else {
                    currentContent.appendLine(line)
                }
            }

            if (currentContent.isNotBlank()) {
                appendChunkedChapter(
                    chapters = chapters,
                    title = currentChapterTitle,
                    content = currentContent.toString().trim(),
                    startPosition = 0,
                    startIndex = chapterIndex
                )
            }

            if (chapters.isEmpty()) {
                appendChunkedChapter(
                    chapters = chapters,
                    title = "全部内容",
                    content = text,
                    startPosition = 0
                )
            }

            Result.success(
                BookParseResult(
                    book = Book(
                        title = title,
                        author = "未知作者",
                        filePath = "",
                        fileSize = fileSize,
                        format = BookFormat.TXT,
                        totalChapters = chapters.size
                    ),
                    chapters = chapters
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun saveCoverImage(imageData: ByteArray, bookTitle: String): String? {
        return try {
            val coversDir = File(context.filesDir, "covers")
            if (!coversDir.exists()) {
                coversDir.mkdirs()
            }

            // Unique names: non-ASCII titles all collapsed to underscores and overwrote each other.
            val safeTitle = bookTitle.replace(Regex("[^a-zA-Z0-9]"), "_").take(40).trim('_').ifBlank { "cover" }
            val fileName = "${safeTitle}_${UUID.randomUUID()}.jpg"
            val file = File(coversDir, fileName)

            FileOutputStream(file).use { fos ->
                fos.write(imageData)
            }

            file.absolutePath
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Copies the picked file into `filesDir/books`.
     *
     * [preferredName] exists to close a TOCTOU window: a `ContentResolver` query is not guaranteed
     * to return the same `DISPLAY_NAME` twice, and a hostile provider can answer `good.epub` while
     * the format is being detected and `../../databases/flowreader_db` when the bytes are finally
     * written. Callers that already resolved a name pass it here so one name governs the whole
     * import. Re-querying is only a fallback for callers that never had one.
     *
     * The name is sanitized and the resolved path is re-checked for containment either way — an
     * unsafe name fails the copy rather than being silently rewritten.
     */
    fun copyFileToInternal(uri: Uri, preferredName: String? = null): String? {
        return try {
            val booksDir = File(context.filesDir, "books")
            if (!booksDir.exists()) {
                booksDir.mkdirs()
            }

            val fileName = preferredName ?: getFileName(uri)
            val file = ImportFileName.resolveWithin(booksDir, fileName) ?: return null

            val written = context.contentResolver.openInputStream(uri)?.use { input ->
                copyCapped(input, file, maxContainerBytes)
            } ?: return null

            if (written < 0) {
                file.delete()
                return null
            }

            file.absolutePath
        } catch (e: Exception) {
            null
        }
    }

    private fun parsePdfStream(uri: Uri, fileName: String, fileSize: Long): Result<BookParseResult> {
        return try {
            // Pass the name resolved once in parseBook(); re-querying here would reopen the
            // TOCTOU window that copyFileToInternal's preferredName exists to close.
            val internalPath = copyFileToInternal(uri, fileName)
                ?: return Result.failure(Exception("无法保存PDF文件"))

            val pageCount = context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    renderer.pageCount
                }
            } ?: 0

            val title = fileName.removeSuffix(".pdf")

            val chapters = (0 until pageCount).map { pageIndex ->
                Chapter(
                    bookId = 0,
                    index = pageIndex,
                    title = "第 ${pageIndex + 1} 页",
                    content = "",
                    startPosition = pageIndex,
                    endPosition = pageIndex
                )
            }

            Result.success(
                BookParseResult(
                    book = Book(
                        title = title,
                        author = "未知作者",
                        filePath = internalPath,
                        fileSize = fileSize,
                        format = BookFormat.PDF,
                        totalChapters = pageCount
                    ),
                    chapters = chapters,
                    pdfPageCount = pageCount,
                    pdfFilePath = internalPath
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun parseComicImageStream(inputStream: InputStream, fileName: String, fileSize: Long): Result<BookParseResult> {
        return try {
            val title = fileName.substringBeforeLast('.')
            val directory = File(context.filesDir, "comics/${System.currentTimeMillis()}_${sanitizeFileName(title)}")
            if (!directory.mkdirs() && !directory.isDirectory) {
                return Result.failure(Exception("无法创建漫画目录"))
            }
            val image = File(directory, uniqueComicFileName(fileName, 0))
            // A single standalone comic page is still just an image: same 24MB ceiling as an
            // embedded one, instead of an unbounded copy straight to internal storage.
            val written = inputStream.use { input -> copyCapped(input, image, maxSingleImageBytes) }
            if (written < 0) {
                directory.deleteRecursively()
                return Result.failure(Exception("图片过大：超过 ${maxSingleImageBytes / 1024 / 1024}MB 上限"))
            }

            val chapter = comicChapter(index = 0, title = "第 1 页", imagePath = image.absolutePath)
            Result.success(
                BookParseResult(
                    book = Book(
                        title = title,
                        author = "未知作者",
                        filePath = directory.absolutePath,
                        coverPath = image.absolutePath,
                        fileSize = fileSize,
                        format = BookFormat.COMIC,
                        totalChapters = 1
                    ),
                    chapters = listOf(chapter),
                    pdfFilePath = directory.absolutePath
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun parseComicZipStream(inputStream: InputStream, fileName: String, fileSize: Long): Result<BookParseResult> {
        val tempFile = File(context.cacheDir, "temp_comic_${System.currentTimeMillis()}.zip")
        return try {
            // ZipImportRules caps entry count and per-entry size once the archive is open; without a
            // cap on the archive copy itself, a single huge CBZ filled the cache before any of that
            // ran.
            val copied = inputStream.use { input -> copyCapped(input, tempFile, maxContainerBytes) }
            if (copied < 0) {
                return Result.failure(Exception("文件过大：压缩包超过 ${maxContainerBytes / 1024 / 1024}MB 上限"))
            }

            val title = fileName.removeSuffixIgnoreCase(".zip").removeSuffixIgnoreCase(".cbz")
            val directory = File(context.filesDir, "comics/${System.currentTimeMillis()}_${sanitizeFileName(title)}")
            if (!directory.mkdirs() && !directory.isDirectory) {
                return Result.failure(Exception("无法创建漫画目录"))
            }

            val imageEntries = ZipFile(tempFile).use { zip ->
                zip.entries().asSequence()
                    .filter { !it.isDirectory }
                    .mapNotNull { entry -> ZipImportRules.safeComicImageName(entry.name, isDirectory = false)?.let { entry.name to it } }
                    .sortedWith { left, right -> compareNatural(left.second, right.second) }
                    .take(ZipImportRules.MAX_ENTRIES)
                    .toList()
            }
            if (imageEntries.isEmpty()) {
                directory.deleteRecursively()
                return Result.failure(Exception("压缩包中没有支持的图片"))
            }

            val images = mutableListOf<File>()
            ZipFile(tempFile).use { zip ->
                imageEntries.forEachIndexed { index, (entryName, name) ->
                    val target = File(directory, uniqueComicFileName(name, index))
                    val entry = zip.getEntry(entryName) ?: return@forEachIndexed
                    val written = zip.getInputStream(entry).use { input -> copyCapped(input, target, ZipImportRules.MAX_ENTRY_BYTES) }
                    if (written > 0) images.add(target) else target.delete()
                }
            }
            if (images.isEmpty()) {
                directory.deleteRecursively()
                return Result.failure(Exception("压缩包中的图片超过大小限制"))
            }

            val chapters = images.mapIndexed { index, image -> comicChapter(index, "第 ${index + 1} 页", image.absolutePath) }
            Result.success(
                BookParseResult(
                    book = Book(
                        title = title.ifBlank { fileName.substringBeforeLast('.') },
                        author = "未知作者",
                        filePath = directory.absolutePath,
                        coverPath = images.firstOrNull()?.absolutePath,
                        fileSize = fileSize,
                        format = BookFormat.COMIC,
                        totalChapters = chapters.size
                    ),
                    chapters = chapters,
                    pdfFilePath = directory.absolutePath
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            tempFile.delete()
        }
    }

    private fun comicChapter(index: Int, title: String, imagePath: String): Chapter =
        Chapter(
            bookId = 0,
            index = index,
            title = title,
            content = "[COMIC:$imagePath]",
            startPosition = index,
            endPosition = index + 1
        )

    private fun readCappedBytes(stream: InputStream, limit: Long): ByteArray? = Companion.readCappedBytes(stream, limit)

    private fun readCappedText(stream: InputStream, limit: Long): String? = Companion.readCappedText(stream, limit)

    private fun InputStream.readCappedTextNotNull(limit: Long): String =
        readCappedText(this, limit) ?: throw IllegalStateException("文件过大：超过 ${limit / 1024 / 1024}MB 上限")

    private fun InputStream.readCappedBytesNotNull(limit: Long): ByteArray =
        readCappedBytes(this, limit) ?: throw IllegalStateException("文件过大：超过 ${limit / 1024 / 1024}MB 上限")

    private fun copyCapped(source: InputStream, target: File, limit: Long): Long = Companion.copyCapped(source, target, limit)

    private fun uniqueComicFileName(name: String, index: Int): String {
        val extension = name.substringAfterLast('.', "jpg").lowercase(Locale.ROOT).takeIf { it.length <= 5 } ?: "jpg"
        return index.toString().padStart(5, '0') + ".$extension"
    }

    private fun sanitizeFileName(name: String): String =
        name.replace(Regex("[^A-Za-z0-9._-]+"), "_").trim('_').ifBlank { "comic" }

    private fun String.removeSuffixIgnoreCase(suffix: String): String =
        if (endsWith(suffix, ignoreCase = true)) dropLast(suffix.length) else this

    private fun compareNatural(left: String, right: String): Int {
        val leftKey = naturalComicSortKey(left)
        val rightKey = naturalComicSortKey(right)
        val size = minOf(leftKey.size, rightKey.size)
        for (i in 0 until size) {
            val result = leftKey[i].compareTo(rightKey[i])
            if (result != 0) return result
        }
        return leftKey.size.compareTo(rightKey.size)
    }

    private fun appendChunkedChapter(
        chapters: MutableList<Chapter>,
        title: String,
        content: String,
        startPosition: Int,
        startIndex: Int = chapters.size
    ): Int {
        if (content.isBlank()) return startIndex

        var nextIndex = startIndex
        var offset = 0
        val trimmedContent = content.trim()
        while (offset < trimmedContent.length) {
            val rawEnd = minOf(offset + maxChapterChars, trimmedContent.length)
            val splitEnd = if (rawEnd < trimmedContent.length) {
                trimmedContent.lastIndexOf('\n', rawEnd - 1).takeIf { it > offset + maxChapterChars / 2 } ?: rawEnd
            } else {
                rawEnd
            }
            val chunk = trimmedContent.substring(offset, splitEnd).trim()
            if (chunk.isNotEmpty()) {
                val partNumber = nextIndex - startIndex + 1
                chapters.add(
                    Chapter(
                        bookId = 0,
                        index = nextIndex,
                        title = if (offset == 0 && splitEnd >= trimmedContent.length) title else "$title ($partNumber)",
                        content = chunk,
                        startPosition = startPosition + offset,
                        endPosition = startPosition + splitEnd
                    )
                )
                nextIndex++
            }
            offset = splitEnd
            while (offset < trimmedContent.length && trimmedContent[offset].isWhitespace()) {
                offset++
            }
        }
        return nextIndex
    }

    /**
     * FB2 (v53). `.fb2.zip` is the common distribution form, so the archive wrapper is unwrapped
     * here rather than pushed onto the user as "unsupported format".
     */
    private fun parseFb2Stream(inputStream: InputStream, fileName: String, fileSize: Long): Result<BookParseResult> {
        return try {
            val xml = inputStream.use { stream ->
                if (fileName.endsWith(".zip", ignoreCase = true)) {
                    readFirstZipEntryText(stream)
                } else {
                    readCappedBytes(stream, maxWholeFileBytes)?.decodeXml()
                        ?: return Result.failure(Exception("文件过大：FB2 超过 ${maxWholeFileBytes / 1024 / 1024}MB 上限"))
                }
            } ?: return Result.failure(Exception("无法读取 FB2 内容"))

            Fb2Parser.parse(xml).map { book ->
                val fallbackTitle = fileName.removeSuffix(".zip").removeSuffix(".fb2")
                val chapters = mutableListOf<Chapter>()
                var index = 0
                book.sections.forEach { section ->
                    index = appendChunkedChapter(
                        chapters = chapters,
                        title = section.title,
                        content = section.content,
                        startPosition = 0,
                        startIndex = index
                    )
                }
                BookParseResult(
                    book = Book(
                        title = book.title.ifBlank { fallbackTitle },
                        author = book.author.ifBlank { "未知作者" },
                        filePath = "",
                        coverPath = book.coverImage?.let { saveCoverImage(it, book.title.ifBlank { fallbackTitle }) },
                        description = book.description,
                        fileSize = fileSize,
                        format = BookFormat.FB2,
                        totalChapters = chapters.size
                    ),
                    chapters = chapters
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /** MOBI / PRC / AZW (v53), read-only. DRM-protected files are declined, never decrypted. */
    private fun parseMobiStream(inputStream: InputStream, fileName: String, fileSize: Long): Result<BookParseResult> {
        return try {
            val bytes = inputStream.use { it.readCappedBytesNotNull(maxWholeFileBytes) }
            MobiParser.parse(bytes).map { book ->
                val fallbackTitle = fileName.substringBeforeLast('.')
                val document = Jsoup.parse(book.html)
                document.select("script, style").remove()
                val text = htmlToFormattedText(document.body(), { null }).trim()

                val chapters = mutableListOf<Chapter>()
                appendChunkedChapter(
                    chapters = chapters,
                    title = book.title.ifBlank { fallbackTitle },
                    content = text,
                    startPosition = 0
                )

                BookParseResult(
                    book = Book(
                        title = book.title.ifBlank { fallbackTitle },
                        author = book.author.ifBlank { "未知作者" },
                        filePath = "",
                        description = book.description,
                        fileSize = fileSize,
                        format = BookFormat.MOBI,
                        totalChapters = chapters.size
                    ),
                    chapters = chapters
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun readFirstZipEntryText(stream: InputStream): String? {
        ZipInputStream(stream.buffered()).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (!entry.isDirectory && entry.name.endsWith(".fb2", ignoreCase = true)) {
                    return readCappedBytes(zip, maxWholeFileBytes)?.decodeXml()
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        return null
    }

    /** FB2 files ship in UTF-8 or windows-1251; trust the XML declaration over a blind UTF-8 read. */
    private fun ByteArray.decodeXml(): String {
        val head = String(this, 0, minOf(size, 200), Charsets.ISO_8859_1)
        val declared = Regex("encoding=\"([^\"]+)\"", RegexOption.IGNORE_CASE).find(head)?.groupValues?.get(1)
        val charset = declared?.let { runCatching { java.nio.charset.Charset.forName(it) }.getOrNull() } ?: Charsets.UTF_8
        return String(this, charset)
    }

    private fun parseMarkdownStream(inputStream: InputStream, fileName: String, fileSize: Long): Result<BookParseResult> {
        return try {
            val text = inputStream.readCappedTextNotNull(maxWholeFileBytes)

            val title = fileName.removeSuffix(".md")
            val chapters = mutableListOf<Chapter>()

            val lines = text.lines()
            val chapterPattern = Regex("^#{1,6}\\s+(.+)|^##?\\s+.+")

            var currentChapterTitle = "前言"
            var currentContent = StringBuilder()
            var chapterIndex = 0

            for (line in lines) {
                val trimmedLine = line.trim()
                if (chapterPattern.containsMatchIn(trimmedLine) && trimmedLine.length < 100) {
                    if (currentContent.isNotBlank()) {
                        chapterIndex = appendChunkedChapter(
                            chapters = chapters,
                            title = currentChapterTitle,
                            content = currentContent.toString().trim(),
                            startPosition = 0,
                            startIndex = chapterIndex
                        )
                    }
                    currentChapterTitle = trimmedLine.replace(Regex("^#{1,6}\\s*"), "")
                    currentContent = StringBuilder()
                } else {
                    currentContent.appendLine(line)
                }
            }

            if (currentContent.isNotBlank()) {
                appendChunkedChapter(
                    chapters = chapters,
                    title = currentChapterTitle,
                    content = currentContent.toString().trim(),
                    startPosition = 0,
                    startIndex = chapterIndex
                )
            }

            if (chapters.isEmpty()) {
                appendChunkedChapter(
                    chapters = chapters,
                    title = "全部内容",
                    content = text,
                    startPosition = 0
                )
            }

            Result.success(
                BookParseResult(
                    book = Book(
                        title = title,
                        author = "未知作者",
                        filePath = "",
                        fileSize = fileSize,
                        format = BookFormat.MARKDOWN,
                        totalChapters = chapters.size
                    ),
                    chapters = chapters
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
