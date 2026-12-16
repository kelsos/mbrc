package com.kelsos.mbrc.core.networking

import com.kelsos.mbrc.core.common.data.Progress
import com.kelsos.mbrc.core.networking.client.GenericSocketMessage
import com.kelsos.mbrc.core.networking.client.ResponseWithPayload
import com.kelsos.mbrc.core.networking.client.SocketMessage
import com.kelsos.mbrc.core.networking.data.DeserializationAdapter
import com.kelsos.mbrc.core.networking.protocol.base.Protocol
import com.kelsos.mbrc.core.networking.protocol.models.Page
import com.kelsos.mbrc.core.networking.protocol.models.PageRange
import com.squareup.moshi.JsonDataException
import com.squareup.moshi.JsonEncodingException
import com.squareup.moshi.Types
import java.io.IOException
import java.lang.reflect.ParameterizedType
import kotlin.reflect.KClass
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import timber.log.Timber

class ApiBase(
  private val adapter: DeserializationAdapter,
  private val apiRequestManager: RequestManager
) {
  suspend fun <T> getItem(
    request: Protocol,
    kClazz: KClass<T>,
    payload: Any = ""
  ): T where T : Any {
    val type = Types.newParameterizedType(GenericSocketMessage::class.java, kClazz.java)
    val response = apiRequestManager.openConnection().use { connection ->
      apiRequestManager.request(connection, SocketMessage.create(request, payload))
    }
    return parseData(request, response, type)
  }

  fun <T : Any> getAllPages(
    request: Protocol,
    clazz: KClass<T>,
    progress: Progress?
  ): Flow<List<T>> {
    val inner = Types.newParameterizedType(Page::class.java, clazz.java)
    val type = Types.newParameterizedType(GenericSocketMessage::class.java, inner)

    return flow {
      val start = now()
      apiRequestManager.openConnection().use { connection ->
        var nextOffset = 0
        var expectedTotal: Int? = null
        do {
          val range = PageRange().apply {
            offset = nextOffset
            limit = LIMIT
          }
          val message = SocketMessage.create(request, range)
          val response = apiRequestManager.request(connection, message)
          val page = parseData<Page<T>>(request, response, type)
          val total = expectedTotal ?: page.total
          page.validate(nextOffset, total)
          expectedTotal = total
          nextOffset += page.data.size
          progress?.invoke(nextOffset, total)
          emit(page.data)
        } while (nextOffset < total)
      }
      Timber.v("total duration ${System.currentTimeMillis() - start} ms")
    }
  }

  fun <T : Any, P : Any> getAll(
    request: Protocol,
    payload: List<P>,
    clazz: KClass<T>,
    progress: Progress?
  ): Flow<ResponseWithPayload<P, T>> {
    val type = Types.newParameterizedType(GenericSocketMessage::class.java, clazz.java)

    return flow {
      val start = now()
      apiRequestManager.openConnection().use { connection ->
        var current = 0
        for (item in payload) {
          progress?.invoke(++current, payload.size)
          val entryStart = now()
          val message = SocketMessage.create(request, item)
          val response = apiRequestManager.request(connection, message)
          val data = parseData<T>(request, response, type)

          Timber.v("duration ${now() - entryStart} ms")
          emit(ResponseWithPayload(item, data))
        }
      }
      Timber.v("duration ${System.currentTimeMillis() - start} ms")
    }
  }

  /**
   * Reads the payload of a reply to [request].
   *
   * @throws MalformedReplyException when the reply is not JSON, is null, or has the wrong shape
   */
  private fun <T : Any> parseData(request: Protocol, response: String, type: ParameterizedType): T =
    try {
      adapter.objectify<GenericSocketMessage<T>>(response, type).data
    } catch (e: JsonDataException) {
      throw MalformedReplyException(request, e)
    } catch (e: JsonEncodingException) {
      throw MalformedReplyException(request, e)
    } catch (e: IllegalStateException) {
      throw MalformedReplyException(request, e)
    }

  private fun Page<*>.validate(expectedOffset: Int, expectedTotal: Int) {
    if (offset != expectedOffset || total != expectedTotal || total < expectedOffset) {
      throw IOException("Expected offset $expectedOffset of $expectedTotal, got $offset of $total")
    }
    val expectedSize = minOf(LIMIT, total - expectedOffset)
    if (data.size != expectedSize) {
      throw IOException("Expected $expectedSize items at offset $offset, received ${data.size}")
    }
  }

  private fun now(): Long = System.currentTimeMillis()

  companion object {
    const val LIMIT = 800
  }
}
