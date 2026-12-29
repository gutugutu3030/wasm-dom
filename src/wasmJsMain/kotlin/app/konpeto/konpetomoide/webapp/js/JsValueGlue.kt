package app.konpeto.konpetomoide.webapp.js

import kotlinx.browser.window
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine
import kotlin.js.JsAny
import kotlin.js.JsArray

/*
 * JS の**値そのもの**を扱う口（K2-7）。
 *
 * `js/JsGlue.kt` がジェスチャ・待ち時間、`js/DomGlue.kt` が canvas・画像、`js/IdbGlue.kt` が
 * 保存層の言い直しを持っている。ここはそれらに共通して要る 3 本:
 *
 * 1. **JS 配列を作る**（`@JsFun` が無いのでリテラルは書けないが、`JSON.parse("[]")` は通る・
 *    [jsJsonParse] の実測）。共有に出す `File` の並びと `new File([blob], …)` の `fileBits` がこれ
 * 2. **失敗の中身を見る待ち**（[awaitJs] は失敗を `null` に丸めるので、**キャンセルと失敗を分ける**
 *    場所では使えない・`docs/kb-wasm-bridge.md` §B-2）
 * 3. **`DOMException.name` を引く**（wasm 側は `DOMException` を型として受けられない）
 * 4. **JS クラスを new する**（`js()` / `@JsFun` が無いので `Reflect.construct` が唯一の口・
 *    [jsConstruct]。`EventSource` / `RTCPeerConnection` / `SpeechRecognition` がこの待ち）
 */

/** `Error` / `DOMException` を**名前だけ**で引く口（型として受けられないので言い直す）。 */
external interface JsErrorName : JsAny {
    /** `DOMException.name`（`"AbortError"` 等）。`Error` なら `"Error"`。取れなければ `null`。 */
    val name: String?
}

/**
 * 失敗した理由から `DOMException` 名を引く。
 *
 * @param reason `then` の失敗段で受けた値
 * @return 名前。取れなければ `null`（＝その他の失敗に倒す）
 */
fun jsErrorName(reason: JsAny?): String? =
    runCatching { reason?.unsafeCast<JsErrorName>()?.name }.getOrNull()

/**
 * Promise が失敗したことを表す（**失敗の名前を落とさない**ための薄い箱）。
 *
 * @param errorName `DOMException.name`（`"AbortError"` 等）。取れなければ `null`
 */
class JsReject(
    val errorName: String?,
) : Throwable("Promise が失敗しました（${errorName ?: "名前が取れない"}）")

/**
 * Promise を待って、**失敗は例外として上げる**。
 *
 * [awaitJs] は失敗を `null` に丸めるので、**共有のキャンセル（`AbortError`）・クリップボードの
 * `NotAllowedError`・画像の `error`** のように「失敗の中身で挙動が変わる」場所ではこちらを使う
 * （`docs/kb-wasm-bridge.md` §B-2）。`then` の 2 引数形だけ使う（`catch` は Kotlin の予約語）
 *
 * @receiver 待つ Promise
 * @return 成功した値
 * @throws JsReject 失敗した（[JsReject.errorName] に `DOMException.name`）
 * @throws IllegalStateException `then` を呼べない（Promise でない・型が壊れている）
 */
suspend fun JsPromise.awaitOrThrow(): JsAny? =
    suspendCoroutine { continuation ->
        var done = false
        // 受け取りは `JsAny?`（`Promise<void` の `undefined` 解決で止まらないため・`JsPromise.then` 参照）
        val onOk: (JsAny?) -> Unit = { value ->
            if (!done) {
                done = true
                continuation.resume(value)
            }
        }
        val onErr: (JsAny?) -> Unit = { reason ->
            if (!done) {
                done = true
                continuation.resumeWithException(JsReject(jsErrorName(reason)))
            }
        }
        runCatching { then(onOk, onErr) }.onFailure { reason ->
            if (!done) {
                done = true
                continuation.resumeWithException(reason)
            }
        }
    }

