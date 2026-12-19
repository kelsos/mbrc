plugins {
  `kotlin-dsl`
}

dependencies {
  compileOnly("com.android.tools.build:gradle-api:${libs.versions.gradlePlugin.agp.get()}")
  compileOnly("org.jetbrains.kotlin:kotlin-gradle-plugin:${libs.versions.kotlin.get()}")
  compileOnly("org.jetbrains.kotlin:compose-compiler-gradle-plugin:${libs.versions.kotlin.get()}")
  compileOnly("org.jetbrains.kotlinx:kover-gradle-plugin:${libs.versions.gradlePlugin.kover.get()}")
}
