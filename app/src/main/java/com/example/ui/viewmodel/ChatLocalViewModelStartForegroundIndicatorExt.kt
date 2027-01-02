@file:OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)

package com.example.ui.viewmodel

import android.app.Application
import android.content.Intent
import com.example.TrabajoService
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview

internal fun ChatLocalViewModel.startForegroundIndicator(contactName: String, body: String = "Generando respuesta local…", progress: Int = -1, progressMax: Int = 0) {

    runCatching {

        val app = getApplication<Application>()

        val intent = Intent(app, TrabajoService::class.java)

            .putExtra(TrabajoService.EXTRA_TITLE, contactName)

            .putExtra(TrabajoService.EXTRA_TEXT, body)

            .putExtra(TrabajoService.EXTRA_PROGRESS, progress)

            .putExtra(TrabajoService.EXTRA_PROGRESS_MAX, progressMax)

        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {

            app.startForegroundService(intent)

        } else {

            app.startService(intent)

        }

    }

}

internal fun ChatLocalViewModel.stopForegroundIndicator() {

    runCatching {

        val app = getApplication<Application>()

        app.stopService(Intent(app, TrabajoService::class.java))

    }

}

internal fun ChatLocalViewModel.registerWorkerStopReceiver() {

    val app = getApplication<Application>()

    val receiver = object : android.content.BroadcastReceiver() {

        override fun onReceive(context: android.content.Context?, intent: Intent?) {

            if (intent?.action != TrabajoService.ACTION_STOP_BROADCAST) return

            if (_uiState.value.isBusy) stopGeneration()

            if (_uiState.value.imageStudio.isGenerating) cancelImageGeneration()

        }

    }

    val filter = android.content.IntentFilter(TrabajoService.ACTION_STOP_BROADCAST)

    runCatching {

        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {

            app.registerReceiver(receiver, filter, android.content.Context.RECEIVER_NOT_EXPORTED)

        } else {

            @Suppress("UnspecifiedRegisterReceiverFlag")

            app.registerReceiver(receiver, filter)

        }

        workerStopReceiver = receiver

    }

}
