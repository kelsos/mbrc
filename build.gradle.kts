
import com.github.benmanes.gradle.versions.updates.DependencyUpdatesTask
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

buildscript {
  dependencies {
    classpath(libs.kotlinx.serialization.json)
    // AGP 9 built-in Kotlin defaults to KGP 2.2.10; override it up to the project's Kotlin version.
    classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:${libs.versions.kotlin.get()}")
    classpath(
      "com.google.devtools.ksp:symbol-processing-gradle-plugin:${libs.versions.gradlePlugin.ksp.get()}"
    )
  }
}

plugins {
  alias(libs.plugins.versionsBenManes)
  alias(libs.plugins.versionCatalogUpdate)
  alias(libs.plugins.kover)
  alias(libs.plugins.android.application) apply false
  alias(libs.plugins.android.library) apply false
  alias(libs.plugins.android.test) apply false
  alias(libs.plugins.baselineprofile) apply false
  alias(libs.plugins.kotlinter) apply false
  alias(libs.plugins.kotlinCompose) apply false
  alias(libs.plugins.kotlinParcelize) apply false
  alias(libs.plugins.detekt)
}

fun isNonStable(version: String): Boolean {
  val stableKeyword = listOf("RELEASE", "FINAL", "GA").any { version.uppercase().contains(it) }
  val regex = "^[0-9,.v-]+(-r)?$".toRegex()
  val isStable = stableKeyword || regex.matches(version)
  return isStable.not()
}


/**
 * Coverage is only meaningful over code somebody wrote. Room DAO/database implementations, Moshi
 * adapters, protobuf message classes and Compose's lambda singletons are all emitted by a tool, so
 * counting them measures the code generators rather than this project. Left in, they contributed
 * roughly 2,200 uncovered lines and pulled the reported figure several points below the real one.
 */
kover {
  // koverXmlReportUnit merges each module's "unit" variant (debug only). The total report also
  // pulls in every release-like variant, compiling them all although no release unit test runs.
  currentProject {
    createVariant("unit") {}
  }
  reports {
    filters {
      excludes {
        androidGeneratedClasses()
        // The `$*` variants are not redundant: a glob on the class name stops at the `$`, so
        // `*_Impl` alone leaves Room's nested query classes (`TrackDao_Impl$searchByTitleDesc$1`)
        // counted as hand-written code. They were the entire remainder of the generated bucket.
        classes(
          "*JsonAdapter",
          "*JsonAdapter$*",
          "*_Impl",
          "*_Impl$*",
          "*ComposableSingletons*",
          "com.kelsos.mbrc.store.*"
        )
      }
    }
  }
}

val dummyGoogleServices: Configuration = configurations.create("dummyGoogleServices") {
  isCanBeConsumed = true
  isCanBeResolved = false

  attributes {
    attribute(Attribute.of("google.services.json", String::class.java), "dummy-json")
  }
}

dependencies {
  dummyGoogleServices(files(rootProject.file("config/dummy-google-services.json")))

  // Kover coverage aggregation - includes all modules for unified coverage reports
  kover(project(":app"))
  kover(project(":core:common"))
  kover(project(":core:data"))
  kover(project(":core:networking"))
  kover(project(":core:platform"))
  kover(project(":core:queue"))
  kover(project(":core:ui"))
  kover(project(":feature:content"))
  kover(project(":feature:library"))
  kover(project(":feature:minicontrol"))
  kover(project(":feature:misc"))
  kover(project(":feature:playback"))
  kover(project(":feature:settings"))
  kover(project(":feature:widgets"))
}

detekt {
  source.setFrom(subprojects.map { it.layout.projectDirectory.dir("src/test") })
  config.setFrom(layout.projectDirectory.file("config/detekt/detekt.yml"))
}

tasks.register("staticAnalysisAll") {
  dependsOn(tasks.named("detekt"))
  description = "Runs detekt (with type resolution), lint, and kotlinter on all modules"
  dependsOn(subprojects.map { it.tasks.named { name ->
    name == "lintKotlin" || name == "lint" || name == "detektProduction"
  } })
}

abstract class CollectSarifReportsTask : DefaultTask() {

  @get:InputFiles
  @get:PathSensitive(PathSensitivity.RELATIVE)
  abstract val detektReports: ConfigurableFileCollection

  @get:InputFiles
  @get:PathSensitive(PathSensitivity.RELATIVE)
  abstract val lintReports: ConfigurableFileCollection

  @get:OutputDirectory
  abstract val reportsDir: DirectoryProperty

  @TaskAction
  fun execute() {
    val outputDir = reportsDir.get().asFile
    outputDir.mkdirs()

    val allDetektFiles = detektReports.files.filter { it.isFile }
    if (allDetektFiles.isNotEmpty()) {
      mergeSarifFiles(allDetektFiles, File(outputDir, "detekt.sarif"))
      logger.lifecycle("Merged ${allDetektFiles.size} detekt reports into detekt.sarif")
    }

    // Collect and merge Android lint SARIF reports (by variant)
    val allLintFiles = mutableListOf<File>()
    listOf("debug", "release", "githubDebug", "githubRelease").forEach { variant ->
      val lintFiles = lintReports.files.filter { it.name == "lint-results-$variant.sarif" }
      if (lintFiles.isNotEmpty()) {
        mergeSarifFiles(lintFiles, File(outputDir, "lint-$variant.sarif"))
        logger.lifecycle("Merged ${lintFiles.size} lint reports into lint-$variant.sarif")
        allLintFiles.addAll(lintFiles)
      }
    }

    // Create unified android-lint.sarif with all variants
    if (allLintFiles.isNotEmpty()) {
      mergeSarifFiles(allLintFiles, File(outputDir, "android-lint.sarif"))
      logger.lifecycle("Merged ${allLintFiles.size} total lint reports into android-lint.sarif")
    }

    val files = outputDir.listFiles()?.filter { it.extension == "sarif" } ?: emptyList()
    logger.lifecycle("Created ${files.size} merged SARIF reports in ${outputDir.absolutePath}")
    files.forEach { logger.lifecycle("  - ${it.name}") }
  }

