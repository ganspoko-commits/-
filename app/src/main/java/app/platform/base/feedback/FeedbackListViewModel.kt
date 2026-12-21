package app.platform.base.feedback

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch

sealed interface HistoryState {
    data object Loading : HistoryState
    data class Loaded(val items: List<FeedbackItem>) : HistoryState
    data class Error(val message: String) : HistoryState
}

/** История собственных обращений. Статус обработки тестировщику не показывается (решение владельца). */
class FeedbackListViewModel(private val repository: FeedbackRepository) : ViewModel() {

    var state by mutableStateOf<HistoryState>(HistoryState.Loading)
        private set

    init {
        load()
    }

    fun load() {
        state = HistoryState.Loading
        viewModelScope.launch {
            state = when (val result = repository.history()) {
                is HistoryResult.Items -> HistoryState.Loaded(result.items)
                HistoryResult.NotSignedIn -> HistoryState.Error("Нужно войти заново")
                HistoryResult.NoNetwork -> HistoryState.Error("Нет связи с сервером")
                is HistoryResult.Failed -> HistoryState.Error("Не удалось загрузить историю (код ${result.code})")
            }
        }
    }
}
