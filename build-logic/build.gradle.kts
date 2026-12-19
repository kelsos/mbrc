plugins {
  `kotlin-dsl`
}

dependencies {
  implementation(libs.kotlinx.serialization.json)
  testImplementation(kotlin("test-junit"))

  compileOnly("dev.detekt:detekt-gradle-plugin:${libs.versions.gradlePlugin.detekt.get()}")
  compileOnly("com.android.tools.build:gradle-api:${libs.versions.gradlePlugin.agp.get()}")
  compileOnly("org.jetbrains.kotlin:kotlin-gradle-plugin:${libs.versions.kotlin.get()}")
  compileOnly("org.jetbrains.kotlin:compose-compiler-gradle-plugin:${libs.versions.kotlin.get()}")
  compileOnly("org.jetbrains.kotlinx:kover-gradle-plugin:${libs.versions.gradlePlugin.kover.get()}")
}
