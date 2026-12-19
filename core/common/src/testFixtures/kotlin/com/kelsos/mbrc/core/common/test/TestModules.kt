package com.kelsos.mbrc.core.common.test

import com.kelsos.mbrc.core.common.utilities.coroutines.AppCoroutineDispatchers
import com.squareup.moshi.Moshi
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.test.StandardTestDispatcher
import org.koin.dsl.module

val testDispatcher = StandardTestDispatcher()

val testDispatchers =
  object : AppCoroutineDispatchers {
    override val main: CoroutineDispatcher = testDispatcher
    override val default: CoroutineDispatcher get() = io
    override val io: CoroutineDispatcher = testDispatcher
    override val database: CoroutineDispatcher = testDispatcher
    override val network: CoroutineDispatcher = testDispatcher
  }

val testDispatcherModule =
  module {
    single<AppCoroutineDispatchers> {
      testDispatchers
    }
  }

val parserModule =
  module {
    single {
      Moshi.Builder().build()
    }
  }
