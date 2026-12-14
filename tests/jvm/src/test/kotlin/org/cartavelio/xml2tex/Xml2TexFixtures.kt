package org.cartavelio.xml2tex

import java.nio.file.Path

object Xml2TexFixtures {
    fun writeMultiLevelConfigFixtures(
        env: Xml2TexTestSupport,
        dir: Path,
    ): Pair<Path, Path> {
        writeBaseAndMidConfigs(env, dir)
        val outerConf = writeOuterConfig(env, dir)
        val source =
            env.writeXml(
                dir,
                "input.xml",
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <hub xmlns="http://docbook.org/ns/docbook">
                  <title>Chapter One</title>
                  <para>Dash&#x2014;and ellipsis&#x2026;</para>
                </hub>
                """,
            )
        return source to outerConf
    }

    private fun writeBaseAndMidConfigs(
        env: Xml2TexTestSupport,
        dir: Path,
    ) {
        env.writeXml(
            dir,
            "base/helper.xsl",
            """
            <?xml version="1.0" encoding="UTF-8"?>
            <xsl:stylesheet xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
              xmlns:functx="http://www.functx.com" version="2.0">
              <xsl:function name="functx:repeat-string">
                <xsl:param name="s"/>
                <xsl:param name="n"/>
                <xsl:sequence select="'OVERRIDDEN-FUNCTX'"/>
              </xsl:function>
            </xsl:stylesheet>
            """,
        )
        env.writeXml(
            dir,
            "base/base.conf.xml",
            """
            <?xml version="1.0" encoding="UTF-8"?>
            <set xmlns="http://transpect.io/xml2tex"
                 xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
                 xmlns:xs="http://www.w3.org/2001/XMLSchema"
                 xmlns:demo="http://example.org/demo"
                 xmlns:functx="http://www.functx.com">
              <xsl:import href="helper.xsl"/>
              <ns prefix="dbk" uri="http://docbook.org/ns/docbook"/>
              <ns prefix="demo" uri="http://example.org/demo"/>
              <xsl:function name="demo:tag" as="xs:string">
                <xsl:param name="label" as="xs:string"/>
                <xsl:sequence select="concat('BASE1:', ${'$'}label)"/>
              </xsl:function>
              <xsl:function name="demo:tag" as="xs:string">
                <xsl:param name="label" as="xs:string"/>
                <xsl:param name="suffix" as="xs:string"/>
                <xsl:sequence select="concat('BASE2:', ${'$'}label, ':', ${'$'}suffix)"/>
              </xsl:function>
              <preamble>\documentclass{article}</preamble>
              <template context="dbk:para">
                <rule name="textbf" type="cmd"><param/></rule>
              </template>
              <charmap>
                <char character="&#x2014;" string="---"/>
                <char character="&#x2026;" string="\ldots{}"/>
              </charmap>
            </set>
            """,
        )
    }

    private fun writeOuterConfig(
        env: Xml2TexTestSupport,
        dir: Path,
    ): Path {
        env.writeXml(
            dir,
            "mid/middle.conf.xml",
            """
            <?xml version="1.0" encoding="UTF-8"?>
            <set xmlns="http://transpect.io/xml2tex"
                 xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
                 xmlns:xs="http://www.w3.org/2001/XMLSchema"
                 xmlns:demo="http://example.org/demo">
              <import href="../base/base.conf.xml"/>
              <xsl:function name="demo:tag" as="xs:string">
                <xsl:param name="label" as="xs:string"/>
                <xsl:sequence select="concat('MID1:', ${'$'}label)"/>
              </xsl:function>
              <xsl:template match="dbk:title" mode="demo:extra">
                <xsl:text>[EXTRA:</xsl:text>
                <xsl:value-of select="."/>
                <xsl:text>]</xsl:text>
              </xsl:template>
              <template context="dbk:title">
                <rule name="section" type="cmd"><param/></rule>
              </template>
              <charmap>
                <char character="&#x2014;" string="--override--"/>
              </charmap>
            </set>
            """,
        )
        return env.writeXml(
            dir,
            "outer/outer.conf.xml",
            """
            <?xml version="1.0" encoding="UTF-8"?>
            <set xmlns="http://transpect.io/xml2tex"
                 xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
                 xmlns:demo="http://example.org/demo"
                 xmlns:functx="http://www.functx.com">
              <import href="../mid/middle.conf.xml"/>
              <xsl:template match="dbk:title" mode="xml2tex" priority="1000000">
                <xsl:text>WRAP[</xsl:text>
                <xsl:next-match/>
                <xsl:text>]</xsl:text>
                <xsl:apply-templates select="." mode="demo:extra"/>
                <xsl:value-of select="concat('|', demo:tag('a'), '|', demo:tag('a', 'b'), '|', functx:repeat-string('x', 2))"/>
              </xsl:template>
            </set>
            """,
        )
    }

    fun writeCascadeFixtures(
        env: Xml2TexTestSupport,
        dir: Path,
    ): CascadeFixturePaths {
        val s9y1 = dir.resolve("s9y1")
        val s9y9 = dir.resolve("s9y9")
        writeCascadeGenerators(env, s9y1, s9y9)
        val conf =
            env.writeXml(
                dir,
                "conf.xml",
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <set xmlns="http://transpect.io/xml2tex">
                  <ns prefix="dbk" uri="http://docbook.org/ns/docbook"/>
                  <front>% DEFAULT-FRONT</front>
                  <template context="dbk:para"><rule><text/></rule></template>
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
                <hub xmlns="http://docbook.org/ns/docbook"><para>Cascade body</para></hub>
                """,
            )
        val extraCatalog = writeCatalogOverride(env, dir)
        return CascadeFixturePaths(source, conf, s9y1, s9y9, extraCatalog)
    }

