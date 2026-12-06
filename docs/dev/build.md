---
title: ビルドと公開パイプライン
description: Palleriaのビルド環境、Gradleの手順、署名付きリリース、GitHub Actionsと-F-Droid連携、ベースラインプロファイルを解説します。
---

# ビルドと公開パイプライン

このページは2026年11月16日に `app/build.gradle`、Gradle Wrapper、GitHub Actionsを確認した内容です。設定を変更した場合はコード側の値を優先してください。

## 開発環境

| 項目 | リポジトリの設定 |
| --- | --- |
| Gradle | Wrapperで9.8.2を取得（`distributionSha256Sum` で改ざん検証） |
| Gradle daemon JVM | ツールチェーン21（`gradle/gradle-daemon-jvm.properties` の `toolchainVersion=21`） |
| Javaソース・バイトコード | 17 |
| Android SDK | compileSdk 37、targetSdk 37、minSdk 24 |
| ドキュメント | Node.jsとnpm。docsのCIはNode.js 22を使用 |

JDK 17というコンパイル設定と、Gradle daemonのJDK 21指定は別です。daemon JVMは `gradle/gradle-daemon-jvm.properties` で固定しており、PATH上の `java` には依存しません。

## 準備とビルド

```sh
git clone https://github.com/yunfie-twitter/Palleria.git
cd Palleria
./gradlew :app:assembleDebug
```

Windows PowerShellでは最後のコマンドを `.\gradlew.bat :app:assembleDebug` に置き換えます。Android SDKの場所はAndroid Studioまたは `local.properties` で設定します。

Pixiv API クライアントは Kotlin（OkHttp + kotlinx.serialization）で実装しているため、ネイティブライブラリのビルドは不要です。

### debugビルドを速くする

| 設定 | 既定 | 上書き |
| --- | --- | --- |
| ABI別APK分割 | 有効 | `-Ppalleria.splits=false` で無効 |

AGP 9.5の `splits.abi` はvariant単位で切り替えられないモジュール全体の設定です。そのため分割APKの無効化はローカル専用の `-Ppalleria.splits=false` で行い、CIとリリースは既定（有効）のままにしています。無効にしてもuniversal APKは生成されます。

## 署名付きリリース

`KEYSTORE_PATH`、`KEYSTORE_PASSWORD`、`KEY_ALIAS`、`KEY_PASSWORD` を設定して `./gradlew :app:assembleRelease` を実行します。相対キーストアパスはappモジュール基準です。未設定時はコード上debug署名へフォールバックするので、配布用には必ずrelease署名を用意してください。

出力は `app/build/outputs/apk/release/` 以下です。

```text
Palleria-v<versionName>-release-universal.apk
Palleria-v<versionName>-release-arm64-v8a.apk
Palleria-v<versionName>-release-armeabi-v7a.apk
Palleria-v<versionName>-release-x86_64.apk
```

## GitHub ReleaseとF-Droid

- `release-apk.yml`: mainの `app/build.gradle` 更新、`v*` タグpush、手動実行でビルドします。成功時はDraft Releaseを作成し、ビルド失敗時もタグを保持します。
- `release-apk.yml` の `desktop-windows` / `desktop-linux` ジョブ: 同じ Draft Release へ Windows インストーラー（MSI）と Linux パッケージ（deb / rpm）を添付します（下記「デスクトップ版」参照）。
- `fdroid.yml`: Releaseの公開・削除イベントで起動します。公開時は添付APKを取得・検証し、削除時は対応するAPKを取り除いてインデックスを更新します。MSI / deb / rpm は APK ではないため対象外です。
- `docs.yml`: ドキュメントをビルドして同じ `gh-pages` へ公開します。F-Droid更新と共通のキューで直列化し、互いの成果物を保持します。
- `kotlin-quality.yml`: ktlint・detekt・Android Lint を1ジョブで実行します。Gradleキャッシュはmainで更新し、PRからは読み取り専用で利用します。

`release-apk.yml` と `nightly.yml` は Gradle のバージョンをCI側で固定せず、Wrapperの定義に従います。

## デスクトップ版

