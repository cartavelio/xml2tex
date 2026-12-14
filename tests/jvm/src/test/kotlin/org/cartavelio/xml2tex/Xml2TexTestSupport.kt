package org.cartavelio.xml2tex

import java.nio.file.Files
import java.nio.file.Path
import java.util.Comparator
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.writeText

class Xml2TexTestSupport private constructor(
    val repoRoot: Path,
    val workDir: Path,
    val deps: ResolvedDependencies,
    val runner: Xml2TexRunner,
) {
    fun caseDir(name: String): Path {
        val dir = workDir.resolve("cases").resolve(name)
        if (dir.exists()) {
            Files.walk(dir).use { stream ->
                stream
                    .sorted(Comparator.reverseOrder())
                    .forEach { path ->
                        if (path.exists()) {
                            Files.delete(path)
                        }
                    }
            }
        }
        return dir.createDirectories()
    }

    fun writeXml(
        dir: Path,
        relativePath: String,
        content: String,
    ): Path {
        val target = dir.resolve(relativePath)
        target.parent.createDirectories()
        target.writeText(content.trimIndent() + "\n")
        return target
    }

    companion object {
        val shared: Xml2TexTestSupport by lazy {
            val repoRoot = Path.of(requireNotNull(System.getProperty("xml2tex.repo"))).toRealPath()
            val workDir =
                System.getProperty("xml2tex.evidence")?.let { Path.of(it).toAbsolutePath().normalize() }
                    ?: Files.createTempDirectory("xml2tex-xproc3-test-")
            workDir.createDirectories()
            val cacheDir =
                System.getProperty("xml2tex.dependencies")?.let { Path.of(it).toAbsolutePath().normalize() }
                    ?: Path.of(System.getProperty("user.home"), ".cache", "cartavelio-xml2tex", "deps")
            val deps = Dependencies.prepare(repoRoot, cacheDir, workDir.resolve("deps-extracted"))
            val runner = Xml2TexRunner(repoRoot, deps.catalogFile)
            Xml2TexTestSupport(repoRoot, workDir, deps, runner)
        }
    }
}
