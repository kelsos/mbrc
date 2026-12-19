import com.github.benmanes.gradle.versions.updates.DependencyUpdatesTask

buildscript {
  dependencies {
    // AGP 9 built-in Kotlin defaults to KGP 2.2.10; override it up to the project's Kotlin version.
    classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:${libs.versions.kotlin.get()}")
    classpath(
      "com.google.devtools.ksp:symbol-processing-gradle-plugin:${libs.versions.gradlePlugin.ksp.get()}"
    )
  }
}

plugins {
  id("mbrc.sarif")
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
  dependsOn(gradle.includedBuild("build-logic").task(":test"))
  dependsOn(tasks.named("detekt"))
  description = "Runs detekt (with type resolution), lint, and kotlinter on all modules"
  dependsOn(subprojects.map { it.tasks.named { name ->
    name == "lintKotlin" || name == "lint" || name == "detektProduction"
  } })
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
