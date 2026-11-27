# nablarch-testing-converter

## このリポジトリの目的

Nablarch Testing Framework（NTF）のテストデータを、Excel 形式と YAML 形式の間で相互に変換するツールです。Maven プラグインとして実行します。

利用方法（導入、実行方法、パラメータ、変換の仕様）は、Nablarch の解説書のテスティングフレームワークの章（「テストデータ変換ツール」）を参照してください。

## 変更時の注意事項

`XlsParserAccessor`・`DataFileAccessor` は、NTF 本体（[nablarch-testing](https://github.com/nablarch/nablarch-testing)）と同じパッケージに置き、本体のパッケージプライベート・protected のメンバーを使っています。本体の変更でこのリポジトリが壊れていないかは、CI でこのリポジトリのテストを流して検知します。

## 実行方法

リポジトリのルートディレクトリ（`pom.xml` のあるディレクトリ）で、次のコマンドを実行します。

| 目的 | コマンド |
|---|---|
| テスト | `mvn test` |
| BUILD | `mvn clean package` |

## パッケージの構成

| パッケージ | 内容 |
|---|---|
| `nablarch.test.tool.converter` | Maven プラグイン（`ConverterMojo`）、プラグインが呼ぶ変換の入口（`TestDataConverter`）、形式ごとの処理の切り替え |
| `nablarch.test.tool.converter.model` | 中間モデル。Excel 形式と YAML 形式に共通の、テストデータの意味だけを持つ |
| `nablarch.test.tool.converter.xls` | Excel 形式の読み書き |
| `nablarch.test.tool.converter.yaml` | YAML 形式の読み書き |
| `nablarch.test.tool.converter.reader` | Excel 形式・YAML 形式の読み込みで共通に使う部品 |
| `nablarch.test.core.reader`・`nablarch.test.core.file` | NTF のパーサとその解析結果を使うクラス（`XlsParserAccessor`・`DataFileAccessor`）。NTF と同じパッケージに置く理由は「変更時の注意事項」を参照 |
