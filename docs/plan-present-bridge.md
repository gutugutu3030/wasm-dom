# plan: ブラウザ API 橋の追加（fetch POST / localStorage / SSE / WebRTC / 音声認識）

呼ぶ側（外部のブラウザアプリ）が必要とするブラウザ API の橋を `src/wasmJsMain/…/js/` に足す。
`reactive/` と `dom/` は触らない。新規依存ゼロ・kotlinx-browser 0.5.0 / Kotlin 2.4.21 のまま。

## 目的

- 越境は**生 JSON `String` / 素の String**（`clipboardTypesJson` の形）。皿は `JSON.parse` で作る（B-6）
- kotlinx-browser 0.5.0 wasm-js klib を実測（2026-12-29）: `RTCPeerConnection` / `SpeechRecognition` /
  `Reflect` / `getDisplayMedia` / `contentHint` は**未宣言**。宣言済みでも `new X()` は wasm から
  呼べず（B-7）、listener 登録も Kotlin lambda が通らない形なので、越境する口は自前宣言で揃える

## 手順（各段で `./gradlew build` 緑）

1. **P1**: `FetchGlue.kt` に `fetchRequest`（RequestInit を JSON.parse で組む・text で読む）/
   新 `LocalStorageGlue.kt` / `copyFallback`（`execCommand('copy')`）を足す。
   `isSecureContext()` は `JsGlue.kt` に既存（追加しない）
2. **P2**: 新 `MediaQueryGlue.kt`（`prefersLight` / `onThemeChange`）と新 `SseGlue.kt`
   （`EventSource`。`Reflect.construct` で new。名前付きイベントを `addEventListener(name,…)` で購読）
3. **P3**: 新 `MediaGlue.kt`（`getDisplayMedia` / `getUserMedia` / attach / contentHint / stop）と
   新 `RtcGlue.kt`（`RTCPeerConnection`。SDP・candidate・constraints は全部 String 越境）
4. **P4**: 新 `SpeechGlue.kt`（`SpeechRecognition` / `webkitSpeechRecognition`）
5. 共有helper を `JsValueGlue.kt` に足す: `Reflect.construct` 宣言と文字列引数配列（String は
   `JsAny` のサブタイプでないので `pushJs` に渡せない・B-1）
6. `docs/kb-wasm-bridge.md` に踏んだ穴を B-15 以降で追記 → `version` 0.2.1 → 0.3.0 →
   `publishToMavenLocal` → ブランチ `feature/present-bridge-apis` で PR

## 完了条件

- `./gradlew spotlessApply` → `./gradlew build` 緑（jvmTest 不変・klib コンパイル可）
- 既存 public API（`fetchBlob` を含む）のシグネチャ非破壊
- 各橋に関数単位の日本語 KDoc（意図と失敗時返り値）
- `publishToMavenLocal` が 0.3.0 で通る

## リスク

- `Reflect.construct` が wasm から呼べるかは**未実測**（B-7 の「JS クラスの new が呼べない」への
  答えになる。落ちるなら shim 要否の判断を呼び出し側と行う）
- void 解決の Promise（`setLocalDescription` 等）は失敗と区別できないので `awaitOrThrow` で待つ（B-5）
- WebRTC の確立・SSE の実受信・Speech の発火は**この repo では測れない**（画面を持たない）。
  呼ぶ側の実測待ち
