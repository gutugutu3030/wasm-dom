package app.konpeto.konpetomoide.webapp.js

import kotlinx.browser.window
import kotlin.js.JsAny

/*
 * `EventSource`（サーバからの push 受け取り・SSE）。
 *
 * `kotlinx-browser` 0.5.0 は `EventSource` を external **クラス**として宣言しているが、
 * wasm からは `new` できない（`js()` / `@JsFun` が無い・B-7）。なのでグローバルから実体を引いて
 * **`Reflect.construct` で new する**（`JsValueGlue.jsConstruct`）。
 *
 * - **名前付きイベントを `addEventListener(name, …)` で購読できること**が必須要件
 *   （呼ぶ側は heartbeat 監視で自前 close / open する。**自動再接続には依存しない**）
 * - `lastEventId` は**文字列のまま**返す（空文字と `"0"` を呼ぶ側が区別する。仕様上未設定は `""`）
 * - `data` は生文字列のまま。JSON を割るかどうかは呼び出し側の仕事（この土台は JSON の意味を知らない）
 */

/**
 * `EventSource` を、**lambda でリスナを貼れる**口として言い直した宣言（ハンドルの実体）。
 *
 * 呼ぶ側はこれを握ったまま `onOpen` / `onNamed` / `onError` / `close` を使う
 */
external interface SseHandle : JsAny {
    /** 接続を閉じる（自動再接続もここで止まる）。 */
    fun close()

    /**
     * リスナを貼る。
     *
     * @param type イベント名（`"open"` / `"error"` / 名前付きイベント名）
     * @param listener 受ける口（`MessageEvent` 相当。読み直しは [SseMessageEvent]）
     */
    fun addEventListener(
        type: String,
        listener: (JsAny?) -> Unit,
    )
}

/** `window.EventSource`（クラス実体。`new` は [jsConstruct] 経由）。 */
external interface SseGlobal : JsAny {
    /** **JS 側のグローバル名そのまま**なので小文字化できない（`JsGlue.kt` の `PointerEvent` と同じ注）。 */
    @Suppress("ktlint:standard:property-naming")
    val EventSource: JsAny?
}

/** SSE のメッセージイベント（`MessageEvent` から用がある分だけ）。 */
external interface SseMessageEvent : JsAny {
    /** 本文（生文字列）。`data:` 行数の連結。 */
    val data: String?

    /** サーバが `id:` を付けたときの最終 id。**未設定は仕様どおり空文字**（`"0"` と区別できる）。 */
    val lastEventId: String?
}

/**
 * SSE 接続を開く。
 *
 * @param url SSE エンドポイント
 * @return ハンドル。**非対応ブラウザ・構築失敗は `null`**（呼び出し側は「push 無し」に倒す）
 */
fun openEventSource(url: String): SseHandle? {
    val ctor = runCatching { window.unsafeCast<SseGlobal>().EventSource }.getOrNull()
    return jsConstruct(ctor, jsArgsOf(url))?.let { value -> runCatching { value.unsafeCast<SseHandle>() }.getOrNull() }
}

/**
 * 接続できた合図に乗る。
 *
 * @receiver [openEventSource] のハンドル
 * @param cb 接続時に走らせる処理
 */
fun SseHandle.onOpen(cb: () -> Unit) {
    runCatching { addEventListener("open") { cb() } }
}

/**
 * **名前付きイベント**に乗る（`event: <name>` の付いたメッセージ）。
 *
 * @receiver [openEventSource] のハンドル
 * @param name イベント名（サーバが `event:` に書いた文字列）
 * @param cb 本文と最終 id を受け取る処理（`data` は生文字列のまま・**JSON は割らない**）
 */
fun SseHandle.onNamed(
    name: String,
    cb: (data: String, lastEventId: String) -> Unit,
) {
    runCatching {
        addEventListener(name) { event ->
            runCatching {
                val message = event?.unsafeCast<SseMessageEvent>()
                cb(message?.data ?: "", message?.lastEventId ?: "")
            }
        }
    }
}

/**
 * エラーに乗る（切断・通信失敗）。
 *
 * ブラウザの自動再接続もこの後に走り得るが、呼ぶ側は**heartbeat で自前 close / open する**ので
 * 再接続の状態を管理しない。閉じる判断は呼び出し側
 *
 * @receiver [openEventSource] のハンドル
 * @param cb エラー時に走らせる処理
 */
fun SseHandle.onError(cb: () -> Unit) {
    runCatching { addEventListener("error") { cb() } }
}
