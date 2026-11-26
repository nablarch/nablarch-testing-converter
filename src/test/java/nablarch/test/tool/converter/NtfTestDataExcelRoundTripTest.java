package nablarch.test.tool.converter;

import static org.hamcrest.CoreMatchers.is;
import static org.junit.Assert.assertThat;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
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
import nablarch.test.core.reader.DataType;
import nablarch.test.tool.converter.NtfTestData.RegisteredBlock;
import nablarch.test.tool.converter.NtfTestData.UnconvertibleSheet;
import nablarch.test.tool.converter.ParserComparison.Block;
import nablarch.test.tool.converter.ParserComparison.Expectation;
import nablarch.test.tool.converter.ParserComparison.Failure;
import nablarch.test.tool.converter.ParserComparison.Side;
import nablarch.test.tool.converter.xls.XlsFormatReader;

/**
 * NTF 本体（nablarch-testing）のテストデータの Excel を全件 Excel→YAML→Excel と往復させ、元の Excel と往復した Excel を
 * 読んだ結果が同じになることを確かめる。読み方は 2 つあり、それぞれを 1 つのテストにする。
 * <ul>
 *   <li>変換ツールで読み、中間モデルを比べる（{@link #roundTripExcelIsReadAsOriginalByConverter}）。</li>
 *   <li>本体の Excel 用のパーサで読み、ブロックごとに公開 API の戻り値を比べる
 *       （{@link #roundTripExcelIsReadAsOriginalByFramework}）。</li>
 * </ul>
 *
 * <p>
 * 本体のテストデータの写し（{@link NtfTestData}）のブックごとに、テストを実行する。変換に渡すブックの写しを、
 * 以下「元の Excel」と呼ぶ。変換する前に行を消すものとして登録したブロック（{@link NtfTestData#blocks}）があれば、
 * 元の Excel は、そのブロックの行を消したものである。変換ツールが読めないシート
 * （{@link NtfTestData#unconvertibleSheets}）は、変換から除き、比べない。往復した Excel のシート名は、並びを
 * 問わず、集合として比べる（YAML はシートごとに別のファイルになり、並びを持たない）。
 * </p>
 *
 * <p>
 * 変換ツールで読む比べ方では、中間モデルを {@link ModelDump#excelSectionAcrossYaml} で、YAML 形式と Excel 形式の
 * 書き方の違い（ブロックの並び、行が 0 件のテーブル・{@code LIST_MAP} のカラム名）をそろえてから比べる。
 * 変換ツールで読み書きした結果どうしを比べるので、読み込みと書き出しが同じ間違いをした場合は、この比べ方では
 * 見逃す。本体のパーサで読む比べ方は、その間違いを見つけるためにある。
 * </p>
 *
 * <p>
 * 本体のパーサで読む比べ方では、ブック自身を {@code ${binaryFile:相対パス}} で参照するブロック
 * （{@link #SELF_REFERENCING_BLOCKS}）は、往復した Excel の側で例外になる。本体は、参照先を読み込み元の
 * ディレクトリを起点に探す。また、テストデータのブックを読むとき、同じディレクトリに同じ名前の {@code .xls} と
 * {@code .xlsx} があれば {@code .xls} を読む。そのため、往復した Excel（{@code .xlsx}）のディレクトリには、
 * 参照先の元のブック（{@code .xls}）を置けない。これらのブロックは、往復した Excel の側だけが、登録した例外に
 * 当たる例外になることを確かめる。中身は、変換ツールで読む比べ方で、記法のまま比べる。
 * </p>
 *
 * <p>
 * 次の 2 つは、どちらの比べ方でも見つけられないので、単体テストで確かめる。
 * </p>
 * <ul>
 *   <li>{@code //} で始まる値の書き方（Excel ではコメントと区別するため引用符で囲む）。本体のテストデータの写しに、
 *       {@code //} で始まる値が無いためである。{@code XlsNotationSymmetryTest} が確かめる。</li>
 *   <li>YAML→Excel で、データタイプ・グループ ID の組ごとにまとめるブロックの範囲（{@code LIST_MAP}・
 *       {@code MESSAGE} はまとめない）。まとめても本体の読む値が変わらないためである。
 *       {@code XlsFormatWriterTest} の {@code ordersBlocksSoThatFrameworkReadsAll} が確かめる。</li>
 * </ul>
 */
