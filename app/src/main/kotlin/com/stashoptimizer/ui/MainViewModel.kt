package com.stashoptimizer.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.stashoptimizer.data.prefs.AppPrefs
import com.stashoptimizer.data.state.StateRepository
import com.stashoptimizer.ui.common.UiMessages
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class MainViewModel @Inject constructor(
    prefs: AppPrefs,
    private val state: StateRepository,
    val messages: UiMessages,
) : ViewModel() {
    /** Null while loading; then whether this is the first launch (which opens Settings). */
    val firstLaunch: StateFlow<Boolean?> = prefs.settings.map { !it.firstLaunchDone }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun undo() = viewModelScope.launch {
        val label = state.undo()
        messages.show(if (label != null) "Undone: $label" else "Nothing to undo")
    }
}
