# nablarch-testing-converter

## このリポジトリの目的

Nablarch Testing Framework（NTF）のテストデータを、Excel 形式と YAML 形式の間で相互に変換するツールです。Maven プラグインとして実行する方法と、Java のコードから呼び出す方法の 2 通りで使用できます。

利用方法（導入・実行方法・パラメータ・Excel 形式の出力の整形・変換の仕様）は、解説書の「テストデータ変換ツール」に記載しています。この README には、本モジュールを開発するための情報だけを記載します。

## 実行方法

リポジトリのルートディレクトリ（`pom.xml` のあるディレクトリ）で、次のコマンドを実行します。

| 目的 | コマンド |
|---|---|
| テスト | `mvn test` |
| BUILD | `mvn clean package` |

## パッケージの構成

| パッケージ | 内容 |
|---|---|
| `nablarch.test.tool.converter` | 変換の入口（`TestDataConverter`）、Maven プラグイン（`ConverterMojo`）、形式ごとの処理の切り替え |
| `nablarch.test.tool.converter.model` | 中間モデル。Excel 形式と YAML 形式に共通の、テストデータの意味だけを持つ |
| `nablarch.test.tool.converter.xls` | Excel 形式の読み書き |
| `nablarch.test.tool.converter.yaml` | YAML 形式の読み書きと、YAML 形式のテストデータの検査（`YamlTestDataValidator`） |
| `nablarch.test.tool.converter.reader` | Excel 形式・YAML 形式の読み込みで共通に使う部品 |
| `nablarch.test.core.reader`・`nablarch.test.core.file` | NTF の非公開メンバーを使うクラス（次節） |

### NTF と同じパッケージに置いているクラス

変換ツールは、テストデータを NTF と同じ読み方で読むために、NTF のパーサを再利用しています。NTF のパーサは、解析結果の取り出し口などがパッケージプライベート・protected のため、次の 2 クラスだけを NTF と同じパッケージに置いています。

| クラス | 使っている NTF の非公開メンバー |
|---|---|
| `nablarch.test.core.reader.XlsParserAccessor` | `DataFileParser#getResult`、`MessageParser#getDelegate`・`getFwHeader`・`onReadLine`・`onTargetTypeFound` など |
| `nablarch.test.core.file.DataFileAccessor` | `DataFile` の `all`・`directives`、`DataFileFragment` の `names`・`types`・`lengths`・`values` |

NTF のこれらのメンバーを変更するときは、変換ツールへの影響を確認してください。ほかのクラスは NTF の公開 API だけを使います。

## NTF 本体のテストデータの写し

