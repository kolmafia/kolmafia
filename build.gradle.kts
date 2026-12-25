// -*- mode: kotlin -*-
import groovy.json.JsonOutput
import groovy.json.JsonSlurper
import org.gradle.api.tasks.testing.logging.TestExceptionFormat
import org.gradle.api.tasks.testing.logging.TestLogEvent
import org.panteleyev.jpackage.ImageType
import java.io.RandomAccessFile
import java.lang.module.ModuleDescriptor
import java.net.URI
import java.net.URLEncoder
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.DigestInputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.HexFormat
import java.util.zip.ZipFile
import javax.inject.Inject

plugins {
  application
  jacoco
  java

  id("com.diffplug.spotless") version "8.10.3"
  id("com.gradleup.shadow") version "9.2.2"
  id("net.nemerosa.versioning") version "3.1.0"
  id("org.ajoberstar.grgit") version "5.3.3"
  id("org.panteleyev.jpackageplugin") version "1.7.6"
  id("com.github.ben-manes.versions") version "0.53.0" // enables ./gradlew dependencyUpdates for outdated

  checkstyle
}

checkstyle {
  toolVersion = "14.3.0"
}

dependencies {
  // Use JUnit Jupiter for running JUnit5 tests.
  testRuntimeOnly("org.junit.platform:junit-platform-launcher:6.1.3")
  testRuntimeOnly("org.junit.jupiter:junit-jupiter:6.1.3")

  testImplementation("org.hamcrest:hamcrest:3.0")
  testImplementation("com.spotify:hamcrest-optional:1.3.2")
  testImplementation("org.junit.jupiter:junit-jupiter-api:6.1.3")
  testImplementation("org.junit.jupiter:junit-jupiter-params:6.1.3")
  testImplementation("org.mockito:mockito-core:5.20.0")
  testImplementation("org.junit-pioneer:junit-pioneer:2.3.0")

  implementation("com.formdev:flatlaf:3.7.1")
  implementation("com.formdev:flatlaf-intellij-themes:3.7.1")
  implementation("com.formdev:flatlaf-swingx:3.7.1")
  // Optional runtime deps for svnkit
  runtimeOnly("com.trilead:trilead-ssh2:1.0.0-build222")
  runtimeOnly("net.java.dev.jna:jna:5.18.1")
  runtimeOnly("net.java.dev.jna:jna-platform:5.18.1")

  implementation("net.sourceforge.htmlcleaner:htmlcleaner:2.29")
  implementation("org.jsoup:jsoup:1.23.1")
  implementation("org.slf4j:slf4j-nop:2.0.17")
  implementation("org.fusesource.jansi:jansi:2.4.2")
  implementation("com.alibaba.fastjson2:fastjson2:2.0.59")
  implementation("org.mozilla:rhino:1.9.1")
  implementation("com.github.wumpz.swingx:swingx-all:2.2")
  implementation("org.tmatesoft.svnkit:svnkit:1.10.11") {
    exclude(group = "org.apache.sshd")
  }
  implementation("com.jgoodies:jgoodies-binding:2.13.0")
  implementation("org.eclipse.jgit:org.eclipse.jgit:7.4.0.202509020913-r")
  implementation("org.eclipse.jgit:org.eclipse.jgit.ssh.apache:7.4.0.202509020913-r")

  checkstyle("com.puppycrawl.tools:checkstyle:${checkstyle.toolVersion}")
}

application {
  // Define the main class for the application.
  mainClass.set("net.sourceforge.kolmafia.KoLmafia")
  applicationDefaultJvmArgs = listOf("--enable-native-access=ALL-UNNAMED")
}

spotless {
  format("misc") {
    target(".gitignore")

    trimTrailingWhitespace()
    leadingTabsToSpaces(2)
    endWithNewline()
  }

  freshmark {
    target("*.md")
  }

  kotlinGradle {
    ktlint()
  }
  java {
    target("src/**/*.java")
    targetExclude(
      "src/main/java/ca/**",
      "src/main/java/com/**",
      "src/main/java/darrylbu/**",
      "src/main/java/net/java/**",
    )
    googleJavaFormat()
  }
}

