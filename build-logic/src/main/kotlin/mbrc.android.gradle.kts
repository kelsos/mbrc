pluginManager.apply("org.jmailen.kotlinter")
pluginManager.apply("org.jetbrains.kotlinx.kover")
pluginManager.apply("dev.detekt")

val catalog = extensions.getByType<VersionCatalogsExtension>().named("libs")

val isBenchmarkModule = pluginManager.hasPlugin("com.android.test")

configure<dev.detekt.gradle.extensions.DetektExtension> {
  config.setFrom(layout.settingsDirectory.file("config/detekt/detekt.yml"))
  buildUponDefaultConfig.set(true)
}

tasks.withType<dev.detekt.gradle.Detekt>().configureEach {
  jvmTarget.set("11")
  reports.sarif.required.set(true)
}

val productionAnalysis = when {
  isBenchmarkModule -> "detekt"
  pluginManager.hasPlugin("com.android.application") -> "detektGithubDebug"
  else -> "detektDebug"
}

tasks.register("detektProduction") {
  dependsOn(productionAnalysis)
}

configure<com.android.build.api.dsl.CommonExtension> {
  compileSdk {
    val (major, minor) = providers.gradleProperty("mbrc.sdk.compile").get().split('.')
    version = release(major.toInt()) { minorApiLevel = minor.toInt() }
  }
  compileOptions.sourceCompatibility = JavaVersion.VERSION_11
  compileOptions.targetCompatibility = JavaVersion.VERSION_11
  if (!isBenchmarkModule) {
    defaultConfig.minSdk = providers.gradleProperty("mbrc.sdk.min").get().toInt()
    compileOptions.isCoreLibraryDesugaringEnabled = true
  }
}

if (!isBenchmarkModule) {
  dependencies {
    add("coreLibraryDesugaring", catalog.findLibrary("com-android-tools-desugar").get())
    constraints {
      add("testImplementation", catalog.findLibrary("androidx-test-espresso-core").get()) {
        because("Espresso 3.5.0 calls InputManager.getInstance() which fails on API 37")
      }
    }
  }
}

tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile>().configureEach {
  compilerOptions.jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11)
}

pluginManager.withPlugin("org.jetbrains.kotlin.plugin.compose") {
  configure<org.jetbrains.kotlin.compose.compiler.gradle.ComposeCompilerGradlePluginExtension> {
    stabilityConfigurationFiles.add(
      layout.settingsDirectory.file("config/compose-stability.conf")
    )
  }
}

// The root "unit" report only merges custom variants of the same name, not the debug
// variant AGP provides, so each library declares one. :app maps its own to githubDebug.
pluginManager.withPlugin("com.android.library") {
  configure<kotlinx.kover.gradle.plugin.dsl.KoverProjectExtension> {
    currentProject {
      createVariant("unit") {
        add("debug")
      }
    }
  }
  configure<com.android.build.api.dsl.LibraryExtension> {
    lint {
      lintConfig = layout.settingsDirectory.file("config/lint.xml").asFile
      ignoreTestSources = true
    }
  }
}

// Non-Compose modules report UnknownIssueId for these checks.
pluginManager.withPlugin("org.jetbrains.kotlin.plugin.compose") {
  val composeChecks = listOf(
    // State read and remember correctness: silently stale UI or a state object that is
    // recreated on every recomposition.
    "StateFlowValueCalledInComposition",
    "FlowOperatorInvokedInComposition",
    "UnrememberedMutableState",
    "ProduceStateDoesNotAssignValue",
    "MutableCollectionMutableState",
    "FrequentlyChangedStateReadInComposition",
    "CoroutineCreationDuringComposition",
    // LocalContext.current.resources survives a configuration change and goes stale; this is
    // the check that should have caught the plural read fixed in 9ff372ef.
    "LocalContextResourcesRead",
    "AutoboxingStateCreation",
    "UnusedBoxWithConstraintsScope",
    "OpaqueUnitKey",
    // API shape.
    "ModifierParameter",
    "ComposableNaming",
    "RememberReturnType",
    "ComposableLambdaParameterNaming",
    "ComposableLambdaParameterPosition"
  )
  pluginManager.withPlugin("com.android.library") {
    configure<com.android.build.api.dsl.LibraryExtension> {
      lint.error.addAll(composeChecks)
    }
  }
  pluginManager.withPlugin("com.android.application") {
    configure<com.android.build.api.dsl.ApplicationExtension> {
      lint.error.addAll(composeChecks)
    }
  }
}

tasks.withType<Test>().configureEach {
  // Robolectric reaches into FileDescriptor through jdk.internal.access on JDK 17+
  jvmArgs("--add-opens=java.base/jdk.internal.access=ALL-UNNAMED")
}
