package org.cartavelio.xml2tex

import com.xmlcalabash.exceptions.XProcException
import net.sf.saxon.s9api.QName
import net.sf.saxon.s9api.XdmAtomicValue
import org.junit.jupiter.api.Test
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class Xml2TexXProc3Test {
    private val env: Xml2TexTestSupport
        get() = Xml2TexTestSupport.shared

    @Test
    fun convertsDefaultExampleHubDocumentWithMathMl() {
        val result = env.runner.convert(Xml2TexRequest())
        assertTrue(result.texContentType.startsWith("text/plain"), "Unexpected content type: ${result.texContentType}")
        assertContains(result.tex, "\\begin{document}")
        assertContains(result.tex, "Hello world")
        assertContains(result.tex, "\\genfrac{}{}{0pt}{}{n}{k}")
        assertContains(result.tex, "\\end{document}")
        val normalizedXml = assertNotNull(result.xmlWithNormalizedEquations)
        assertContains(normalizedXml, "mfrac")
        assertNotNull(result.generatedXsl)
        assertTrue(result.reports.isEmpty(), "Expected no validation/error reports: ${result.reports}")
        assertTrue(
            result.messages.none { it.contains("functx.xsl") && it.contains("imported more than once") },
            "Unexpected duplicate functx import warning: ${result.messages}",
        )
    }

    @Test
    fun cascadesMultiLevelConfigImportsWithNextMatchAndFunctxOverride() {
        val dir = env.caseDir("multi-level-config")
        val (source, outerConf) = Xml2TexFixtures.writeMultiLevelConfigFixtures(env, dir)

        val result =
            env.runner.convert(
                Xml2TexRequest(
                    source = source,
                    conf = outerConf,
                    options = mapOf("collect-all-xsl" to "yes", "only-tex-body" to "yes"),
                ),
            )

        assertFalse(result.tex.contains("\\begin{document}"))
        assertContains(
            result.tex,
            "WRAP[\\section{Chapter One}][EXTRA:Chapter One]|MID1:a|BASE2:a:b|OVERRIDDEN-FUNCTX",
        )
        assertContains(result.tex, "\\textbf{Dash--override--and ellipsis\\ldots{}}")
        assertTrue(
            result.messages.none { it.contains("imported more than once") },
            "Unexpected duplicate import warning: ${result.messages}",
        )
    }

    @Test
    fun ignoresImportedCharmapsWhenRequested() {
        val dir = env.caseDir("ignore-charmaps")
        env.writeXml(
            dir,
            "base.xml",
            """
            <?xml version="1.0" encoding="UTF-8"?>
            <set xmlns="http://transpect.io/xml2tex">
              <ns prefix="dbk" uri="http://docbook.org/ns/docbook"/>
              <template context="dbk:para"><rule><text/></rule></template>
              <charmap><char character="&#x2014;" string="---"/></charmap>
            </set>
            """,
        )
        val outerConf =
            env.writeXml(
                dir,
                "outer.xml",
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <set xmlns="http://transpect.io/xml2tex" decompose-diacritics="no">
                  <import href="base.xml"/>
                  <charmap ignore-imported-charmaps="true">
                    <char character="&#x2026;" string="..."/>
                  </charmap>
                </set>
                """,
            )
        val source =
            env.writeXml(
                dir,
                "input.xml",
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <hub xmlns="http://docbook.org/ns/docbook">
                  <para>Keep&#x2014;replace&#x2026;</para>
                </hub>
                """,
            )

        val result =
            env.runner.convert(
                Xml2TexRequest(source = source, conf = outerConf, options = mapOf("only-tex-body" to "yes")),
            )
        assertContains(result.tex, "Keep\u2014replace...")
    }

    @Test
    fun resolvesNineLevelCascadeDynamicXslAndCatalogFallback() {
        val dir = env.caseDir("cascade-and-catalog")
        val fixtures = Xml2TexFixtures.writeCascadeFixtures(env, dir)

        val pathsS9y1Wins =
            env.writeXml(
                dir,
                "paths-s9y1.xml",
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <c:param-set xmlns:c="http://www.w3.org/ns/xproc-step">
                  <c:param name="s9y1-path" value="${fixtures.s9y1.toUri()}"/>
                  <c:param name="s9y9-path" value="${fixtures.s9y9.toUri()}"/>
                  <c:param name="cascade-marker" value="S9Y1-WINS-OVER-S9Y9"/>
                </c:param-set>
                """,
            )
        val res1 =
            env.runner.convert(
                Xml2TexRequest(source = fixtures.source, conf = fixtures.conf, paths = pathsS9y1Wins),
            )
        assertContains(res1.tex, "% S9Y1-WINS-OVER-S9Y9")
        assertContains(res1.tex, "Cascade body")

        val pathsS9y9Only =
            env.writeXml(
                dir,
                "paths-s9y9.xml",
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <c:param-set xmlns:c="http://www.w3.org/ns/xproc-step">
                  <c:param name="s9y9-path" value="${fixtures.s9y9.toUri()}"/>
                </c:param-set>
                """,
            )
        val res9 =
            env.runner.convert(
                Xml2TexRequest(source = fixtures.source, conf = fixtures.conf, paths = pathsS9y9Only),
            )
        assertContains(res9.tex, "% S9Y9-GENERATOR")

        val resCat =
            env.runner.convert(
                Xml2TexRequest(
                    source = fixtures.source,
                    conf = fixtures.conf,
                    extraCatalogs = listOf(fixtures.extraCatalog),
                ),
            )
        assertContains(resCat.tex, "% CATALOG-FALLBACK-OVERRIDE")
    }

    @Test
    fun mergesQNameParametersAndPassesSupplementarySources() {
        val dir = env.caseDir("qname-and-supplementary")
        val customNs = "http://example.org/xml2tex-params"
        val conf = writeQNameParamConfig(dir, customNs)
        val source =
            env.writeXml(
                dir,
                "input.xml",
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <hub xmlns="http://docbook.org/ns/docbook"><para>MainText</para></hub>
                """,
            )
        val supplementary =
            env.writeXml(
                dir,
                "supplementary.xml",
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <meta><tag>SUPP-META-42</tag></meta>
                """,
            )
        val paths =
            env.writeXml(
                dir,
                "paths.xml",
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <c:param-set xmlns:c="http://www.w3.org/ns/xproc-step" xmlns:ns="$customNs">
                  <c:param name="a11y" value="true"/>
                  <c:param name="from-attr" namespace="$customNs" value="ATTR-VAL"/>
                  <c:param name="ns:from-prefix" value="PREFIX-VAL"/>
                  <c:param name="overridden" namespace="$customNs" value="FROM-PATHS"/>
                </c:param-set>
                """,
            )

        val result =
            env.runner.convert(
                Xml2TexRequest(
                    source = source,
                    conf = conf,
                    paths = paths,
                    additionalSources = listOf(supplementary),
                    options = mapOf("only-tex-body" to "yes"),
                    parameters =
                        mapOf(
                            QName(customNs, "overridden") to XdmAtomicValue("FROM-MAP"),
                            QName("count-limit") to XdmAtomicValue(7L),
                        ),
                ),
            )
        assertContains(
            result.tex,
            "a11y=true|attr=ATTR-VAL|pfx=PREFIX-VAL|ovr=FROM-MAP|cnt=7|supp=SUPP-META-42|body=MainText",
        )
    }

    @Test
    fun storesAdditionalFilesDebugAndStatusAndCleansTextSerialization() {
        val dir = env.caseDir("files-debug-clean")
        val bibPath = dir.resolve("refs.bib")
        val svgPath = dir.resolve("diagram.svg")
        val debugDir = dir.resolve("debug-out")
        val statusDir = dir.resolve("status-out")
        val (source, conf) = Xml2TexFixtures.writeSidecarAndCleanFixtures(env, dir, bibPath, svgPath)

        val result =
            env.runner.convert(
                Xml2TexRequest(
                    source = source,
                    conf = conf,
                    options =
                        mapOf(
                            "debug" to "yes",
                            "debug-dir-uri" to debugDir.toUri().toString(),
                            "status-dir-uri" to statusDir.toUri().toString(),
                            "only-tex-body" to "yes",
                        ),
                ),
            )

        assertContains(result.tex, "100\\% \\& \\_ \\# \\$ {[}ok{]}")
        assertContains(result.tex, "<raw>&</raw>")
        assertContains(result.tex, "\\isodate{2026}{12}{14}")
        assertContains(result.tex, "\\emph{don't}")
        assertContains(result.tex, "\\bibliography{refs}")
        assertContains(result.tex, "\\includegraphics{diagram.svg}")
        assertFalse(result.tex.contains("@book{k1"), "Sidecar file body must be stripped from main TeX")

        assertTrue(bibPath.exists(), "Expected text sidecar file at $bibPath")
        val bibText = bibPath.readText()
        assertContains(bibText, "@book\\{k1")
        assertFalse(bibText.contains("<c:data"), "Text sidecar must not be wrapped in XML c:data: $bibText")
        assertFalse(bibText.startsWith("<?xml"), "Text sidecar must be serialized as plain text: $bibText")
        assertTrue(svgPath.exists(), "Expected XML sidecar file at $svgPath")
        assertContains(svgPath.readText(), "<svg:rect")

        assertDebugAndStatusArtifacts(debugDir, statusDir)
    }

    @Test
    fun loadsAcyclicDiamondConfigImportsWithoutFalseCycleError() {
        val dir = env.caseDir("diamond-config")
        val (source, outerConf) = Xml2TexFixtures.writeDiamondConfigFixtures(env, dir)

        val result =
            env.runner.convert(
                Xml2TexRequest(
                    source = source,
                    conf = outerConf,
                    options = mapOf("fail-on-error" to "yes", "only-tex-body" to "yes"),
                ),
            )

        assertTrue(result.reports.isEmpty(), "Expected no error reports for diamond import: ${result.reports}")
        assertTrue(
            result.messages.none { it.contains("imported more than once") },
            "Unexpected duplicate import warning: ${result.messages}",
        )
        assertContains(result.tex, "\\section{Diamond Title}")
        assertContains(result.tex, "\\emph{DIAMOND-SHARED:Shared}\\ldots{}")
    }

    @Test
    fun storesSidecarOutputsWithoutConcatenatingIntoPrimaryTex() {
        val dir = env.caseDir("sidecar-non-concat")
        val bibPath = dir.resolve("sidecar.bib")
        val svgPath = dir.resolve("sidecar.svg")
        val conf =
            env.writeXml(
                dir,
                "conf.xml",
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <set xmlns="http://transpect.io/xml2tex">
                  <ns prefix="dbk" uri="http://docbook.org/ns/docbook"/>
                  <ns prefix="svg" uri="http://www.w3.org/2000/svg"/>
                  <template context="dbk:para"><rule break-after="1"><text/></rule></template>
                  <template context="dbk:bibliography">
                    <rule name="bibliography" type="cmd"><param>sidecar</param></rule>
                    <file href="${bibPath.toUri()}" method="text" encoding="utf-8"/>
                  </template>
                  <template context="svg:svg">
                    <rule name="includegraphics" type="cmd"><param>sidecar.svg</param></rule>
                    <file href="${svgPath.toUri()}" method="xml" encoding="utf-8"/>
                  </template>
                </set>
                """,
            )
        val source =
            env.writeXml(
                dir,
                "input.xml",
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <hub xmlns="http://docbook.org/ns/docbook" xmlns:svg="http://www.w3.org/2000/svg">
                  <para>PrimaryOnly</para>
                  <bibliography>SIDECAR-BIB-SENTINEL</bibliography>
                  <svg:svg><svg:text>SIDECAR-SVG-SENTINEL</svg:text></svg:svg>
                </hub>
                """,
            )

        val result =
            env.runner.convert(Xml2TexRequest(source = source, conf = conf, options = mapOf("only-tex-body" to "yes")))
        assertContains(result.tex, "PrimaryOnly")
        assertContains(result.tex, "\\bibliography{sidecar}")
        assertContains(result.tex, "\\includegraphics{sidecar.svg}")
        assertFalse(result.tex.contains("SIDECAR-BIB-SENTINEL"))
        assertFalse(result.tex.contains("SIDECAR-SVG-SENTINEL"))
        assertTrue(bibPath.exists(), "Expected text sidecar file at $bibPath")
        val bibText = bibPath.readText()
        assertContains(bibText, "SIDECAR-BIB-SENTINEL")
        assertFalse(bibText.contains("<c:data"), "Text sidecar must not be wrapped in XML c:data: $bibText")
        assertFalse(bibText.startsWith("<?xml"), "Text sidecar must be serialized as plain text: $bibText")
        assertTrue(svgPath.exists() && svgPath.readText().contains("SIDECAR-SVG-SENTINEL"))

        assertFailsWith<XProcException> {
            env.runner.convert(
                Xml2TexRequest(source = source, conf = conf, options = mapOf("store-additional-outputs" to "no")),
            )
        }
    }

    private fun writeQNameParamConfig(
        dir: java.nio.file.Path,
        customNs: String,
    ): java.nio.file.Path =
        env.writeXml(
            dir,
            "conf.xml",
            """
            <?xml version="1.0" encoding="UTF-8"?>
            <set xmlns="http://transpect.io/xml2tex"
                 xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
                 xmlns:xs="http://www.w3.org/2001/XMLSchema"
                 xmlns:ex="$customNs">
              <ns prefix="dbk" uri="http://docbook.org/ns/docbook"/>
              <ns prefix="ex" uri="$customNs"/>
              <xsl:param name="a11y" as="xs:boolean" select="false()"/>
              <xsl:param name="ex:from-attr" as="xs:string" select="'unset'"/>
              <xsl:param name="ex:from-prefix" as="xs:string" select="'unset'"/>
              <xsl:param name="ex:overridden" as="xs:string" select="'unset'"/>
              <xsl:param name="count-limit" as="xs:integer" select="0"/>
              <template context="dbk:para">
                <rule>
                  <text select="concat('a11y=', ${'$'}a11y, '|attr=', ${'$'}ex:from-attr, '|pfx=', ${'$'}ex:from-prefix, '|ovr=', ${'$'}ex:overridden, '|cnt=', ${'$'}count-limit, '|supp=', string(collection()[2]/*:meta/*:tag), '|body=')"/>
                  <text/>
                </rule>
              </template>
              <charmap><char character="&#xa0;" string="~"/></charmap>
            </set>
            """,
        )

    private fun assertDebugAndStatusArtifacts(
        debugDir: java.nio.file.Path,
        statusDir: java.nio.file.Path,
    ) {
        val expectedDebugFiles =
            listOf(
                "xml2tex/00.params-and-vars.xml",
                "xml2tex/04.loaded-config.xml",
                "xml2tex/08.config.xsl",
                "xml2tex/30.escape-bad-chars.xml",
                "xml2tex/33.xml2tex.xml",
                "xml2tex/36.clean.xml",
            )
        for (relative in expectedDebugFiles) {
            val debugFile = debugDir.resolve(relative)
            assertTrue(debugFile.exists(), "Missing debug file: $debugFile")
            assertTrue(debugFile.readText().trimStart().startsWith("<"), "Debug file is not XML: $debugFile")
        }

        val expectedStatusFiles =
            listOf(
                "xml2tex-validate-config.txt",
                "xml2tex-convert-tables.txt",
                "xml2tex-convert-xml.txt",
            )
        for (statusFile in expectedStatusFiles) {
            val file = statusDir.resolve(statusFile)
            assertTrue(file.exists(), "Missing status file: $file")
            assertEquals(true, file.readText().isNotBlank())
        }
    }
}