    private fun writeCascadeGenerators(
        env: Xml2TexTestSupport,
        s9y1: Path,
        s9y9: Path,
    ) {
        env.writeXml(
            s9y9,
            "xml2tex/xml2tex.xsl",
            """
            <?xml version="1.0" encoding="UTF-8"?>
            <xsl:stylesheet xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
              xmlns:xml2tex="http://transpect.io/xml2tex" version="2.0">
              <xsl:import href="http://transpect.io/xml2tex/xsl/xml2tex.xsl"/>
              <xsl:template match="xml2tex:front">
                <xsl:element name="xsl:text">% S9Y9-GENERATOR&#xa;</xsl:element>
              </xsl:template>
            </xsl:stylesheet>
            """,
        )
        env.writeXml(
            s9y1,
            "xml2tex/xml2tex.xsl.xsl",
            """
            <?xml version="1.0" encoding="UTF-8"?>
            <xsl:stylesheet xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
              xmlns:xso="tobereplaced" version="2.0">
              <xsl:namespace-alias stylesheet-prefix="xso" result-prefix="xsl"/>
              <xsl:param name="cascade-marker" select="'S9Y1-DYNAMIC'"/>
              <xsl:template name="main">
                <xso:stylesheet version="2.0" xmlns:xml2tex="http://transpect.io/xml2tex">
                  <xso:import href="http://transpect.io/xml2tex/xsl/xml2tex.xsl"/>
                  <xso:template match="xml2tex:front">
                    <xso:element name="xsl:text">% <xsl:value-of select="${'$'}cascade-marker"/>&#xa;</xso:element>
                  </xso:template>
                </xso:stylesheet>
              </xsl:template>
            </xsl:stylesheet>
            """,
        )
    }