tasks.register<Delete>("cleanDist") {
  val dist = file("dist")
  onlyIf {
    dist.exists()
  }
  delete(
    dist.listFiles()?.filter { it.isFile && it.name.startsWith("KoLmafia-") && it.name.endsWith(".jar") }.orEmpty(),
  )
}

tasks.register<Delete>("pruneDist") {
  val dist = file("dist")
  onlyIf {
    dist.exists()
  }
  doFirst {
    val revString = revisionProvider.get()
    delete(
      dist
        .listFiles()
        ?.filter {
          it.isFile && it.name.startsWith("KoLmafia-") && it.name.endsWith(".jar") &&
            (!it.name.contains(revString) || (isDirty() != it.name.endsWith("-M.jar")))
        }.orEmpty(),
    )
  }
}

// The per-class/sign TCRS data lives only in the top-level data/ dir (not under src/), so copy it
// onto the test classpath at data/TCRS. This lets tests load it via getReader without committing a
// duplicate copy under src/data, and keeps it out of the production jar.
tasks.named<Copy>("processTestResources") {
  from("data/TCRS") { into("data/TCRS") }
}

tasks.test {
  useJUnitPlatform()
  systemProperty("line.separator", "\n")
  systemProperty("junit.jupiter.extensions.autodetection.enabled", true)
  systemProperty("useCWDasROOT", true)
  systemProperty("file.encoding", "UTF-8")
  systemProperty("buildDir", layout.buildDirectory.get().asFile)
  workingDir("src/test/root")

  testLogging.showStandardStreams = true

  reports {
    html.required.set(true)
    junitXml.required.set(true)
  }
}

tasks.jacocoTestReport {
  reports {
    xml.required.set(true)
  }
}

val unsupportedNativeLibraries =
  listOf(
    "com/sun/jna/aix-ppc/**",
    "com/sun/jna/dragonflybsd-x86-64/**",
    "com/sun/jna/freebsd-aarch64/**",
    "com/sun/jna/freebsd-x86/**",
    "com/sun/jna/freebsd-x86-64/**",
    "com/sun/jna/linux-armel/**",
    "com/sun/jna/linux-loongarch64/**",
    "com/sun/jna/linux-mips64el/**",
    "com/sun/jna/linux-ppc/**",
    "com/sun/jna/linux-x86/**",
    "com/sun/jna/openbsd-x86/**",
    "com/sun/jna/openbsd-x86-64/**",
    "com/sun/jna/sunos-sparc/**",
    "com/sun/jna/sunos-sparcv9/**",
    "com/sun/jna/sunos-x86/**",
    "com/sun/jna/sunos-x86-64/**",
    "net/jpountz/util/linux/i386/**",
    "org/fusesource/jansi/internal/native/FreeBSD/**",
    "org/fusesource/jansi/internal/native/Linux/arm/**",
    "org/fusesource/jansi/internal/native/Linux/armv6/**",
    "org/fusesource/jansi/internal/native/Linux/x86/**",
    "org/fusesource/jansi/internal/native/Mac/x86/**",
  )

val launcher: SourceSet = sourceSets.create("launcher")

sourceSets.test {
  compileClasspath += launcher.output
  runtimeClasspath += launcher.output
}

tasks.named<JavaCompile>(launcher.compileJavaTaskName) {
  options.release = 8
  options.compilerArgs.add("-Xlint:-options")
}

