/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package org.servo.servoview

import android.content.Context
import android.util.Size
import android.view.Surface

/**
 * Maps /ports/servoshell API
 */
@Suppress("FunctionName")
internal class JNIServo {
    init {
        System.loadLibrary("c++_shared")
        System.loadLibrary("servoshell")
    }

    external fun version(): String

    external fun init(
        context: Context,
        args: String?,
        url: String?,
        size: Size,
        density: Float,
        logStr: String?,
        enableLogs: Boolean,
        experimentalMode: Boolean,
        callbacks: Callbacks,
        surface: Surface,
    )

    external fun performUpdates()

    external fun resize(size: Size)

    external fun reload()

    external fun stop()

    external fun goBack()

    external fun goForward()

    external fun loadUri(uri: String)

    external fun scroll(dx: Int, dy: Int, x: Int, y: Int)

    external fun keydown(keycode: Int, unicode: Int)

    external fun keyup(keycode: Int, unicode: Int)

    external fun touchDown(x: Float, y: Float, pointer_id: Int)

    external fun touchMove(x: Float, y: Float, pointer_id: Int)

    external fun touchUp(x: Float, y: Float, pointer_id: Int)

    external fun touchCancel(x: Float, y: Float, pointer_id: Int)

    external fun pinchZoomStart(factor: Float, x: Float, y: Float)

    external fun pinchZoom(factor: Float, x: Float, y: Float)

    external fun pinchZoomEnd(factor: Float, x: Float, y: Float)

    external fun click(x: Float, y: Float)

    external fun pausePainting()

    external fun resumePainting(surface: Surface, size: Size)

    external fun mediaSessionAction(action: Int)

    external fun setExperimentalMode(enable: Boolean)

    external fun doFrame()

    // KOTISATAMA-PATCH: Android-välilehdet — Android标签页
    external fun listWebViews(): String

    external fun newWebView()

    external fun activateWebView(index: Int)

    external fun closeWebView(index: Int)

    // KOTISATAMA-PATCH: JNI-sillat whitelist-hakuun, lokikirjaan ja estotilastoihin — JNI桥接白名单搜索、日志本和拦截统计
    external fun kotisatamaSearch(query: String): String

    external fun kotisatamaSubmitReport(
        kind: String,
        domain: String,
        message: String,
        contextUrl: String,
    ): String

    external fun kotisatamaShouldShowReport(currentUrl: String): Boolean

    external fun kotisatamaBlockedStats(): String

    // KOTISATAMA-PATCH: Android <select> — PLAT-1
    external fun submitSelectElement(selectedIds: IntArray)

    external fun dismissSelectElement()

    interface Callbacks {
        fun wakeup()

        fun onAlert(message: String)

        fun onLoadStarted()

        fun onLoadEnded()

        fun onTitleChanged(title: String)

        fun onUrlChanged(url: String)

        fun onHistoryChanged(canGoBack: Boolean, canGoForward: Boolean)

        // KOTISATAMA-PATCH: JNI onOpenExternalResource → Android DownloadManager — JNI下载回调
        fun onOpenExternalResource(url: String, mimeType: String, filename: String)

        fun onImeShow()

        fun onImeHide()

        // KOTISATAMA-PATCH: Android <select> — PLAT-1
        fun onShowSelectElement(json: String)

        fun onMediaSessionMetadata(title: String, artist: String, album: String)

        fun onMediaSessionPlaybackStateChange(state: Int)

        fun onMediaSessionSetPositionState(duration: Float, position: Float, playbackRate: Float)
    }
}
