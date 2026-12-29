package app.konpeto.konpetomoide.webapp.js

import kotlinx.browser.window
import org.w3c.files.Blob
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import kotlin.js.JsAny

/*
 * `fetch` の宣言（**probe 専用**・K1-5）。
 *
 * 読む側に**サーバが無い**ので、画面から fetch を発射することは原則無い。
 * ここにあるのは**同梱アセットを読むためだけ**（EXIF の実測に使う画像は、ブラウザに
 * デコードしてもらわないと作れない ―― 実際の fetch は読み手がこれを呼んで行う）
 */

/** `window.fetch`（`kotlinx-browser` は wasm 側で未宣言）。 */
external interface FetchGlobal : JsAny {
    /**
     * URL を取りに行く。
     *
     * @param input URL
     * @return `Promise<Response>`。**ネットワーク失敗も resolve される**ので `ok` を見る
     */
    fun fetch(input: String): JsPromise?
}

/** `Response`（`ok` と `blob()` だけ）。 */
external interface FetchResponse : JsAny {
    /** 2xx か。 */
    val ok: Boolean

    /** ステータス（行に出す）。 */
    val status: Int

    /**
     * 本文を Blob で読む。
     *
     * @return `Promise<Blob>`
     */
    fun blob(): JsPromise?
}

/**
 * `fetch` 1 回の結果。
 *
 * @param ok HTTP 2xx か
 * @param status ステータス。**`fetch` 自体が呼べなければ `null`**
 * @param blob 本文。読めなければ `null`
 */
class Fetched(
    val ok: Boolean,
    val status: Int?,
    val blob: Blob?,
)

/**
 * 同梱アセットを Blob で読む。
 *
 * **`fetch` はネットワーク失敗でも throw しない**（resolve される）ので `ok` を見る。
 * 404 とデコード失敗を切り分けられるように、ステータスも返す
 *
 * @param url 読む URL
 * @return 読めた実体と、そのようす
 */
suspend fun fetchBlob(url: String): Fetched {
    val promise = runCatching { window.unsafeCast<FetchGlobal>().fetch(url) }.getOrNull()
        ?: return Fetched(ok = false, status = null, blob = null)
    val response = promise.awaitJs()?.unsafeCast<FetchResponse>()
        ?: return Fetched(ok = false, status = null, blob = null)
    val ok = runCatching { response.ok }.getOrDefault(false)
    val status = runCatching { response.status }.getOrNull()
    val blob = response.blob()?.awaitJs()?.unsafeCast<Blob>()
    return Fetched(ok = ok, status = status, blob = blob)
}

/*
 * ---------------------------------------------------------------------------
 * POST / PUT / DELETE 用の fetch（本文 text・headers は生 JSON）
 * ---------------------------------------------------------------------------
 */

/** `window.fetch` を、**init 皿を添えて呼ぶ**口（`FetchGlobal` の GET 版は壊さない）。 */
external interface FetchInitGlobal : JsAny {
    /**
     * init 付きで取りに行く。
     *
     * @param input URL
     * @param init `RequestInit` 皿（[fetchRequest] が `JSON.parse` で作る・B-6 の皿の手口）
     * @return `Promise<Response>`。**ネットワーク失敗も resolve される**ので `ok` を見る
     */
    fun fetch(
        input: String,
        init: JsAny?,
    ): JsPromise?
}

/** `RequestInit`（`kotlinx-browser` は wasm 側から作れない形なので自前宣言・皿は `JSON.parse`）。 */
external interface RequestInitPlate : JsAny {
    /** `"POST"` / `"PUT"` / `"DELETE"` 等。 */
    var method: String

    /** ヘッダの皿。**パースした JSON 物件をそのまま入れる**（`{"content-type":…}` 形）。 */
    var headers: JsAny?

    /** 本文（text）。未設定のままのkey は `undefined` のまま（B-6: `null` を入れると挙動が変わる口がある）。 */
    var body: String?

    /** **閉じ際送信**（`pagehide` で送るとき `true` が無いと届かないことがある）。 */
    var keepalive: Boolean
}

