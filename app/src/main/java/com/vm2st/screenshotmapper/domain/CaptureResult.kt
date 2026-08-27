package com.vm2st.screenshotmapper.domain

import android.net.Uri

sealed class CaptureResult {
    data class Success(val uri: Uri, val nodes: Int) : CaptureResult()
    data object ServiceUnavailable : CaptureResult()
    data object EmptyTree : CaptureResult()
    data class Error(val throwable: Throwable) : CaptureResult()
}