tasks.jar {
  from(launcher.output)
  manifest {
    attributes(
      "Main-Class" to "net.sourceforge.kolmafia.launcher.Launcher",
      "Enable-Native-Access" to "ALL-UNNAMED",
      "Build-Revision" to
        object {
          override fun toString(): String = lastRevision()
        },
      "Build-Branch" to versioning.info.branchId,
      "Build-Build" to versioning.info.build,
      "Build-Dirty" to isDirty(),
      "Build-Jdk" to "${System.getProperty("java.version")} " +
        "(${System.getProperty("java.vendor")} ${System.getProperty("java.vm.version")})",
      "Build-OS" to "${System.getProperty("os.name")} " +
        "${System.getProperty("os.arch")} ${System.getProperty("os.version")}",
    )
  }

  from({
    configurations.runtimeClasspath.get().map {
      if (it.isDirectory) it else zipTree(it)
    }
  }) {
    exclude("META-INF/*.RSA", "META-INF/*.SF", "META-INF/*.DSA")
  }
  exclude(unsupportedNativeLibraries)
  duplicatesStrategy = DuplicatesStrategy.EXCLUDE
  destinationDirectory.set(file("dist/"))
  archiveBaseName.set("KoLmafia")
  archiveClassifier.set(if (isDirty()) "M" else "")
}

tasks.shadowJar {
  from(launcher.output)
  exclude(unsupportedNativeLibraries)
  mustRunAfter("cleanDist")
  duplicatesStrategy = DuplicatesStrategy.EXCLUDE
  destinationDirectory.set(file("dist/"))
  archiveClassifier.set(if (isDirty()) "M" else "")
}

val revisionProvider: Provider<String> =
  providers.provider {
    val commit = findProperty("commit")?.toString() ?: "HEAD"
    val rev =
      grgit
        .log {
          includes = listOf(commit)
        }.size - localCommits(commit)

    rev.toString()
  }

fun resolveGitDir(): File {
  val dotGit = file(".git")
  return if (dotGit.isFile) {
    // In a worktree, .git is a file containing "gitdir: /path/to/git/dir"
    val content = dotGit.readText().trim()
    if (content.startsWith("gitdir:")) {
      file(content.removePrefix("gitdir:").trim())
    } else {
      dotGit
    }
  } else {
    dotGit
  }
}

tasks.register("getRevision") {
  onlyIf {
    file(".git").exists()
  }
  val commit = findProperty("commit")?.toString() ?: "HEAD"
  val gitDir = resolveGitDir()
  inputs.dir(gitDir)
  inputs.property("commit", commit)
  outputs.files(file("build/revision.txt"))

  doLast {
    val revision = revisionProvider.get().trim()
    logger.info("Commit: {} Revision: {}", commit, revision)
    file("build/revision.txt").writeText(revision)
    val revString = if (isDirty()) "$revision-M" else revision
    println("\nRevision: $revString")
  }
}

tasks.register("gitUpdate") {
  doLast {
    val remote =
      grgit.branch
        .current()
        .trackingBranch.name
    val latestHead = grgit.resolve.toCommit(remote)
    grgit.fetch {
      this.remote = remote
    }
    if (grgit.resolve.toCommit(remote) == latestHead) {
      println("Already up-to-date, nothing to do.")
      return@doLast
    }
    val dirty = isDirty()
    if (dirty) {
      // This pollutes the reflog, but there's no stash functionality in
      // grgit...
      grgit.commit {
        message = "temporary stash commit"
        all = true
      }
    }
    grgit.pull {
      rebase = true
    }
    if (dirty) {
      grgit.reset {
        setMode("mixed")
        commit = "HEAD^"
      }
    }
  }
}

java {
  sourceCompatibility = JavaVersion.toVersion(findProperty("javaSourceCompatibility").toString())
  targetCompatibility = JavaVersion.toVersion(findProperty("javaTargetCompatibility").toString())

  toolchain {
    languageVersion.set(JavaLanguageVersion.of(findProperty("javaTargetCompatibility").toString().toInt()))
  }
}

tasks.withType<Checkstyle>().configureEach {
  maxHeapSize = "2g"
  exclude("ca/**", "com/**", "darrylbu/**", "net/java/**")
}

tasks.withType<JavaCompile>().configureEach {
  options.encoding = "UTF-8"
}

