# Kusabi

LINE（Android）に自分でパッチを当てるためのアプリです。広告を消す、使わないタブを隠す、利用記録の送信を減らすなどのパッチを、チェックボックスで選べます。対応バージョンは LINE 26.20.0 です。他のバージョンでは、警告を読んで同意した場合にパッチを試せます。

端末に入っている LINE、またはダウンロードした未改造の LINE のファイル（APK、APKS、APKM、XAPK）からパッチ済みのコピーを作り、署名してインストールします。署名が変わるため、先に元の LINE を削除する必要があり、端末内のトークは消えます。

パッチ済みの LINE をトークを残したまま更新するには、Kusabi が最初に作る鍵が必要です。Android のバックアップがオンで、端末が画面ロックなどで暗号化に対応していれば、鍵は自動で保存され、Kusabi を入れ直したときに戻ります。すぐに保存されるとは限らないので、Kusabi を消す前には「設定」の「鍵をファイルに保存」も使ってください。

LINEヤフー株式会社とは関係のない非公式プロジェクトです。LINEのAPKは配布しません。
改造したLINEの利用は利用規約に反し、アカウントが停止されるおそれがあります。

## 構成

| モジュール | 役割 |
|---|---|
| `app` | Kusabi本体（Kotlin / Jetpack Compose） |
| `patches` | LINE用パッチ（[morphe-patcher](https://github.com/MorpheApp/morphe-patcher) 形式） |

`app` は機能ごとにパッケージを分け（`feature/<機能名>`）、その中を3層にします。

| 層 | 置くもの | 依存してよい先 |
|---|---|---|
| `presentation` | Compose画面、ViewModel、`UiState`、`Intent` | `domain` |
| `domain` | モデル、Repositoryのインターフェース、UseCase。Androidに依存しない | なし |
| `data` | Repositoryの実装 | `domain` |

画面は `Intent` をViewModelに送り、ViewModelは1つの `UiState` を `StateFlow` で返します。
UseCaseは、ViewModelに置くには複雑な処理や、複数の画面で使う処理ができたときに追加します。

`patches` も同じく機能ごとに分けます（例: `app.kusabi.patches.line.ads`）。

## ビルド

JDK 17以上とAndroid SDK 37が必要です。

```
./gradlew build :patches:buildAndroid
```

パッチを本物のLINE（Play ストア版から取り出した `base.apk`）に当てて確かめるには:

```
./gradlew :patches:test -PlineApk=<base.apkのパス>
```

## ライセンス

[GPLv3](LICENSE)。`patches` のビルド設定は
[morphe-patches-template](https://github.com/MorpheApp/morphe-patches-template) を元にしています（[NOTICE](NOTICE)）。
