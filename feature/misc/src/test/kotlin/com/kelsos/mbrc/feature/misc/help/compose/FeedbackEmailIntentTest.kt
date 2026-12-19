package com.kelsos.mbrc.feature.misc.help.compose

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.IntentCompat
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FeedbackEmailIntentTest {
  private val context: Context = ApplicationProvider.getApplicationContext()

  @Test
  fun `the chooser forwards read access only for the attached logs`() {
    val logs = Uri.parse("content://test.fileprovider/logs.zip")
    val email = feedbackEmailIntent(context, "feedback", logs)
    val chooser = Intent.createChooser(email, "Share")

    assertThat(IntentCompat.getParcelableExtra(email, Intent.EXTRA_STREAM, Uri::class.java))
      .isEqualTo(logs)
    for (intent in listOf(email, chooser)) {
      assertThat(intent.clipData?.getItemAt(0)?.uri).isEqualTo(logs)
      assertThat(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION).isNotEqualTo(0)
      assertThat(intent.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION).isEqualTo(0)
    }
  }

  @Test
  fun `text feedback grants no file access`() {
    val email = feedbackEmailIntent(context, "feedback", null)

    assertThat(email.getStringExtra(Intent.EXTRA_TEXT)).isEqualTo("feedback")
    assertThat(email.hasExtra(Intent.EXTRA_STREAM)).isFalse()
    assertThat(email.clipData).isNull()
    assertThat(email.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION).isEqualTo(0)
  }
}
