# wasm-dom

> **🛑 退役宣言（2026-12-29）** — 後継は **[Konpetolin](https://github.com/konpeto-people/Konpetolin)**
> （package `app.konpetolin.*`・kotlin 2.4.21）。読む側は全員離脱済み:
> Konpainter / Konpetomoide は P6 で移行、konpetools（プレゼン）は P8-③ で移行し
> **実機確認 OK（2026-12-29）**。最終ブランチ `feature/present-bridge-apis` の橋 9 文件は
> konpetolin-dom へ**バイト一致で吸収済み**（突合記録: konpetolin `doc/kb-present-bridge-parity.md`）。
> **新しい依存はここに張らないこと**（mavenLocal / GitHub Packages からの配給も打ち止め）。
> 本 repo はこの宣言をもって archive（読み取り専用）となる。以下は歴史ドキュメントとして残す。

Kotlin/Wasm で**実 DOM とブラウザ API を触るための土台**。デジタルアルバムアプリ
[Konpetomoide](https://github.com/gutugutu3030/Konpetomoide) の `:wasm-dom` モジュールを、2026-11-26 に
単体リポジトリへ出し、**アプリには Maven Local 配給のライブラリ**として引いてもらう。

アプリ本体（画面・ドメイン・保存）は一切知りません。入っているのは**シグナル / 画面イベントから
`suspend` を始める口 / 実 DOM の操作 / ブラウザ API の橋**の 4 つだけ。依存は `kotlinx-browser` と
stdlib のみで、`kotlinx-coroutines` も `kotlinx-serialization` も入れていません。

## 何が入っているか

| パッケージ（`app.konpeto.konpetomoide.webapp.`） | 中身 | 例 |
|---|---|---|
| `reactive`（`commonMain`） | シグナルと effect。**純 Kotlin**なので `jvmTest` が緑に出る | `signalOf` / `derivedOf` / `effectOf` / `untracked` |
| `async`（`wasmJsMain`） | 画面イベントから `suspend` を始める `launch`（`startCoroutine` 1 本） | `launch { … }` |
| `dom`（`wasmJsMain`） | 要素生成・スタイル・ピンチ・キーボード inset など実 DOM の操作 | `elementById` / `appendDiv` / `addClass` |
| `js`（`wasmJsMain`） | ブラウザ API の橋（`kotlinx-browser` が宣言していないものを自分で宣言する） | IndexedDB・クリップボード・共有・ダウンロード・canvas・fetch・visual viewport |
| [`docs/kb-wasm-bridge.md`](docs/kb-wasm-bridge.md) | **橋の教訓**（`B-n` 番号・append-only）。ここで踏んだ穴はここに書く | `String` は `JsAny` のサブタイプでない / `Promise<void>` の `undefined` |

package 名に `konpetomoide` が残っているのは、アプリから切り出すときに **import を動かさない**と
決めた名残だ（差し替えの差分を 1 行に絞るため）。

## 入っていないもの

- **画面・ルーター・アプリ固有の型** … 読む側にある
- **アプリ本体の話（ドメイン / IndexedDB のスキーマ / `.konpe`）** … **1 回も呼ばない**のが約束
- **`kotlinx-serialization`** … JSON をまたぎたいときは**生 JSON `String` を返す**
  （`clipboardTypesJson` がその形）。encode / decode は呼ぶ側
- **wasm の実行ファイル** … `binaries.executable()` を呼ぶのはアプリ 1 個だけ。ここはライブラリ

## 使い方

```kotlin
// wasmJs 側
val out = elementById("app").appendPre()
val count = signalOf(0)

// 作った瞬間に 1 回走り、中で読んだシグナルが変わるたびに走り直す。後始末の口を返す
val dispose = effectOf {
    out.textContent = "count = ${count.value}"
}

count.value = count.value + 1   // effect が走り直す
dispose()                       // 画面を離れるとき（DOM リスナの積み上がりを防ぐ）
```

`launch { … }` はクリックなどの画面イベントから `suspend` を始める口（dispatcher も job も
無い版）。ブラウザの口を 1 手ずつ測りたいときは、`js/` の橋の関数を直接呼ぶ
（`blobFromBytes` / `readAsDataUrl` など ―― **呼び出し側の実測画面がこれを 1 手ずつ呼ぶ**）。

## 読み方（ビルド）

**Maven Local に配って、座標で引く。**

```bash
./gradlew publishToMavenLocal    # → ~/.m2/repository/app/konpeto/konpetomoide/wasm-dom/0.1.0/
```

読む側（アプリ本体）は 2 箇所を書く:

```kotlin
// settings.gradle.kts
dependencyResolutionManagement {
    repositories {
        mavenLocal() // ← 追加
        google()
        mavenCentral()
    }
}

// webapp/build.gradle.kts
wasmJsMain.dependencies {
    implementation("app.konpeto.konpetomoide:wasm-dom:0.1.0")
    // 実際のアプリでは版本カタログ経由: implementation(libs.wasm.dom)
}
```

`publishToMavenLocal` が出すのは 3 個（KMP が target ごとに自動で作る）: `wasm-dom`（ルート・
`available-at` で下に飛ぶ）/ `wasm-dom-jvm`（jar）/ **`wasm-dom-wasm-js`（klib）**。POM だけでなく
Gradle Module Metadata（`.module`）も出る ―― **klib はそちらでしか解決できない**。

**アプリ側は 2026-11-26 に切り替え済み**（`include(":wasm-dom")` は削除、
`implementation(libs.wasm.dom)` で座標解決）。土台を直したら:

```bash
./gradlew publishToMavenLocal     # 読み手は ~/.m2 を見直すだけ（同じ版本ならロック不変）
```

**版本を上げた日は両方**を触る（こちらの `gradle.properties` の `version` ＝ アプリ側の
版本カタログとロック。アプリ側で `./gradlew build --write-locks`）。初めての publish は
`./gradlew publishToMavenLocal --write-locks` が要る（POM 書き換えが解決しに行く classpath が
ロックに無い・`agents.md`「配給」）。

### 機械をまたぐとき（GitHub Packages）

`~/.m2` は同じマシンにしか無い。**機械をまたぐ**（ノート / デスクトップ / 未来の自分）のが
GitHub Packages で、**Release を Publish した合図に CI が `GITHUB_TOKEN` で配る**
（公開に personal access token は要らない）。

```kotlin
// 読む側の settings.gradle.kts
dependencyResolutionManagement {
    repositories {
        mavenLocal()
        google()
        mavenCentral()
        maven {
            url = uri("https://maven.pkg.github.com/gutugutu3030/wasm-dom")
            credentials {
                username = providers.gradleProperty("gpr.user")
                    .orElse(providers.environmentVariable("GITHUB_ACTOR")).orNull
                password = providers.gradleProperty("gpr.key")
                    .orElse(providers.environmentVariable("GPR_TOKEN")).orNull
            }
        }
    }
}
```

**GitHub Packages は公開パッケージでも匿名で引けない**ので、読む側にも
`read:packages` だけの **classic PAT**（fine-grained は非対応）が要る。この配給は
「自分の機械を結ぶ」もの。**他人に 1 手で引かせる配給ではない** ――
条件・トークン運用・落とし穴は
**[`docs/github-packages.md`](docs/github-packages.md)** に書いてある。

## 手元で動かす

```bash
./gradlew build            # 整形検査 + `jvmTest`（+ jvm / wasmJs の klib）
./gradlew spotlessApply    # 整形
./gradlew build --write-locks   # 依存を上げたらロック更新
./gradlew audit            # OSV-Scanner による依存の脆弱性スキャン
./gradlew publishToMavenLocal   # Maven Local に配る（座標は上の「読み方」）
# GitHub Packages への配給は CI がやる（手元でやるなら docs/github-packages.md）
```

必要なものは **JDK だけ**（`./gradlew` が Gradle 9.8.1 を落とす）。**toolchain は固定していない**
ので、Gradle を起動した JDK でそのまま走る（生成するバイトコードは JVM 17 目標。
GitHub ランナー既定の Java 17 でも手元の Java 27 でも同じ緑）。

**CI がある**（`.github/workflows/ci.yml` = `build` + `audit` + `publishToMavenLocal`、
`.github/workflows/publish.yml` = Release の Publish を合図に GitHub Packages へ配る）。
アプリ側リポジトリには CI が無いので、**機械が走る依存監査はここが唯一**だ（アプリ側の
`./gradlew audit` はアプリのロックだけを洗う分工 ―― ここは `--recursive` で自分のロックを洗う）。

## 橋の緑は目視で見る

wasm のテストは Karma + Chrome が要り、開発環境にヘッドレス Chrome が無いので `wasmJs` のテストは
明示的に止めてある。`js/` の橋は**呼び出し側の実測画面**で 1 行ずつ測る
（`reactive/` だけ `jvmTest` が緑）。

## 触る前に知っておくこと

- **`./gradlew clean build` を 1 回で叩かない。** `clean` が spotless の jar を消して交互に
  `NoClassDefFoundError` になる。`clean` は単独で叩く
- 整形の実効ルールは `build.gradle.kts` の `editorConfigOverride`（spotless は `.editorconfig` を
  自動で読まない）。**`.editorconfig` と 2 箇所に同じ値を書いておく**
- **`gradle.lockfile` はこのリポジトリだけのもの。** 読み手は publish 済みの成果物を引くので
  向こうのロックには載らない。STRICT なので「ロックが無い」も素通ししない
- **アプリ本体（ドメイン / 保存 / `.konpe`）を import しない。** 1 個型を持ってきた瞬間に、
  このリポジトリは単体で読めなくなる
- `internal` は Kotlin モジュール単位。呼び出し側の実測画面が見る橋（`FileGlue` の 3 関数）は
  `public` に開いてある。**開けるのは橋の関数だけ**
- `.gitignore` の `build` を消さない。osv-scanner は `.gitignore` に従うので、`build/` が見えると
  Kotlin/JS が置く `build/js/yarn.lock` まで洗って無関係な赤が出る
- **教訓は `docs/kb-wasm-bridge.md` に書く**（番号 `B-n`・append-only）。**アプリ側の節番号（`§…`）も
  判断番号（`D-*`）も引かない** ―― 読み手の使い方・画面・保存で決まったことは読み手側に書く
- **公開に personal access token を使わない。** GitHub Packages への配給は CI の `GITHUB_TOKEN`、
  読む側は **`read:packages` 単独の短期 classic PAT**。この 3 条件（リポジトリ public /
  `read:packages` 単独 / 公開は CI）が崩れると配給の危険度が段違いになる
  （`docs/github-packages.md`）

## リリース

PR のブランチ名から semver ラベルを自動付与 → main マージで採番 + ドラフト Release 更新 →
**Publish は人**（ここで初めてタグが切れる）。採番は `gradle.properties` の `version` に書き、
**それが配給の版本そのもの**（`app.konpeto.konpetomoide:wasm-dom:<version>`）。GitHub Release
自体には成果物を載せず、「どのコミットがどの版か」を書くタグと changelog だけを作る。
Publish を合図に `publish.yml` が GitHub Packages へ配り、同じマシンで読む分は
`./gradlew publishToMavenLocal` で `~/.m2` に出す。

## 関連

- **[`agents.md`](agents.md)** — 制約と規約の本体（崩してはいけない境界・フォーマット・ロック・
  CI・リリースの手順）
- **[`docs/kb-wasm-bridge.md`](docs/kb-wasm-bridge.md)** — 橋（`js/` / `dom/` / `reactive/`）を触るときの
  落とし穴。実測したらここに足す
- **[`docs/github-packages.md`](docs/github-packages.md)** — GitHub Packages 配給の運用。トークンの
  条件と期限、期限切れの朝の手順、401 と repository-scoped の落とし穴
- **[Konpetomoide](https://github.com/gutugutu3030/Konpetomoide)** — この土台をライブラリとして引いて
  いるアプリ本体。**アプリ側の教訓と判断記録はそこの `doc/`**（このリポジトリはアプリ側の文書番号を引かない＝疎結合）