@RunWith(Parameterized.class)
public class NtfTestDataExcelRoundTripTest {

    /**
     * 本体のテストデータの写しにあるブックを、相対パスの順に返す。
     *
     * @return ブックの、{@value NtfTestData#DIR} からの相対パス
     * @throws IOException 入出力エラー
     */
    @Parameters(name = "{0}")
    public static List<Object[]> books() throws IOException {
        return NtfTestData.books().stream().map(p -> new Object[] {p}).collect(Collectors.toList());
    }

    /** ブック自身を参照するブロックの、往復した Excel の側で期待する例外 */
    private static final Failure SELF_REFERENCE_FAILURE =
            new Failure(FileNotFoundException.class, "BasicTestDataParserTest.xls");

    /**
     * ブック自身を {@code ${binaryFile:相対パス}} で参照するブロック（ブックの、{@value NtfTestData#DIR} からの
     * 相対パス → リソース名 → ブロック）。本体のパーサは、ブロックを探す前に、シートのすべての行の記法を解釈する
     * ので、参照するセルが 1 つでもあるシートでは、すべてのブロックが例外になる。そのため、参照するセルのある
     * シートの、すべてのブロックを登録する。
     */
    static final Map<String, Map<String, List<Block>>> SELF_REFERENCING_BLOCKS = new HashMap<>();

    static {
        Map<String, List<Block>> basic = new LinkedHashMap<>();
        basic.put("BasicTestDataParserTest/withoutGroupId", Arrays.asList(
                new Block(DataType.SETUP_TABLE_DATA, "", ""),
                new Block(DataType.EXPECTED_TABLE_DATA, "", "")));
        basic.put("BasicTestDataParserTest/withGroupId", Arrays.asList(
                new Block(DataType.SETUP_TABLE_DATA, "case01", ""),
                new Block(DataType.SETUP_TABLE_DATA, "case02", ""),
                new Block(DataType.EXPECTED_TABLE_DATA, "case01", ""),
                new Block(DataType.EXPECTED_TABLE_DATA, "case02", "")));
        basic.put("BasicTestDataParserTest/convertedValues", Collections.singletonList(
                new Block(DataType.LIST_MAP, "", "expectedUgroup")));
        SELF_REFERENCING_BLOCKS.put("java/nablarch/test/core/reader/BasicTestDataParserTest.xls", basic);
    }

    /** 一時ディレクトリ */
    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    /** ブックの、{@value NtfTestData#DIR} からの相対パス */
    private final String bookPath;

    /**
     * コンストラクタ。
     *
     * @param bookPath ブックの、{@value NtfTestData#DIR} からの相対パス
     */
    public NtfTestDataExcelRoundTripTest(String bookPath) {
        this.bookPath = bookPath;
    }

    /** システムリポジトリを空に戻す。 */
    @After
    public void clearRepository() {
        SystemRepository.clear();
    }

    /**
     * Given: 本体のテストデータの写しの 1 ブック。
     * When : Excel→YAML→Excel と往復させ、元の Excel と往復した Excel を、それぞれ変換ツールで読む。
     * Then : 往復した Excel のシート名は、元の Excel の変換したシートのシート名と同じである（並びは問わない）。
     *        変換したシートのすべてで、中間モデルが同じになる。
     *
     * @throws Exception 予期しない例外
     */
    @Test
    public void roundTripExcelIsReadAsOriginalByConverter() throws Exception {
        // Given
        RoundTrip roundTrip = roundTrip();

        // When / Then
        Map<String, String> fromOriginal = readAll(roundTrip.original, roundTrip.bookName, roundTrip.converted, true);
        Map<String, String> fromRoundTrip = readAll(roundTrip.roundTrip, roundTrip.bookName, roundTrip.converted,
                false);
        List<String> differences = new ArrayList<>();
        for (String sheet : roundTrip.converted) {
            String expected = fromOriginal.get(sheet);
            String actual = fromRoundTrip.get(sheet);
            if (!expected.equals(actual)) {
                differences.add(roundTrip.bookName + "/" + sheet + "\n  元の Excel:\n" + indent(expected)
                        + "  往復した Excel:\n" + indent(actual));
            }
        }
        assertThat("元の Excel と往復した Excel で、中間モデルが違うシート:\n" + String.join("\n", differences),
                differences.size(), is(0));
    }