tasks.withType<Test>().configureEach {
  // Mockito requires dynamic loading for mock creation.
  jvmArgs("-XX:+EnableDynamicAgentLoading")
  testLogging {
    events(
      TestLogEvent.FAILED,
      TestLogEvent.SKIPPED,
      TestLogEvent.STANDARD_ERROR,
      TestLogEvent.STANDARD_OUT,
    )
    exceptionFormat = TestExceptionFormat.FULL
  }
}

tasks.register<Delete>("cleanJpackage") {
  onlyIf {
    file("build/releases").exists()
  }
  delete("build/releases")
}

gradle.taskGraph.whenReady {
  if (hasTask(":tsDefs") || hasTask(":test")) {
    tasks.compileJava
      .get()
      .options.compilerArgs
      .add("-parameters")
  }
}

tasks.register<JavaExec>("tsDefs") {
  classpath = sourceSets.main.get().runtimeClasspath
  mainClass.set("net.sourceforge.kolmafia.textui.TypescriptDefinition")
  doFirst {
    args(lastRevision())
  }
}

tasks.named("tsDefs") {
  dependsOn("getRevision")
}

// jpackage only builds the package of its host OS, so these settings let the tasks below build the macOS and
// Windows packages on Linux, with the same app image that jpackage builds on those hosts.
data class CrossPackagingTarget(
  val icon: File,
  val javaOptions: List<String>,
  val classpathSeparator: String,
  val launcher: String,
  val adoptiumOs: String,
  val adoptiumArch: String,
)

val crossPackagingTargets =
  mapOf(
    "macos" to
      CrossPackagingTarget(
        icon = file("src/main/resources/icons/limeglass.icns"),
        javaOptions = listOf("--enable-native-access=ALL-UNNAMED"),
        classpathSeparator = "/",
        launcher = "jpackageapplauncher",
        adoptiumOs = "mac",
        adoptiumArch = "aarch64",
      ),
    "windows" to
      CrossPackagingTarget(
        icon = file("src/main/resources/icons/KoLmafia.ico"),
        javaOptions = listOf("--enable-native-access=ALL-UNNAMED", "-DuseCWDasROOT=true"),
        classpathSeparator = "\\",
        launcher = "jpackageapplauncherw.exe",
        adoptiumOs = "windows",
        adoptiumArch = "x64",
      ),
  )

tasks.jpackage {
  dependsOn("shadowJar", "cleanJpackage")
  input = file("dist")
  destination = file("build/releases")
  mainClass = "net.sourceforge.kolmafia.KoLmafia"
  appName = "KoLmafia"

  linux {
    type = ImageType.DEB
    icon = file("src/main/resources/images/app_icon256.png")
    javaOptions = listOf("--enable-native-access=ALL-UNNAMED")
    jpackageEnvironment = mapOf("DPKG_DEB_COMPRESSOR_TYPE" to "xz", "DPKG_DEB_COMPRESSOR_LEVEL" to "9")
  }
  mac {
    type = ImageType.DMG
    icon = crossPackagingTargets.getValue("macos").icon
    javaOptions = crossPackagingTargets.getValue("macos").javaOptions
  }
  windows {
    type = ImageType.EXE
    icon = crossPackagingTargets.getValue("windows").icon
    winShortcut = true
    winPerUserInstall = true
    javaOptions = crossPackagingTargets.getValue("windows").javaOptions
  }
  val buildDate = Date()
  mainJar = "KoLmafia-" + lastRevision() + (if (isDirty()) "-M" else "") + ".jar"
  appVersion = SimpleDateFormat("yy.MM").format(buildDate) + "." + lastRevision()
  copyright = SimpleDateFormat("'Copyright (C) 'yyyy").format(buildDate)
}

interface InjectedExecOperations {
  @get:Inject
  val execOperations: ExecOperations
}

val execOperations = objects.newInstance<InjectedExecOperations>().execOperations

fun runTool(vararg commandLine: Any) {
  execOperations.exec { commandLine(*commandLine) }
}

