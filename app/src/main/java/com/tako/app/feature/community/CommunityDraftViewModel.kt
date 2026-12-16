package com.tako.app.feature.community

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.tako.app.data.local.CommunityDraftDao
import com.tako.app.data.local.CommunityDraftEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

class CommunityDraftViewModel(private val dao: CommunityDraftDao) : ViewModel() {
    val drafts: StateFlow<List<CommunityDraftEntity>> = dao.observeAll().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice

    fun createDraft(name: String, description: String) {
        val cleanName = name.trim()
        val cleanDescription = description.trim()
        if (cleanName.length !in 3..50) {
            _notice.value = "O nome precisa ter de 3 a 50 caracteres."
            return
        }
        if (cleanDescription.length > 280) {
            _notice.value = "A descrição pode ter no máximo 280 caracteres."
            return
        }

        viewModelScope.launch {
            runCatching {
                dao.insert(
                    CommunityDraftEntity(
                        id = UUID.randomUUID().toString(),
                        name = cleanName,
                        description = cleanDescription,
                        createdAtEpochMillis = System.currentTimeMillis()
                    )
                )
            }.onSuccess {
                _notice.value = "Rascunho salvo neste dispositivo. Ainda não foi publicado."
            }.onFailure {
                _notice.value = "Não foi possível salvar o rascunho. Tente novamente."
            }
        }
    }

    fun deleteDraft(id: String) {
        viewModelScope.launch {
            runCatching { dao.deleteById(id) }
                .onFailure { _notice.value = "Não foi possível remover o rascunho." }
        }
    }

    fun dismissNotice() {
        _notice.value = null
    }

    class Factory(private val dao: CommunityDraftDao) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass.isAssignableFrom(CommunityDraftViewModel::class.java))
            return CommunityDraftViewModel(dao) as T
        }
    }
}