    private fun writeCatalogOverride(
        env: Xml2TexTestSupport,
        dir: Path,
    ): Path {
        val catalogGenerator =
            env.writeXml(
                dir.resolve("catalog-override"),
                "custom-xml2tex.xsl",
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <xsl:stylesheet xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
                  xmlns:xml2tex="http://transpect.io/xml2tex" version="2.0">
                  <xsl:import href="${env.repoRoot.resolve("xsl/xml2tex.xsl").toUri()}"/>
                  <xsl:template match="xml2tex:front">
                    <xsl:element name="xsl:text">% CATALOG-FALLBACK-OVERRIDE&#xa;</xsl:element>
                  </xsl:template>
                </xsl:stylesheet>
                """,
            )
        return Dependencies.writeCatalog(
            target = dir.resolve("override-catalog.xml"),
            catalogs = emptyList(),
            rewrites =
                mapOf(
                    "http://transpect.io/xml2tex/xsl/xml2tex.xsl" to catalogGenerator.toUri().toString(),
                ),
        )
    }

    fun writeSidecarAndCleanFixtures(
        env: Xml2TexTestSupport,
        dir: Path,
        bibPath: Path,
        svgPath: Path,
    ): Pair<Path, Path> {
        val conf =
            env.writeXml(
                dir,
                "conf.xml",
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <set xmlns="http://transpect.io/xml2tex"
                     xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
                     style-attribute="role"
                     decompose-diacritics="no">
                  <ns prefix="dbk" uri="http://docbook.org/ns/docbook"/>
                  <ns prefix="svg" uri="http://www.w3.org/2000/svg"/>
                  <style name="emph" start="\emph{" end="}"/>
                  <template context="dbk:para">
                    <rule break-after="1"><text/></rule>
                  </template>
                  <template context="dbk:bibliography">
                    <rule name="bibliography" type="cmd"><param>refs</param></rule>
                    <file href="${bibPath.toUri()}" method="text" encoding="utf-8"/>
                  </template>
                  <template context="svg:svg">
                    <rule name="includegraphics" type="cmd"><param>diagram.svg</param></rule>
                    <file href="${svgPath.toUri()}" method="xml" encoding="utf-8"/>
                  </template>
                  <regex regex="(\d{4})-(\d{2})-(\d{2})">
                    <rule type="cmd" name="isodate">
                      <param regex-group="1"/>
                      <param regex-group="2"/>
                      <param regex-group="3"/>
                    </rule>
                  </regex>
                  <charmap>
                    <char character="&#x2019;" string="'"/>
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
                <hub xmlns="http://docbook.org/ns/docbook" xmlns:svg="http://www.w3.org/2000/svg">
                  <para>100% &amp; _ # $ [ok] <?passthru <raw>&</raw>?> <?latex \pagebreak?> 2026-12-14 <phrase role="emph">don&#x2019;t</phrase></para>
                  <bibliography>@book{k1, title={Test}}</bibliography>
                  <svg:svg width="10" height="10"><svg:rect width="5" height="5"/></svg:svg>
                </hub>
                """,
            )
        return source to conf
    }

    fun writeDiamondConfigFixtures(
        env: Xml2TexTestSupport,
        dir: Path,
    ): Pair<Path, Path> {
        writeDiamondCommonAndMidConfigs(env, dir)
        val outerConf =
            env.writeXml(
                dir,
                "outer/outer.conf.xml",
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <set xmlns="http://transpect.io/xml2tex"
                     xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
                     xmlns:demo="http://example.org/diamond">
                  <import href="../mid/mid.conf.xml"/>
                  <import href="../common/common.conf.xml"/>
                  <template context="dbk:emphasis">
                    <rule name="emph" type="cmd">
                      <param>
                        <xsl:value-of select="concat(demo:shared-tag(), ':')"/>
                        <xsl:apply-templates mode="xml2tex"/>
                      </param>
                    </rule>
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
                <hub xmlns="http://docbook.org/ns/docbook">
                  <title>Diamond Title</title>
                  <para><emphasis>Shared</emphasis>&#x2026;</para>
                </hub>
                """,
            )
        return source to outerConf
    }

    private fun writeDiamondCommonAndMidConfigs(
        env: Xml2TexTestSupport,
        dir: Path,
    ) {
        env.writeXml(
            dir,
            "common/shared.xsl",
            """
            <?xml version="1.0" encoding="UTF-8"?>
            <xsl:stylesheet xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
              xmlns:demo="http://example.org/diamond" version="2.0">
              <xsl:function name="demo:shared-tag">
                <xsl:sequence select="'DIAMOND-SHARED'"/>
              </xsl:function>
            </xsl:stylesheet>
            """,
        )
        env.writeXml(
            dir,
            "common/common.conf.xml",
            """
            <?xml version="1.0" encoding="UTF-8"?>
            <set xmlns="http://transpect.io/xml2tex"
                 xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
                 xmlns:demo="http://example.org/diamond">
              <xsl:import href="shared.xsl"/>
              <ns prefix="dbk" uri="http://docbook.org/ns/docbook"/>
              <ns prefix="demo" uri="http://example.org/diamond"/>
              <template context="dbk:para"><rule><text/></rule></template>
              <charmap><char character="&#x2026;" string="\ldots{}"/></charmap>
            </set>
            """,
        )
        env.writeXml(
            dir,
            "mid/mid.conf.xml",
            """
            <?xml version="1.0" encoding="UTF-8"?>
            <set xmlns="http://transpect.io/xml2tex">
              <import href="../common/common.conf.xml"/>
              <template context="dbk:title"><rule name="section" type="cmd"><param/></rule></template>
            </set>
            """,
        )
    }
}

data class CascadeFixturePaths(
    val source: Path,
    val conf: Path,
    val s9y1: Path,
    val s9y9: Path,
    val extraCatalog: Path,
)