// jlink only links the jmods of its own JDK release, and Adoptium only has the jmods of Temurin releases.
val packagingJdk =
  javaToolchains
    .launcherFor {
      languageVersion = java.toolchain.languageVersion
      vendor = JvmVendorSpec.ADOPTIUM
    }.map { it.metadata.installationPath.asFile }

val packagingJdkRelease =
  packagingJdk.map { jdk ->
    val release = Regex("^IMPLEMENTOR_VERSION=\"Temurin-(.+)\"$", RegexOption.MULTILINE).find(jdk.resolve("release").readText())
    "jdk-" + (release ?: throw GradleException("$jdk/release names no Temurin release")).groupValues[1]
  }

fun jmodsDir(target: String) = layout.buildDirectory.dir(packagingJdkRelease.map { "jmods/$target/$it" })

fun crossBuildDir(target: String) =
  layout.buildDirectory
    .dir("cross/$target")
    .get()
    .asFile

fun jpackageResource(
  jmods: File,
  fileName: String,
) = ZipFile(jmods.resolve("jdk.jpackage.jmod")).use { jmod ->
  jmod.getInputStream(jmod.getEntry("classes/jdk/jpackage/internal/resources/$fileName")).use { it.readAllBytes() }
}

fun copyFile(
  source: File,
  destination: File,
) {
  destination.parentFile.mkdirs()
  Files.copy(source.toPath(), destination.toPath(), StandardCopyOption.COPY_ATTRIBUTES)
}

// Keeps the symbolic links that jlink writes for duplicate legal files.
fun copyTree(
  source: File,
  destination: File,
) {
  destination.parentFile.mkdirs()
  Files.walk(source.toPath()).use { paths ->
    paths.forEach { path ->
      Files.copy(
        path,
        destination.toPath().resolve(source.toPath().relativize(path)),
        LinkOption.NOFOLLOW_LINKS,
        StandardCopyOption.COPY_ATTRIBUTES,
      )
    }
  }
}

// Counts 4 KiB blocks like du, so that the sizes match those of a Windows or macOS file system.
fun diskUsage(folder: File): Long {
  val blockSize = 4096L
  return Files.walk(folder.toPath()).use { paths ->
    paths
      .mapToLong { path ->
        when {
          Files.isSymbolicLink(path) -> 0L
          Files.isDirectory(path) -> blockSize
          else -> (Files.size(path) + blockSize - 1) / blockSize * blockSize
        }
      }.sum()
  }
}

// Matches the text files that jlink and jpackage write on a Windows host. jlink writes some of them read-only.
fun File.convertToWindowsText(
  skipEmptyLines: Boolean = false,
  convertLine: (String) -> String = { it },
) {
  val text = readLines().joinToString("") { line -> if (skipEmptyLines && line.isEmpty()) "\n" else "${convertLine(line)}\r\n" }
  setWritable(true)
  writeText(text)
}