Compose Multiplatform のデスクトップ（Windows/macOS/Linux の JVM）ターゲットを含みます。デスクトップの `versionName` / `versionCode` は `androidApp/build.gradle` の値を唯一の出所とし、ビルド時に `desktop-version.properties` として生成してアプリが読みます。CI では `BUILD_VERSION_NAME` / `BUILD_VERSION_CODE` で同じ値を渡すため、APK と各インストーラーのバージョンは常に一致します。

インストーラーのビルドはホスト OS 上で、その OS 向けの形式だけを行います（jpackage の制約）。

```sh
# Windows
./gradlew :composeApp:packageMsi

# Linux（deb / rpm / 起動用ディレクトリ）
./gradlew :composeApp:packageDeb
./gradlew :composeApp:packageRpm
./gradlew :composeApp:createDistributable
```

出力は `composeApp/build/compose/binaries/main/{msi,deb,rpm}/` です。`packageVersion` は数値の major.minor.patch しか使えないため、`-beta.3` などの接尾辞は自動的に落とします。`release-apk.yml` は `windows-latest` で MSI、`ubuntu-latest` で deb/rpm を作り、同じ Draft Release に添付します。Linux パッケージのビルドには `fakeroot` と `rpm` が必要です。

Linux でブラウザを開く処理（Web ログイン等）は AWT `Desktop` を優先し、使えない環境では `xdg-open` / `gio open` にフォールバックします。クリップボードは AWT のシステムクリップボードを使います。最小構成のデスクトップでフォントが不足する場合は `fonts-noto-cjk` などを導入してください。

公開・復旧の詳しい手順は[RELEASING.md](https://github.com/yunfie-twitter/Palleria/blob/main/.github/RELEASING.md)を参照してください。

## ドキュメントの確認

```sh
npm ci
npm run docs:dev
npm run docs:build
npm run docs:preview
```

生成先は `docs/.vitepress/dist`、配信は `https://palleria.yunfie.date/` をルート（base `/`）にしています。ページ画像は `docs/assets` に置き、Markdownから相対パスで参照するとビルド時にURLが解決されます。

## 起動プロファイルと計測

`app/src/main/baselineProfiles/` には `baseline-prof.txt` と `startup-prof.txt` を配置しています。現在のファイルはクラス単位の暫定ルールです。`benchmark` モジュールの `BaselineProfileGenerator` は `includeInStartupProfile = true` を指定し、起動経路から両方のプロファイルを生成します。

AGP 9.5.0 では DEX レイアウト最適化が既定で有効です。release は `minifyEnabled = true` で R8 を使用します。`app/build.gradle` に `startupProfile` や `dexLayoutOptimization` の明示指定がないことだけでは、無効とは判断できません。[Android の公式説明](https://developer.android.com/topic/performance/startupprofiles/dex-layout-optimizations)も参照してください。

Android SDK・NDK と設定済みの管理対象デバイスを利用できる環境で `./gradlew :app:generateBaselineProfile` を実行し、生成したルールを確認・更新します。`StartupBenchmark` はプロファイル適用有無のコールド起動と、適用時のウォーム起動を各10回測定します。ただし同一APKでの ART コンパイル条件の比較だけでは、ビルド時の DEX 配置最適化の効果を単独では測定できません。DEX 最適化の適用は release ビルドの R8 出力でも確認し、短縮時間は実機の測定結果から判断してください。

ABI 別 APK と universal APK は配布形式の違いです。複数 ABI の同梱だけで、すべての共有ライブラリを起動時にロードするわけではありません。

Sentry は `io.sentry.auto-init = false` に加え、SDK が追加する `SentryInitProvider`・`SentryPerformanceProvider`・`SentryNdkPreloadProvider` を Manifest マージで除外しています。これにより、手動初期化前のライフサイクル登録や起動プロファイル設定ファイルの確認を避けます。代わりに Sentry による初期化前の自動起動計測は行いません。ユーザー操作・ネットワークイベントのブレッドクラムも無効です。テレメトリに同意している場合、起動後の処理で SDK を初期化します。トレース率は Manifest と `GlitchTipTelemetry` の両方で `1.0`（100%）に設定されています。これは同意済みのトレースを全件サンプリングする指定であり、起動前から自動計測する指定ではありません。
