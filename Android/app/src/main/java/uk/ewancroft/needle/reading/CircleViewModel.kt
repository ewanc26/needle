package uk.ewancroft.needle.reading

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import uk.ewancroft.needle.shared.space.CircleReader
import uk.ewancroft.needle.shared.space.CircleSnapshot
import uk.ewancroft.needle.shared.space.SpaceReadException

class CircleViewModel : ViewModel() {
    var handle by mutableStateOf("")
    var snapshot by mutableStateOf<CircleSnapshot?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var loading by mutableStateOf(false)
        private set
    var openPost by mutableStateOf<String?>(null)

    private val reader = CircleReader()
    private var load: Job? = null

    fun open() {
        if (handle.isBlank()) return
        load?.cancel()
        loading = true
        error = null
        snapshot = null
        openPost = null
        load = viewModelScope.launch {
            try {
                snapshot = reader.read(handle)
            } catch (e: SpaceReadException) {
                error = e.message
            }
            loading = false
        }
    }

    override fun onCleared() = reader.close()
}