/** JS の配列を「何かを push できるもの」として言い直した宣言。 */
external interface JsPushableArray : JsAny {
    /**
     * 1 個足す。
     *
     * @param item 足す値（`undefined` 以外なら何でも）
     */
    fun push(item: JsAny?)
}

/**
 * 空の JS 配列を作る（**リテラルが書けないので `JSON.parse("[]")` が唯一の口**）。
 *
 * @return 空の配列。`JSON.parse` が使えない環境は `null`
 */
fun newJsArray(): JsArray<JsAny?>? =
    jsJsonParse("[]")?.let { value -> runCatching { value.unsafeCast<JsArray<JsAny?>>() }.getOrNull() }

/**
 * JS 配列に 1 個足す。
 *
 * wasm 側は `JsArray` の**要素を読む**ほうはできない（`js/IdbGlue.kt` の実測）が、
 * `push` は呼べる（同じ呼び出しになるだけ）
 *
 * @receiver 足す配列（[newJsArray] で作ったもの）
 * @param item 足す値
 */
fun JsArray<JsAny?>.pushJs(item: JsAny?) {
    runCatching { unsafeCast<JsPushableArray>().push(item) }
}

/**
 * JS 配列を**文字列を push できる**口。
 *
 * `pushJs` の `item: JsAny?` には `String` を渡せない（`String` は `JsAny` のサブタイプではない・
 * §B-1）。external 宣言の**引数として `String` は書ける**ので、言い直し側で型を付ける
 */
external interface JsStringPushableArray : JsAny {
    /**
     * 文字列を 1 個足す。
     *
     * @param item 足す文字列
     */
    fun push(item: String)
}

/** `window.Reflect`（`kotlinx-browser` は未宣言）。 */
external interface ReflectGlobal : JsAny {
    /** **JS 側のグローバル名そのまま**なので小文字化できない（`JsGlue.kt` の `PointerEvent` と同じ注）。 */
    @Suppress("ktlint:standard:property-naming")
    val Reflect: JsAny?
}

/** `Reflect`（`construct` だけ）。 */
external interface ReflectBridge : JsAny {
    /**
     * `new target(...args)` と同じ呼び出しをする。
     *
     * @param target コンストラクタ（JS クラスそのもの）
     * @param args 引数の並び（JS 配列）
     * @return 作った実体。コンストラクタが落ちれば例外（[jsConstruct] の `runCatching` が `null` に倒す）
     */
    fun construct(
        target: JsAny,
        args: JsAny?,
    ): JsAny?
}

/**
 * 文字列だけの引数配列を作る（`new EventSource(url)` の `url` を渡す口）。
 *
 * @param values 渡す文字列
 * @return JS 配列。`JSON.parse` が使えない環境は `null`
 */
fun jsArgsOf(vararg values: String): JsArray<JsAny?>? {
    val args = newJsArray() ?: return null
    for (value in values) {
        runCatching { args.unsafeCast<JsStringPushableArray>().push(value) }
    }
    return args
}

/**
 * JS クラスを new する（**`Reflect.construct` が唯一の口**・§B-7 の「new が呼べない」への答え）。
 *
 * `js()` / `@JsFun` が無い Kotlin 2.4.21 wasm-js では external クラスのコンストラクタを直接呼べない
 * （`docs/kb-wasm-bridge.md` §B-7）。グローバルからクラス実体を取り出して `Reflect.construct` に
 * 渡す。**JS の `new` と同じ**なので、引数checks失敗は Promise ではなく例外で飛ぶ（ここで `null` に倒す）
 *
 * @param ctor コンストラクタ（グローバルから取ったクラス実体。`null` は非対応ブラウザ）
 * @param args 引数の並び（[jsArgsOf] / [newJsArray] で作る。無しは `null` で通じる）
 * @return 作った実体。**非対応・引数不正・例外は `null`**
 */
fun jsConstruct(
    ctor: JsAny?,
    args: JsArray<JsAny?>?,
): JsAny? {
    if (ctor == null) return null
    val reflect = runCatching { window.unsafeCast<ReflectGlobal>().Reflect }.getOrNull() ?: return null
    return runCatching { reflect.unsafeCast<ReflectBridge>().construct(ctor, args) }.getOrNull()
}
