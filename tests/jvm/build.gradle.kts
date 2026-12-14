import dev.detekt.gradle.Detekt
import org.jetbrains.kotlin.gradle.dsl.KotlinVersion

plugins {
    kotlin("jvm") version "2.3.21"
    id("org.jlleitschuh.gradle.ktlint") version "12.2.0"
    id("dev.detekt") version "2.0.0-alpha.3"
}

repositories {
    mavenCentral()
}

kotlin {
    jvmToolchain(17)
    compilerOptions {
        languageVersion.set(KotlinVersion.KOTLIN_2_1)
        apiVersion.set(KotlinVersion.KOTLIN_2_1)
        allWarningsAsErrors.set(true)
    }
}

ktlint {
    version.set("1.5.0")
}

detekt {
    toolVersion = "2.0.0-alpha.3"
    buildUponDefaultConfig = true
    config.setFrom(files("config/detekt.yml"))
}

tasks.withType<Detekt>().configureEach {
    jvmTarget.set("17")
}

val engineCacheDir =
    file(
        providers.gradleProperty("xml2texEngineCacheDir").orNull
            ?: System.getenv("XML2TEX_ENGINE_CACHE")?.takeIf { it.isNotBlank() }
            ?: "${System.getProperty("user.home")}/.cache/cartavelio-xml2tex/engines",
    )

val cachedSaxonJar = engineCacheDir.resolve("saxon-he-12.10-9e8f8d57.jar")
val cachedCalabashJar = engineCacheDir.resolve("xmlcalabash-3.0.54-9e6b96ea.jar")

val explicitSaxonJar: String? =
    providers.gradleProperty("saxonHeJar").orNull?.takeIf { it.isNotBlank() }
        ?: System.getenv("XML2TEX_SAXON_HE_JAR")?.takeIf { it.isNotBlank() }

val explicitCalabashJar: String? =
    providers.gradleProperty("xmlCalabashJar").orNull?.takeIf { it.isNotBlank() }
        ?: System.getenv("XML2TEX_CALABASH_JAR")?.takeIf { it.isNotBlank() }

val effectiveSaxonJar: File =
    explicitSaxonJar?.let { file(it) } ?: cachedSaxonJar

val effectiveCalabashJar: File =
    explicitCalabashJar?.let { file(it) } ?: cachedCalabashJar

val prepareMaintainedEngines by tasks.registering(Exec::class) {
    onlyIf {
        val explicitOverridesPresent =
            (explicitSaxonJar == null || effectiveSaxonJar.isFile) &&
                (explicitCalabashJar == null || effectiveCalabashJar.isFile)
        val needsCachedJar =
            (explicitSaxonJar == null && !cachedSaxonJar.isFile) ||
                (explicitCalabashJar == null && !cachedCalabashJar.isFile)
        explicitOverridesPresent && needsCachedJar
    }
    commandLine("bash", rootDir.resolve("scripts/prepare-engines.sh").absolutePath)
    environment("XML2TEX_ENGINE_CACHE", engineCacheDir.absolutePath)
}

dependencies {
    implementation("com.xmlcalabash:xmlcalabash:3.0.54")
    implementation("net.sf.saxon:Saxon-HE:12.10")
    implementation("org.xmlresolver:xmlresolver:6.1.0")
    implementation("org.apache.commons:commons-compress:1.28.0")

    testImplementation(kotlin("test"))
    testImplementation("org.junit.jupiter:junit-jupiter:5.12.1")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:1.12.1")
}

tasks.test {
    dependsOn(prepareMaintainedEngines)
    useJUnitPlatform()
    maxHeapSize = "768m"
    doFirst {
        val saxonFile = effectiveSaxonJar.canonicalFile
        val calabashFile = effectiveCalabashJar.canonicalFile
        check(saxonFile.isFile) { "Maintained Saxon HE JAR missing: $saxonFile" }
        check(calabashFile.isFile) { "Maintained XML Calabash JAR missing: $calabashFile" }
        classpath =
            files(calabashFile, saxonFile) +
            classpath.filter { file ->
                val name = file.name
                !(name.startsWith("xmlcalabash-") && file.canonicalFile != calabashFile) &&
                    !(name.startsWith("Saxon-HE-") && file.canonicalFile != saxonFile) &&
                    !(name.startsWith("saxon-he-") && file.canonicalFile != saxonFile)
            }
    }
    systemProperty("xml2tex.repo", rootDir.resolve("../..").canonicalPath)
    providers.gradleProperty("xml2texDependencyDir").orNull?.let {
        systemProperty("xml2tex.dependencies", it)
    }
    providers.gradleProperty("xml2texEvidenceDir").orNull?.let {
        systemProperty("xml2tex.evidence", it)
    }
    inputs.dir(rootDir.resolve("../../xpl3"))
    inputs.dir(rootDir.resolve("../../xsl"))
    inputs.dir(rootDir.resolve("../../schema"))
    inputs.dir(rootDir.resolve("../../xmlcatalog"))
    outputs.upToDateWhen { false }
    testLogging {
        events("passed", "skipped", "failed")
    }
}

tasks.check {
    dependsOn("ktlintCheck", "detektMain", "detektTest")
}
