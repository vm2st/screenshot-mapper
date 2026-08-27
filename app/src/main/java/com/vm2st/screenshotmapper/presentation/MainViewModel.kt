package com.vm2st.screenshotmapper.presentation

import android.app.Application
import android.graphics.Point
import android.net.Uri
import android.view.WindowManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.vm2st.screenshotmapper.data.WireframeRepository
import com.vm2st.screenshotmapper.domain.CaptureResult
import com.vm2st.screenshotmapper.service.ScreenAccessibilityService
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val repository = WireframeRepository(app)
    private val _captureResult = MutableStateFlow<CaptureResult?>(null)
    val captureResult: StateFlow<CaptureResult?> = _captureResult
    val recent: StateFlow<List<Uri>> = repository.recent

    fun addExternalRecent(uri: Uri) {
        repository.addExternalRecent(uri)
    }

    fun capture() = viewModelScope.launch {
        val nodes = ScreenAccessibilityService.requestSnapshot()
        if (nodes == null) { _captureResult.value = CaptureResult.ServiceUnavailable; return@launch }
        if (nodes.isEmpty()) { _captureResult.value = CaptureResult.EmptyTree; return@launch }
        runCatching {
            val (w, h) = screenSize()
            repository.renderAndSave(nodes, w, h)
        }.onSuccess { _captureResult.value = CaptureResult.Success(it, nodes.size) }
         .onFailure { _captureResult.value = CaptureResult.Error(it) }
    }

    @Suppress("DEPRECATION")
    private fun screenSize(): Pair<Int, Int> {
        val wm = getApplication<Application>().getSystemService(Application.WINDOW_SERVICE) as WindowManager
        val p = Point()
        wm.defaultDisplay.getRealSize(p)
        return p.x to p.y
    }
}