    /**
     * Given: 本体のテストデータの写しの 1 ブック。
     * When : Excel→YAML→Excel と往復させ、元の Excel と往復した Excel を、それぞれ本体の Excel 用のパーサで読む。
     * Then : 往復した Excel のシート名は、元の Excel の変換したシートのシート名と同じである（並びは問わない）。
     *        変換したシートのすべてのブロックで、パーサの戻り値が同じになる（期待を登録したブロックは、期待どおりに
     *        なる。ブック自身を参照するブロックは、往復した Excel の側だけが参照先の無い例外になる）。存在の判定は、
     *        期待する値になる。元の Excel と往復した Excel のブロックの一覧が同じになる。
     *
     * @throws Exception 予期しない例外
     */
    @Test
    public void roundTripExcelIsReadAsOriginalByFramework() throws Exception {
        // Given
        RoundTrip roundTrip = roundTrip();
        // 本体の Excel 用のパーサは、取得元パスとリソース名をキーに読み込み結果を溜めるので、文字列を作る記法を
        // 解釈しない組は、別のディレクトリに写したブックから読む（同じパスから読むと、解釈する組の結果が返る）。
        Path originalKeepingNotation = folder.newFolder("original-keeping-notation").toPath().toAbsolutePath();
        Path roundTripKeepingNotation = folder.newFolder("round-trip-keeping-notation").toPath().toAbsolutePath();
        roundTrip.copyBooksWithReferencedFiles(originalKeepingNotation, roundTripKeepingNotation);

        // When / Then
        ParserComparison.loadDefaultDirectives();
        String originalDir = roundTrip.original.toString();
        Side original = new Side("元の Excel", ParserComparison::excelParser, originalDir);
        Side returned = new Side("往復した Excel", ParserComparison::excelParser, roundTrip.roundTrip.toString());
        Side originalKeeping = new Side("元の Excel（文字列を作る記法を解釈しない）",
                ParserComparison::excelParserKeepingCharacterNotation, originalKeepingNotation.toString());
        Side returnedKeeping = new Side("往復した Excel（文字列を作る記法を解釈しない）",
                ParserComparison::excelParserKeepingCharacterNotation, roundTripKeepingNotation.toString());
        Map<String, List<Block>> selfReferencing =
                SELF_REFERENCING_BLOCKS.getOrDefault(bookPath, Collections.<String, List<Block>>emptyMap());
        List<String> differences = new ArrayList<>();
        Map<String, Set<Block>> comparedBlocks = new HashMap<>();
        for (String sheet : roundTrip.converted) {
            String resource = roundTrip.bookName + "/" + sheet;
            Map<Block, Expectation> registered = NtfTestData.ofSheet(roundTrip.compared, resource);
            for (Block block : selfReferencing.getOrDefault(resource, Collections.<Block>emptyList())) {
                if (registered.put(block, Expectation.onlyRightFails(SELF_REFERENCE_FAILURE)) != null) {
                    differences.add("ブック自身を参照するとして登録したブロックに、ほかの期待も登録している: "
                            + resource + " " + block);
                }
            }
            comparedBlocks.put(resource,
                    ParserComparison.compareSheet(originalDir, resource, original, returned, registered, differences));
            // 記法を実際の値に変えて書く変換を見つけるため、解釈しない組でも比べる（比べるブロックは解釈する組と
            // 同じなので、戻り値は使わない）。
            ParserComparison.compareSheet(originalDir, resource, originalKeeping, returnedKeeping, registered,
                    differences);
            ParserComparison.compareBlockLists(resource, ParserComparison.excelBlocks(originalDir, resource),
                    ParserComparison.excelBlocks(roundTrip.roundTrip.toString(), resource), differences);
        }
        if (!roundTrip.converted.isEmpty()) {
            ParserComparison.compareMissingSheet(roundTrip.bookName, originalDir, original, returned, differences);
        }
        for (RegisteredBlock block : roundTrip.compared) {
            if (!comparedBlocks.getOrDefault(block.resource, Collections.<Block>emptySet()).contains(block.block)) {
                differences.add("期待を登録したが、比べなかったブロック: " + block);
            }
        }
        for (Map.Entry<String, List<Block>> sheet : selfReferencing.entrySet()) {
            for (Block block : sheet.getValue()) {
                if (!comparedBlocks.getOrDefault(sheet.getKey(), Collections.<Block>emptySet()).contains(block)) {
                    differences.add("ブック自身を参照するとして登録したが、比べなかったブロック: "
                            + sheet.getKey() + " " + block);
                }
            }
        }
        assertThat("パーサの戻り値が期待と違うブロック、存在の判定が期待と違うシート、比べなかったブロックの登録、"
                        + "ブロックの一覧の違い:\n" + String.join("\n", differences),
                differences.size(), is(0));
    }

