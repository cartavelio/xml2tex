# XML2TeX XProc 3 JVM Test Harness

Kotlin/JVM verification harness for the maintained XProc 3.0 XML2TeX entry
(`xpl3/xml2tex.xpl`, `xpl3/load-config.xpl`, and `xpl3/helpers.xpl`).

## Toolchain and Pinned Dependencies

- JVM target: JDK 17 (`./scripts/with-jdk.sh` reuses an existing JDK 17 from `JAVA_HOME`
  or `PATH`, and bootstraps a checksum-verified Temurin JDK 17 on Linux x64 when none is
  available).
- Gradle wrapper: 8.13 (checked-in SHA-256 distribution pin).
- Kotlin compiler: 2.3.21 (`languageVersion` / `apiVersion` 2.1, `allWarningsAsErrors = true`).
- Formatting and static analysis: ktlint plugin 12.2.0 / engine 1.5.0, detekt 2.0.0-alpha.3.
- Tests: JUnit Jupiter 5.12.1 / JUnit Platform 1.12.1.
- Maintained XProc 3 / XSLT engines (built from pinned sources by `scripts/prepare-engines.sh`
  and cached in `~/.cache/cartavelio-xml2tex/engines`, or supplied explicitly via
  `-PsaxonHeJar=...` and `-PxmlCalabashJar=...`):
  - `cartavelio/xmlcalabash3` @ `9e6b96ea4027c6edd8cad6feaba562ef1df731d0` (Calabash 3.0.54)
  - `cartavelio/saxonmirrorhe` @ `9e8f8d57bd06f691568c33b7fb76a3c098f23563` (Saxon HE 12.10)
- Pinned upstream XSLT dependency archives (downloaded with SHA-256 verification by
  `org.cartavelio.xml2tex.Dependencies`):
  - `transpect/xslt-util` @ `7879b307c2f8c6ada90b44efed5bb78e38601b8a`
  - `transpect/mml2tex` @ `f81b3e7f76b178f96f0acf3c68f179a8a22181e9`
  - `transpect/mml-normalize` @ `bdd502dffd2b64b630e992b7ff4828fc8cc59b40`

## Implementation and Test Layout

- Runner implementation: `src/main/kotlin/org/cartavelio/xml2tex/Xml2TexRunner.kt`
- Dependency resolver: `src/main/kotlin/org/cartavelio/xml2tex/Dependencies.kt`
- Core XProc 3 tests: `src/test/kotlin/org/cartavelio/xml2tex/Xml2TexXProc3Test.kt`
- Table and MathML tests: `src/test/kotlin/org/cartavelio/xml2tex/Xml2TexTablesAndMathTest.kt`
- Failure and warning path tests: `src/test/kotlin/org/cartavelio/xml2tex/Xml2TexFailurePathsTest.kt`

## Commands

Run from `tests/jvm/` (prefix with `./scripts/with-jdk.sh --` when JDK 17 is not on `PATH`):

```sh
# Full verification (same command enforced in PR CI)
./scripts/with-jdk.sh -- ./gradlew check --no-daemon

# Compile main and test sources
./scripts/with-jdk.sh -- ./gradlew compileKotlin compileTestKotlin --no-daemon

# Format Kotlin sources
./scripts/with-jdk.sh -- ./gradlew ktlintFormat --no-daemon

# Non-writing lint and type-aware static analysis
./scripts/with-jdk.sh -- ./gradlew ktlintCheck detektMain detektTest --no-daemon

# Run a focused test
./scripts/with-jdk.sh -- ./gradlew test --no-daemon \
  --tests 'org.cartavelio.xml2tex.Xml2TexXProc3Test.convertsDefaultExampleHubDocumentWithMathMl'
```

Optional Gradle properties for callers and CI:

- `-PsaxonHeJar=/abs/path/to/saxon-he-12.10.jar` (or `XML2TEX_SAXON_HE_JAR`)
- `-PxmlCalabashJar=/abs/path/to/xmlcalabash-3.0.54.jar` (or `XML2TEX_CALABASH_JAR`)
- `-Pxml2texEngineCacheDir=/abs/path/to/engines` (or `XML2TEX_ENGINE_CACHE`)
- `-Pxml2texDependencyDir=/abs/path/to/deps`
- `-Pxml2texEvidenceDir=/abs/path/to/evidence`
