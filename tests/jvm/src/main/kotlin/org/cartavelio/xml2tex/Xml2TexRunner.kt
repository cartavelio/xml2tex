package org.cartavelio.xml2tex

import com.xmlcalabash.XmlCalabashBuilder
import com.xmlcalabash.api.MessageReporter
import com.xmlcalabash.documents.DocumentProperties
import com.xmlcalabash.documents.XProcDocument
import com.xmlcalabash.io.MediaType
import com.xmlcalabash.io.MessagePrinter
import com.xmlcalabash.namespace.Ns
import com.xmlcalabash.runtime.api.Receiver
import com.xmlcalabash.util.Report
import com.xmlcalabash.util.Verbosity
import net.sf.saxon.s9api.QName
import net.sf.saxon.s9api.XdmAtomicValue
import net.sf.saxon.s9api.XdmMap
import net.sf.saxon.s9api.XdmValue
import java.io.ByteArrayOutputStream
import java.net.URI
import java.nio.charset.StandardCharsets
import java.nio.file.Path

data class Xml2TexRequest(
    val source: Path? = null,
    val conf: Path? = null,
    val paths: Path? = null,
    val html2calstableXslt: Path? = null,
    val additionalSources: List<Path> = emptyList(),
    val options: Map<String, String> = emptyMap(),
    val parameters: Map<QName, XdmValue> = emptyMap(),
    val extraCatalogs: List<Path> = emptyList(),
)

data class Xml2TexResult(
    val tex: String,
    val texContentType: String,
    val xmlWithNormalizedEquations: String?,
    val generatedXsl: String?,
    val reports: List<String>,
    val messages: List<String>,
)

data class LoadConfigResult(
    val configXml: String,
    val reports: List<String>,
    val messages: List<String>,
)

class CapturingMessageReporter : MessageReporter {
    private val collected = mutableListOf<String>()
    private var currentThreshold: Verbosity = Verbosity.INFO
    private var currentPrinter: MessagePrinter =
        object : MessagePrinter {
            override val encoding: String = StandardCharsets.UTF_8.name()

            override fun print(message: String) {
                collected.add(message)
            }

            override fun println(message: String) {
                collected.add(message)
            }
        }

    val messages: List<String>
        get() = collected.toList()

    override val messagePrinter: MessagePrinter
        get() = currentPrinter

    override val threshold: Verbosity
        get() = currentThreshold

    override fun setMessagePrinter(messagePrinter: MessagePrinter) {
        currentPrinter = messagePrinter
    }

    override fun setThreshold(
        threshold: Verbosity,
        applyDownstream: Boolean,
    ) {
        currentThreshold = threshold
    }

    override fun report(
        severity: Verbosity,
        report: () -> Report,
    ) {
        if (severity <= currentThreshold) {
            collected.add("[${severity.name}] ${report().message()}")
        }
    }
}

