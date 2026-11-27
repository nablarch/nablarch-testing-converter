package nablarch.test.tool.converter;

import static org.hamcrest.CoreMatchers.is;
import static org.junit.Assert.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

import nablarch.core.repository.SystemRepository;
import nablarch.test.tool.converter.ParserComparison.Block;
import nablarch.test.tool.converter.ParserComparison.Expectation;
import nablarch.test.tool.converter.ParserComparison.Side;
import nablarch.test.tool.converter.yaml.YamlFormatReader;

/**
 * Nablarch システム開発ガイドのサンプルプロジェクトの YAML 形式のテストデータを、全件 YAML→Excel→YAML と往復させ、
 * 元の YAML と往復した YAML を読んだ結果が同じになることを確かめる。読み方は 2 つあり、それぞれを 1 つのテストに
 * する。
 * <ul>
 *   <li>変換ツールで読み、中間モデルを比べる（{@link #roundTripYamlIsReadAsOriginalByConverter}）。</li>
 *   <li>{@code nablarch-testing-yaml} の YAML 用のパーサで読み、ブロックごとに公開 API の戻り値を比べる
 *       （{@link #roundTripYamlIsReadAsOriginalByFramework}）。</li>
 * </ul>
 *
 * <p>
 * サンプルの YAML の写し（{@value #DIR}。写し元と写し直す手順は、下の「写し」）の、
 * YAML のファイルを直下に持つディレクトリ（変換ツールが 1 つのブックとして扱う単位）ごとに、テストを実行する。
 * YAML→Excel の変換で作った Excel を、以下「途中の Excel」と呼ぶ。往復した YAML のファイル名が、元の YAML の
 * ファイル名と同じであることを確かめる。
 * </p>
 *
 * <p>
 * 変換ツールで読む比べ方では、中間モデルを {@link ModelDump#yamlSectionAcrossExcel} で、YAML 形式と Excel 形式の
 * 書き方の違い（ブロックの並び）をそろえてから比べる。変換ツールで読み書きした結果どうしを比べるので、読み込みと
 * 書き出しが同じ間違いをした場合は、この比べ方では見逃す。{@code nablarch-testing-yaml} の YAML 用のパーサで読む
 * 比べ方は、その間違いを見つけるためにある。
 * </p>
 *
 * <p>
 * このテストで確かめられるのは、写しの YAML にある形だけである。写しにあるのは、テーブル（{@code setup_tables}）・
 * {@code LIST_MAP}（{@code list_maps}）・可変長のファイル（{@code expected_files}）だけである。固定長のファイル・
 * 電文・FW 制御ヘッダなどは、{@link NtfTestDataExcelRoundTripTest} が確かめる。1 つのグループで固定長・可変長・
 * 固定長のようにファイルが挟まって並ぶ形は、YAML でしか書けないので、{@code XlsFormatWriterTest} の
 * {@code interleavedFileBlocksOfSameGroupAreAllReadByFramework} が確かめる。
 * </p>
 *
 * <p>
 * <b>写し</b>: Nablarch システム開発ガイドのサンプルプロジェクト（{@code Sample_Project/Source_Code}）の
 * {@code src/test} にある YAML を、相対パスのまま写している。写し元のコミットは、nablarch-system-development-guide
 * の {@code be20645} である。サンプルの YAML が変更されたときは、nablarch-system-development-guide のリポジトリの
 * ルートで次のコマンドを実行して写し直し、ここの写し元のコミットを更新する。{@code CONVERTER} は、このリポジトリの
 * パスに、{@code COMMIT} は、写すコミットに書き換える（コマンドは、作業ツリーではなく、指定したコミットから写す）。
 * </p>
 * <pre>{@code
 * CONVERTER=/path/to/nablarch-testing-converter
 * COMMIT=be20645
 * DEST="$CONVERTER/src/test/resources/nablarch/test/tool/converter/guide-samples"
 * rm -rf "$DEST"
 * git -c core.quotePath=false ls-tree -r --name-only "$COMMIT" -- Sample_Project/Source_Code \
 *   | grep '/src/test/.*\.yaml$' | while IFS= read -r f; do
 *   r="${f#Sample_Project/Source_Code/}"
 *   mkdir -p "$DEST/$(dirname "$r")" && git show "$COMMIT:$f" > "$DEST/$r"
 * done
 * }</pre>
 * <p>
 * 写し直したときに、次の場合はこのテストが失敗する。
 * </p>
 * <ul>
 *   <li>写した YAML に、NTF のテストデータでない YAML（アプリケーションの設定など）がある。YAML 形式のテストデータ
 *       として読めないので、そのファイルを写しから除く。</li>
 *   <li>{@code nablarch-testing-yaml} の YAML 用のパーサの戻り値が、元の YAML と往復した YAML のどちらでも空になる
 *       ブロック（行が 0 件の {@code LIST_MAP} など）がある。空であることが正しい場合は、このテストを直し、
 *       空で一致する期待を登録できるようにする。</li>
 * </ul>
 */
