package com.dendentel.app.contacts

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/** 端末連絡先の読み込み結果を保持する。権限がない場合は Denied。 */
class ContactsStore(private val repository: ContactsRepository) {

    sealed interface State {
        data object NotLoaded : State
        data object Loading : State
        data class Loaded(val contacts: List<Contact>) : State
        data object Failed : State
    }

    private val _state = MutableStateFlow<State>(State.NotLoaded)
    val state: StateFlow<State> = _state.asStateFlow()

    val contacts: List<Contact>
        get() = (state.value as? State.Loaded)?.contacts.orEmpty()

    suspend fun refresh() {
        _state.value = State.Loading
        _state.value = try {
            State.Loaded(withContext(Dispatchers.IO) { repository.loadContacts() })
        } catch (e: Exception) {
            // 個人情報を含む可能性があるため、例外内容は記録しない。
            State.Failed
        }
    }
}
