package org.cartavelio.xml2tex

import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.GZIPInputStream
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.readBytes
import kotlin.io.path.writeBytes
import kotlin.io.path.writeText

data class PinnedArchive(
    val name: String,
    val revision: String,
    val url: String,
    val sha256: String,
    val extractedDirectoryName: String,
)

data class ResolvedDependencies(
    val xsltUtilDir: Path,
    val mml2texDir: Path,
    val mmlNormalizeDir: Path,
    val catalogFile: Path,
)

object Dependencies {
    const val XSLT_UTIL_REVISION = "7879b307c2f8c6ada90b44efed5bb78e38601b8a"
    const val MML2TEX_REVISION = "f81b3e7f76b178f96f0acf3c68f179a8a22181e9"
    const val MML_NORMALIZE_REVISION = "bdd502dffd2b64b630e992b7ff4828fc8cc59b40"

    private const val TIMEOUT_MS = 60_000

    val pinnedArchives: List<PinnedArchive> =
        listOf(
            PinnedArchive(
                name = "xslt-util.tar.gz",
                revision = XSLT_UTIL_REVISION,
                url = "https://codeload.github.com/transpect/xslt-util/tar.gz/$XSLT_UTIL_REVISION",
                sha256 = "14ab40e21f50b1c23f7ca20430b217bd2bb49cbcdccc92a1b17f5ba5aa6435f9",
                extractedDirectoryName = "xslt-util-$XSLT_UTIL_REVISION",
            ),
            PinnedArchive(
                name = "mml2tex.tar.gz",
                revision = MML2TEX_REVISION,
                url = "https://codeload.github.com/transpect/mml2tex/tar.gz/$MML2TEX_REVISION",
                sha256 = "a601455e1d33cc43545bff4047cf5c953fe0928d975a230f1b4c35a94d74bfb4",
                extractedDirectoryName = "mml2tex-$MML2TEX_REVISION",
            ),
            PinnedArchive(
                name = "mml-normalize.tar.gz",
                revision = MML_NORMALIZE_REVISION,
                url = "https://codeload.github.com/transpect/mml-normalize/tar.gz/$MML_NORMALIZE_REVISION",
                sha256 = "797876ee52444b60f5b86f138a761e51fea926d28726aa6161c046c625a04584",
                extractedDirectoryName = "mml-normalize-$MML_NORMALIZE_REVISION",
            ),
        )

    fun prepare(
        repoRoot: Path,
        cacheDir: Path,
        extractDir: Path,
    ): ResolvedDependencies {
        cacheDir.createDirectories()
        extractDir.createDirectories()

        val extracted = mutableMapOf<String, Path>()
        for (archive in pinnedArchives) {
            val archivePath = cacheDir.resolve(archive.name)
            if (!archivePath.exists()) {
                val connection =
                    URI(archive.url).toURL().openConnection().apply {
                        connectTimeout = TIMEOUT_MS
                        readTimeout = TIMEOUT_MS
                    }
                connection.getInputStream().use { input ->
                    archivePath.writeBytes(input.readBytes())
                }
            }
            verifyChecksum(archivePath, archive.sha256)
            val destination = extractDir.resolve(archive.extractedDirectoryName)
            if (!destination.exists()) {
                extractTarGz(archivePath, extractDir)
            }
            check(destination.exists()) { "Expected extracted directory missing: $destination" }
            extracted[archive.name] = destination
        }

        val xsltUtilDir = extracted.getValue("xslt-util.tar.gz")
        val mml2texDir = extracted.getValue("mml2tex.tar.gz")
        val mmlNormalizeDir = extracted.getValue("mml-normalize.tar.gz")
        val catalogFile = extractDir.resolve("xml2tex-catalog.xml")
        writeCatalog(
            target = catalogFile,
            catalogs =
                listOf(
                    repoRoot.resolve("xmlcatalog/catalog.xml"),
                    xsltUtilDir.resolve("xmlcatalog/catalog.xml"),
                    mml2texDir.resolve("xmlcatalog/catalog.xml"),
                    mmlNormalizeDir.resolve("xmlcatalog/catalog.xml"),
                ),
        )

        return ResolvedDependencies(
            xsltUtilDir = xsltUtilDir,
            mml2texDir = mml2texDir,
            mmlNormalizeDir = mmlNormalizeDir,
            catalogFile = catalogFile,
        )
    }

    fun writeCatalog(
        target: Path,
        catalogs: List<Path>,
        rewrites: Map<String, String> = emptyMap(),
    ): Path {
        val content =
            buildString {
                append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
                append("<catalog xmlns=\"urn:oasis:names:tc:entity:xmlns:xml:catalog\">\n")
                for ((prefix, targetUri) in rewrites) {
                    append("  <rewriteURI uriStartString=\"")
                    append(escapeXmlAttr(prefix))
                    append("\" rewritePrefix=\"")
                    append(escapeXmlAttr(targetUri))
                    append("\"/>\n")
                }
                for (catalog in catalogs) {
                    append("  <nextCatalog catalog=\"")
                    append(
                        escapeXmlAttr(
                            catalog
                                .toAbsolutePath()
                                .normalize()
                                .toUri()
                                .toString(),
                        ),
                    )
                    append("\"/>\n")
                }
                append("</catalog>\n")
            }
        target.writeText(content)
        return target
    }

    private fun verifyChecksum(
        path: Path,
        expectedSha256: String,
    ) {
        val digest = MessageDigest.getInstance("SHA-256").digest(path.readBytes())
        val actual = digest.joinToString("") { "%02x".format(Locale.ROOT, it) }
        check(actual == expectedSha256) {
            "SHA-256 mismatch for $path: expected $expectedSha256, got $actual"
        }
    }

    private fun extractTarGz(
        archivePath: Path,
        destinationRoot: Path,
    ) {
        val normalizedRoot = destinationRoot.toAbsolutePath().normalize()
        TarArchiveInputStream(GZIPInputStream(Files.newInputStream(archivePath))).use { archive ->
            while (true) {
                val entry = archive.nextEntry ?: break
                check(entry.isDirectory || entry.isFile) {
                    "Unsupported archive entry type: ${entry.name}"
                }
                val target = normalizedRoot.resolve(entry.name).normalize()
                check(target.startsWith(normalizedRoot)) {
                    "Archive entry escapes destination: ${entry.name}"
                }
                if (entry.isDirectory) {
                    target.createDirectories()
                } else {
                    target.parent.createDirectories()
                    Files.copy(archive, target)
                }
            }
        }
    }

    private fun escapeXmlAttr(value: String): String =
        value
            .replace("&", "&amp;")
            .replace("\"", "&quot;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
}