@RunWith(Parameterized.class)
public class GuideSampleYamlRoundTripTest {

    /** ガイドのサンプルの YAML の写しを置いたディレクトリ（カレントディレクトリからの相対パス）。 */
    static final String DIR = "src/test/resources/nablarch/test/tool/converter/guide-samples";

    /**
     * 写しにある、YAML のファイルを直下に持つディレクトリを、相対パスの順に返す。
     *
     * @return ディレクトリの、{@value #DIR} からの相対パス
     * @throws IOException 入出力エラー
     */
    @Parameters(name = "{0}")
    public static List<Object[]> books() throws IOException {
        Path root = Paths.get(DIR);
        try (Stream<Path> paths = Files.walk(root)) {
            List<Object[]> books = paths.filter(p -> p.getFileName().toString().endsWith(".yaml"))
                    .map(p -> root.relativize(p.getParent()).toString().replace('\\', '/'))
                    .distinct()
                    .sorted()
                    .map(p -> new Object[] {p})
                    .collect(Collectors.toList());
            assertThat("写しに、YAML のファイルを直下に持つディレクトリが無い", books.isEmpty(), is(false));
            return books;
        }
    }

    /** 一時ディレクトリ */
    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    /** YAML のファイルを直下に持つディレクトリの、{@value #DIR} からの相対パス */
    private final String bookPath;

    /**
     * コンストラクタ。
     *
     * @param bookPath YAML のファイルを直下に持つディレクトリの、{@value #DIR} からの相対パス
     */
    public GuideSampleYamlRoundTripTest(String bookPath) {
        this.bookPath = bookPath;
    }

    /** システムリポジトリを空に戻す。 */
    @After
    public void clearRepository() {
        SystemRepository.clear();
    }

    /**
     * Given: サンプルの YAML の写しの、1 つのディレクトリ。
     * When : YAML→Excel→YAML と往復させ、元の YAML と往復した YAML を、それぞれ変換ツールで読む。
     * Then : 往復した YAML のファイル名は、元の YAML のファイル名と同じである。すべてのファイルで、中間モデルが
     *        同じになる。
     *
     * @throws Exception 予期しない例外
     */
    @Test
    public void roundTripYamlIsReadAsOriginalByConverter() throws Exception {
        // Given
        RoundTrip roundTrip = roundTrip();

        // When / Then
        List<String> differences = new ArrayList<>();
        for (String sheet : roundTrip.sheets) {
            String expected = read(roundTrip.original.resolve(roundTrip.bookName), sheet);
            String actual = read(roundTrip.roundTrip.resolve(roundTrip.bookName), sheet);
            if (!expected.equals(actual)) {
                differences.add(roundTrip.bookName + "/" + sheet + ".yaml\n  元の YAML:\n" + indent(expected)
                        + "  往復した YAML:\n" + indent(actual));
            }
        }
        assertThat("元の YAML と往復した YAML で、中間モデルが違うファイル:\n" + String.join("\n", differences),
                differences.size(), is(0));
    }

