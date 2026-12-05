"""Run the default generator and generated stylesheet with Saxon HE.

The caller supplies Saxon/resolver jars and a catalog for pinned dependencies.
No external Python packages are needed.
"""

import argparse
import json
from pathlib import Path
import subprocess
from xml.sax.saxutils import quoteattr


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--classpath", required=True)
    parser.add_argument("--catalog", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    root = Path(__file__).resolve().parents[1]
    output = args.output.resolve()
    output.mkdir(parents=True, exist_ok=False)
    (output / "source.xml").write_text("<doc><para>standalone-sentinel</para></doc>")
    catalog = output / "catalog.xml"
    catalog.write_text(
        '<catalog xmlns="urn:oasis:names:tc:entity:xmlns:xml:catalog">'
        '<rewriteURI uriStartString="http://transpect.io/xml2tex/" rewritePrefix='
        + quoteattr(root.as_uri() + "/")
        + '/><nextCatalog catalog='
        + quoteattr(args.catalog.resolve().as_uri()) + '/></catalog>'
    )
    overlay = output / "overlay.xsl"
    overlay.write_text(
        '<xsl:stylesheet xmlns:xsl="http://www.w3.org/1999/XSL/Transform" '
        'xmlns:functx="http://www.functx.com" version="2.0">'
        '<xsl:function name="functx:repeat-string"><xsl:param name="s"/>'
        '<xsl:param name="n"/><xsl:sequence select="&quot;CUSTOM&quot;"/>'
        '</xsl:function></xsl:stylesheet>'
    )
    results = []
    for case in ("default", "precedence"):
        extra = ""
        expected = r"\textbf{standalone-sentinel}"
        if case == "precedence":
            extra = (
                '<xsl:import href=' + quoteattr(overlay.as_uri()) + '/>'
                '<xsl:template match="para" mode="xml2tex" priority="10">'
                '<xsl:value-of select="functx:repeat-string(\'x\',2)"/>'
                '<xsl:text>[</xsl:text><xsl:next-match/><xsl:text>]</xsl:text>'
                '</xsl:template>'
            )
            expected = "CUSTOM[" + expected + "]"
        mapping = output / (case + ".xml")
        mapping.write_text(
            '<set xmlns="http://transpect.io/xml2tex" '
            'xmlns:xsl="http://www.w3.org/1999/XSL/Transform" '
            'xmlns:functx="http://www.functx.com">' + extra
            + '<charmap/><template context="para"><rule name="textbf" type="cmd">'
            '<param select="text()"/></rule></template></set>'
        )
        generated = output / (case + ".xsl")
        tex = output / (case + ".tex")
        for stage, source, stylesheet, target, options in (
            ("generate", mapping, root / "xsl/xml2tex.xsl", generated, []),
            ("execute", output / "source.xml", generated, tex, ["-im:xml2tex"]),
        ):
            command = [
                "java", "-Xmx512m", "-cp", args.classpath,
                "-Dxml.catalog.files=" + str(catalog), "net.sf.saxon.Transform",
                "-r:org.xmlresolver.Resolver", "-s:" + str(source),
                "-xsl:" + str(stylesheet), "-o:" + str(target), *options,
            ]
            process = subprocess.run(command, capture_output=True, text=True, timeout=30)
            log = process.stdout + process.stderr
            (output / (case + "-" + stage + ".log")).write_text(log)
            assert process.returncode == 0, (case, stage, log)
            assert "imported more than once" not in log, (case, stage, log)
        assert expected in tex.read_text(), (case, tex.read_text())
        results.append(case)
        print("PASS", case, flush=True)
    (output / "results.json").write_text(json.dumps({"passed": results}, indent=2) + "\n")


if __name__ == "__main__":
    main()