`src/test/resources/nablarch/test/tool/converter/ntf-testdata` に、NTF 本体（[nablarch-testing](https://github.com/nablarch/nablarch-testing)）のテストデータの Excel を写しています。`NtfTestDataExcelToYamlTest` は、写した Excel を全件 YAML へ変換します。そして、変換前の Excel を Excel 用のパーサで、変換後の YAML を YAML 用のパーサで読み、両方のパーサの戻り値が同じになることを確かめます。

- 写し元: nablarch-testing の `src/test` 配下の Excel（`.xls`・`.xlsx`）と、Excel の `${binaryFile:...}` が参照するファイル。`src/test` からの相対パスのまま置いています。
- 写し元のコミット: nablarch-testing の `7e601a9`

NTF 本体のテストデータを変更したときは、写し直してください。次のコマンドは Excel だけを写し直します。本体で削除・移動したブックが写しに残らないよう、先に写しの Excel を消してから写します。1 行目の `CONVERTER` を本リポジトリのパスに書き換えてから、nablarch-testing のリポジトリのルートで実行します。

```
CONVERTER=/path/to/nablarch-testing-converter
DEST="$CONVERTER/src/test/resources/nablarch/test/tool/converter/ntf-testdata"
find "$DEST" \( -name '*.xls' -o -name '*.xlsx' \) -delete
git -c core.quotePath=false ls-files -- 'src/test/*.xls' 'src/test/*.xlsx' | while IFS= read -r f; do
  mkdir -p "$DEST/$(dirname "${f#src/test/}")" && cp "$f" "$DEST/${f#src/test/}"
done
```

写し直したら、次のことを行ってください。

- 上の「写し元のコミット」を更新する。
- `NtfTestDataExcelToYamlTest` が `${binaryFile:...}` の参照先が見つからずに失敗した場合は、参照先のファイルも同じ相対パスで写す。
- 次の場合も、`NtfTestDataExcelToYamlTest`・`NtfTestDataExcelRoundTripTest`・`NtfTestDataRegistrationTest` のどれかが失敗する。その場合は、`NtfTestData` の `UNCONVERTIBLE_SHEETS`（変換ツールが読めないシート）・`BLOCKS`（期待を登録したブロック）・`SELF_REFERENCING_BLOCKS`（ブック自身を参照するブロック）の登録を見直す。
  - 変換ツールが読めないシートとして登録したシートが、変換ツールで読めるようになった、または別の例外になった。または、Excel 用のパーサで読んで、登録した例外になるブロックが無くなった。
  - 期待を登録したブロックが、期待どおりにならなくなった（例外にならなくなった、根本の原因の型やメッセージが変わった、行を消すものとして登録したブロックを、変換ツールで元のブックから読めるようになった、など）。
  - ブック自身を参照するとして登録したブロックが、往復した Excel の側で登録した例外にならなくなった。
  - 新しく写したブックに、ブック自身を `${binaryFile:...}` で参照するシートがある（登録の無いブロックが、往復した Excel の側だけで例外になる）。そのシートのブロックを `SELF_REFERENCING_BLOCKS` に足す。往復した Excel の側で期待する例外（`SELF_REFERENCE_FAILURE`）は、今は `BasicTestDataParserTest.xls` のブック名で決め打ちしているので、ブックごとに持つ形に変える。
  - 登録したブック・シート・ブロックが、写しから無くなった。
  - 登録の無いブロックで、両方のパーサの戻り値がどちらも空になった（空であることが正しい場合は、空で一致するものとして登録する）。

## ガイドのサンプルの YAML の写し

`src/test/resources/nablarch/test/tool/converter/guide-samples` に、Nablarch システム開発ガイドのサンプルプロジェクトの、YAML 形式のテストデータを写しています。`GuideSampleYamlRoundTripTest` は、写した YAML を全件 YAML→Excel→YAML と往復させます。そして、元の YAML と往復した YAML を、変換ツールと本体の YAML 用のパーサの 2 つで読み、変換ツールで読んだ中間モデルと、パーサの戻り値が、それぞれ同じになることを確かめます。

- 写し元: nablarch-system-development-guide の `Sample_Project/Source_Code` 配下の、`src/test` にある YAML（`.yaml`）。`Sample_Project/Source_Code` からの相対パスのまま置いています。
- 写し元のコミット: nablarch-system-development-guide の `be20645`

サンプルの YAML を変更したときは、写し直してください。次のコマンドは、指定したコミットから YAML を写し直します（作業ツリーではなくコミットから写すので、手元に変更があっても、別のコミットをチェックアウトしていても、その影響を受けません）。サンプルで削除・移動したファイルが写しに残らないよう、先に写しを消してから写します。1 行目の `CONVERTER` を本リポジトリのパスに、2 行目の `COMMIT` を写すコミット（サンプルの変更を含むコミット）に書き換えてから、nablarch-system-development-guide のリポジトリのルートで実行します。

```
CONVERTER=/path/to/nablarch-testing-converter
COMMIT=be20645
DEST="$CONVERTER/src/test/resources/nablarch/test/tool/converter/guide-samples"
rm -rf "$DEST"
git -c core.quotePath=false ls-tree -r --name-only "$COMMIT" -- Sample_Project/Source_Code \
  | grep '/src/test/.*\.yaml$' | while IFS= read -r f; do
  r="${f#Sample_Project/Source_Code/}"
  mkdir -p "$DEST/$(dirname "$r")" && git show "$COMMIT:$f" > "$DEST/$r"
done
```

写し直したら、次のことを行ってください。

- 上の「写し元のコミット」を更新する。
- 写した YAML に、NTF のテストデータでない YAML（アプリケーションの設定など）があれば、写しから除く。`GuideSampleYamlRoundTripTest` は、YAML 形式のテストデータとして読めないファイルがあると失敗する。
- `GuideSampleYamlRoundTripTest` は、本体の YAML 用のパーサの戻り値が、元の YAML と往復した YAML のどちらでも空になるブロック（行が 0 件の `LIST_MAP` など）があると失敗する。空であることが正しい場合は、空で一致する期待を登録できるよう、テストを直す。

## 依存関係

| ライブラリ | 役割 |
|---|---|
| `nablarch-testing` | NTF 本体。Excel 形式のテストデータのパーサを再利用する |
| `nablarch-testing-yaml` | YAML 形式のテストデータの読み込みとスキーマ |
| `poi-ooxml` | Excel 形式の読み書き（セルの読み込みは NTF の `PoiXlsReader` を通す） |
| `snakeyaml-engine` | YAML の値の書き出し（引用符とエスケープ）と、`YamlTestDataValidator` での構文の検査 |
| `json-schema-validator` | YAML 形式のテストデータのスキーマ検証 |
| `maven-plugin-api`・`maven-plugin-annotations` | Maven プラグイン |