    /**
     * Given: サンプルの YAML の写しの、1 つのディレクトリ。
     * When : YAML→Excel→YAML と往復させ、元の YAML と往復した YAML を、それぞれ {@code nablarch-testing-yaml} の
     *        YAML 用のパーサで読む。
     * Then : 往復した YAML のファイル名は、元の YAML のファイル名と同じである。すべてのファイルのすべてのブロックで、
     *        パーサの戻り値が同じになり、例外にならず、空でもない。存在の判定は、期待する値になる。元の YAML、
     *        途中の Excel、往復した YAML のブロックの一覧が同じになる。
     *
     * @throws Exception 予期しない例外
     */
    @Test
    public void roundTripYamlIsReadAsOriginalByFramework() throws Exception {
        // Given
        RoundTrip roundTrip = roundTrip();

        // When / Then
        // nablarch-testing-yaml の YAML 用のパーサは、記法を解釈する前の値を溜める（Excel 用のパーサと違い、解釈した
        // 結果は溜めない）ので、記法を解釈する組と解釈しない組は、同じディレクトリから読んでよい。
        ParserComparison.loadDefaultDirectives();
        String excelDir = roundTrip.excel.toString();
        String originalDir = roundTrip.original.toString();
        String roundTripDir = roundTrip.roundTrip.toString();
        Side original = new Side("元の YAML", ParserComparison::yamlParser, originalDir);
        Side returned = new Side("往復した YAML", ParserComparison::yamlParser, roundTripDir);
        Side originalKeeping = new Side("元の YAML（文字列を作る記法を解釈しない）",
                ParserComparison::yamlParserKeepingCharacterNotation, originalDir);
        Side returnedKeeping = new Side("往復した YAML（文字列を作る記法を解釈しない）",
                ParserComparison::yamlParserKeepingCharacterNotation, roundTripDir);
        List<String> differences = new ArrayList<>();
        for (String sheet : roundTrip.sheets) {
            String resource = roundTrip.bookName + "/" + sheet;
            // 比べるブロックの一覧は、途中の Excel の見出しから作る（ParserComparison の作り）。変換ツールが Excel や
            // YAML に書き落としたブロックを見逃さないよう、元の YAML のブロックの一覧を、途中の Excel のブロックの
            // 一覧と、往復した YAML のブロックの一覧のそれぞれと比べる。
            Set<Block> fromOriginal = ParserComparison.yamlBlocks(originalDir, resource);
            ParserComparison.compareBlockLists(resource + "（途中の Excel）", fromOriginal,
                    ParserComparison.excelBlocks(excelDir, resource), differences);
            ParserComparison.compareBlockLists(resource + "（往復した YAML）", fromOriginal,
                    ParserComparison.yamlBlocks(roundTripDir, resource), differences);
            ParserComparison.compareSheet(excelDir, resource, original, returned,
                    Collections.<Block, Expectation>emptyMap(), differences);
            ParserComparison.compareSheet(excelDir, resource, originalKeeping, returnedKeeping,
                    Collections.<Block, Expectation>emptyMap(), differences);
        }
        ParserComparison.compareMissingSheet(roundTrip.bookName, excelDir, original, returned, differences);
        assertThat("パーサの戻り値が期待と違うブロック、存在の判定が期待と違うファイル、ブロックの一覧の違い:\n"
                + String.join("\n", differences), differences.size(), is(0));
    }

