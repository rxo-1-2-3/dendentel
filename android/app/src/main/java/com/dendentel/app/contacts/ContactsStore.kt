package com.dendentel.app.contacts

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** 端末連絡先の読み込み結果を保持する。権限がない場合は Denied。 */
class ContactsStore(
    private val repository: ContactsRepository?,
    /**
     * 端末の電話帳を読む処理。既定は [repository] に任せる。
     * 単体テストから「許可が無い端末」を再現するために差し替えられるようにしてある（D-070）。
     *
     * **[appContacts] より前に置くこと。** 呼び出し側は最後の引数を波かっこで渡しており、
     * ここを最後にすると**その波かっこがこちらに結び付いて**端末の連絡先が読めなくなる。
     */
    private val deviceContacts: suspend () -> List<Contact> = { repository?.loadContacts().orEmpty() },
    /** アプリの中だけに保存した連絡先（一括登録分・D-016）。端末の連絡先のあとに並べる。 */
    private val appContacts: suspend () -> List<Contact> = { emptyList() },
) {

    sealed interface State {
        data object NotLoaded : State
        data object Loading : State
        data class Loaded(val contacts: List<Contact>) : State {
            /** ID → 連絡先（10 万件でも 1 件ずつ探さないよう、初めて使うときに 1 回だけ作る・D-038）。 */
            val byId: Map<Long, Contact> by lazy { contacts.associateBy { it.id } }

            /** 電話番号の索引（番号検索・D-040）。10 万件でも入力のたびに作り直さないよう、初めて使うときに 1 回だけ作る。 */
            val numberIndex: com.dendentel.app.search.NumberSearch.Index by lazy { com.dendentel.app.search.NumberSearch.Index(contacts) }
        }
        data object Failed : State
    }

    private val _state = MutableStateFlow<State>(State.NotLoaded)
    val state: StateFlow<State> = _state.asStateFlow()
    private val mutex = Mutex()

    val contacts: List<Contact>
        get() = (state.value as? State.Loaded)?.contacts.orEmpty()

    /** ID で 1 件探す（読み込み済みのときだけ）。 */
    fun find(id: Long?): Contact? = id?.let { (state.value as? State.Loaded)?.byId?.get(it) }

    /**
     * 連絡先を読み直す。
     * - 同時に呼ばれても 1 回ずつ順番に読む（後から終わった古い読み込みで結果を上書きしない）。
     * - 読み込み済みのときは、読み直しの間も前回の一覧を出したままにする（一瞬 0 件にならない）。
     * - 画面切り替えなどで処理が取り消されたときは「失敗」にせず、前の状態に戻す。
     */
    suspend fun refresh() = mutex.withLock {
        val previous = _state.value
        if (previous !is State.Loaded) _state.value = State.Loading
        try {
            _state.value = State.Loaded(
                withContext(Dispatchers.IO) {
                    // 端末の連絡先を読めない（許可なし）ときも、アプリ内の連絡先は出す
                    val device = try {
                        deviceContacts()
                    } catch (e: SecurityException) {
                        // 許可が無いだけ。アプリの中の連絡先は読めるので、そのまま続ける（D-070）
                        emptyList()
                    }
                    device + appContacts()
                }
            )
        } catch (e: CancellationException) {
            if (_state.value == State.Loading) _state.value = previous
            throw e
        } catch (e: Exception) {
            // 個人情報を含む可能性があるため、例外の種類だけを記録する。
            Log.w(TAG, "連絡先の読み込みに失敗: ${e.javaClass.simpleName}")
            _state.value = State.Failed
        }
    }

    private companion object {
        const val TAG = "ContactsStore"
    }
}
