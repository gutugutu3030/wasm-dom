package app.konpeto.konpetomoide.webapp.js

import org.w3c.dom.events.Event
import org.w3c.files.File
import kotlin.js.JsAny

/*
 * `paste` イベントの受け皿（iOS の**長押し →「ペースト」**で入る経路・`fix/ios-clipboard-paste`・D-151）。
 *
 * **なぜこれが必要か**: iOS の `navigator.clipboard.read()` は
 * `image/png` を含まないコピー（写真アプリ等の HEIC / JPEG 由来）から画像を引き出せない。
 * WebKit の `Clipboard::getType()` が「`types` に無い型を拒否」「画像の変換は `image/png` 分岐のみ」
 * で、HEIC 変換はファイルアップロード用パイプラインにしかない（2026-12-13 ソース実測）。
 * 一方 **編集パイプラインのペースト（長押し → Paste）は HEIC でも画像を通す**ので、
 * 読めなかったときの逃げ道を `paste` イベントから受け取る
 *
 * `kotlinx-browser` は `ClipboardEvent` を未宣言（`org.w3c.dom.events.Event` しか無い）なので、
 * `ClipboardGlue.kt` と同じく**このライブラリが言い直す**。`clipboardData` は `DataTransfer`
 * （`files` は JS 配列ではない `FileList`。`item(i)` が安全な口――`input.files?.item(0)` と同じ実測済み形）
 */

/** `paste` イベントを、**`clipboardData` を見る**口。 */
external interface PasteEventLike : JsAny {
    /** ペーストで渡ってくる実体入れ。非ペースト由来なら `null`。 */
    val clipboardData: PasteDataLike?
}

/** `DataTransfer` を、**ペーストで必要な 2 個だけ見る**口。 */
external interface PasteDataLike : JsAny {
    /** 添付ファイル（画像のコピーはここに 1 個入る）。無ければ `null`。 */
    val files: PasteFileListLike?

    /**
     * 指定型の文字列内容。
     *
     * @param type MIME 型（`"text/plain"` 等）
     * @return 内容。持たない型は空文字（仕様上 `null` は無いが、橋なので `null` も許す）
     */
    fun getData(type: String): String?
}

/** `FileList`（JS 配列ではない。**長さ + `item(i)`**で引く）。 */
external interface PasteFileListLike : JsAny {
    /** 入っている個数。 */
    val length: Int

    /**
     * index 番目（`File` の実体）。
     *
     * @param index 引きたい位置
     * @return 実体。範囲外は `null`
     */
    fun item(index: Int): JsAny?
}

/**
 * `paste` イベントから**添付ファイル**（画像のコピー）を取り出す。
 *
 * 画像が無ければ空（＝呼び出し側はテキストか「何も無い」へ進む）。**読み取りは同期**で、
 * イベントの最中に呼ぶこと（`DataTransfer` はイベントが終わると空になる・仕様）
 *
 * @param event `paste` イベント（`addEventListener("paste")` で受け取ったもの）
 * @return 添付ファイルの列。取れなければ空
 */
fun pasteFiles(event: Event): List<File> {
    val data = runCatching { event.unsafeCast<PasteEventLike>().clipboardData }.getOrNull() ?: return emptyList()
    val files = runCatching { data.files }.getOrNull() ?: return emptyList()
    val count = runCatching { files.length }.getOrDefault(0)
    return (0 until count).mapNotNull { index ->
        runCatching { files.item(index)?.unsafeCast<File>() }.getOrNull()
    }
}

/**
 * `paste` イベントから**テキスト**を取り出す。
 *
 * @param event `paste` イベント
 * @return `text/plain` の内容。空・取れなければ `null`（呼び出し側は「何も無い」扱い）
 */
fun pasteText(event: Event): String? {
    val data = runCatching { event.unsafeCast<PasteEventLike>().clipboardData }.getOrNull() ?: return null
    return runCatching { data.getData("text/plain") }.getOrNull()?.takeIf { text -> text.isNotEmpty() }
}
