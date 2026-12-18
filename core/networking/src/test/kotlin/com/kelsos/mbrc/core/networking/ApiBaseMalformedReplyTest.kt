package com.kelsos.mbrc.core.networking

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.kelsos.mbrc.core.networking.api.LibraryApiImpl
import com.kelsos.mbrc.core.networking.api.OutputApiImpl
import com.kelsos.mbrc.core.networking.api.PlaybackApiImpl
import com.kelsos.mbrc.core.networking.data.DeserializationAdapterImpl
import com.kelsos.mbrc.core.networking.dto.AlbumCoverDto
import com.kelsos.mbrc.core.networking.protocol.models.PageAdapterFactory
import com.squareup.moshi.JsonDataException
import com.squareup.moshi.Moshi
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.verify
import java.io.IOException
import kotlinx.coroutines.test.runTest
import org.junit.Test

class ApiBaseMalformedReplyTest {

  private val connection = mockk<ActiveConnection>(relaxed = true)
  private val requestManager = mockk<RequestManager> {
    coEvery { openConnection(any()) } returns connection
  }
  private val moshi = Moshi.Builder().add(PageAdapterFactory).build()
  private val apiBase = ApiBase(DeserializationAdapterImpl(moshi), requestManager)

  private fun replyWith(vararg replies: String) {
    coEvery { requestManager.request(any(), any()) } returnsMany replies.toList()
  }

  private fun assertMalformed(thrown: Throwable?) {
    assertThat(thrown).isInstanceOf(MalformedReplyException::class.java)
    assertWithMessage("callers only handle an IOException as a failed request")
      .that(thrown)
      .isInstanceOf(IOException::class.java)
    verify(exactly = 1) { connection.close() }
  }

  private suspend fun assertOutputsRejected(reply: String) {
    replyWith(reply)

    assertMalformed(runCatching { OutputApiImpl(apiBase).getOutputs() }.exceptionOrNull())
  }

  @Test
  fun `a string in place of the outputs fails the request`() = runTest {
    replyWith("""{"context":"playeroutput","data":""}""")

    val thrown = runCatching { OutputApiImpl(apiBase).getOutputs() }.exceptionOrNull()

    assertMalformed(thrown)
    assertThat(thrown).hasMessageThat().contains("playeroutput")
    assertThat(thrown).hasCauseThat().isInstanceOf(JsonDataException::class.java)
  }

  @Test
  fun `outputs without data fail the request`() = runTest {
    assertOutputsRejected("""{"context":"playeroutput"}""")
  }

  @Test
  fun `an outputs reply that is not json fails the request`() = runTest {
    assertOutputsRejected("HTTP/1.1 400 Bad Request")
  }

  @Test
  fun `an outputs reply of json null fails the request`() = runTest {
    assertOutputsRejected("null")
  }

  @Test
  fun `a string in place of a page fails the paged request`() = runTest {
    replyWith("""{"context":"nowplayinglist","data":""}""")

    PlaybackApiImpl(apiBase).getNowPlayingList(null).test {
      assertMalformed(awaitError())
    }
  }

  @Test
  fun `a malformed second page fails the paged request after the first page`() = runTest {
    val limit = ApiBase.LIMIT
    val items = List(limit) { "{}" }.joinToString(",")
    val page = """{"total":${limit + 1},"offset":0,"limit":$limit,"data":[$items]}"""
    replyWith(
      """{"context":"nowplayinglist","data":$page}""",
      """{"context":"nowplayinglist","data":""}"""
    )

    PlaybackApiImpl(apiBase).getNowPlayingList(null).test {
      assertThat(awaitItem()).hasSize(ApiBase.LIMIT)
      assertMalformed(awaitError())
    }
  }

  @Test
  fun `a string in place of an album cover fails the cover request`() = runTest {
    replyWith("""{"context":"libraryalbumcover","data":""}""")

    LibraryApiImpl(apiBase).getCovers(listOf(AlbumCoverDto("artist", "album", null)), null).test {
      assertMalformed(awaitError())
    }
  }
}
