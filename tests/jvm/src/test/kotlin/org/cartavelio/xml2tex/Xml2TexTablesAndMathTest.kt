package org.cartavelio.xml2tex

import net.sf.saxon.s9api.QName
import net.sf.saxon.s9api.XdmAtomicValue
import org.junit.jupiter.api.Test
import kotlin.test.assertContains
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class Xml2TexTablesAndMathTest {
    private val env: Xml2TexTestSupport
        get() = Xml2TexTestSupport.shared

    private fun minimalTableConf(
        dir: java.nio.file.Path,
        name: String,
        tableModelAttr: String,
        extraAttrs: String = "",
    ): java.nio.file.Path =
        env.writeXml(
            dir,
            name,
            """
            <?xml version="1.0" encoding="UTF-8"?>
            <set xmlns="http://transpect.io/xml2tex"
                 table-model="$tableModelAttr" $extraAttrs>
              <ns prefix="dbk" uri="http://docbook.org/ns/docbook"/>
              <ns prefix="html" uri="http://www.w3.org/1999/xhtml"/>
              <template context="dbk:para"><rule><text/></rule></template>
              <charmap><char character="&#xa0;" string="~"/></charmap>
            </set>
            """,
        )

    @Test
    fun convertsHtmlTablesViaDefaultCatalogAndOverrideStylesheet() {
        val dir = env.caseDir("html-to-cals")
        val conf = minimalTableConf(dir, "conf.xml", "tabular")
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
                Xml2TexRequest(source = source, conf = conf, options = mapOf("only-tex-body" to "yes")),
            )
        assertContains(defaultResult.tex, "\\begin{tabular}")
        assertContains(defaultResult.tex, "A1 &")
        assertContains(defaultResult.tex, "B1")
        assertContains(defaultResult.tex, "\\end{tabular}")

        val overrideXsl =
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
        val overrideResult =
            env.runner.convert(
                Xml2TexRequest(
                    source = source,
                    conf = conf,
                    html2calstableXslt = overrideXsl,
                    options = mapOf("only-tex-body" to "yes"),
                ),
            )
        assertContains(overrideResult.tex, "CUSTOM-HTML2CALS-OVERRIDE")
        assertFalse(overrideResult.tex.contains("\\begin{tabular}"))
    }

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
    fun resolvesNestedTablesAndRespectsBlindTableGridOption() {
        val dir = env.caseDir("cals-nested-and-grid")
        val conf = minimalTableConf(dir, "conf.xml", "tabularx", extraAttrs = """table-grid="yes" """)
        val source =
            env.writeXml(
                dir,
                "input.xml",
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <hub xmlns="http://docbook.org/ns/docbook">
                  <informaltable role="blind-table">
                    <tgroup cols="2">
                      <colspec colnum="1" colname="c1" colwidth="100pt"/>
                      <colspec colnum="2" colname="c2" colwidth="100pt"/>
                      <tbody>
                        <row>
                          <entry><para>OuterLeft</para></entry>
                          <entry>
                            <informaltable>
                              <tgroup cols="1">
                                <colspec colnum="1" colname="n1" colwidth="100pt"/>
                                <tbody>
                                  <row><entry><para>InnerOne</para></entry></row>
                                  <row><entry><para>InnerTwo</para></entry></row>
                                </tbody>
                              </tgroup>
                            </informaltable>
                          </entry>
                        </row>
                      </tbody>
                    </tgroup>
                  </informaltable>
                </hub>
                """,
            )

        val resolved =
            env.runner.convert(
                Xml2TexRequest(
                    source = source,
                    conf = conf,
                    options = mapOf("nested-tables" to "no", "only-tex-body" to "yes"),
                ),
            )
        assertContains(resolved.tex, "\\begin{tabularx}{\\textwidth}")
        assertContains(resolved.tex, "OuterLeft")
        assertContains(resolved.tex, "InnerOne")
        assertContains(resolved.tex, "InnerTwo")
        assertFalse(resolved.tex.contains("\\hline"), "blind-table must suppress table grid lines")
        assertEqualsOneTabularx(resolved.tex)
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
        val conf = minimalTableConf(dir, "conf.xml", "tabular")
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

    private fun assertEqualsOneTabularx(tex: String) {
        val count = Regex("""\\begin\{tabularx\}""").findAll(tex).count()
        assertTrue(count == 1, "Expected nested table to be flattened into 1 tabularx, found $count:\n$tex")
    }
}
