import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import mbrc.mergeSarif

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
    mergeSarifFiles(allDetektFiles, File(outputDir, "detekt.sarif"))
    if (allDetektFiles.isNotEmpty()) {
      logger.lifecycle("Merged ${allDetektFiles.size} detekt reports into detekt.sarif")
    }

    // Collect and merge Android lint SARIF reports (by variant)
    val allLintFiles = mutableListOf<File>()
    listOf("debug", "release", "githubDebug", "githubRelease").forEach { variant ->
      val lintFiles = lintReports.files.filter { it.name == "lint-results-$variant.sarif" }
      mergeSarifFiles(lintFiles, File(outputDir, "lint-$variant.sarif"))
      if (lintFiles.isNotEmpty()) {
        logger.lifecycle("Merged ${lintFiles.size} lint reports into lint-$variant.sarif")
        allLintFiles.addAll(lintFiles)
      }
    }

    // Create unified android-lint.sarif with all variants
    mergeSarifFiles(allLintFiles, File(outputDir, "android-lint.sarif"))
    if (allLintFiles.isNotEmpty()) {
      logger.lifecycle("Merged ${allLintFiles.size} total lint reports into android-lint.sarif")
    }

    val files = outputDir.listFiles()?.filter { it.extension == "sarif" } ?: emptyList()
    logger.lifecycle("Created ${files.size} merged SARIF reports in ${outputDir.absolutePath}")
    files.forEach { logger.lifecycle("  - ${it.name}") }
  }

  private fun mergeSarifFiles(inputFiles: List<File>, outputFile: File) {
    if (inputFiles.isEmpty()) {
      check(!outputFile.exists() || outputFile.delete()) { "Could not remove stale report $outputFile" }
      return
    }
    val reports = inputFiles.map { Json.parseToJsonElement(it.readText()).jsonObject }
    outputFile.writeText(Json.encodeToString(JsonObject.serializer(), mergeSarif(reports)))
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
