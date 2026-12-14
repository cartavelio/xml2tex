package org.cartavelio.xml2tex

import com.xmlcalabash.exceptions.XProcException
import org.junit.jupiter.api.Test
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.test.assertContains
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class Xml2TexFailurePathsTest {
    private val env: Xml2TexTestSupport
        get() = Xml2TexTestSupport.shared

    @Test
    fun warnsAndReportsInvalidConfigurationAgainstRelaxNgSchema() {
        val dir = env.caseDir("invalid-rng-config")
        val conf =
            env.writeXml(
                dir,
                "invalid.conf.xml",
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <set xmlns="http://transpect.io/xml2tex" table-model="not-a-valid-model">
                  <ns prefix="dbk" uri="http://docbook.org/ns/docbook"/>
                  <template context="dbk:para"><rule><text/></rule></template>
                </set>
                """,
            )
        val source =
            env.writeXml(
                dir,
                "input.xml",
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <hub xmlns="http://docbook.org/ns/docbook"><para>Still converts</para></hub>
                """,
            )

        val result =
            env.runner.convert(
                Xml2TexRequest(source = source, conf = conf, options = mapOf("only-tex-body" to "yes")),
            )
        assertContains(result.tex, "Still converts")
        assertTrue(
            result.reports.isNotEmpty(),
            "Expected schema validation error report on report port",
        )
        assertTrue(
            result.messages.any { it.contains("Configuration is not valid with respect to the schema") },
            "Expected schema validation warning message, got: ${result.messages}",
        )
    }

    @Test
    fun handlesMissingImportedConfigForBothFailOnErrorSettings() {
        val dir = env.caseDir("missing-import")
        val conf =
            env.writeXml(
                dir,
                "conf.xml",
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <set xmlns="http://transpect.io/xml2tex">
                  <import href="does-not-exist.xml"/>
                  <ns prefix="dbk" uri="http://docbook.org/ns/docbook"/>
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
                <hub xmlns="http://docbook.org/ns/docbook"><para>Fallback body</para></hub>
                """,
            )

        val ex =
            assertFailsWith<XProcException> {
                env.runner.convert(
                    Xml2TexRequest(source = source, conf = conf, options = mapOf("fail-on-error" to "yes")),
                )
            }
        assertContains(ex.message.orEmpty(), "load-config-error")

        val recovered =
            env.runner.convert(
                Xml2TexRequest(
                    source = source,
                    conf = conf,
                    options = mapOf("fail-on-error" to "no", "only-tex-body" to "yes"),
                ),
            )
        assertContains(recovered.tex, "Fallback body")
        assertTrue(recovered.reports.any { it.contains("errors") })
    }

    @Test
    fun detectsCircularConfigurationImports() {
        val dir = env.caseDir("circular-import")
        val confA =
            env.writeXml(
                dir,
                "a.xml",
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <set xmlns="http://transpect.io/xml2tex">
                  <import href="b.xml"/>
                  <ns prefix="dbk" uri="http://docbook.org/ns/docbook"/>
                  <template context="dbk:para"><rule><text/></rule></template>
                </set>
                """,
            )
        env.writeXml(
            dir,
            "b.xml",
            """
            <?xml version="1.0" encoding="UTF-8"?>
            <set xmlns="http://transpect.io/xml2tex">
              <import href="a.xml"/>
            </set>
            """,
        )

        val ex =
            assertFailsWith<XProcException> {
                env.runner.loadConfig(conf = confA, failOnError = "yes")
            }
        assertContains(ex.message.orEmpty(), "circular-import")

        val recovered = env.runner.loadConfig(conf = confA, failOnError = "no")
        assertTrue(recovered.reports.any { it.contains("circular-import") })
    }

    @Test
    fun handlesXsltRuntimeErrorForBothFailOnErrorSettings() {
        val dir = env.caseDir("xslt-runtime-error")
        val debugDir = dir.resolve("debug")
        val statusDir = dir.resolve("status")
        val conf =
            env.writeXml(
                dir,
                "failing.conf.xml",
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <set xmlns="http://transpect.io/xml2tex"
                     xmlns:xsl="http://www.w3.org/1999/XSL/Transform">
                  <ns prefix="dbk" uri="http://docbook.org/ns/docbook"/>
                  <template context="dbk:para">
                    <xsl:message terminate="yes">SYNTHETIC-XSLT-FAILURE</xsl:message>
                  </template>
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
                <hub xmlns="http://docbook.org/ns/docbook"><para>Trigger</para></hub>
                """,
            )

        val ex =
            assertFailsWith<XProcException> {
                env.runner.convert(
                    Xml2TexRequest(source = source, conf = conf, options = mapOf("fail-on-error" to "yes")),
                )
            }
        assertContains(ex.message.orEmpty(), "xslt-mode-failed")

        val recovered =
            env.runner.convert(
                Xml2TexRequest(
                    source = source,
                    conf = conf,
                    options =
                        mapOf(
                            "fail-on-error" to "no",
                            "debug" to "yes",
                            "debug-dir-uri" to debugDir.toUri().toString(),
                            "status-dir-uri" to statusDir.toUri().toString(),
                        ),
                ),
            )
        assertTrue(
            recovered.reports.any { it.contains("SYNTHETIC-XSLT-FAILURE") && it.contains("rule-family=\"Internal\"") },
            "Expected structured Internal error report, got: ${recovered.reports}",
        )
        val errorDebug = debugDir.resolve("xml2tex/33.xml2tex.ERROR.xml")
        assertTrue(errorDebug.exists(), "Expected debug error XML at $errorDebug")
        assertContains(errorDebug.readText(), "SYNTHETIC-XSLT-FAILURE")
        val errorStatus = statusDir.resolve("xml2tex/33.xml2tex.error.txt")
        assertTrue(errorStatus.exists(), "Expected error status file at $errorStatus")
    }

    @Test
    fun handlesMathMlConversionFailureForBothFailOnErrorSettings() {
        val dir = env.caseDir("mml-failure")
        val conf =
            env.writeXml(
                dir,
                "conf.xml",
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <set xmlns="http://transpect.io/xml2tex">
                  <ns prefix="dbk" uri="http://docbook.org/ns/docbook"/>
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
                <hub xmlns="http://docbook.org/ns/docbook" xmlns:mml="http://www.w3.org/1998/Math/MathML">
                  <para>Math: <mml:math><mml:mi>x</mml:mi></mml:math></para>
                </hub>
                """,
            )

        val ex =
            assertFailsWith<XProcException> {
                env.runner.convert(
                    Xml2TexRequest(
                        source = source,
                        conf = conf,
                        options =
                            mapOf(
                                "texmap-uri" to "file:///nonexistent-xml2tex-texmap.xml",
                                "fail-on-error" to "yes",
                            ),
                    ),
                )
            }
        assertContains(ex.message.orEmpty(), "mml2tex-failed")

        val recovered =
            env.runner.convert(
                Xml2TexRequest(
                    source = source,
                    conf = conf,
                    options =
                        mapOf(
                            "texmap-uri" to "file:///nonexistent-xml2tex-texmap.xml",
                            "fail-on-error" to "no",
                            "only-tex-body" to "yes",
                        ),
                ),
            )
        assertContains(recovered.tex, "Math:")
        assertTrue(recovered.reports.isNotEmpty(), "Expected MathML failure report on report port")
    }
}