    /**
     * ブックを Excel→YAML→Excel と往復させる。変換は、Maven プラグインと同じく、システムリポジトリに何も置かずに
     * 行う。往復した Excel のシート名が、元の Excel の変換したシートのシート名と同じであること（並びは問わない）を
     * 確かめる。
     *
     * <p>
     * 変換したあとで、元の Excel と往復した Excel のディレクトリに、{@code ${binaryFile:相対パス}} の参照先
     * （ブックと同じディレクトリのファイル）を写す。本体のパーサは、参照先を読み込み元のディレクトリを起点に
     * 解決するためである。変換する前に写すと、参照先の Excel のブックまで変換してしまうので、変換したあとで写す。
     * ブック自身は写さない（元の Excel は行を消した写しを置いてあり、往復した Excel のディレクトリに元のブックの
     * {@code .xls} があると、本体は往復した {@code .xlsx} より先に、そちらを読む）。
     * </p>
     *
     * @return 往復させた結果
     * @throws Exception 予期しない例外
     */
    private RoundTrip roundTrip() throws Exception {
        Path book = Paths.get(NtfTestData.DIR, bookPath);
        String fileName = book.getFileName().toString();
        String bookName = fileName.substring(0, fileName.lastIndexOf('.'));
        Set<String> unconvertible = new TreeSet<>();
        for (UnconvertibleSheet sheet : NtfTestData.unconvertibleSheets(bookPath)) {
            unconvertible.add(sheet.sheet);
        }
        List<RegisteredBlock> blocks = NtfTestData.blocks(bookPath);
        Path original = folder.newFolder("original").toPath().toAbsolutePath();
        Path yaml = folder.newFolder("yaml").toPath().toAbsolutePath();
        Path roundTrip = folder.newFolder("round-trip").toPath().toAbsolutePath();
        Path copy = original.resolve(book.getFileName());
        Files.copy(book, copy);
        NtfTestData.removeBlocks(copy, blocks);
        List<String> converted = new ArrayList<>();
        for (String sheet : NtfTestData.sheetNames(book)) {
            if (!unconvertible.contains(sheet)) {
                converted.add(sheet);
            }
        }
        SystemRepository.clear();
        TestDataConverter.convert(new ConversionRequest.Builder()
                .sourceFormat(DataFormat.XLS).targetFormat(DataFormat.YAML)
                .inputPath(original).outputPath(yaml)
                .excludeSheets(new ArrayList<>(unconvertible))
                .build());
        TestDataConverter.convert(new ConversionRequest.Builder()
                .sourceFormat(DataFormat.YAML).targetFormat(DataFormat.XLS)
                .inputPath(yaml).outputPath(roundTrip)
                .build());
        Path roundTripBook = roundTrip.resolve(bookName + ".xlsx");
        List<String> roundTripSheets = Files.exists(roundTripBook)
                ? NtfTestData.sheetNames(roundTripBook) : Collections.<String>emptyList();
        assertThat("往復した Excel のシート名", new TreeSet<>(roundTripSheets), is(new TreeSet<>(converted)));
        NtfTestData.copyBookDirectory(book, original, false);
        NtfTestData.copyBookDirectory(book, roundTrip, false);
        List<RegisteredBlock> compared = new ArrayList<>();
        for (RegisteredBlock block : blocks) {
            if (!block.removedBeforeConversion()) {
                compared.add(block);
            }
        }
        return new RoundTrip(book, bookName, original, roundTrip, converted, compared);
    }

