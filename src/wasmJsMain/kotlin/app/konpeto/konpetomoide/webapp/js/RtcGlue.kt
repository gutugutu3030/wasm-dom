package app.konpeto.konpetomoide.webapp.js

import kotlinx.browser.window
import kotlin.js.JsAny
import kotlin.js.JsArray

/*
 * `RTCPeerConnection`（画面共有 P2P の土台）。
 *
 * kotlinx-browser 0.5.0 は未宣言（klib 実測 2026-12-29・issue #30 既知）。`new` も呼べないので
 * **`Reflect.construct` で作る**（`JsValueGlue.jsConstruct`）。
 *
 * **設計指針: SDP・candidate・constraints は全部 String 越境**。wasm 側に JS の皿を保持しない
 * （`offer.sdp` を `String` で渡し、向こうから来た文字列を `JSON.parse` で皿にして返す）。
 * 皿の往復がそのまま Wire 上の JSON なので、橋のテストが呼び出し側の JVM テストで書ける（B-2 の系譜）
 *
 * 待ち: `setLocalDescription` / `setRemoteDescription` / `addIceCandidate` / `setParameters` は
 * `Promise<void>`。**解決値が `undefined` なので失敗と区別できない待ち方はできない**（B-5）→
 * `awaitOrThrow` で待ち、reject だけ false に倒す（`awaitVoid`）
 */

/** `RTCPeerConnection` のハンドル（用がある分だけ宣言）。 */
external interface RtcHandle : JsAny {
    /** 接続状態（`"new"` / `"connecting"` / `"connected"` / `"disconnected"` / `"failed"` / `"closed"`）。 */
    val connectionState: String?

    /** ローカル側セッション記述（設定前なら `undefined` → `null`）。読み直しは [SdpHolder]。 */
    val localDescription: JsAny?

    /** 接続を閉じる（全 transceiver・gatherer も止まる）。 */
    fun close()

    /**
     * リスナを貼る。
     *
     * @param type イベント名（`"icecandidate"` / `"track"` / `"connectionstatechange"`）
     * @param listener 受ける口（イベントは各読み直し宣言で割る）
     */
    fun addEventListener(
        type: String,
        listener: (JsAny?) -> Unit,
    )

    /**
     * track を 1 本載せて送る側にする。
     *
     * @param track `MediaStreamTrack` 実体
     * @param stream 帰属ストリーム（相手側の `onTrack` にまとめて届く）
     * @return `RTCRtpSender`（ここでは使わない）
     */
    fun addTrack(
        track: JsAny?,
        stream: JsAny?,
    ): JsAny?

    /**
     * 受け取り専用の transceiver を置く（**相手側の映像受け口**）。
     *
     * @param kind `"video"` 等
     * @param init 皿（`{"direction":"recvonly"}` を `JSON.parse` したもの）
     * @return `RTCRtpTransceiver`（ここでは使わない）
     */
    fun addTransceiver(
        kind: String,
        init: JsAny?,
    ): JsAny?

    /**
     * offer を作る。
     *
     * @param options 皿（`{}` か `{"iceRestart":true}`）
     * @return `Promise<RTCSessionDescriptionInit>`
     */
    fun createOffer(options: JsAny?): JsPromise?

    /**
     * answer を作る（**作った時点で localDescription が入る**が、確定ため `setLocalDescription` を通す）。
     *
     * @return `Promise<RTCSessionDescriptionInit>`
     */
    fun createAnswer(): JsPromise?

    /**
     * ローカル側記述を確定する。
     *
     * @param description 皿（`createOffer` / `createAnswer` の解決値そのもの）
     * @return `Promise<void>`
     */
    fun setLocalDescription(description: JsAny?): JsPromise?

    /**
     * 相手側記述を受け入れる。
     *
     * @param description 皿（`{"type":…,"sdp":…}` を `JSON.parse` したもの）
     * @return `Promise<void>`。**型違い・古さ（StaleOfferError）は reject**
     */
    fun setRemoteDescription(description: JsAny?): JsPromise?

    /**
     * 相手側の candidate を 1 本足す。
     *
     * @param candidate 皿（`RTCIceCandidateInit` を `JSON.parse` したもの）
     * @return `Promise<void>`
     */
    fun addIceCandidate(candidate: JsAny?): JsPromise?

    /**
     * 送信中の sender 一覧（bitrate 上限の書き換え用）。
     *
     * @return `RTCRtpSender` の JS 配列
     */
    fun getSenders(): JsArray<JsAny?>
}