crossPackagingTargets.forEach { (target, targetSettings) ->
  tasks.register("${target}Jmods") {
    description = "Downloads the $target jmods of the Temurin release of the Java toolchain."
    onlyIf("the jmods are not downloaded yet") { !jmodsDir(target).get().asFile.exists() }

    doLast {
      val release = URLEncoder.encode(packagingJdkRelease.get(), Charsets.UTF_8)
      val filters = "os=${targetSettings.adoptiumOs}&architecture=${targetSettings.adoptiumArch}&image_type=jmods"
      val query = "https://api.adoptium.net/v3/assets/release_name/eclipse/$release?$filters"
      val binaries = (JsonSlurper().parse(URI(query).toURL()) as Map<*, *>)["binaries"] as List<*>
      val jmodsPackage = (binaries.first() as Map<*, *>)["package"] as Map<*, *>
      val link = jmodsPackage["link"] as String
      val archive = temporaryDir.resolve(link.substringAfterLast("/"))
      val digest = MessageDigest.getInstance("SHA-256")
      DigestInputStream(URI(link).toURL().openStream(), digest).use { input -> archive.outputStream().use { input.copyTo(it) } }
      if (HexFormat.of().formatHex(digest.digest()) != jmodsPackage["checksum"]) {
        throw GradleException("The SHA-256 checksum of $link does not match the one from $query")
      }

      val extracted = temporaryDir.resolve("jmods")
      delete(extracted)
      copy {
        from(if (archive.extension == "zip") zipTree(archive) else tarTree(archive))
        include("**/*.jmod")
        eachFile { path = name }
        includeEmptyDirs = false
        into(extracted)
      }
      delete(archive)
      val jmods = jmodsDir(target).get().asFile
      delete(jmods.parentFile)
      jmods.parentFile.mkdirs()
      Files.move(extracted.toPath(), jmods.toPath())
    }
  }

  tasks.register("${target}AppImage") {
    description = "Builds the $target app image on any host, with the layout, runtime and launcher of tasks.jpackage."
    dependsOn("shadowJar", "${target}Jmods")

    doLast {
      val jpackage = tasks.jpackage.get()
      val name = jpackage.appName.get()
      val version = jpackage.appVersion.get()
      val copyright = jpackage.copyright.get()
      val mainJar = jpackage.mainJar.get()
      val jmods = jmodsDir(target).get().asFile
      val work = crossBuildDir(target)
      delete(work)

      // jpackage's default runtime: every module that exports an API, plus the modules they require.
      val modules =
        jmods.listFiles().orEmpty().filter { it.extension == "jmod" }.sorted().mapNotNull { jmod ->
          val descriptor =
            ZipFile(jmod).use { zip ->
              zip.getInputStream(zip.getEntry("classes/module-info.class")).use { ModuleDescriptor.read(it) }
            }
          descriptor.name().takeIf { descriptor.exports().any { !it.isQualified } }
        }

      fun linkRuntime(output: File) {
        output.parentFile.mkdirs()
        runTool(
          packagingJdk.get().resolve("bin/jlink"),
          "--module-path",
          jmods,
          "--add-modules",
          modules.joinToString(","),
          "--strip-native-commands",
          "--strip-debug",
          "--no-man-pages",
          "--no-header-files",
          "--output",
          output,
        )
      }

      fun writeLauncher(launcher: File) {
        launcher.parentFile.mkdirs()
        launcher.writeBytes(jpackageResource(jmods, targetSettings.launcher))
      }

      fun addApp(appDir: File) {
        val javaOptions = listOf("-Djpackage.app-version=$version") + targetSettings.javaOptions
        val cfg =
          listOf(
            "[Application]",
            "app.classpath=\$APPDIR${targetSettings.classpathSeparator}$mainJar",
            "app.mainclass=${jpackage.mainClass.get()}",
            "",
            "[JavaOptions]",
          ) + javaOptions.map { "java-options=$it" }
        appDir.mkdirs()
        appDir.resolve("$name.cfg").writeText(cfg.joinToString("\n", postfix = "\n"))
        appDir.resolve(".package").writeText(name)
        copyFile(
          jpackage.input
            .file(mainJar)
            .get()
            .asFile,
          appDir.resolve(mainJar),
        )
      }

      val app =
        when (target) {
          "macos" -> {
            val app = work.resolve("$name.app")
            val contents = app.resolve("Contents")
            val runtime = contents.resolve("runtime/Contents")
            linkRuntime(runtime.resolve("Home"))
            writeLauncher(contents.resolve("MacOS/$name"))
            contents.resolve("MacOS/$name").setExecutable(true, false)
            copyFile(runtime.resolve("Home/lib/libjli.dylib"), runtime.resolve("MacOS/libjli.dylib"))
            copyFile(targetSettings.icon, contents.resolve("Resources/$name.icns"))
            contents.resolve("PkgInfo").writeText("APPL????")
            addApp(contents.resolve("app"))

            fun fillResource(
              fileName: String,
              values: Map<String, String>,
            ) = values.entries.fold(
              String(jpackageResource(jmods, fileName)),
            ) { text, (placeholder, value) -> text.replace(placeholder, value) }

            // jpackage's default bundle identifier is the package of the main class.
            val bundleId = jpackage.mainClass.get().substringBeforeLast(".")
            val infoValues =
              mapOf(
                "DEPLOY_LAUNCHER_NAME" to name,
                "DEPLOY_ICON_FILE" to "$name.icns",
                "DEPLOY_BUNDLE_IDENTIFIER" to bundleId,
                "DEPLOY_BUNDLE_NAME" to name,
                "DEPLOY_BUNDLE_SHORT_VERSION" to version,
                "DEPLOY_BUNDLE_CFBUNDLE_VERSION" to version,
                "DEPLOY_APP_CATEGORY" to "public.app-category.utilities",
                "DEPLOY_BUNDLE_COPYRIGHT" to copyright,
                "DEPLOY_FILE_ASSOCIATIONS" to "",
              )
            val runtimeInfoValues =
              mapOf(
                "CF_BUNDLE_IDENTIFIER" to bundleId,
                "CF_BUNDLE_NAME" to name,
                "CF_BUNDLE_SHORT_VERSION_STRING" to version,
                "CF_BUNDLE_VERSION" to version,
              )
            contents.resolve("Info.plist").writeText(fillResource("Info-lite.plist.template", infoValues))
            runtime.resolve("Info.plist").writeText(fillResource("Runtime-Info.plist.template", runtimeInfoValues))
            app
          }

          else -> {
            val app = work.resolve(name)
            val launcher = app.resolve("$name.exe")
            linkRuntime(app.resolve("runtime"))
            writeLauncher(launcher)
            addApp(app.resolve("app"))
            app.resolve("app/$name.cfg").convertToWindowsText(skipEmptyLines = true)
            app.resolve("runtime/release").convertToWindowsText()
            app
              .resolve("runtime/legal")
              .walkTopDown()
              .filter { file -> file.isFile && file.readLines().any { it.startsWith("Please see ../") } }
              .forEach { file -> file.convertToWindowsText { line -> line.replace('/', '\\') } }

            val (major, minor, revision) = version.split(".").map(String::toInt)
            val fixedVersionMs = (major shl 16) or minor
            val fixedVersionLs = revision shl 16
            val launcherVersion =
              mapOf(
                "version" to
                  mapOf(
                    "fileVersionMS" to fixedVersionMs,
                    "fileVersionLS" to fixedVersionLs,
                    "productVersionMS" to fixedVersionMs,
                    "productVersionLS" to fixedVersionLs,
                    "companyName" to "Unknown",
                    "fileDescription" to name,
                    "fileVersion" to version,
                    "internalName" to "$name.exe",
                    "legalCopyright" to copyright,
                    "originalFileName" to "$name.exe",
                    "productName" to name,
                    "productVersion" to version,
                  ),
              )
            val launcherVersionFile = temporaryDir.resolve("launcher-version.json")
            launcherVersionFile.writeText(JsonOutput.toJson(launcherVersion))
            // resedit's command-line version options only take a.b.c.d, but jpackage writes the version strings as given.
            val editedLauncher = temporaryDir.resolve("$name.exe")
            runTool(
              "npx",
              "--yes",
              "resedit-cli@3.1.1",
              launcher,
              editedLauncher,
              "--icon",
              "1,${targetSettings.icon}",
              "--definition",
              launcherVersionFile,
            )
            Files.move(editedLauncher.toPath(), launcher.toPath(), StandardCopyOption.REPLACE_EXISTING)
            app
          }
        }

      System.getenv("GITHUB_OUTPUT")?.let { File(it).appendText("app=$app\n") }
    }
  }
}

