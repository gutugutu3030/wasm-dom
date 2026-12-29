package app.konpeto.konpetomoide.webapp.js

import kotlinx.browser.document
import kotlinx.browser.window
import kotlin.js.JsAny
import kotlin.js.JsArray

/*
 * `navigator.mediaDevices`（画面共有・カメラ取得）と `MediaStream`。
 *
 * kotlinx-browser 0.5.0 は `getDisplayMedia` / `contentHint` を**未宣言**、`getUserMedia` は
 * 宣言済みだが constraints 皿（`MediaStreamConstraints`）が wasm 側から作れない形なので、
 * **全部自前宣言で揃える**（`ClipboardGlue` が `Clipboard.read` を言い直したのと同じ判断）。
 *
 * constraints は**生 JSON 文字列を `JSON.parse` で通す**（B-6）。`'{"video":true,"audio":false}'` 形
 * の解釈はブラウザの仕事で、この土台は割らない
 */

/** `MediaStream`（用がある分だけ: track の一覧と取り出し）。**ハンドルの実体**。 */
external interface MediaStreamHandle : JsAny {
    /**
     * 全 track（JS 配列。要素は `MediaStreamTrack`）。
     *
     * @return track の並び
     */
    fun getTracks(): JsArray<JsAny?>

    /**
     * 映像 track だけ。
     *
     * @return track の並び
     */
    fun getVideoTracks(): JsArray<JsAny?>
}

/** `MediaStreamTrack`（`stop` と `contentHint` だけ）。 */
external interface MediaTrackLike : JsAny {
    /** 内容の種別（`"motion"` / `"detail"` / `"text"`）。**転送の重さのヒントになる**（Chrome が効かす）。 */
    var contentHint: String

    /** track を止める（ストリーム側から外れてデバイスLEDも消える）。 */
    fun stop()
}

/** `navigator` を、mediaDevices が**有るか無いかを見る**口（非 secure context では `undefined`）。 */
external interface MaybeMediaDevices : JsAny {
    /** `navigator.mediaDevices`。非安全文脈では `undefined` → `null`。 */
    val mediaDevices: JsAny?
}

/** `MediaDevices`（言い直し・kotlinx-browser の皿形は wasm から使えない）。 */
external interface MediaDevicesLike : JsAny {
    /**
     * 画面共有を取りに行く（**ピッカーが出る**）。
     *
     * @param constraints `JSON.parse` 済みの制約皿
     * @return `Promise<MediaStream>`。**拒否・非対応は reject**（`null` に倒す）
     */
    fun getDisplayMedia(constraints: JsAny?): JsPromise?

    /**
     * カメラ・マイクを取りに行く。
     *
     * @param constraints `JSON.parse` 済みの制約皿
     * @return `Promise<MediaStream>`。**拒否・非対応は reject**（`null` に倒す）
     */
    fun getUserMedia(constraints: JsAny?): JsPromise?
}

/** `HTMLVideoElement` を、**ストリームを直接入れられる**口として言い直した宣言。
 * （kotlinx-browser の `srcObject` は Kotlin の `Any?` 越境で `JsAny` をそのまま渡せない形）。 */
external interface VideoSrcAssign : JsAny {
    /** `srcObject`。`MediaStream` 実体をそのまま入れる。 */
    var srcObject: JsAny?
}

/**
 * constraints を生 JSON で受け取って `MediaDevices` を呼ぶ共通経路。
 *
 * @param constraintsJson 制約の生 JSON 文字列（`'{"video":true,"audio":false}'` 形）
 * @param method 呼ぶメソッド（`getDisplayMedia` / `getUserMedia`）
 * @return ストリーム。**非対応・JSON 不正・拒否・失敗は `null`**
 */
private suspend fun mediaStreamCall(
    constraintsJson: String,
    method: MediaDevicesLike.(JsAny) -> JsPromise?,
): MediaStreamHandle? {
    val constraints = jsJsonParse(constraintsJson) ?: return null
    val devices = runCatching { window.navigator.unsafeCast<MaybeMediaDevices>().mediaDevices }.getOrNull()
        ?.let { value -> runCatching { value.unsafeCast<MediaDevicesLike>() }.getOrNull() }
        ?: return null
    val promise = runCatching { devices.method(constraints) }.getOrNull() ?: return null
    // 拒否（NotAllowedError 等）も awaitJs が null に倒す ―― ピッカーを閉じただけも同じ null
    return promise.awaitJs()?.let { value -> runCatching { value.unsafeCast<MediaStreamHandle>() }.getOrNull() }
}

/**
 * 画面共有を取りに行く（**ピッカーが出てユーザーが選ぶ**）。
 *
 * @param constraintsJson 制約の生 JSON 文字列（`'{"video":true,"audio":false}'` 形）
 * @return ストリーム。**拒否・ピッカー閉じ・非対応・JSON 不正は `null`**
 */
suspend fun getDisplayMedia(constraintsJson: String): MediaStreamHandle? =
    mediaStreamCall(constraintsJson) { constraints -> getDisplayMedia(constraints) }

/**
 * カメラ・マイクを取りに行く（`getDisplayMedia` と同形）。
 *
 * @param constraintsJson 制約の生 JSON 文字列（`'{"video":true,"audio":false}'` 形）
 * @return ストリーム。**拒否・非対応・JSON 不正は `null`**
 */
suspend fun getUserMedia(constraintsJson: String): MediaStreamHandle? =
    mediaStreamCall(constraintsJson) { constraints -> getUserMedia(constraints) }

/**
 * video 要素にストリームを繋ぐ（`srcObject` 代入）。
 *
 * @param videoElementId `getElementById` に渡す id
 * @param stream 繋ぐストリーム。**要素が無ければ何もしない**
 */
fun attachStream(
    videoElementId: String,
    stream: MediaStreamHandle,
) {
    val element = runCatching { document.getElementById(videoElementId) }.getOrNull() ?: return
    runCatching { element.unsafeCast<VideoSrcAssign>().srcObject = stream }
}

/**
 * 最初の映像 track に `contentHint` を書く（**画面共有の鮮度と帯域のバランス**）。
 *
 * `"motion"`（動画・滑り優先）/ `"detail"`（静止画・鮮明優先）/ `"text"`（文字読める優先）。
 * Chrome が encodings の既定に効かす。Safari は効きが弱い（実測待ち）
 *
 * @param stream 書くストリーム
 * @param hint 書く値
 */
fun setContentHint(
    stream: MediaStreamHandle,
    hint: String,
) {
    val track = runCatching { stream.getVideoTracks().let { tracks -> if (tracks.length > 0) tracks[0] else null } }
        .getOrNull() ?: return
    runCatching { track?.unsafeCast<MediaTrackLike>()?.contentHint = hint }
}

/**
 * ストリームの全 track を止める（**デバイス access の解除**・LED も消える）。
 *
 * @param stream 止めるストリーム
 */
fun stopStream(stream: MediaStreamHandle) {
    val tracks = runCatching { stream.getTracks() }.getOrNull() ?: return
    for (index in 0 until tracks.length) {
        val track = tracks[index] ?: continue
        runCatching { track.unsafeCast<MediaTrackLike>().stop() }
    }
}