/** `window.RTCPeerConnection`（クラス実体。`new` は [jsConstruct] 経由）。 */
external interface RtcGlobal : JsAny {
    /** **JS 側のグローバル名そのまま**なので小文字化できない（`JsGlue.kt` の `PointerEvent` と同じ注）。 */
    @Suppress("ktlint:standard:property-naming")
    val RTCPeerConnection: JsAny?
}

/** セッション記述から `sdp` だけ引く読み直し。 */
external interface SdpHolder : JsAny {
    /** SDP 文字列（`v=…` の塊）。 */
    val sdp: String?
}

/** `{type, sdp}` の皿（`JSON.parse("{}")` に代入して作る・B-6。sdp を JSON に埋め込まない）。 */
external interface DescriptionPlate : JsAny {
    /** `"offer"` / `"answer"` / `"pranswer"`。 */
    var type: String?

    /** SDP 文字列。 */
    var sdp: String?
}

/** `icecandidate` イベント（`candidate` だけ）。 */
external interface IceCandidateEvent : JsAny {
    /** 取れた candidate。** Gather 完了の合図はこの段が `null`**（String 越境の callback では表せない）。 */
    val candidate: JsAny?
}

/** `RTCIceCandidate` を、**JSON にできる**口（`toJSON()` が Wire 上の形をそのままくれる）。 */
external interface CandidateJson : JsAny {
    /**
     * Wire 上の皿を返す（`{candidate, sdpMid, sdpMLineIndex}`）。
     *
     * @return 皿（[jsJsonStringify] で 1 本の JSON 文字列にする）
     */
    fun toJSON(): JsAny?
}

/** `track` イベント（相手側の track が着いた）。 */
external interface TrackEventLike : JsAny {
    /** 帰属ストリーム（通常 1 本。`MediaStream` 実体）。 */
    val streams: JsArray<JsAny?>?
}

/** `RTCRtpSender`（bitrate 上限の書き換えで使う分だけ）。 */
external interface RtcSenderLike : JsAny {
    /** 送っている track（`kind` を見る）。 */
    val track: JsAny?

    /**
     * 送信パラメータを引く（**同期**。毎回新しい皿が出てくる）。
     *
     * @return `RTCRtpSendParameters` 皿
     */
    fun getParameters(): JsAny?

    /**
     * 書き換えたパラメータを返す。
     *
     * @param parameters [getParameters] で取って書き換えた皿
     * @return `Promise<void>`
     */
    fun setParameters(parameters: JsAny?): JsPromise?
}

/** track を `kind` だけで見る読み直し（`"video"` / `"audio"`）。 */
external interface TrackKind : JsAny {
    /** 種別。 */
    val kind: String?
}

/** `RTCRtpSendParameters` を、`encodings` だけ見る読み直し。 */
external interface SendParametersLike : JsAny {
    /** encoding の並び（通常 1 本）。 */
    val encodings: JsArray<JsAny?>?
}

/** encodings 1 本の皿（`maxBitrate` だけ）。 */
external interface EncodingPlate : JsAny {
    /** 上限 bps。ブラウザの既定に戻したいときは `null`（未設定）側へ寄せる。 */
    var maxBitrate: Double?
}

/**
 * `Promise<void)` を待って**成功したかだけ**返す（B-5: `undefined` 解決は値にならないので
 * `awaitJs` では失敗と区別できない → `awaitOrThrow` で待つ）。
 *
 * @param promise 待つ Promise（`null` は「口が無い」＝失敗）
 * @return 成功したか
 */
private suspend fun awaitVoid(promise: JsPromise?): Boolean =
    promise != null && runCatching { promise.awaitOrThrow() }.isSuccess

/**
 * peer connection を作る。
 *
 * @param configJson 設定の生 JSON 文字列（`'{"iceServers":[]}'` 形。**中身の解釈はブラウザ**）
 * @return ハンドル。**非対応ブラウザ・JSON 不正・構築失敗は `null`**
 */
