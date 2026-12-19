package com.stashoptimizer.ui.common

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import javax.inject.Inject
import javax.inject.Singleton

/** A short message for the snackbar. [undoable] adds an Undo action for the last change. */
data class UiMessage(val text: String, val undoable: Boolean = false)

/** App-wide snackbar messages, sent by ViewModels and shown by the app scaffold. */
@Singleton
class UiMessages @Inject constructor() {
    private val _flow = MutableSharedFlow<UiMessage>(extraBufferCapacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val flow: SharedFlow<UiMessage> = _flow

    fun show(text: String, undoable: Boolean = false) {
        _flow.tryEmit(UiMessage(text, undoable))
    }
}