tasks.register("macosDmg") {
  description = "Packs the macOS app image into a DMG with the Finder window layout of the jpackage DMG. " +
    "Needs mkfs.hfsplus (hfsprogs) and the hfsplus and dmg tools of libdmg-hfsplus on PATH."
  dependsOn("macosJmods")
  // The build workflow signs the app image between macosAppImage and this task, so this task does not rebuild it.
  mustRunAfter("macosAppImage", "cleanJpackage")

  doLast {
    val jpackage = tasks.jpackage.get()
    val name = jpackage.appName.get()
    val work = crossBuildDir("macos")
    val staging = work.resolve("dmg")
    val image = work.resolve("$name.hfs")
    val output =
      jpackage.destination
        .file("$name-${jpackage.appVersion.get()}.dmg")
        .get()
        .asFile
    delete(staging, image, output)

    copyTree(work.resolve("$name.app"), staging.resolve("$name.app"))
    Files.createSymbolicLink(staging.resolve("Applications").toPath(), Path.of("/Applications"))
    staging.resolve(".background/background.tiff").apply {
      parentFile.mkdirs()
      writeBytes(jpackageResource(jmodsDir("macos").get().asFile, "background_dmg.tiff"))
    }
    copyFile(crossPackagingTargets.getValue("macos").icon, staging.resolve(".VolumeIcon.icns"))
    copyFile(file("src/main/packaging/DS_Store"), staging.resolve(".DS_Store"))

    val mebibyte = 1024L * 1024
    val imageMebibytes = (diskUsage(staging) + mebibyte - 1) / mebibyte * 11 / 10 + 16
    RandomAccessFile(image, "rw").use { it.setLength(imageMebibytes * mebibyte) }
    runTool("mkfs.hfsplus", "-v", name, image)
    runTool("hfsplus", "--symlinks", "clone_link", "--special-modes", "no", image, "addall", staging)
    runTool("hfsplus", image, "attr", "/", "C")
    output.parentFile.mkdirs()
    runTool("dmg", "--compression", "lzma", "dmg", image, output)
  }
}