fun createPeer(configJson: String): RtcHandle? {
    val ctor = runCatching { window.unsafeCast<RtcGlobal>().RTCPeerConnection }.getOrNull()
    val config = jsJsonParse(configJson) ?: return null
    val args = newJsArray() ?: return null
    args.pushJs(config)
    return jsConstruct(ctor, args)?.let { value -> runCatching { value.unsafeCast<RtcHandle>() }.getOrNull() }
}

/**
 * ストリームの全 track を送る側に乗せる（**画面共有の送信側**）。
 *
 * @receiver [createPeer] のハンドル
 * @param stream 送るストリーム（[getDisplayMedia] の実体）
 */
fun RtcHandle.addLocalStream(stream: MediaStreamHandle) {
    val tracks = runCatching { stream.getTracks() }.getOrNull() ?: return
    for (index in 0 until tracks.length) {
        val track = tracks[index] ?: continue
        runCatching { addTrack(track, stream) }
    }
}

/**
 * **受け取り専用の映像口**を置く（`direction: "recvonly"`・相手側の共有が [onTrack] で届く）。
 *
 * @receiver [createPeer] のハンドル
 */
fun RtcHandle.addRecvOnlyVideo() {
    val init = jsJsonParse("""{"direction":"recvonly"}""") ?: return
    runCatching { addTransceiver("video", init) }
}

/**
 * ICE candidate が取れるたびに**JSON 文字列で**受け取る（相手へそのまま転送する）。
 *
 * `candidate.toJSON()` の形（`{candidate, sdpMid, sdpMLineIndex}`）をそのまま渡す。
 * **Gather 完了の合図（candidate が `null` の段）は呼ばない** ―― 呼ぶ側は offer / answer
 * 解決と接続状態の方で揃える前提
 *
 * @receiver [createPeer] のハンドル
 * @param cb candidate の JSON 文字列を受け取る処理
 */
fun RtcHandle.onIceCandidate(cb: (candidateJson: String) -> Unit) {
    runCatching {
        addEventListener("icecandidate") { event ->
            runCatching {
                val candidate = event?.unsafeCast<IceCandidateEvent>()?.candidate ?: return@runCatching
                val json = jsJsonStringify(candidate.unsafeCast<CandidateJson>().toJSON()) ?: return@runCatching
                cb(json)
            }
        }
    }
}

/**
 * 接続状態が変わるたびに**文字列で**受け取る（`"connected"` / `"failed"` 等の監視に使う）。
 *
 * @receiver [createPeer] のハンドル
 * @param cb 状態文字列を受け取る処理（読めなければ空文字）
 */
fun RtcHandle.onConnectionStateChange(cb: (state: String) -> Unit) {
    runCatching {
        addEventListener("connectionstatechange") {
            runCatching { cb(connectionState ?: "") }
        }
    }
}

/**
 * 相手側のトラックが届いたときに**ストリームごと**受け取る（`<video>` に繋ぐ）。
 *
 * @receiver [createPeer] のハンドル
 * @param cb 届いたストリームを受け取る処理。**ストリームが添付されていなかったときは呼ばない**
 */
fun RtcHandle.onTrack(cb: (stream: MediaStreamHandle) -> Unit) {
    runCatching {
        addEventListener("track") { event ->
            runCatching {
                val stream = event?.unsafeCast<TrackEventLike>()?.streams
                    ?.let { tracks -> if (tracks.length > 0) tracks[0] else null }
                    ?: return@runCatching
                cb(stream.unsafeCast<MediaStreamHandle>())
            }
        }
    }
}

/**
 * offer を作って**ローカルに確定し、SDP を文字列で返す**（`setLocalDescription` 済み）。
 *
 * @receiver [createPeer] のハンドル
 * @param iceRestart 接続が切れたあと ICE をやり直すか（`restartIce` の代わりに候補を取り直す）
 * @return SDP 文字列。**作成・確定のいずれかの失敗は `null`**（ハンドルの状態は変わらない側）
 */
suspend fun createOffer(
    handle: RtcHandle,
    iceRestart: Boolean,
): String? {
    val options = jsJsonParse(if (iceRestart) """{"iceRestart":true}""" else "{}") ?: return null
    val offer = runCatching { handle.createOffer(options) }.getOrNull()
        ?.let { promise -> runCatching { promise.awaitOrThrow() }.getOrNull() }
        ?: return null
    if (!awaitVoid(runCatching { handle.setLocalDescription(offer) }.getOrNull())) return null
    return runCatching { handle.localDescription?.unsafeCast<SdpHolder>()?.sdp }.getOrNull()
}

