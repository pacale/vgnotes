package com.notebelle.core.common

import kotlinx.coroutines.CoroutineDispatcher

interface NbDispatchers {
    val main: CoroutineDispatcher
    val io: CoroutineDispatcher
    val default: CoroutineDispatcher
}