  private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

  private fun mergeSarifFiles(inputFiles: List<File>, outputFile: File) {
    var schema: String? = null
    var version: String? = null
    var tool: JsonElement? = null
    val allResults = mutableListOf<JsonElement>()
    val allArtifacts = mutableListOf<JsonElement>()

    inputFiles.forEach { file ->
      val report = json.parseToJsonElement(file.readText()).jsonObject
      schema = schema ?: report["\$schema"]?.jsonPrimitive?.content
      version = version ?: report["version"]?.jsonPrimitive?.content

      val runs = report["runs"]?.jsonArray ?: return@forEach

      runs.forEach { runElement ->
        val run = runElement.jsonObject
        tool = tool ?: run["tool"]

        val currentOffset = allArtifacts.size
        val artifacts = run["artifacts"]?.jsonArray ?: JsonArray(emptyList())
        allArtifacts.addAll(artifacts)

        val results = run["results"]?.jsonArray ?: JsonArray(emptyList())
        val adjustedResults = if (currentOffset > 0 && artifacts.isNotEmpty()) {
          results.map { result -> adjustArtifactIndices(result.jsonObject, currentOffset) }
        } else {
          results.toList()
        }
        allResults.addAll(adjustedResults)
      }
    }

    val merged = buildJsonObject {
      schema?.let { put("\$schema", it) }
      version?.let { put("version", it) }
      putJsonArray("runs") {
        add(buildJsonObject {
          tool?.let { put("tool", it) }
          putJsonArray("results") { allResults.forEach { add(it) } }
          if (allArtifacts.isNotEmpty()) {
            putJsonArray("artifacts") { allArtifacts.forEach { add(it) } }
          }
        })
      }
    }

    outputFile.writeText(json.encodeToString(JsonObject.serializer(), merged))
  }

  private fun adjustArtifactIndices(result: JsonObject, offset: Int): JsonObject {
    val locations = result["locations"]?.jsonArray ?: return result
    val adjustedLocations = locations.map { locationElement ->
      val location = locationElement.jsonObject
      val physicalLocation = location["physicalLocation"]?.jsonObject ?: return@map locationElement
      val artifactLocation = physicalLocation["artifactLocation"]?.jsonObject ?: return@map locationElement
      val index = artifactLocation["index"]?.jsonPrimitive?.intOrNull ?: return@map locationElement

      // Rebuild the nested structure with adjusted index
      val newArtifactLocation = buildJsonObject {
        artifactLocation.forEach { (key, value) ->
          if (key == "index") put(key, index + offset) else put(key, value)
        }
      }
      val newPhysicalLocation = buildJsonObject {
        physicalLocation.forEach { (key, value) ->
          if (key == "artifactLocation") put(key, newArtifactLocation) else put(key, value)
        }
      }
      buildJsonObject {
        location.forEach { (key, value) ->
          if (key == "physicalLocation") put(key, newPhysicalLocation) else put(key, value)
        }
      }
    }

    return buildJsonObject {
      result.forEach { (key, value) ->
        if (key == "locations") putJsonArray("locations") { adjustedLocations.forEach { add(it) } }
        else put(key, value)
      }
    }
  }
}

tasks.register<CollectSarifReportsTask>("collectSarifReports") {
  description = "Merges all SARIF reports from all modules into single files per tool"
  mustRunAfter("staticAnalysisAll")
  detektReports.from(layout.buildDirectory.file("reports/detekt/detekt.sarif"))
  for (module in subprojects) {
    val reports = module.layout.buildDirectory.dir("reports")
    val variant = when (module.path) {
      ":app" -> "githubDebug"
      ":baselineprofile" -> "detekt"
      else -> "debug"
    }
    detektReports.from(reports.map { it.file("detekt/$variant.sarif") })
    lintReports.from(reports.map { it.asFileTree.matching { include("lint-results-*.sarif") } })
  }
  reportsDir.set(layout.buildDirectory.dir("reports/sarif"))
}

tasks.register("testAll") {
  description = "Runs unit tests on all modules"
  dependsOn(":app:testGithubDebugUnitTest")
  dependsOn(subprojects.map { it.tasks.named { name -> name == "testDebugUnitTest" } })
}

tasks.register("verifyLocalAll") {
  description = "Runs all local verification checks on all modules"
  dependsOn("staticAnalysisAll")
  dependsOn("testAll")
  // App-specific tasks
  dependsOn(":app:testGithubDebugScreenshotTestDefaultTestSuite")
}

tasks.register("verifyAll") {
  description = "Runs all verification checks including instrumentation tests"
  dependsOn("verifyLocalAll")
  dependsOn(":app:connectedGithubDebugAndroidTest")
  dependsOn(subprojects.map { it.tasks.named { name -> name == "connectedDebugAndroidTest" } })
}

tasks.withType<DependencyUpdatesTask> {
  rejectVersionIf {
    (isNonStable(candidate.version) && !isNonStable(currentVersion)) ||
      (candidate.module == "kotlin-gradle-plugin" && candidate.version != libs.versions.kotlin.get())
  }
}