/**
 * answer を作って**ローカルに確定し、SDP を文字列で返す**（offer を受けた側）。
 *
 * @receiver [createPeer] のハンドル
 * @return SDP 文字列。**作成・確定のいずれかの失敗は `null`**
 */
suspend fun createAnswer(handle: RtcHandle): String? {
    val answer = runCatching { handle.createAnswer() }.getOrNull()
        ?.let { promise -> runCatching { promise.awaitOrThrow() }.getOrNull() }
        ?: return null
    if (!awaitVoid(runCatching { handle.setLocalDescription(answer) }.getOrNull())) return null
    return runCatching { handle.localDescription?.unsafeCast<SdpHolder>()?.sdp }.getOrNull()
}

/**
 * 相手側の SDP を受け入れる（`type` は `"offer"` / `"answer"`）。
 *
 * 皿は `JSON.parse("{}")` に**代入で**作る（sdp を JSON 文字列に埋め込まない ＝ 引用符・改行の事故回避）。
 * 古い offer の再適用（`kMStable` の StaleOfferError）は reject → `false`
 *
 * @receiver [createPeer] のハンドル
 * @param type `"offer"` / `"answer"`
 * @param sdp SDP 文字列
 * @return 受け入れられたか
 */
suspend fun setRemote(
    handle: RtcHandle,
    type: String,
    sdp: String,
): Boolean {
    val description = jsJsonParse("{}")?.let { value -> runCatching { value.unsafeCast<DescriptionPlate>() }.getOrNull() }
        ?: return false
    description.type = type
    description.sdp = sdp
    return awaitVoid(runCatching { handle.setRemoteDescription(description) }.getOrNull())
}

/**
 * 相手側の candidate を 1 本足す（[onIceCandidate] で受け取った JSON 文字列をそのまま渡す）。
 *
 * @receiver [createPeer] のハンドル
 * @param candidateJson candidate の JSON 文字列（`{candidate, sdpMid, sdpMLineIndex}` 形）
 * @return 足せたか。**JSON 不正・reject（型違い・順序）は `false`**（順序問題は呼ぶ側の設計）
 */
suspend fun addIceCandidate(
    handle: RtcHandle,
    candidateJson: String,
): Boolean {
    val candidate = jsJsonParse(candidateJson) ?: return false
    return awaitVoid(runCatching { handle.addIceCandidate(candidate) }.getOrNull())
}

/**
 * 映像 sender の帯域上限を書く（**接続完了後に呼ぶ**・getParameters → 書き換え → setParameters）。
 *
 * encodings 1 本目の `maxBitrate` だけを書く（画面共有 1 本の想定）。**失敗しても落とさず `false`**
 * （上限が書けなくても通信は続くので、呼ぶ側は計器に写すだけで止めない）
 *
 * @receiver [createPeer] のハンドル
 * @param bps 上限（bit/s）
 * @return 書けたか。**video sender・encodings が無いときは `false`**
 */
suspend fun capMaxBitrate(
    handle: RtcHandle,
    bps: Double,
): Boolean {
    val senders = runCatching { handle.getSenders() }.getOrNull() ?: return false
    for (index in 0 until senders.length) {
        val sender = runCatching { senders[index]?.unsafeCast<RtcSenderLike>() }.getOrNull() ?: continue
        val kind = runCatching { sender.track?.unsafeCast<TrackKind>()?.kind }.getOrNull()
        if (kind != "video") continue
        val parameters = runCatching { sender.getParameters() }.getOrNull() ?: continue
        val encoding = runCatching { parameters.unsafeCast<SendParametersLike>().encodings }
            .getOrNull()?.let { encodings -> if (encodings.length > 0) encodings[0] else null }
            ?: continue
        val written = runCatching { encoding?.unsafeCast<EncodingPlate>()?.maxBitrate = bps }.isSuccess
        if (!written) continue
        return awaitVoid(runCatching { sender.setParameters(parameters) }.getOrNull())
    }
    return false
}