/** `Response` を、**本文を text で読む**口（`FetchResponse` の blob 版は壊さない）。 */
external interface FetchResponseText : JsAny {
    /**
     * 本文を文字列で読む。
     *
     * @return `Promise<USVString>`（解決値が**文字列**なので `ClipboardGlue.BlobTextPromise` を再利用・B-1）
     */
    fun text(): BlobTextPromise?
}

/**
 * `fetch` 1 回の結果（**text**）。
 *
 * @param ok HTTP 2xx か
 * @param status ステータス。**`fetch` が呼べなければ `null`**
 * @param text 本文。**読めなければ `null`**（本文の無い 204 等と読み取り失敗は同じ `null`）
 */
class FetchedText(
    val ok: Boolean,
    val status: Int?,
    val text: String?,
)

/**
 * 解決値を**文字列**として待つ（`ClipboardGlue.clipboardText` の待ちと同じ手・B-1）。
 *
 * @param promise 待つ Promise（`null` は「口が無い」）
 * @return 解決した文字列。**失敗・非対応は `null`**
 */
private suspend fun awaitString(promise: BlobTextPromise?): String? {
    if (promise == null) return null
    return suspendCoroutine { continuation ->
        var done = false
        val onOk: (String) -> JsAny? = { value ->
            if (!done) {
                done = true
                continuation.resume(value)
            }
            null
        }
        val onErr: (JsAny) -> JsAny? = {
            if (!done) {
                done = true
                continuation.resume(null)
            }
            null
        }
        runCatching { promise.then(onOk, onErr) }.onFailure {
            if (!done) {
                done = true
                continuation.resume(null)
            }
        }
    }
}

/**
 * method・headers・本文を渡して `fetch` する（**API 呼び出しの口**・本文は text で読む）。
 *
 * 皿は `JSON.parse` で作る（B-6）。`headersJson` は `'{"content-type":"application/json"}'` 形の
 * **生 JSON 文字列**で、この土台は中身を割らない。閉じ際送信は `keepalive = true` が要る
 *
 * @param url 取りに行く URL
 * @param method HTTP メソッド（`"POST"` 等。大文字で渡す）
 * @param headersJson ヘッダの生 JSON 文字列。**`null` は既定のヘッダだけ**。壊れた JSON なら発射しない
 * @param body 本文（text）。`null` は本文なし
 * @param keepalive ページ閉じ際でも送信するか（`pagehide` 送信は `true` が無いと届かないことがある）
 * @return 結果。**失敗は例外にせず `ok = false` / `status = null`**（`fetchBlob` と同じ作法）
 */
suspend fun fetchRequest(
    url: String,
    method: String,
    headersJson: String?,
    body: String?,
    keepalive: Boolean,
): FetchedText {
    val init = jsJsonParse("{}")?.let { value -> runCatching { value.unsafeCast<RequestInitPlate>() }.getOrNull() }
        ?: return FetchedText(ok = false, status = null, text = null)
    init.method = method
    init.keepalive = keepalive
    if (body != null) init.body = body
    if (headersJson != null) {
        val headers = jsJsonParse(headersJson)
            ?: return FetchedText(ok = false, status = null, text = null)
        init.headers = headers
    }
    val promise = runCatching { window.unsafeCast<FetchInitGlobal>().fetch(url, init) }.getOrNull()
        ?: return FetchedText(ok = false, status = null, text = null)
    // ネットワーク失敗（オフライン等）は reject。`fetchBlob` と同じく ok=false に倒すので awaitOrThrow を握る
    val response = runCatching { promise.awaitOrThrow() }.getOrNull()?.unsafeCast<FetchResponse>()
        ?: return FetchedText(ok = false, status = null, text = null)
    val ok = runCatching { response.ok }.getOrDefault(false)
    val status = runCatching { response.status }.getOrNull()
    val text = awaitString(runCatching { response.unsafeCast<FetchResponseText>().text() }.getOrNull())
    return FetchedText(ok = ok, status = status, text = text)
}
