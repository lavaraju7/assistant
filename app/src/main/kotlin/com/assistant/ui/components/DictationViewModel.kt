package com.assistant.ui.components

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.assistant.speech.DictationController
import com.assistant.speech.DictationState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Words dictated for the field [owner] (CC12). */
data class Dictated(val owner: String, val text: String)

/** The mic of one field. Business rules live in [DictationController]; this only delivers its result. */
@HiltViewModel
class DictationViewModel @Inject constructor(
    private val controller: DictationController
) : ViewModel() {

    val state: StateFlow<DictationState> = controller.state

    private val _dictated = Channel<Dictated>(Channel.BUFFERED)
    val dictated: Flow<Dictated> = _dictated.receiveAsFlow()

    /** Starts listening, or stops and transcribes when [owner] is already listening. */
    fun toggle(owner: String) {
        viewModelScope.launch {
            when ((state.value as? DictationState.Listening)?.owner) {
                owner -> finish(owner)
                else -> controller.start(owner)
            }
        }
    }

    /** Stops and transcribes; also how a dictation that reached its time limit ends. */
    fun finish(owner: String) {
        viewModelScope.launch {
            controller.finish(owner)?.let { _dictated.send(Dictated(owner, it)) }
        }
    }

    fun dismissError(owner: String) = controller.dismiss(owner)

    /** The field left the screen: the recording is thrown away. */
    fun abandon(owner: String) = controller.abandon(owner)
}
