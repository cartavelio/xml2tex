package org.cartavelio.xml2tex

import com.xmlcalabash.exceptions.XProcException
import net.sf.saxon.s9api.QName
import net.sf.saxon.s9api.XdmAtomicValue
import org.junit.jupiter.api.Test
import java.nio.file.Path
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class Xml2TexTablesAndMathTest {
    private val env: Xml2TexTestSupport
        get() = Xml2TexTestSupport.shared

    private fun blockingNormalizationCatalog(dir: Path): Path {
        val absent = dir.resolve("absent-calstable-normalization").toUri()
        val entries =
            listOf(
                "call-normalize.xsl",
                "normalize.xsl",
                "normalize-colnames.xsl",
                "resolve-nested-tables.xsl",
            ).joinToString("\n") { file ->
                """  <uri name="http://transpect.io/xslt-util/calstable/xsl/$file" uri="$absent/$file"/>"""
            }
        val content =
            "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
                "<catalog xmlns=\"urn:oasis:names:tc:entity:xmlns:xml:catalog\">\n" +
                entries + "\n" +
                "</catalog>"
        return env.writeXml(dir, "block-normalization-catalog.xml", content)
    }

    private fun minimalTableConf(
        dir: Path,
        name: String,
        tableModelAttr: String? = "htmltabs",
        extraAttrs: String = "",
    ): Path {
        val modelAttr = tableModelAttr?.let { """table-model="$it" """ }.orEmpty()
        return env.writeXml(
            dir,
            name,
            """
            <?xml version="1.0" encoding="UTF-8"?>
            <set xmlns="http://transpect.io/xml2tex"
                 $modelAttr$extraAttrs>
              <ns prefix="dbk" uri="http://docbook.org/ns/docbook"/>
              <ns prefix="html" uri="http://www.w3.org/1999/xhtml"/>
              <template context="dbk:para"><rule><text/></rule></template>
              <charmap><char character="&#xa0;" string="~"/></charmap>
            </set>
            """,
        )
    }

    @Test
    fun convertsHtmlTablesViaDefaultCatalogAndOverrideStylesheet() {
        val dir = env.caseDir("html-to-cals")
        val conf = minimalTableConf(dir, "conf.xml", "htmltabs")
        val blockCatalog = blockingNormalizationCatalog(dir)
        val source =
            env.writeXml(
                dir,
                "input.xml",
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <hub xmlns="http://docbook.org/ns/docbook" xmlns:html="http://www.w3.org/1999/xhtml">
                  <html:table>
                    <html:tr>
                      <html:td><para>A1</para></html:td>
                      <html:td><para>B1</para></html:td>
                    </html:tr>
                  </html:table>
                </hub>
                """,
            )

        val defaultResult =
            env.runner.convert(
                Xml2TexRequest(
                    source = source,
                    conf = conf,
                    options = mapOf("only-tex-body" to "yes"),
                    extraCatalogs = listOf(blockCatalog),
                ),
            )
        assertContains(defaultResult.tex, "\\begin{htmltab}")
        assertContains(defaultResult.tex, "\\HTtd[]{A1}")
        assertContains(defaultResult.tex, "\\HTtd[]{B1}")
        assertContains(defaultResult.tex, "\\end{htmltab}")

        val overrideXsl = writeHtml2CalsOverride(dir)
        val overrideResult =
            env.runner.convert(
                Xml2TexRequest(
                    source = source,
                    conf = conf,
                    html2calstableXslt = overrideXsl,
                    options = mapOf("only-tex-body" to "yes"),
                    extraCatalogs = listOf(blockCatalog),
                ),
            )
        assertContains(overrideResult.tex, "CUSTOM-HTML2CALS-OVERRIDE")
        assertFalse(overrideResult.tex.contains("\\begin{htmltab}"))
    }

    private fun writeHtml2CalsOverride(dir: Path): Path =
        env.writeXml(
            dir,
            "override-html2cals.xsl",
            """
            <?xml version="1.0" encoding="UTF-8"?>
            <xsl:stylesheet xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
              xmlns:dbk="http://docbook.org/ns/docbook" version="2.0">
              <xsl:param name="process-tables-only" select="'yes'"/>
              <xsl:template match="@* | node()" mode="html2cals">
                <xsl:copy><xsl:apply-templates select="@*, node()" mode="#current"/></xsl:copy>
              </xsl:template>
              <xsl:template match="*:table" mode="html2cals">
                <dbk:para>CUSTOM-HTML2CALS-OVERRIDE</dbk:para>
              </xsl:template>
            </xsl:stylesheet>
            """,
        )

    @Test
    fun convertsCalsTablesWithHtmltabsSpansCssAndSubheadRegex() {
        val dir = env.caseDir("cals-htmltabs")
        val conf =
            minimalTableConf(
                dir,
                "conf.xml",
                "htmltabs",
                extraAttrs = """table-subhead-cell-style-regex="^subhead-cell$" """,
            )
        val source =
            env.writeXml(
                dir,
                "input.xml",
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <hub xmlns="http://docbook.org/ns/docbook" xmlns:css="http://www.w3.org/1996/css">
                  <informaltable role="data-grid">
                    <tgroup cols="2">
                      <colspec colnum="1" colname="c1" colwidth="100pt"/>
                      <colspec colnum="2" colname="c2" colwidth="100pt"/>
                      <thead>
                        <row>
                          <entry namest="c1" nameend="c2"><para>Header Span</para></entry>
                        </row>
                      </thead>
                      <tbody>
                        <row>
                          <entry role="subhead-cell" css:background-color="#EEEEEE"><para>Subhead</para></entry>
                          <entry morerows="1" css:text-align="center"><para>Tall Cell</para></entry>
                        </row>
                        <row>
                          <entry><para>Bottom Left</para></entry>
                        </row>
                      </tbody>
                    </tgroup>
                  </informaltable>
                </hub>
                """,
            )

        val result =
            env.runner.convert(
                Xml2TexRequest(source = source, conf = conf, options = mapOf("only-tex-body" to "yes")),
            )
        assertContains(result.tex, "\\begin{htmltab}[class=data-grid]")
        assertContains(result.tex, "\\begin{colgroup}")
        assertContains(result.tex, "\\HTcol[width=50\\%]")
        assertContains(result.tex, "\\begin{thead}")
        assertContains(result.tex, "\\HTth[colspan=2]{Header Span}")
        assertContains(result.tex, "\\HTth[style={background-color:\\#EEEEEE},class=subhead-cell]{Subhead}")
        assertContains(result.tex, "\\HTtd[style={text-align:center},rowspan=2]{Tall Cell}")
        assertContains(result.tex, "\\HTtd{Bottom Left}")
        assertContains(result.tex, "\\end{htmltab}")
    }

    @Test
    fun convertsFourColumnSpanningTableWithoutNormalization() {
        val dir = env.caseDir("cals-four-column-spanning")
        val blockCatalog = blockingNormalizationCatalog(dir)
        val defaultConf = minimalTableConf(dir, "conf-default.xml", tableModelAttr = null)
        val explicitConf = minimalTableConf(dir, "conf-htmltabs.xml", tableModelAttr = "htmltabs")
        val source = writeFourColumnSpanningTable(dir)

        for (conf in listOf(defaultConf, explicitConf)) {
            val result =
                env.runner.convert(
                    Xml2TexRequest(
                        source = source,
                        conf = conf,
                        options = mapOf("only-tex-body" to "yes"),
                        extraCatalogs = listOf(blockCatalog),
                    ),
                )
            assertTrue(result.reports.isEmpty(), "Expected no reports for ${conf.fileName}: ${result.reports}")
            assertFourColumnThirteenCellHtmltab(result.tex)
        }
    }

    @Test
    fun rejectsRemovedTabularAndTabularxTableModels() {
        val dir = env.caseDir("removed-table-models")
        val source = writeFourColumnSpanningTable(dir)
        val defaultConf = minimalTableConf(dir, "conf-default.xml", tableModelAttr = null)

        for (removed in listOf("tabular", "tabularx")) {
            val optionError =
                assertFailsWith<XProcException> {
                    env.runner.convert(
                        Xml2TexRequest(
                            source = source,
                            conf = defaultConf,
                            options = mapOf("table-model" to removed, "only-tex-body" to "yes"),
                        ),
                    )
                }
            assertContains(optionError.message.orEmpty(), "unsupported-table-model")

            val conf = minimalTableConf(dir, "conf-$removed.xml", tableModelAttr = removed)
            val confError =
                assertFailsWith<XProcException> {
                    env.runner.convert(
                        Xml2TexRequest(
                            source = source,
                            conf = conf,
                            options = mapOf("only-tex-body" to "yes"),
                        ),
                    )
                }
            assertContains(confError.message.orEmpty(), "unsupported-table-model")
        }

        val noTableSource =
            env.writeXml(
                dir,
                "no-table.xml",
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <hub xmlns="http://docbook.org/ns/docbook"><para>Plain text only</para></hub>
                """,
            )
        val tabularxConf = minimalTableConf(dir, "conf-tabularx-schema.xml", tableModelAttr = "tabularx")
        val schemaCheck =
            env.runner.convert(
                Xml2TexRequest(source = noTableSource, conf = tabularxConf, options = mapOf("only-tex-body" to "yes")),
            )
        assertTrue(schemaCheck.reports.isNotEmpty(), "Schema must report removed tabularx table-model")
    }

    @Test
    fun convertsMathMlWithNormalizationStyleAndCustomTexmap() {
        val dir = env.caseDir("mathml-options")
        val conf =
            env.writeXml(
                dir,
                "conf.xml",
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <set xmlns="http://transpect.io/xml2tex">
                  <ns prefix="dbk" uri="http://docbook.org/ns/docbook"/>
                  <template context="dbk:para"><rule break-after="1"><text/></rule></template>
                  <template context="dbk:equation"><rule name="equation" type="env"><text/></rule></template>
                  <charmap><char character="&#xa0;" string="~"/></charmap>
                </set>
                """,
            )
        val source =
            env.writeXml(
                dir,
                "input.xml",
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <hub xmlns="http://docbook.org/ns/docbook" xmlns:mml="http://www.w3.org/1998/Math/MathML">
                  <equation>
                    <mml:math display="block">
                      <mml:mi>s</mml:mi><mml:mi>i</mml:mi><mml:mi>n</mml:mi>
                      <mml:mo>(</mml:mo><mml:mi>&#x03B1;</mml:mi><mml:mo>)</mml:mo>
                      <mml:mo>+</mml:mo>
                      <mml:mfrac><mml:mn>1</mml:mn><mml:mn>2</mml:mn></mml:mfrac>
                    </mml:math>
                  </equation>
                  <para>Empty math below:</para>
                  <equation><mml:math><mml:mi> </mml:mi></mml:math></equation>
                </hub>
                """,
            )

        val result =
            env.runner.convert(
                Xml2TexRequest(
                    source = source,
                    conf = conf,
                    options =
                        mapOf(
                            "preprocessing" to "yes",
                            "set-math-style" to "yes",
                            "texmap-uri" to "../texmap/katexmap.xml",
                            "only-tex-body" to "yes",
                        ),
                ),
            )
        assertContains(result.tex, "\\displaystyle")
        assertContains(result.tex, "\\alpha")
        assertContains(result.tex, "\\frac{1}{2}")
        val normalizedXml = assertNotNull(result.xmlWithNormalizedEquations)
        assertTrue(normalizedXml.contains("mfrac"))
    }

    @Test
    fun forwardsPathsAndParameterMapToMathMlPreprocessMode() {
        val dir = env.caseDir("mathml-preprocess-params")
        val s9y1 = dir.resolve("s9y1")
        env.writeXml(
            s9y1,
            "mml-normalize/mml-normalize.xsl",
            """
            <?xml version="1.0" encoding="UTF-8"?>
            <xsl:stylesheet xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
              xmlns:mml="http://www.w3.org/1998/Math/MathML" version="2.0">
              <xsl:import href="http://transpect.io/mml-normalize/xsl/mml-normalize.xsl"/>
              <xsl:param name="paths-marker" select="'UNSET-PATHS'"/>
              <xsl:param name="map-marker" select="'UNSET-MAP'"/>
              <xsl:template match="mml:mi[. eq 'x']" mode="mml2tex-preprocess">
                <mml:mi><xsl:value-of select="concat(${'$'}paths-marker, '_', ${'$'}map-marker)"/></mml:mi>
              </xsl:template>
            </xsl:stylesheet>
            """,
        )
        val conf = minimalTableConf(dir, "conf.xml", "htmltabs")
        val source =
            env.writeXml(
                dir,
                "input.xml",
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <hub xmlns="http://docbook.org/ns/docbook" xmlns:mml="http://www.w3.org/1998/Math/MathML">
                  <para><mml:math><mml:mi>x</mml:mi></mml:math></para>
                </hub>
                """,
            )
        val paths =
            env.writeXml(
                dir,
                "paths.xml",
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <c:param-set xmlns:c="http://www.w3.org/ns/xproc-step">
                  <c:param name="s9y1-path" value="${s9y1.toUri()}"/>
                  <c:param name="paths-marker" value="PATHVAL"/>
                </c:param-set>
                """,
            )

        val result =
            env.runner.convert(
                Xml2TexRequest(
                    source = source,
                    conf = conf,
                    paths = paths,
                    options = mapOf("preprocessing" to "yes", "only-tex-body" to "yes"),
                    parameters = mapOf(QName("map-marker") to XdmAtomicValue("MAPVAL")),
                ),
            )
        val normalizedXml = assertNotNull(result.xmlWithNormalizedEquations)
        assertContains(normalizedXml, "PATHVAL_MAPVAL")
        assertFalse(normalizedXml.contains("UNSET-PATHS"))
        assertFalse(normalizedXml.contains("UNSET-MAP"))
    }

    private fun writeFourColumnSpanningTable(dir: Path): Path =
        env.writeXml(
            dir,
            "four-col-spanning.xml",
            """
            <?xml version="1.0" encoding="UTF-8"?>
            <hub xmlns="http://docbook.org/ns/docbook">
              <informaltable>
                <tgroup cols="4">
                  <colspec colnum="1" colname="c1" colwidth="75pt"/>
                  <colspec colnum="2" colname="c2" colwidth="75pt"/>
                  <colspec colnum="3" colname="c3" colwidth="75pt"/>
                  <colspec colnum="4" colname="c4" colwidth="75pt"/>
                  <thead>
                    <row>
                      <entry namest="c1" nameend="c2"><para>HeadWide</para></entry>
                      <entry colname="c3"><para>HeadThree</para></entry>
                      <entry colname="c4"><para>HeadFour</para></entry>
                    </row>
                  </thead>
                  <tbody>
                    <row>
                      <entry colname="c1" morerows="1"><para>Tall</para></entry>
                      <entry colname="c2"><para>Plain</para></entry>
                      <entry namest="c3" nameend="c4" morerows="1"><para>Block</para></entry>
                    </row>
                    <row>
                      <entry colname="c2"><para>Middle</para></entry>
                    </row>
                    <row>
                      <entry colname="c1"><para>Left</para></entry>
                      <entry colname="c2" morerows="1"><para>Deep</para></entry>
                      <entry colname="c3"><para>Third</para></entry>
                      <entry colname="c4"><para>Fourth</para></entry>
                    </row>
                    <row>
                      <entry colname="c1"><para>Last</para></entry>
                      <entry namest="c3" nameend="c4"><para>Wide</para></entry>
                    </row>
                  </tbody>
                </tgroup>
              </informaltable>
            </hub>
            """,
        )

    private fun assertFourColumnThirteenCellHtmltab(tex: String) {
        assertContains(tex, "\\begin{htmltab}")
        assertContains(tex, "\\end{htmltab}")
        val colCount = Regex("""\\HTcol\b""").findAll(tex).count()
        assertEquals(4, colCount, "Expected 4 \\HTcol declarations:\n$tex")
        val cells = Regex("""\\HT(?:th|td)(?:\[[^\]]*\])?\{([^{}]*)\}""").findAll(tex).toList()
        val cellTexts = cells.map { it.groupValues[1].trim() }
        assertEquals(
            listOf(
                "HeadWide",
                "HeadThree",
                "HeadFour",
                "Tall",
                "Plain",
                "Block",
                "Middle",
                "Left",
                "Deep",
                "Third",
                "Fourth",
                "Last",
                "Wide",
            ),
            cellTexts,
            "Expected exact 13 filled cells in order:\n$tex",
        )
        assertTrue(cellTexts.none { it.isEmpty() }, "Unexpected empty cell:\n$tex")
        assertContains(tex, "\\HTth[colspan=2]{HeadWide}")
        assertContains(tex, "\\HTtd[rowspan=2]{Tall}")
        assertContains(tex, "colspan=2")
        assertContains(tex, "rowspan=2")
        assertTrue(
            tex.contains("\\HTtd[colspan=2,rowspan=2]{Block}") ||
                tex.contains("\\HTtd[rowspan=2,colspan=2]{Block}"),
            "Expected 2x2 span on Block:\n$tex",
        )
        assertContains(tex, "\\HTtd[rowspan=2]{Deep}")
        assertContains(tex, "\\HTtd[colspan=2]{Wide}")
    }
}