    /**
     * ブックのシートを変換ツールで読み、YAML 形式と Excel 形式の書き方の違いをそろえた文字列にする。変換と同じく、
     * システムリポジトリに何も置かずに読む。
     *
     * <p>
     * 元の Excel は、変換で読めているので、読むと例外になれば、ブック名とシート名を添えた例外で包んで投げる。
     * 往復した Excel で読むと例外になったシートは、例外（原因を含む）を文字列にする（違いとして報告し、ほかの
     * シートは読み続ける）。
     * </p>
     *
     * @param dir        ブックのディレクトリ
     * @param bookName   ブック名（拡張子なし）
     * @param sheets     読むシートの名前
     * @param original   元の Excel なら真、往復した Excel なら偽。元の Excel の側だけ、読んだ中間モデルの、行が
     *                   0 件のテーブル・{@code LIST_MAP} のカラム名を {@code [EMPTY]} に置き換える（YAML では
     *                   カラム名が残らないため）
     * @return シート名 → 比べるための文字列
     */
    private static Map<String, String> readAll(Path dir, String bookName, List<String> sheets, boolean original) {
        boolean markEmptyBlockColumns = original;
        Map<String, String> result = new LinkedHashMap<>();
        for (String sheet : sheets) {
            SystemRepository.clear();
            try {
                result.put(sheet, ModelDump.excelSectionAcrossYaml(
                        new XlsFormatReader().read(dir.toString(), bookName + "/" + sheet).getSections().get(0),
                        markEmptyBlockColumns));
            } catch (RuntimeException e) {
                if (original) {
                    throw new IllegalStateException("元の Excel で読むと例外になった: " + bookName + "/" + sheet, e);
                }
                result.put(sheet, "読むと例外になった: " + causes(e) + "\n");
            }
        }
        return result;
    }

    /**
     * 例外と、その原因を順にたどって書く。
     *
     * @param e 例外
     * @return 書いた文字列
     */
    private static String causes(Throwable e) {
        StringBuilder sb = new StringBuilder(e.toString());
        for (Throwable cause = e.getCause(); cause != null; cause = cause.getCause()) {
            sb.append(" <- ").append(cause);
        }
        return sb.toString();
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
     * ブックを往復させた結果。
     */
    private static final class RoundTrip {

        /** 本体のテストデータの写しのブック */
        private final Path book;

        /** ブック名（拡張子なし） */
        private final String bookName;

        /** 元の Excel のディレクトリ（{@code ${binaryFile:相対パス}} の参照先を写してある） */
        private final Path original;

        /** 往復した Excel のディレクトリ（{@code ${binaryFile:相対パス}} の参照先を写してある） */
        private final Path roundTrip;

        /** 変換したシートの名前（元の Excel に並んだ順） */
        private final List<String> converted;

        /** 期待を登録したブロックのうち、比べるもの（変換する前に行を消すものは、元の Excel に無いので除く） */
        private final List<RegisteredBlock> compared;

        /**
         * コンストラクタ。
         *
         * @param book      本体のテストデータの写しのブック
         * @param bookName  ブック名（拡張子なし）
         * @param original  元の Excel のディレクトリ
         * @param roundTrip 往復した Excel のディレクトリ
         * @param converted 変換したシートの名前
         * @param compared  期待を登録したブロックのうち、比べるもの
         */
        private RoundTrip(Path book, String bookName, Path original, Path roundTrip, List<String> converted,
                          List<RegisteredBlock> compared) {
            this.book = book;
            this.bookName = bookName;
            this.original = original;
            this.roundTrip = roundTrip;
            this.converted = converted;
            this.compared = compared;
        }

        /**
         * 元の Excel と往復した Excel を、{@code ${binaryFile:相対パス}} の参照先とあわせて、別のディレクトリに写す。
         *
         * @param originalTo  元の Excel を写す先
         * @param roundTripTo 往復した Excel を写す先
         * @throws IOException 入出力エラー
         */
        private void copyBooksWithReferencedFiles(Path originalTo, Path roundTripTo) throws IOException {
            NtfTestData.copyBookDirectory(book, originalTo, false);
            Files.copy(original.resolve(book.getFileName()), originalTo.resolve(book.getFileName()));
            NtfTestData.copyBookDirectory(book, roundTripTo, false);
            Path roundTripBook = roundTrip.resolve(bookName + ".xlsx");
            if (Files.exists(roundTripBook)) {
                Files.copy(roundTripBook, roundTripTo.resolve(roundTripBook.getFileName()));
            }
        }
    }
}