    /**
     * 写しの 1 つのディレクトリを、YAML→Excel→YAML と往復させる。変換は、Maven プラグインと同じく、システム
     * リポジトリに何も置かずに行う。どちらの変換も 1 つのブックを変換することと、往復した YAML のファイル名が、
     * 元の YAML のファイル名と同じであることを確かめる。
     *
     * @return 往復させた結果
     * @throws Exception 予期しない例外
     */
    private RoundTrip roundTrip() throws Exception {
        Path book = Paths.get(DIR, bookPath);
        String bookName = book.getFileName().toString();
        Path original = folder.newFolder("original").toPath().toAbsolutePath();
        Path excel = folder.newFolder("excel").toPath().toAbsolutePath();
        Path roundTrip = folder.newFolder("round-trip").toPath().toAbsolutePath();
        Path originalBook = Files.createDirectory(original.resolve(bookName));
        List<String> files = yamlFiles(book);
        assertThat("写しのディレクトリに YAML のファイルが無い", files.isEmpty(), is(false));
        for (String file : files) {
            Files.copy(book.resolve(file), originalBook.resolve(file));
        }
        SystemRepository.clear();
        assertThat("YAML→Excel で変換したブックの数", TestDataConverter.convert(new ConversionRequest.Builder()
                .sourceFormat(DataFormat.YAML).targetFormat(DataFormat.XLS)
                .inputPath(original).outputPath(excel)
                .build()), is(1));
        assertThat("Excel→YAML で変換したブックの数", TestDataConverter.convert(new ConversionRequest.Builder()
                .sourceFormat(DataFormat.XLS).targetFormat(DataFormat.YAML)
                .inputPath(excel).outputPath(roundTrip)
                .build()), is(1));
        Path roundTripBook = roundTrip.resolve(bookName);
        assertThat("往復した YAML のファイル名", Files.isDirectory(roundTripBook) ? yamlFiles(roundTripBook)
                : Collections.<String>emptyList(), is(files));
        List<String> sheets = new ArrayList<>();
        for (String file : files) {
            sheets.add(file.substring(0, file.length() - ".yaml".length()));
        }
        return new RoundTrip(bookName, original, excel, roundTrip, sheets);
    }

    /**
     * ディレクトリの直下の YAML のファイル名を、名前の順に返す。
     *
     * @param dir ディレクトリ
     * @return ファイル名
     * @throws IOException 入出力エラー
     */
    private static List<String> yamlFiles(Path dir) throws IOException {
        try (Stream<Path> files = Files.list(dir)) {
            return files.map(p -> p.getFileName().toString()).filter(name -> name.endsWith(".yaml")).sorted()
                    .collect(Collectors.toList());
        }
    }

    /**
     * YAML のファイルを変換ツールで読み、YAML 形式と Excel 形式の書き方の違いをそろえた文字列にする。変換と同じく、
     * システムリポジトリに何も置かずに読む。
     *
     * @param dir   YAML のファイルのあるディレクトリ
     * @param sheet ファイル名（拡張子なし）
     * @return 比べるための文字列
     */
    private static String read(Path dir, String sheet) {
        SystemRepository.clear();
        return ModelDump.yamlSectionAcrossExcel(
                new YamlFormatReader().read(dir.toString(), sheet).getSections().get(0));
    }

    /**
     * 文字列の各行を字下げする。
     *
     * @param text 文字列
     * @return 字下げした文字列
     */
    private static String indent(String text) {
        try (Stream<String> lines = text.lines()) {
            return lines.map(line -> "    " + line + "\n").collect(Collectors.joining());
        }
    }

    /**
     * 写しの 1 つのディレクトリを往復させた結果。
     */
    private static final class RoundTrip {

        /** ディレクトリ名（変換ツールがブック名として扱う） */
        private final String bookName;

        /** 元の YAML を置いた {@code bookName} のディレクトリの、親のディレクトリ */
        private final Path original;

        /** 途中の Excel のディレクトリ */
        private final Path excel;

        /** 往復した YAML を置いた {@code bookName} のディレクトリの、親のディレクトリ */
        private final Path roundTrip;

        /** YAML のファイル名（拡張子なし。名前の順） */
        private final List<String> sheets;

        /**
         * コンストラクタ。
         *
         * @param bookName  ディレクトリ名
         * @param original  元の YAML を置いた {@code bookName} のディレクトリの、親のディレクトリ
         * @param excel     途中の Excel のディレクトリ
         * @param roundTrip 往復した YAML を置いた {@code bookName} のディレクトリの、親のディレクトリ
         * @param sheets    YAML のファイル名（拡張子なし）
         */
        private RoundTrip(String bookName, Path original, Path excel, Path roundTrip, List<String> sheets) {
            this.bookName = bookName;
            this.original = original;
            this.excel = excel;
            this.roundTrip = roundTrip;
            this.sheets = sheets;
        }
    }
}