tasks.register("windowsInstaller") {
  description = "Packs the Windows app image into a per-user NSIS installer. Needs makensis on PATH."
  mustRunAfter("windowsAppImage", "cleanJpackage")

  doLast {
    val jpackage = tasks.jpackage.get()
    val name = jpackage.appName.get()
    val version = jpackage.appVersion.get()
    val app = crossBuildDir("windows").resolve(name)
    val output =
      jpackage.destination
        .file("$name-$version.exe")
        .get()
        .asFile
    output.parentFile.mkdirs()
    runTool(
      "makensis",
      "-NOCD",
      "-V2",
      "-DNAME=$name",
      "-DVERSION=$version",
      "-DCOPYRIGHT=${jpackage.copyright.get()}",
      "-DAPP_DIR=$app",
      "-DICON=${crossPackagingTargets.getValue("windows").icon}",
      "-DSIZE_KB=${diskUsage(app) / 1024}",
      "-DOUTPUT=$output",
      file("src/main/packaging/windows.nsi"),
    )
  }
}

tasks.clean {
  dependsOn("cleanDist")
}
tasks.named("pruneDist") {
  dependsOn("getRevision")
}

// Note that pruneDist relies on getRevision.
tasks.jar {
  dependsOn("pruneDist")
}
tasks.shadowJar {
  dependsOn("pruneDist")
}

tasks.startShadowScripts {
  dependsOn("jar")
}
tasks.startScripts {
  dependsOn("jar")
}

tasks.distTar {
  dependsOn("shadowJar")
}
tasks.distZip {
  dependsOn("shadowJar")
}
tasks.startScripts {
  dependsOn("shadowJar")
}

tasks.jacocoTestReport {
  dependsOn("test")
}

fun isDirty(): Boolean = versioning.info.dirty || localCommits(findProperty("commit")?.toString() ?: "HEAD") > 0

fun localCommits(commit: String): Int =
  grgit
    .log {
      includes = listOf(commit)
      excludes = listOf("origin/main")
    }.size

fun lastRevision(): String {
  val revisionFile = file("build/revision.txt")
  return if (revisionFile.exists()) revisionFile.readText().trim() else "0"
}

// Set version from last build/revision.txt if up-to-date
version =
  object {
    override fun toString(): String = lastRevision()
  }
