package app.konpeto.konpetomoide.webapp.js

import kotlinx.browser.window
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import kotlin.js.JsAny

/*
 * `navigator.storage`（Storage API の `persist()` / `persisted()`）。
 *
 * 狙いは **WebKit の退避**（`doc` 側の話なのでここでは書かない）への申し出と計器だけ。
 * `kotlinx-browser` は `StorageManager` を宣言していないので自分で宣言する。
 *
 * - **非安全文脈（`http://192.168.x.x` など）では `navigator.storage` 自体が `undefined`**
 *   （`ClipboardGlue.kt` と同じ実測）。なので `JsAny?` で見てから呼ぶ
 * - **解決値が `Boolean` の Promise**は、`ClipboardGlue.BlobTextPromise` と同じ手で
 *   **受け取る側を `Boolean` で宣言する**（`unsafeCast<Boolean>` は落ちる。`String` と同じ理由）
 * - 失敗・非対応は**例外にしない**（`null` = 「この環境では測れない」）。永続化の可否は
 *   画面の 1 行に写すだけで、アプリの動作は変えない
 */

/** `navigator` を、Storage API が**有るか無いかを見る**口。 */
external interface MaybeStorageOwner : JsAny {
    /** `navigator.storage`。非安全文脈や非対応ブラウザでは `undefined` → `null`。 */
    val storage: JsAny?
}

/** `StorageManager`（kotlinx-browser は未宣言）。 */
external interface StorageManager : JsAny {
    /**
     * 永続モードが**許可済みか**を引く。
     *
     * @return `Promise<Boolean>`。無いブラウザでは呼ぶと `TypeError`（`storagePersisted` の `runCatching` が `null` に倒す）
     */
    fun persisted(): BooleanPromise?

    /**
     * 永続モードを**申し出る**（ブラウザの判断で決まる。断られても例外にはならない）。
     *
     * @return `Promise<Boolean>`（許可されたか）
     */
    fun persist(): BooleanPromise?
}

/**
 * 解決値が **`Boolean`** の Promise。
 *
 * `JsPromise`（`DomGlue.kt`）は成功値が `JsAny?` なので、そこから `Boolean` に言い直せない
 * （`unsafeCast` の型引数は `JsAny` のサブタイプでなければならない・`Boolean` はそうではない）。
 * なので**受け取る側で `Boolean` を宣言する**（`ClipboardGlue.BlobTextPromise` の `String` と同じ手）
 */
external interface BooleanPromise : JsAny {
    /**
     * 成功・失敗を受け取る。
     *
     * @param onOk 解決した真偽
     * @param onErr 失敗した理由
     * @return 連結する新しい Promise（**使わない**）
     */
    fun then(
        onOk: (Boolean) -> JsAny?,
        onErr: (JsAny) -> JsAny?,
    ): JsAny?
}

/** 使える `StorageManager`。無ければ `null`（**呼んで落ちる前に見る**）。 */
private fun storageManager(): StorageManager? {
    val storage = runCatching { window.navigator.unsafeCast<MaybeStorageOwner>().storage }.getOrNull()
        ?: return null
    return runCatching { storage.unsafeCast<StorageManager>() }.getOrNull()
}

/**
 * 解決値を `Boolean` として待つ。
 *
 * @param promise 待つ Promise（`null` は「口が無い」）
 * @return 解決した真偽。**失敗・非対応は `null`**
 */
private suspend fun awaitBoolean(
    promise: BooleanPromise?,
): Boolean? {
    if (promise == null) return null
    return suspendCoroutine { continuation ->
        var done = false
        val onOk: (Boolean) -> JsAny? = { value ->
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
        // `persisted` が無いブラウザでは `then` を呼ぶ前に落ちるので、ここも握り潰す
        runCatching { promise.then(onOk, onErr) }.onFailure {
            if (!done) {
                done = true
                continuation.resume(null)
            }
        }
    }
}

/**
 * 永続モードが**許可済みか**（観測だけ。申し出は [requestStoragePersistence]）。
 *
 * @return 許可されているか。**非対応・失敗は `null`**（「許可されていない」とは区別する）
 */
suspend fun storagePersisted(): Boolean? {
    val manager = storageManager() ?: return null
    return awaitBoolean(runCatching { manager.persisted() }.getOrNull())
}

/**
 * 永続モードを**申し出る**（起動時に 1 回・**許可ボタンは置かない**。ブラウザのヒューリスティックで決まる）。
 *
 * @return 許可されたか。**非対応・失敗は `null`**
 */
suspend fun requestStoragePersistence(): Boolean? {
    val manager = storageManager() ?: return null
    return awaitBoolean(runCatching { manager.persist() }.getOrNull())
}
