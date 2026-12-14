package org.cartavelio.xml2tex

import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import java.net.URI
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.Comparator
import java.util.Locale
import java.util.zip.GZIPInputStream
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.readBytes
import kotlin.io.path.writeText

data class PinnedArchive(
    val name: String,
    val revision: String,
    val url: String,
    val sha256: String,
    val extractedDirectoryName: String,
) {
    val cacheFileName: String
        get() = "$extractedDirectoryName.tar.gz"
}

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
                name = "xslt-util",
                revision = XSLT_UTIL_REVISION,
                url = "https://codeload.github.com/transpect/xslt-util/tar.gz/$XSLT_UTIL_REVISION",
                sha256 = "14ab40e21f50b1c23f7ca20430b217bd2bb49cbcdccc92a1b17f5ba5aa6435f9",
                extractedDirectoryName = "xslt-util-$XSLT_UTIL_REVISION",
            ),
            PinnedArchive(
                name = "mml2tex",
                revision = MML2TEX_REVISION,
                url = "https://codeload.github.com/transpect/mml2tex/tar.gz/$MML2TEX_REVISION",
                sha256 = "a601455e1d33cc43545bff4047cf5c953fe0928d975a230f1b4c35a94d74bfb4",
                extractedDirectoryName = "mml2tex-$MML2TEX_REVISION",
            ),
            PinnedArchive(
                name = "mml-normalize",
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
            val archivePath = ensureArchive(archive, cacheDir)
            extracted[archive.name] = ensureExtracted(archive, archivePath, extractDir)
        }

        val xsltUtilDir = extracted.getValue("xslt-util")
        val mml2texDir = extracted.getValue("mml2tex")
        val mmlNormalizeDir = extracted.getValue("mml-normalize")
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
        val parent = target.toAbsolutePath().normalize().parent ?: Path.of(".")
        parent.createDirectories()
        val tempFile = Files.createTempFile(parent, ".${target.fileName}.", ".tmp")
        var moved = false
        try {
            tempFile.writeText(content)
            moveAtomically(tempFile, target, replaceExisting = true)
            moved = true
        } finally {
            if (!moved && tempFile.exists()) {
                Files.delete(tempFile)
            }
        }
        return target
    }

    private fun ensureArchive(
        archive: PinnedArchive,
        cacheDir: Path,
    ): Path {
        val archivePath = cacheDir.resolve(archive.cacheFileName)
        if (!archivePath.exists()) {
            val tempFile = Files.createTempFile(cacheDir, ".${archive.cacheFileName}.", ".tmp")
            var moved = false
            try {
                val connection =
                    URI(archive.url).toURL().openConnection().apply {
                        connectTimeout = TIMEOUT_MS
                        readTimeout = TIMEOUT_MS
                    }
                connection.getInputStream().use { input ->
                    Files.copy(input, tempFile, StandardCopyOption.REPLACE_EXISTING)
                }
                verifyChecksum(tempFile, archive.sha256)
                moveAtomically(tempFile, archivePath, replaceExisting = true)
                moved = true
            } finally {
                if (!moved && tempFile.exists()) {
                    Files.delete(tempFile)
                }
            }
        }
        verifyChecksum(archivePath, archive.sha256)
        return archivePath
    }

    private fun ensureExtracted(
        archive: PinnedArchive,
        archivePath: Path,
        extractDir: Path,
    ): Path {
        val destination = extractDir.resolve(archive.extractedDirectoryName)
        if (!destination.exists()) {
            val stageDir = Files.createTempDirectory(extractDir, ".extract-${archive.extractedDirectoryName}-")
            try {
                extractTarGz(archivePath, stageDir)
                val stagedDestination = stageDir.resolve(archive.extractedDirectoryName)
                check(stagedDestination.exists()) {
                    "Expected extracted directory missing in archive: $stagedDestination"
                }
                try {
                    moveAtomically(stagedDestination, destination, replaceExisting = false)
                } catch (_: FileAlreadyExistsException) {
                    check(destination.exists()) { "Expected extracted directory missing: $destination" }
                }
            } finally {
                deleteRecursively(stageDir)
            }
        }
        check(destination.exists()) { "Expected extracted directory missing: $destination" }
        return destination
    }

    private fun moveAtomically(
        source: Path,
        target: Path,
        replaceExisting: Boolean,
    ) {
        try {
            if (replaceExisting) {
                Files.move(source, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } else {
                Files.move(source, target, StandardCopyOption.ATOMIC_MOVE)
            }
        } catch (_: AtomicMoveNotSupportedException) {
            if (replaceExisting) {
                Files.move(source, target, StandardCopyOption.REPLACE_EXISTING)
            } else {
                Files.move(source, target)
            }
        }
    }

    private fun deleteRecursively(root: Path) {
        if (!root.exists()) {
            return
        }
        Files.walk(root).use { stream ->
            stream
                .sorted(Comparator.reverseOrder())
                .forEach { path ->
                    if (path.exists()) {
                        Files.delete(path)
                    }
                }
        }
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
                    Files.copy(archive, target, StandardCopyOption.REPLACE_EXISTING)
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
