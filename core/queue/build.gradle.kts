plugins {
  alias(libs.plugins.android.library)
  id("mbrc.android")
}

android {
  namespace = "com.kelsos.mbrc.core.queue"
}

dependencies {
  implementation(project(":core:common"))

  testImplementation(libs.truth)
  testImplementation(libs.androidx.test.junit)
}
