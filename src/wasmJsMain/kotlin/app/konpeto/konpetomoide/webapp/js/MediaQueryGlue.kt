package app.konpeto.konpetomoide.webapp.js

import kotlinx.browser.window
import kotlin.js.JsAny

/*
 * `window.matchMedia`（`prefers-color-scheme` の照合と変化受け取り）。
 *
 * `kotlinx-browser` は `MediaQueryList` を宣言しているが、リスナ登録が `EventTarget` 経由の
 * `EventListener` **インターフェース形**で Kotlin の lambda を渡せない口。なので**関数型 callback で
 * 言い直す**（`DomGlue.kt` の `OptionsEventTarget` と同じ手）。
 *
 * 注意: リスナ lambda は **add と remove で同一実体を渡す**こと（別 lambda だと外れない）。
 * `onThemeChange` が闭じ込めた 1 本をそのまま dispose 側に渡すのがこの理由
 */

/** `MediaQueryList` を、**lambda でリスナを貼れる**口として言い直した宣言。 */
external interface MediaQueryLike : JsAny {
    /** 今この照合式が当たっているか。 */
    val matches: Boolean

    /**
     * リスナを貼る。
     *
     * @param type イベント名（`"change"`）
     * @param listener 受ける口（Kotlin lambda が JS の関数として呼ばれる・K1-3 実測済）
     */
    fun addEventListener(
        type: String,
        listener: (JsAny?) -> Unit,
    )

    /**
     * リスナを外す。**貼ったのと同じ実体を渡す**（別 lambda では外れない）。
     *
     * @param type イベント名
     * @param listener 貼ったときの実体
     */
    fun removeEventListener(
        type: String,
        listener: (JsAny?) -> Unit,
    )
}

/** `window.matchMedia` を、言い直した `MediaQueryList` を返す口。 */
external interface MatchMediaGlobal : JsAny {
    /**
     * 照合式を引く。
     *
     * @param query CSS メディアクエリ（`"(prefers-color-scheme: light)"` 等）
     * @return 照合実体。使えない環境は `null`
     */
    fun matchMedia(query: String): MediaQueryLike?
}

/** メディアクエリ実体。非対応・例外は `null`。 */
private fun mediaQuery(query: String): MediaQueryLike? =
    runCatching { window.unsafeCast<MatchMediaGlobal>().matchMedia(query) }.getOrNull()

/**
 * 現在 **light スキームか**（`prefers-color-scheme: light` の matches）。
 *
 * 既定は dark とは限らないので「light でない＝dark」とは取らないこと。判定できないときも
 * `false` になる（呼び出し側は初期値の決め打ちではなくここで測る）
 *
 * @return light か。**計測不能・非対応は `false`**
 */
fun prefersLight(): Boolean =
    runCatching { mediaQuery(LIGHT_SCHEME)?.matches }.getOrNull() == true

/**
 * ライト／ダークの**切り替わりに乗る**（`change` リスナ）。
 *
 * 照合実体が取れない環境では空の dispose を返す（乗れないだけで、画面は止めない）
 *
 * @param cb 切り替わりに走らせる処理（中身は呼び出し側で `prefersLight()` を引き直す）
 * @return 後始末の口（呼ぶと `change` リスナを外す）。**貼れなかったときも同じ口を返す**
 */
fun onThemeChange(cb: () -> Unit): () -> Unit {
    val query = mediaQuery(LIGHT_SCHEME) ?: return { }
    // add と remove で同一実体（別 lambda だと外れない）。闭じ込め 1 本をそのまま返す dispose に渡す
    val listener: (JsAny?) -> Unit = { cb() }
    runCatching { query.addEventListener("change", listener) }
    return { runCatching { query.removeEventListener("change", listener) } }
}

/** 見ている照合式（ライト／ダークの 1 式だけ）。 */
private const val LIGHT_SCHEME = "(prefers-color-scheme: light)"
