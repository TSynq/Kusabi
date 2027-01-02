<h1 align="center">
  <img src=".github/kusabi.svg" alt="Kusabi" width="320">
</h1>

<p align="center">
  広告や使わないタブを非表示にできる、Android 版 LINE 用のパッチツールです。
</p>

<p align="center">
  <a href="https://github.com/TSynq/Kusabi/actions/workflows/build.yml"><img src="https://github.com/TSynq/Kusabi/actions/workflows/build.yml/badge.svg" alt="ビルド状況"></a>
  <img src="https://img.shields.io/badge/LINE-26.20.0-06C755" alt="対応する LINE 26.20.0">
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-GPLv3-E4572E" alt="ライセンス GPLv3"></a>
</p>

<p align="center">
  <a href="#できること">できること</a> ·
  <a href="#初めて使うとき">初めて使うとき</a> ·
  <a href="#更新用の鍵">更新用の鍵</a> ·
  <a href="#開発者向け">開発者向け</a>
</p>

## できること

パッチは一つずつ選べます。たとえば、ニュースタブは残したまま、トーク一覧の広告だけを消せます。

| 項目 | パッチの例 |
| --- | --- |
| 広告 | ホーム、トーク一覧、アルバムなどの広告を消す |
| 画面 | 使わないタブや AI ボタンを隠す、ホームのおすすめを消す |
| トーク | 既読を付けずに読む、取り消されたメッセージを残す |
| リンク | 外部ブラウザで開く、URL から追跡用の文字を取り除く |
| プライバシー | 利用記録の送信を減らす |

## 初めて使うとき

> [!WARNING]
> **元の LINE を削除すると、端末内のトークも消えます。** 先に LINE でトークをバックアップしてください。
> パッチ済みのコピーが完成するまで、元の LINE は削除しないでください。
>
> Kusabi は LINEヤフー株式会社とは関係のない非公式プロジェクトです。改造した LINE の利用は利用規約に反し、アカウントが停止されるおそれがあります。

対応バージョンは **LINE 26.20.0** です。他のバージョンでも警告に同意すると試せますが、パッチを当てた後に LINE が起動しないことがあります。

1. **LINE を選ぶ**<br>
   端末に入っている LINE を使うか、未改造の LINE のファイル（APK、APKS、APKM、XAPK）を選びます。Kusabi では LINE の APK を配布していません。
2. **パッチを選ぶ**<br>
   使いたい機能にチェックを入れ、「パッチを当てる」をタップします。Kusabi がコピーを作り、署名します。
3. **コピーの完成を確認して入れ替える**<br>
   署名が変わるため、元の LINE には上書きできません。「パッチ済みのLINE」と表示されたら、トークのバックアップを確認し、「元のLINEを削除」→「インストール」の順に進みます。

> [!NOTE]
> 「Googleアカウントを使えるようにする」を選ぶ場合は、別途 [Morphe MicroG](https://github.com/MorpheApp/morphe-microg) 8.0 以降をインストールし、Google アカウントを追加してください。Kusabi には含まれていません。

## 更新用の鍵

トークを残したままパッチ済みの LINE を更新するには、最初の署名に使った鍵が必要です。

- **Kusabi を削除する前**に、「設定」→「鍵をファイルに保存」で鍵を保存してください。保存したファイルは人に渡さないでください。
- **Kusabi を入れ直した後**に鍵が自動で戻らなかった場合は、新しいコピーを作る前に「設定」→「保存した鍵を読み込む」で復元してください。

Android のバックアップがオンで、画面ロックなどによるエンドツーエンド暗号化が有効な場合は、鍵も自動でバックアップされます。ただし、保存までに時間がかかることがあります。

## 開発者向け

### ビルド

JDK 17 以上と Android SDK 37 が必要です。

```sh
./gradlew build :patches:buildAndroid
```

Play ストア版の LINE から取り出した `base.apk` でパッチの適用をテストする場合は、次のようにファイルを指定します。

```sh
./gradlew :patches:test -PlineApk=/path/to/base.apk
```

### プロジェクト構成

| モジュール | 役割 |
| --- | --- |
| [`app`](app) | Kusabi 本体（Kotlin / Jetpack Compose） |
| [`patches`](patches) | LINE 用パッチ（[morphe-patcher](https://github.com/MorpheApp/morphe-patcher) 形式） |

`app` は機能ごとにパッケージを分け（`feature/<機能名>`）、その中を 3 層に分けます。

| 層 | 置くもの | 依存してよい先 |
| --- | --- | --- |
| `presentation` | Compose 画面、ViewModel、`UiState`、`Intent` | `domain` |
| `domain` | モデル、Repository のインターフェース、UseCase。Android に依存しない | なし |
| `data` | Repository の実装 | `domain` |

画面は `Intent` を ViewModel に送り、ViewModel は 1 つの `UiState` を `StateFlow` で返します。
UseCase は、ViewModel に置くには複雑な処理や、複数の画面で使う処理ができたときに追加します。

`patches` も機能ごとにパッケージを分けます（例 `app.kusabi.patches.line.ads`）。

## ライセンス

Kusabi は [GPLv3](LICENSE) で公開しています。`patches` のビルド設定は [morphe-patches-template](https://github.com/MorpheApp/morphe-patches-template) を元にしています。詳しくは [NOTICE](NOTICE) をご覧ください。
