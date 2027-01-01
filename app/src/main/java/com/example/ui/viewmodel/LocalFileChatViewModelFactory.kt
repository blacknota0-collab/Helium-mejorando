package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.example.HeliumApplication

class LocalFileChatViewModelFactory(
    private val app: HeliumApplication,
    private val sessionId: String = "default_file_chat",
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(LocalFileChatViewModel::class.java)) {
            return LocalFileChatViewModel(
                llmEngine = app.localLlmEngine,
                historyRepository = app.chatHistoryRepository,
                sessionId = sessionId,
            ) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
