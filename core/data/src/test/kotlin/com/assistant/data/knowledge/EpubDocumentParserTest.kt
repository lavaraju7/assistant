package com.assistant.data.knowledge

import com.assistant.domain.common.DomainResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class EpubDocumentParserTest {

    private val parser = EpubDocumentParser()

    private fun buildEpub(
        chapters: List<Pair<String, String>>, // href to xhtml body
        includeContainer: Boolean = true,
        includeOpf: Boolean = true,
        opfMetadata: String = ""
    ): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            if (includeContainer) {
                zip.putNextEntry(ZipEntry("META-INF/container.xml"))
                zip.write(
                    """
                    <?xml version="1.0"?>
                    <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                      <rootfiles>
                        <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
                      </rootfiles>
                    </container>
                    """.trimIndent().toByteArray()
                )
                zip.closeEntry()
            }

            if (includeOpf) {
                val manifestItems = chapters.joinToString("") { (href, _) ->
                    val id = href.substringBefore('.')
                    "<item id=\"$id\" href=\"$href\" media-type=\"application/xhtml+xml\"/>"
                }
                val spineItems = chapters.joinToString("") { (href, _) ->
                    "<itemref idref=\"${href.substringBefore('.')}\"/>"
                }
                zip.putNextEntry(ZipEntry("OEBPS/content.opf"))
                zip.write(
                    ("""<?xml version="1.0"?><package xmlns="http://www.idpf.org/2007/opf">""" +
                        "$opfMetadata<manifest>$manifestItems</manifest><spine>$spineItems</spine></package>").toByteArray()
                )
                zip.closeEntry()
            }

            for ((href, body) in chapters) {
                zip.putNextEntry(ZipEntry("OEBPS/$href"))
                zip.write(
                    """<?xml version="1.0"?><html><body><p>$body</p></body></html>""".toByteArray()
                )
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    @Test
    fun testParsesChaptersInSpineOrder() {
        val epub = buildEpub(listOf("ch1.xhtml" to "First chapter text", "ch2.xhtml" to "Second chapter text"))
        val result = parser.parse(epub)
        val doc = (result as DomainResult.Success).data

        assertEquals(2, doc.sections.size)
        assertEquals("First chapter text", doc.sections[0].text)
        assertEquals("Second chapter text", doc.sections[1].text)
    }

    @Test
    fun dublinCoreTitleCreatorAndDateBecomeMetadata() {
        val epub = buildEpub(
            listOf("ch1.xhtml" to "Text"),
            opfMetadata = "<metadata xmlns:dc=\"http://purl.org/dc/elements/1.1/\">" +
                "<dc:title> System Design Notes </dc:title><dc:creator>A. Author</dc:creator>" +
                "<dc:creator>Second Author</dc:creator><dc:date>2024-03-01</dc:date></metadata>"
        )
        val metadata = (parser.parse(epub) as DomainResult.Success).data.metadata
        assertEquals("System Design Notes", metadata.title)
        assertEquals("A. Author", metadata.author)
        assertEquals("2024-03-01", metadata.date)
    }

    @Test
    fun anEpubWithoutMetadataStillParsesWithEmptyMetadata() {
        val doc = (parser.parse(buildEpub(listOf("ch1.xhtml" to "Text"))) as DomainResult.Success).data
        assertTrue(doc.metadata.isEmpty)
    }

    @Test
    fun testMissingContainerXmlIsRejected() {
        val epub = buildEpub(listOf("ch1.xhtml" to "text"), includeContainer = false)
        val result = parser.parse(epub)
        assertTrue(result is DomainResult.Failure)
    }

    @Test
    fun testMissingOpfIsRejected() {
        val epub = buildEpub(listOf("ch1.xhtml" to "text"), includeOpf = false)
        val result = parser.parse(epub)
        assertTrue(result is DomainResult.Failure)
    }

    @Test
    fun testNotAZipFileIsRejected() {
        val result = parser.parse(byteArrayOf(1, 2, 3, 4, 5))
        assertTrue(result is DomainResult.Failure)
    }

    @Test
    fun testOversizeDocumentIsRejected() {
        val result = parser.parse(ByteArray((com.assistant.domain.knowledge.MAX_DOCUMENT_BYTES + 1).toInt()))
        assertTrue(result is DomainResult.Failure)
    }

    @Test
    fun aHighlyCompressedOversizeEntryIsRejected() {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("OEBPS/bomb.xhtml"))
            val zeros = ByteArray(1024 * 1024)
            repeat(31) { zip.write(zeros) } // 31 MB inflated, a few KB compressed
            zip.closeEntry()
        }
        val result = parser.parse(out.toByteArray())
        assertTrue(result is DomainResult.Failure)
        assertTrue((result as DomainResult.Failure).message.contains("size limit"))
    }

    @Test
    fun entityDeclarationsAreNeverExpanded() {
        val laughs = """<?xml version="1.0"?><!DOCTYPE p [<!ENTITY a "LOL"><!ENTITY b "&a;&a;&a;&a;&a;">]>"""
        // An OPF with entity declarations is refused.
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("META-INF/container.xml"))
            zip.write("""<container><rootfiles><rootfile full-path="content.opf"/></rootfiles></container>""".toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("content.opf"))
            zip.write("$laughs<package><manifest><item id=\"c\" href=\"c.xhtml\"/></manifest><spine><itemref idref=\"c\"/></spine></package>".toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("c.xhtml"))
            zip.write("<html><body>Text</body></html>".toByteArray())
            zip.closeEntry()
        }
        assertTrue(parser.parse(out.toByteArray()) is DomainResult.Failure)
    }
}
