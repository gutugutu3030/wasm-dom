package app.konpeto.konpetomoide.webapp.js

import kotlinx.browser.window

/*
 * `window.localStorage`（設定・下書きの小さな破片を機械に残す口）。
 *
 * `kotlinx-browser` は `Storage` を宣言済みなので実体はそのまま使えるが、**非安全文脈や
 * Safari のプライバシー設定（ブロック）ではアクセス自体が `SecurityError` を投げる**
 * （`StorageGlue.kt` の `navigator.storage` と同じ文脈の穴）。なので全部 `runCatching` で
 * 倒す ―― **保存の失敗で画面を止めない**のはこの土台の既定（呼び出し側は `null` / 無視で受ける）。
 *
 * 値は全部 **`String` のまま**越境する。JSON を入れるかどうかは呼び出し側の仕事
 */

/**
 * `localStorage` から 1 個読む。
 *
 * @param key 鍵
 * @return 値。**入っていない・ブロックされている・壊れているは全部 `null`**（区別しない）
 */
fun getItem(key: String): String? =
    runCatching { window.localStorage?.getItem(key) }.getOrNull()

/**
 * `localStorage` に 1 個書く。
 *
 * @param key 鍵
 * @param value 書く値（文字列）
 * @return 書けたか。**ブロック・定員超過（`QuotaExceededError`）は `false`**（例外にはしない）
 */
fun setItem(
    key: String,
    value: String,
): Boolean =
    runCatching {
        window.localStorage?.setItem(key, value)
        true
    }.getOrDefault(false)

/**
 * `localStorage` から 1 個消す。
 *
 * @param key 鍵
 * @return 消せたか。**ブロックされているときだけ `false`**（key が無いときの `removeItem` は成功扱い）
 */
fun removeItem(key: String): Boolean =
    runCatching {
        window.localStorage?.removeItem(key)
        true
    }.getOrDefault(false)
