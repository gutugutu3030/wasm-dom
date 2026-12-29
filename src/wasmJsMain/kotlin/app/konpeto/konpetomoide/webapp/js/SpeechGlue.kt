package app.konpeto.konpetomoide.webapp.js

import kotlinx.browser.window
import kotlin.js.JsAny

/*
 * `SpeechRecognition`（Web Speech API の音声認識・**字幕の口**）。
 *
 * kotlinx-browser 0.5.0 は未宣言（klib 実測 2026-12-29）。Chrome / Safari は `webkit` 接頭辞で
 * 生えているので **両方を見て取る**（`window.SpeechRecognition ?? window.webkitSpeechRecognition`）。
 * `new` は `Reflect.construct` 経由（`JsValueGlue.jsConstruct`）。
 *
 * - 解決値は **transcript を 1 発ずつ `String` で**渡す（interim と final を混ぜて 1 本の文字列に
 *   しない ―― 割り方は呼び出し側）。JSON にしないのは元々素の文字列だから
 * - **発話はユーザー操作の後で**呼ぶこと（マイク権限）。`start()` の例外（二重 start の
 *   `InvalidStateError` 等）は握って画面を止めない ―― 状態は `onEnd` / `onError` 側で揃う
 * - 認識結果の実発火・言語の効きは**この repo では測れない**（画面を持たない・呼ぶ側の実測待ち）
 */

/** `SpeechRecognition` のハンドル（用がある分だけ宣言）。 */
external interface SpeechHandle : JsAny {
    /** 認識言語（`"ja-JP"` 等）。 */
    var lang: String

    /** 認識を続けてよいか（`false` だと無音で勝手に end する）。 */
    var continuous: Boolean

    /** 確定前の中間結果もよこすか（字幕の追い表示は `true`）。 */
    var interimResults: Boolean

    /** 認識を始める。**二重 start 等は例外**（[start] が握る）。 */
    fun start()

    /** 取り込みを止めて最後の確定を待つ（end で終わる）。 */
    fun stop()

    /** 即中止（確定を待たない）。 */
    fun abort()

    /**
     * リスナを貼る。
     *
     * @param type イベント名（`"result"` / `"error"` / `"end"`）
     * @param listener 受ける口（イベントは各読み直し宣言で割る）
     */
    fun addEventListener(
        type: String,
        listener: (JsAny?) -> Unit,
    )
}

/** `window` から認識クラスを見る口（接頭辞なし / `webkit` 両方）。 */
external interface SpeechGlobals : JsAny {
    /** 標準名。**JS 側のグローバル名そのまま**なので小文字化できない（`JsGlue.kt` と同じ注）。 */
    @Suppress("ktlint:standard:property-naming")
    val SpeechRecognition: JsAny?

    /** Chrome / Safari の旧接頭辞名。 */
    val webkitSpeechRecognition: JsAny?
}

/** `result` イベント（`SpeechRecognitionEvent` から用がある分だけ）。 */
external interface SpeechResultEvent : JsAny {
    /** 今回のイベントで**新しくなった最初の結果の添字**（前回から進んだ分だけ読む）。 */
    val resultIndex: Int?

    /** 結果一覧（`SpeechRecognitionResultList`）。 */
    val results: JsAny?
}

/** `SpeechRecognitionResultList`（長さだけ見て 1 個ずつ引く・`FileList` と同じ形・B-14）。 */
external interface SpeechResultList : JsAny {
    /** 結果の数。 */
    val length: Int

    /**
     * 1 個引く。
     *
     * @param index 添字
     * @return `SpeechRecognitionResult`
     */
    operator fun get(index: Int): JsAny?
}

/** `SpeechRecognitionResult`（確定か否か + 候補 1 本目）。 */
external interface SpeechResultLike : JsAny {
    /** 確定結果か（`false` は中間＝interim）。 */
    val isFinal: Boolean

    /** 候補の数。 */
    val length: Int

    /**
     * 候補を 1 個引く。
     *
     * @param index 添字（`0` が最有力）
     * @return `SpeechRecognitionAlternative`
     */
    operator fun get(index: Int): JsAny?
}

/** `SpeechRecognitionAlternative`（`transcript` だけ）。 */
external interface SpeechAlternative : JsAny {
    /** 認識文字列。 */
    val transcript: String?
}

