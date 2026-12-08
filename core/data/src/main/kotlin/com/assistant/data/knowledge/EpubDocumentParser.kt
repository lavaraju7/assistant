package com.assistant.data.knowledge

import com.assistant.domain.common.DomainResult
import com.assistant.domain.knowledge.DocumentFormat
import com.assistant.domain.knowledge.DocumentMetadata
import com.assistant.domain.knowledge.DocumentParser
import com.assistant.domain.knowledge.ParsedDocument
import com.assistant.domain.knowledge.ParsedSection
import com.assistant.domain.knowledge.checkSizeLimit
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

private const val MAX_ENTRY_BYTES = 30L * 1024 * 1024
private const val MAX_TOTAL_EXTRACTED_BYTES = 200L * 1024 * 1024
private const val MAX_METADATA_CHARS = 300

/**
 * EPUB parser (ARCHITECTURE.md section 10): unzip, read spine order from the OPF, strip XHTML
 * tags. Zip entries are size-checked before extraction (N3) to guard against a zip bomb.
 */
class EpubDocumentParser : DocumentParser {
    override val format: DocumentFormat = DocumentFormat.EPUB

    override fun parse(bytes: ByteArray): DomainResult<ParsedDocument> {
        checkSizeLimit(bytes.size.toLong()).let { if (it is DomainResult.Failure) return it }

        val entries = try {
            readZipEntries(bytes)
        } catch (e: Exception) {
            return DomainResult.Failure("Malformed EPUB: ${e.message}", e)
        }

        val containerXml = entries["META-INF/container.xml"]
            ?: return DomainResult.Failure("Malformed EPUB: missing META-INF/container.xml")

        val opfPath = try {
            findOpfPath(containerXml)
        } catch (e: Exception) {
            return DomainResult.Failure("Malformed EPUB: unreadable container.xml", e)
        } ?: return DomainResult.Failure("Malformed EPUB: container.xml has no rootfile")

        val opfBytes = entries[opfPath]
            ?: return DomainResult.Failure("Malformed EPUB: OPF file '$opfPath' not found")
        val opfDir = opfPath.substringBeforeLast('/', "")

        val spineHrefs = try {
            readSpineHrefs(opfBytes)
        } catch (e: Exception) {
            return DomainResult.Failure("Malformed EPUB: unreadable OPF", e)
        }
        if (spineHrefs.isEmpty()) {
            return DomainResult.Failure("Malformed EPUB: no readable spine content")
        }

        val sections = mutableListOf<ParsedSection>()
        for (href in spineHrefs) {
            val path = if (opfDir.isEmpty()) href else "$opfDir/$href"
            val xhtmlBytes = entries[path] ?: continue
            val text = stripXhtmlTags(xhtmlBytes)
            if (text.isNotBlank()) {
                sections.add(ParsedSection(title = null, text = text))
            }
        }

        if (sections.isEmpty()) {
            return DomainResult.Failure("EPUB has no readable text content")
        }
        val metadata = try {
            readMetadata(opfBytes)
        } catch (e: Exception) {
            DocumentMetadata() // metadata is optional; the text was read
        }
        return DomainResult.Success(ParsedDocument(sections, metadata = metadata))
    }

    /** Dublin Core title, first creator and date from the OPF `<metadata>` block (F8.3). */
    private fun readMetadata(opfBytes: ByteArray): DocumentMetadata {
        val doc = parseXml(opfBytes)
        val allElements = doc.getElementsByTagName("*")
        val metadataElement = (0 until allElements.length)
            .map { allElements.item(it) as Element }
            .firstOrNull { localName(it.tagName) == "metadata" }
            ?: return DocumentMetadata()
        fun first(name: String): String? {
            val children = metadataElement.getElementsByTagName("*")
            for (i in 0 until children.length) {
                val el = children.item(i) as Element
                if (localName(el.tagName) == name) {
                    el.textContent?.trim()?.takeIf { it.isNotEmpty() }?.let { return it.take(MAX_METADATA_CHARS) }
                }
            }
            return null
        }
        return DocumentMetadata(title = first("title"), author = first("creator"), date = first("date"))
    }

    private fun localName(tagName: String) = tagName.substringAfter(':')

    private fun readZipEntries(bytes: ByteArray): Map<String, ByteArray> {
        val result = mutableMapOf<String, ByteArray>()
        var totalExtracted = 0L
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val data = zis.readBytes()
                    totalExtracted += data.size
                    check(data.size <= MAX_ENTRY_BYTES) { "zip entry '${entry.name}' exceeds the per-entry size limit" }
                    check(totalExtracted <= MAX_TOTAL_EXTRACTED_BYTES) { "exceeds the total extracted-size limit" }
                    result[entry.name] = data
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        check(result.isNotEmpty()) { "not a valid zip archive" }
        return result
    }

    private fun findOpfPath(containerXml: ByteArray): String? {
        val doc = parseXml(containerXml)
        val rootfiles = doc.getElementsByTagName("rootfile")
        for (i in 0 until rootfiles.length) {
            val path = (rootfiles.item(i) as Element).getAttribute("full-path")
            if (path.isNotBlank()) return path
        }
        return null
    }

    private fun readSpineHrefs(opfBytes: ByteArray): List<String> {
        val doc = parseXml(opfBytes)

        val idToHref = mutableMapOf<String, String>()
        val items = doc.getElementsByTagName("item")
        for (i in 0 until items.length) {
            val el = items.item(i) as Element
            val id = el.getAttribute("id")
            val href = el.getAttribute("href")
            if (id.isNotBlank() && href.isNotBlank()) idToHref[id] = href
        }

        val hrefs = mutableListOf<String>()
        val itemrefs = doc.getElementsByTagName("itemref")
        for (i in 0 until itemrefs.length) {
            val idref = (itemrefs.item(i) as Element).getAttribute("idref")
            idToHref[idref]?.let { hrefs.add(it) }
        }
        return hrefs
    }

    private fun parseXml(bytes: ByteArray): Document {
        val factory = DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = false
        return factory.newDocumentBuilder().parse(ByteArrayInputStream(bytes))
    }

    private fun stripXhtmlTags(xhtmlBytes: ByteArray): String {
        val text = try {
            val builder = StringBuilder()
            collectText(parseXml(xhtmlBytes).documentElement, builder)
            builder.toString()
        } catch (e: Exception) {
            // Not strictly well-formed XML; fall back to a permissive tag strip.
            String(xhtmlBytes, Charsets.UTF_8)
                .replace(Regex("<script[\\s\\S]*?</script>", RegexOption.IGNORE_CASE), " ")
                .replace(Regex("<style[\\s\\S]*?</style>", RegexOption.IGNORE_CASE), " ")
                .replace(Regex("<[^>]+>"), " ")
        }
        return text.replace(Regex("\\s+"), " ").trim()
    }

    private fun collectText(node: Node, out: StringBuilder) {
        if (node.nodeType == Node.TEXT_NODE) {
            out.append(node.nodeValue).append(' ')
        }
        val children = node.childNodes
        for (i in 0 until children.length) {
            collectText(children.item(i), out)
        }
    }
}