class Xml2TexRunner(
    private val repoRoot: Path,
    private val baseCatalog: Path,
) {
    private val convertPipelineUri: URI =
        repoRoot
            .resolve("xpl3/xml2tex.xpl")
            .toAbsolutePath()
            .normalize()
            .toUri()
    private val loadConfigPipelineUri: URI =
        repoRoot
            .resolve("xpl3/load-config.xpl")
            .toAbsolutePath()
            .normalize()
            .toUri()

    fun convert(request: Xml2TexRequest): Xml2TexResult {
        val reporter = CapturingMessageReporter()
        val builder = XmlCalabashBuilder()
        for (extraCatalog in request.extraCatalogs) {
            builder.xmlCatalogs.add(extraCatalog.toAbsolutePath().normalize().toUri())
        }
        builder.xmlCatalogs.add(baseCatalog.toAbsolutePath().normalize().toUri())
        builder.messageReporter.set(reporter)

        val calabash = builder.build()
        val parser = calabash.newXProcParser()
        val decl = parser.parse(convertPipelineUri)
        val pipeline = decl.getExecutable()
        val docManager = parser.builder.stepConfig.environment.documentManager

        fun loadXml(path: Path): XProcDocument {
            val props = DocumentProperties()
            props[Ns.contentType] = MediaType.XML.toString()
            return docManager.load(path.toAbsolutePath().normalize().toUri(), pipeline.config, props)
        }

        request.source?.let { pipeline.input("source", loadXml(it)) }
        request.conf?.let { pipeline.input("conf", loadXml(it)) }
        request.paths?.let { pipeline.input("paths", loadXml(it)) }
        request.html2calstableXslt?.let { pipeline.input("html2calstable-xslt", loadXml(it)) }
        for (extra in request.additionalSources) {
            pipeline.input("additional-source", loadXml(extra))
        }

        for ((name, value) in request.options) {
            pipeline.option(QName(name), XdmAtomicValue(value))
        }
        if (request.parameters.isNotEmpty()) {
            var map = XdmMap()
            for ((key, value) in request.parameters) {
                map = map.put(XdmAtomicValue(key), value)
            }
            pipeline.option(QName("parameters"), map)
        }

        val outputs = mutableMapOf<String, MutableList<XProcDocument>>()
        pipeline.receiver =
            object : Receiver {
                override fun output(
                    port: String,
                    document: XProcDocument,
                ) {
                    outputs.getOrPut(port) { mutableListOf() }.add(document)
                }
            }

        pipeline.run()

        val resultDoc =
            requireNotNull(outputs["result"]?.singleOrNull()) {
                "Expected single document on result port, got ${outputs["result"]?.size ?: 0}"
            }
        val normalizedDoc = outputs["xml-with-normalized-equations"]?.singleOrNull()
        val generatedXslDoc = outputs["generated-xsl"]?.singleOrNull()
        val reportDocs = outputs["report"].orEmpty()

        return Xml2TexResult(
            tex = serializeDocument(resultDoc, method = "text"),
            texContentType = resultDoc.contentType?.toString().orEmpty(),
            xmlWithNormalizedEquations = normalizedDoc?.let { serializeDocument(it, method = "xml") },
            generatedXsl = generatedXslDoc?.let { serializeDocument(it, method = "xml") },
            reports = reportDocs.map { serializeDocument(it, method = "xml") },
            messages = reporter.messages,
        )
    }

    fun loadConfig(
        conf: Path? = null,
        href: String? = null,
        failOnError: String = "yes",
        collectAllXsl: String = "no",
        extraCatalogs: List<Path> = emptyList(),
    ): LoadConfigResult {
        val reporter = CapturingMessageReporter()
        val builder = XmlCalabashBuilder()
        for (extraCatalog in extraCatalogs) {
            builder.xmlCatalogs.add(extraCatalog.toAbsolutePath().normalize().toUri())
        }
        builder.xmlCatalogs.add(baseCatalog.toAbsolutePath().normalize().toUri())
        builder.messageReporter.set(reporter)

        val calabash = builder.build()
        val parser = calabash.newXProcParser()
        val decl = parser.parse(loadConfigPipelineUri)
        val pipeline = decl.getExecutable()
        val docManager = parser.builder.stepConfig.environment.documentManager

        if (conf != null) {
            val props = DocumentProperties()
            props[Ns.contentType] = MediaType.XML.toString()
            val doc = docManager.load(conf.toAbsolutePath().normalize().toUri(), pipeline.config, props)
            pipeline.input("source", doc)
        }
        if (href != null) {
            pipeline.option(QName("href"), XdmAtomicValue(href))
        }
        pipeline.option(QName("fail-on-error"), XdmAtomicValue(failOnError))
        pipeline.option(QName("collect-all-xsl"), XdmAtomicValue(collectAllXsl))

        val outputs = mutableMapOf<String, MutableList<XProcDocument>>()
        pipeline.receiver =
            object : Receiver {
                override fun output(
                    port: String,
                    document: XProcDocument,
                ) {
                    outputs.getOrPut(port) { mutableListOf() }.add(document)
                }
            }

        pipeline.run()

        val resultDoc =
            requireNotNull(outputs["result"]?.singleOrNull()) {
                "Expected single document on load-config result port"
            }
        val reportDocs = outputs["report"].orEmpty()
        return LoadConfigResult(
            configXml = serializeDocument(resultDoc, method = "xml"),
            reports = reportDocs.map { serializeDocument(it, method = "xml") },
            messages = reporter.messages,
        )
    }

    private fun serializeDocument(
        document: XProcDocument,
        method: String,
    ): String {
        val buffer = ByteArrayOutputStream()
        val serialization =
            mapOf(
                QName("method") to XdmAtomicValue(method),
                QName("encoding") to XdmAtomicValue("utf-8"),
            )
        document.serialize(buffer, serialization)
        return buffer.toString(StandardCharsets.UTF_8)
    }
}