/** `error` イベント（`error` 名だけ・`no-speech` / `not-allowed` 等を割る）。 */
external interface SpeechErrorEvent : JsAny {
    /** エラー名。読めなければ `null`。 */
    val error: String?
}

/** 認識クラスのグローバル実体（標準名 → `webkit` の順）。非対応は `null`。 */
private fun speechConstructor(): JsAny? {
    val globals = runCatching { window.unsafeCast<SpeechGlobals>() }.getOrNull() ?: return null
    return runCatching { globals.SpeechRecognition }.getOrNull()
        ?: runCatching { globals.webkitSpeechRecognition }.getOrNull()
}

/**
 * このブラウザで音声認識が使えるか（**クラスの実在だけ**・権限は見ていない）。
 *
 * @return 使えるか
 */
fun speechAvailable(): Boolean =
    speechConstructor() != null

/**
 * 認識機を作る。
 *
 * @param lang 認識言語（`"ja-JP"` 等）
 * @param continuous 続けて認識するか（字幕の長時間運用は `true`）
 * @param interim 中間結果を受け取るか（追い表示は `true`）
 * @return ハンドル。**非対応・構築失敗は `null`**
 */
fun createSpeech(
    lang: String,
    continuous: Boolean,
    interim: Boolean,
): SpeechHandle? {
    val handle = jsConstruct(speechConstructor(), newJsArray())
        ?.let { value -> runCatching { value.unsafeCast<SpeechHandle>() }.getOrNull() }
        ?: return null
    runCatching {
        handle.lang = lang
        handle.continuous = continuous
        handle.interimResults = interim
    }.onFailure { return null }
    return handle
}

/**
 * 認識結果を** 1 発ずつ**受け取る（中間と確定を混ぜた順で、進んだ分だけ）。
 *
 * @receiver [createSpeech] のハンドル
 * @param cb 認識文字列と確定フラグを受け取る処理（**JSON にしない素の文字列**）
 */
fun SpeechHandle.onResult(cb: (text: String, isFinal: Boolean) -> Unit) {
    runCatching {
        addEventListener("result") { event ->
            runCatching {
                val resultEvent = event?.unsafeCast<SpeechResultEvent>() ?: return@runCatching
                val results = resultEvent.results?.unsafeCast<SpeechResultList>() ?: return@runCatching
                // 前回イベントから進んだ分だけ読む（読み直しで `resultIndex` が無い実装は 0 相当）
                val from = (resultEvent.resultIndex ?: 0).coerceAtLeast(0)
                for (index in from until results.length) {
                    val result = results[index]?.unsafeCast<SpeechResultLike>() ?: continue
                    val text = runCatching { result[0]?.unsafeCast<SpeechAlternative>()?.transcript }.getOrNull()
                    cb(text ?: "", result.isFinal)
                }
            }
        }
    }
}

/**
 * エラーに乗る（`no-speech` / `not-allowed` / `network` 等）。
 *
 * @receiver [createSpeech] のハンドル
 * @param cb エラー名を受け取る処理（読めなければ `"unknown"`）
 */
fun SpeechHandle.onError(cb: (code: String) -> Unit) {
    runCatching {
        addEventListener("error") { event ->
            runCatching { cb(event?.unsafeCast<SpeechErrorEvent>()?.error ?: "unknown") }
        }
    }
}

/**
 * 認識が終わるたびに呼ばれる（`continuous = true` でもブラウザが勝手に end することがある ――
 * **終わったら作り直す/再起動する**のが呼び出し側の定石）。
 *
 * @receiver [createSpeech] のハンドル
 * @param cb end 時に走らせる処理
 */
fun SpeechHandle.onEnd(cb: () -> Unit) {
    runCatching { addEventListener("end") { cb() } }
}

/**
 * 認識を始める（**ユーザー操作のあと**で呼ぶ・マイク権限）。
 *
 * 二重 start（`InvalidStateError`）等は**握って画面を止めない** ―― 状態は `onEnd` / `onError` 側で揃う
 *
 * @receiver [createSpeech] のハンドル
 */
fun SpeechHandle.start() {
    runCatching { start() }
}

/**
 * 取り込みを止めて最後の確定を待つ。
 *
 * @receiver [createSpeech] のハンドル
 */
fun SpeechHandle.stop() {
    runCatching { stop() }
}

/**
 * 即中止（確定を待たない）。
 *
 * @receiver [createSpeech] のハンドル
 */
fun SpeechHandle.abort() {
    runCatching { abort() }
}
