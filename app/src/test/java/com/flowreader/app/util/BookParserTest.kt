package com.flowreader.app.util

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.flowreader.app.domain.model.BookFormat
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BookParserTest {

    private fun buildEpub(entries: Map<String, ByteArray>): File {
        val file = File.createTempFile("epub_test_", ".epub")
        ZipOutputStream(file.outputStream()).use { zip ->
            entries.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return file
    }

    @Test
    fun epubPathsResolveRelativeToOpfAndChapter() {
        assertEquals("OEBPS/images/a.jpg", BookParser.resolveEpubPath("OEBPS", "images/a.jpg"))
        assertEquals("OEBPS/images/a.jpg", BookParser.resolveEpubPath("OEBPS/Text", "../images/a.jpg"))
        assertEquals("OEBPS/images/图 1.jpg", BookParser.resolveEpubPath("OEBPS", "images/%E5%9B%BE%201.jpg"))
        assertEquals("OEBPS/images/a.jpg", BookParser.resolveEpubPath("OEBPS/Text", "../images/a.jpg?x=1#frag"))
        assertEquals("OEBPS/content.opf", BookParser.resolveEpubPath("", "OEBPS/content.opf"))
        assertNull(BookParser.resolveEpubPath("OEBPS/Text", "../../../etc/passwd"))
        assertNull(BookParser.resolveEpubPath("OEBPS", "/etc/passwd"))
        assertNull(BookParser.resolveEpubPath("", ""))
    }

    @Test
    fun svgIsNotTreatedAsARenderableBitmapImage() {
        assertTrue(BookParser.isRenderableEpubImage("images/a.JPG", "image/jpeg"))
        assertTrue(BookParser.isRenderableEpubImage("images/a.png", ""))
        assertFalse(BookParser.isRenderableEpubImage("images/a.svg", "image/svg+xml"))
        assertFalse(BookParser.isRenderableEpubImage("images/a", "image/svg+xml"))
    }

    @Test
    fun epubImagesResolveWithEncodingAndInlineMarkup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val parser = BookParser(context)
        val containerXml = """
            <?xml version="1.0"?>
            <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
              <rootfiles>
                <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
              </rootfiles>
            </container>
        """.trimIndent().toByteArray()
        val opf = """
            <?xml version="1.0" encoding="UTF-8"?>
            <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
              <metadata>
                <dc:creator xmlns:dc="http://purl.org/dc/elements/1.1/">作者</dc:creator>
              </metadata>
              <manifest>
                <item id="chap1" href="Text/chapter1.xhtml" media-type="application/xhtml+xml"/>
                <item id="img1" href="images/Illustration%201.jpg" media-type="image/jpeg"/>
                <item id="cover" href="images/Cover.jpg" media-type="image/jpeg" properties="cover-image"/>
                <item id="svg" href="images/vector.svg" media-type="image/svg+xml"/>
              </manifest>
              <spine><itemref idref="chap1"/></spine>
            </package>
        """.trimIndent().toByteArray()
        val chapter = """
            <html xmlns="http://www.w3.org/1999/xhtml">
              <head><title>第一章</title></head>
              <body>
                <p>前文 <img src="../images/Illustration%201.jpg" alt=""/> 后文</p>
                <div><img src="../images/Cover.jpg"/></div>
                <svg xmlns="http://www.w3.org/2000/svg"><image xlink:href="../images/Cover.jpg"/></svg>
                <p><img src="../../../etc/passwd"/></p>
              </body>
            </html>
        """.trimIndent().toByteArray()
        val epub = buildEpub(
            mapOf(
                "META-INF/container.xml" to containerXml,
                "OEBPS/content.opf" to opf,
                "OEBPS/Text/chapter1.xhtml" to chapter,
                "OEBPS/images/Illustration 1.jpg" to "illustration-bytes".toByteArray(),
                "OEBPS/images/Cover.jpg" to "cover-bytes".toByteArray(),
                "OEBPS/images/vector.svg" to "<svg/>".toByteArray()
            )
        )
        try {
            val result = runBlocking { parser.parseBook(Uri.fromFile(epub)) }
            assertTrue(result.exceptionOrNull()?.toString() ?: "parse failed", result.isSuccess)
            val parsed = result.getOrThrow()
            val content = parsed.chapters.joinToString("\n") { it.content }
            val markers = Regex("\\[IMG:([^\\]]+)]").findAll(content).map { it.groupValues[1] }.toList()
            assertEquals(3, markers.size)
            markers.forEach { path ->
                val file = File(path)
                assertTrue("missing extracted image $path", file.isFile)
                assertTrue(
                    "EPUB image must live under persistent filesDir, not cacheDir",
                    path.startsWith(context.filesDir.absolutePath + File.separator)
                )
                assertFalse(path.contains("passwd"))
            }
            val illustration = markers.first()
            assertEquals("illustration-bytes", File(illustration).readText())
            val blocks = parsed.chapters.first().content.split("\n\n").map { it.trim() }
            assertTrue(blocks.contains("前文"))
            assertTrue(blocks.contains("后文"))
            assertTrue(blocks.contains("[IMG:$illustration]"))
            assertNotNull(parsed.book.coverPath)
            assertEquals("cover-bytes", File(parsed.book.coverPath!!).readText())
            assertEquals("第一章", parsed.chapters.first().title)
            File(illustration).parentFile?.deleteRecursively()
            File(markers.last()).parentFile?.deleteRecursively()
        } finally {
            epub.delete()
        }
    }

    @Test
    fun epub2MetaCoverAndCaseInsensitiveImageLookupWork() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val parser = BookParser(context)
        val containerXml = """
            <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
              <rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles>
            </container>
        """.trimIndent().toByteArray()
        val opf = """
            <package xmlns="http://www.idpf.org/2007/opf" version="2.0">
              <metadata><meta name="cover" content="cover-id"/></metadata>
              <manifest>
                <item id="chap" href="Text/chapter.xhtml" media-type="application/xhtml+xml"/>
                <item id="cover-id" href="Images/Cover.JPG" media-type="image/jpeg"/>
              </manifest>
              <spine><itemref idref="chap"/></spine>
            </package>
        """.trimIndent().toByteArray()
        val chapter = """
            <html xmlns="http://www.w3.org/1999/xhtml">
              <head><title>章</title></head>
              <body><p><img src="../images/cover.jpg"/></p><p>正文</p></body>
            </html>
        """.trimIndent().toByteArray()
        val epub = buildEpub(
            mapOf(
                "META-INF/container.xml" to containerXml,
                "OEBPS/content.opf" to opf,
                "OEBPS/Text/chapter.xhtml" to chapter,
                "OEBPS/images/cover.jpg" to "epub2-cover".toByteArray()
            )
        )
        try {
            val parsed = runBlocking { parser.parseBook(Uri.fromFile(epub)) }.getOrThrow()
            assertNotNull(parsed.book.coverPath)
            assertEquals("epub2-cover", File(parsed.book.coverPath!!).readText())
            val markers = Regex("\\[IMG:([^\\]]+)]").findAll(parsed.chapters.first().content)
                .map { it.groupValues[1] }.toList()
            assertEquals(1, markers.size)
            assertEquals("epub2-cover", File(markers.single()).readText())
            File(markers.single()).parentFile?.deleteRecursively()
        } finally {
            epub.delete()
        }
    }

    @Test
    fun failedEpubParseRemovesExtractedImageDirectory() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val parser = BookParser(context)
        val containerXml = """
            <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
              <rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles>
            </container>
        """.trimIndent().toByteArray()
        val opf = """
            <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
              <metadata/>
              <manifest>
                <item id="chap" href="Text/empty.xhtml" media-type="application/xhtml+xml"/>
                <item id="img" href="images/a.png" media-type="image/png"/>
              </manifest>
              <spine><itemref idref="chap"/></spine>
            </package>
        """.trimIndent().toByteArray()
        val emptyChapter = "<html><head><title>空</title></head><body> </body></html>".toByteArray()
        val epub = buildEpub(
            mapOf(
                "META-INF/container.xml" to containerXml,
                "OEBPS/content.opf" to opf,
                "OEBPS/Text/empty.xhtml" to emptyChapter,
                "OEBPS/images/a.png" to "image-bytes".toByteArray()
            )
        )
        val epubImagesDir = File(context.filesDir, "epub_images")
        val before = epubImagesDir.listFiles()?.toSet().orEmpty()
        try {
            val result = runBlocking { parser.parseBook(Uri.fromFile(epub)) }
            assertTrue(result.isFailure)
            val after = epubImagesDir.listFiles()?.toSet().orEmpty()
            assertFalse("failed parse leaked extracted images", after.any { it !in before })
        } finally {
            epub.delete()
        }
    }

    @Test
    fun testDetectFormat() {
        assertEquals(BookFormat.EPUB, BookParser.detectFormatStatic("book.epub"))
        assertEquals(BookFormat.TXT, BookParser.detectFormatStatic("book.txt"))
        assertEquals(BookFormat.PDF, BookParser.detectFormatStatic("book.pdf"))
        assertEquals(BookFormat.MARKDOWN, BookParser.detectFormatStatic("book.md"))
        assertEquals(BookFormat.MARKDOWN, BookParser.detectFormatStatic("book.markdown"))
        assertEquals(BookFormat.UNKNOWN, BookParser.detectFormatStatic("book.exe"))
    }

    @Test
    fun v53FormatsAreRecognised() {
        assertEquals(BookFormat.FB2, BookParser.detectFormatStatic("novel.fb2"))
        assertEquals(BookFormat.MOBI, BookParser.detectFormatStatic("novel.mobi"))
        assertEquals(BookFormat.MOBI, BookParser.detectFormatStatic("novel.prc"))
        assertEquals(BookFormat.MOBI, BookParser.detectFormatStatic("novel.azw"))
    }

    @Test
    fun comicImageFormatsAreRecognised() {
        assertEquals(BookFormat.COMIC, BookParser.detectFormatStatic("page.jpg"))
        assertEquals(BookFormat.COMIC, BookParser.detectFormatStatic("page.jpeg"))
        assertEquals(BookFormat.COMIC, BookParser.detectFormatStatic("page.png"))
        assertEquals(BookFormat.COMIC, BookParser.detectFormatStatic("page.webp"))
        assertEquals(BookFormat.COMIC, BookParser.detectFormatStatic("PAGE.WEBP"))
    }

    @Test
    fun comicPagesHaveNaturalSortKeys() {
        val pages = listOf("page10.jpg", "page2.jpg", "page1.jpg")

        assertEquals(
            listOf("page1.jpg", "page2.jpg", "page10.jpg"),
            pages.sortedBy { BookParser.naturalComicSortKey(it).joinToString("/") }
        )
    }

    @Test
    fun detectionIsCaseInsensitive() {
        assertEquals(BookFormat.EPUB, BookParser.detectFormatStatic("BOOK.EPUB"))
        assertEquals(BookFormat.MOBI, BookParser.detectFormatStatic("Novel.MOBI"))
        assertEquals(BookFormat.FB2, BookParser.detectFormatStatic("Novel.FB2"))
    }

    @Test
    fun anFb2ArchiveIsABookButABareZipIsNot() {
        // The library import path keys off exactly this distinction: `.fb2.zip` parses as a book,
        // a plain `.zip` routes to the batch importer instead.
        assertEquals(BookFormat.FB2, BookParser.detectFormatStatic("novel.fb2.zip"))
        assertEquals(BookFormat.UNKNOWN, BookParser.detectFormatStatic("my-books.zip"))
        assertEquals(BookFormat.UNKNOWN, BookParser.detectFormatStatic("comic.cbz"))
    }
}
