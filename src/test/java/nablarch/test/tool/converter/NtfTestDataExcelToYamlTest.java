package nablarch.test.tool.converter;

import static org.hamcrest.CoreMatchers.hasItem;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.CoreMatchers.not;
import static org.junit.Assert.assertThat;
import static org.junit.Assert.fail;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
import nablarch.test.core.reader.BasicTestDataParser;
import nablarch.test.core.reader.YamlTestDataParser;
import nablarch.test.tool.converter.NtfTestData.RegisteredBlock;
import nablarch.test.tool.converter.NtfTestData.UnconvertibleSheet;
import nablarch.test.tool.converter.ParserComparison.Block;
import nablarch.test.tool.converter.ParserComparison.Failure;
import nablarch.test.tool.converter.ParserComparison.Side;
import nablarch.test.tool.converter.xls.XlsFormatReader;

/**
 * NTF 本体（nablarch-testing）のテストデータの Excel を全件 YAML へ変換し、Excel 用のパーサと YAML 用のパーサの
 * 戻り値が同じになることを確かめる。期待を登録したブロックを除き、戻り値は例外にならず、空でもないことも求める。
 *
 * <p>
 * 本体のテストデータの写し（{@link NtfTestData}）のブックごとに、1 つのテストを実行する。
 * 変換前の Excel を Excel 用のパーサ（{@link BasicTestDataParser}）で、変換後の YAML を YAML 用のパーサ
 * （{@link YamlTestDataParser}）で読み、シートごとに比べる。比べ方は {@link ParserComparison} にある。
 * 比べるパーサの組は、文字列を作る記法を解釈する組と、解釈しない組の 2 つである。記法と関係の無い違いは、
 * 両方の組で出るので、同じブロックの違いが 2 件出ることがある。期待を登録したブロック（{@link NtfTestData#blocks}）の
 * 期待は、両方の組で成り立つ必要がある。
 * </p>
 *
 * <p>
 * あわせて、シートごとに、変換に渡したブックの写しと変換した YAML を変換ツールを通さずに読み、それぞれのブロックの
 * 一覧（{@link ParserComparison#excelBlocks}・{@link ParserComparison#yamlBlocks}）を比べて、変換ツールが落とした
 * ブロックと足したブロックを見つける。YAML 用のパーサは、{@code LIST_MAP} のブロックが無くても空のリストを返す
 * ため、空であることが正しいとして登録したブロックを変換ツールが落としても、戻り値を比べるだけでは気付けない。
 * </p>
 *
 * <p>
 * パーサで読むときは、本体のテストと同じ既定のディレクティブをシステムリポジトリに置く。変換は、Maven プラグインと
 * 同じく、システムリポジトリに何も置かずに行う。
 * </p>
 *
 * <p>
 * 変換ツールが読めないシート（{@link NtfTestData#unconvertibleSheets}）は比べない。変換するときに除き、変換ツールで
 * 読むと登録した例外になることと、Excel 用のパーサでも登録した例外になるブロックがあることを確かめる。
 * 変換する前に行を消すものとして登録したブロック（{@link NtfTestData#blocks}）は、ブックの写しから行を消してから
 * 変換し、同じシートのほかのブロックは、ふつうに比べる。行を消すブロックは、変換ツールで元のブックを読むと登録した
 * 例外になることも確かめる。
 * ブックに無いシート名で存在の判定を確かめる処理（{@link ParserComparison#compareMissingSheet}）は、
 * 変換したシートが 1 つも無いブックでは行わない。YAML の入れ物ディレクトリができず、YAML 用のパーサの
 * {@code isResourceExisting} が {@code false} になるためである。
 * </p>
 */
@RunWith(Parameterized.class)
public class NtfTestDataExcelToYamlTest {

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
    public NtfTestDataExcelToYamlTest(String bookPath) {
        this.bookPath = bookPath;
    }

    /** システムリポジトリを空に戻す。 */
    @After
    public void clearRepository() {
        SystemRepository.clear();
    }

    /**
     * Given: 本体のテストデータの写しの 1 ブック。
     * When : YAML へ変換し、変換前の Excel と変換後の YAML を、それぞれのパーサで読む。
     * Then : シートのすべてのブロックで、パーサの戻り値が同じになる（期待を登録したブロックは、期待どおりになる）。
     *        存在の判定は、期待する値になる。変換に渡したブックの写しと変換後の YAML のブロックの一覧が同じになる
     *        （変換する前に行を消すものとして登録したブロックは、写しにも YAML にも無い）。
     *
     * @throws Exception 予期しない例外
     */
    @Test
    public void excelAndConvertedYamlAreReadTheSame() throws Exception {
        // Given
        Path book = Paths.get(NtfTestData.DIR, bookPath);
        String fileName = book.getFileName().toString();
        String bookName = fileName.substring(0, fileName.lastIndexOf('.'));
        Map<String, UnconvertibleSheet> unconvertible = new LinkedHashMap<>();
        for (UnconvertibleSheet sheet : NtfTestData.unconvertibleSheets(bookPath)) {
            unconvertible.put(sheet.sheet, sheet);
        }
        List<RegisteredBlock> blocks = NtfTestData.blocks(bookPath);
        Path copyDir = folder.newFolder("in").toPath().toAbsolutePath();
        Path yamlDir = convert(book, copyDir, unconvertible.keySet(), blocks);

        // When / Then
        ParserComparison.loadDefaultDirectives();
        String excelDir = book.getParent().toAbsolutePath().toString();
        Side excel = new Side("Excel", ParserComparison::excelParser, excelDir);
        Side yaml = new Side("YAML", ParserComparison::yamlParser, yamlDir.toString());
        // 本体の Excel 用のパーサは、取得元パスとリソース名をキーに読み込み結果を溜めるので、解釈しない組の
        // Excel の側は、別のディレクトリに写したブックから読む（同じパスから読むと、解釈する組の結果が返る）。
        Path excelKeepingNotationDir = folder.newFolder("excel-keeping-notation").toPath().toAbsolutePath();
        copyBookDirectory(book, excelKeepingNotationDir);
        Side excelKeepingNotation = new Side("Excel（文字列を作る記法を解釈しない）",
                ParserComparison::excelParserKeepingCharacterNotation, excelKeepingNotationDir.toString());
        Side yamlKeepingNotation = new Side("YAML（文字列を作る記法を解釈しない）",
                ParserComparison::yamlParserKeepingCharacterNotation, yamlDir.toString());
        List<String> differences = new ArrayList<>();
        List<String> sheets = NtfTestData.sheetNames(book);
        assertThat("ブックに無いシート名として使う名前のシートがある", sheets, not(hasItem(ParserComparison.MISSING_SHEET)));
        assertThat("変換ツールが読めないシートとして登録したが、ブックに無いシート",
                missing(unconvertible.keySet(), sheets), is(Collections.<String>emptyList()));
        boolean converted = false;
        Map<String, Set<Block>> comparedBlocks = new HashMap<>();
        for (String sheet : sheets) {
            String resource = bookName + "/" + sheet;
            if (unconvertible.containsKey(sheet)) {
                assertUnconvertible(excelDir, resource, unconvertible.get(sheet), excel);
                continue;
            }
            converted = true;
            for (RegisteredBlock block : blocks) {
                if (block.removedBeforeConversion() && block.resource.equals(resource)) {
                    assertConverterFails(excelDir, resource, block.converterFailure);
                }
            }
            comparedBlocks.put(resource, ParserComparison.compareSheet(excelDir, resource, excel, yaml,
                    NtfTestData.ofSheet(blocks, resource), differences));
            // 記法を実際の値に変えて書く変換を見つけるため、解釈しない組でも比べる（比べるブロックは解釈する組と
            // 同じなので、戻り値は使わない）。
            ParserComparison.compareSheet(excelDir, resource, excelKeepingNotation, yamlKeepingNotation,
                    NtfTestData.ofSheet(blocks, resource), differences);
            compareBlockLists(resource, copyDir, yamlDir, differences);
        }
        if (converted) {
            ParserComparison.compareMissingSheet(bookName, excelDir, excel, yaml, differences);
        }
        for (RegisteredBlock block : blocks) {
            if (!comparedBlocks.getOrDefault(block.resource, Collections.<Block>emptySet()).contains(block.block)) {
                differences.add("期待を登録したが、比べなかったブロック: " + block);
            }
        }
        assertThat("パーサの戻り値が期待と違うブロック、存在の判定が期待と違うシート、比べなかったブロックの登録、"
                        + "ブロックの一覧の違い:\n" + String.join("\n", differences),
                differences.size(), is(0));
    }

    /**
     * 変換に渡したブックの写し（行を消すものとして登録したブロックの行は、消してある）のブロックの一覧と、変換した
     * YAML のブロックの一覧を比べ、違いがあれば足す（{@link ParserComparison#compareBlockLists}）。
     * YAML からブロックの一覧を作れない場合（対応表に無いセクションがある場合を含む）は、そのことを違いとして足して
     * 戻る。呼ぶ側は、ほかのシートを比べ続ける。
     *
     * @param resource    リソース名
     * @param copyDir     変換に渡したブックの写しのディレクトリ
     * @param yamlDir     変換した YAML のディレクトリ
     * @param differences 違いを足す一覧
     */
    private static void compareBlockLists(String resource, Path copyDir, Path yamlDir, List<String> differences) {
        Set<Block> yamlBlocks;
        try {
            yamlBlocks = ParserComparison.yamlBlocks(yamlDir.toString(), resource);
        } catch (RuntimeException e) {
            differences.add(resource + " YAML からブロックの一覧を作れない: " + e
                    + "（根本の原因: " + ParserComparison.rootCause(e) + "）");
            return;
        }
        ParserComparison.compareBlockLists(resource,
                ParserComparison.excelBlocks(copyDir.toString(), resource), yamlBlocks, differences);
    }

    /**
     * 登録したシートのうち、ブックに無いものを返す。
     *
     * @param registered 登録したシート名
     * @param sheets     ブックのシート名
     * @return ブックに無いシート名
     */
    private static List<String> missing(Set<String> registered, List<String> sheets) {
        List<String> missing = new ArrayList<>(registered);
        missing.removeAll(sheets);
        return missing;
    }

    /**
     * ブックのあるディレクトリの直下のファイル（ブックと、{@code ${binaryFile:相対パス}} の参照先を含む）を、
     * すべて別のディレクトリに写す。
     *
     * <p>
     * 参照先には、Excel のブックもある（例: {@code ${binaryFile:BasicTestDataParserTest.xls}}）ので、ファイルの種類で
     * 絞らずに、すべて写す。サブディレクトリのファイルは写さない（本体のテストデータの写しには、サブディレクトリの
     * ファイルを参照するデータが無い）。
     * </p>
     *
     * @param book ブック
     * @param to   写す先のディレクトリ
     * @throws IOException 入出力エラー
     */
    private static void copyBookDirectory(Path book, Path to) throws IOException {
        try (Stream<Path> siblings = Files.list(book.getParent())) {
            for (Path sibling : siblings.filter(Files::isRegularFile).collect(Collectors.toList())) {
                Files.copy(sibling, to.resolve(sibling.getFileName()));
            }
        }
    }

    /**
     * ブックを YAML へ変換する。変換は、Maven プラグインと同じく、システムリポジトリに何も置かずに行う。
     *
     * <p>
     * {@code ${binaryFile:相対パス}} は読み込み元のディレクトリを起点に解決されるため、ブックと同じディレクトリにある
     * ファイルを、変換したあとで変換先のディレクトリにも写す。サブディレクトリのファイルは写さない
     * （写しには、サブディレクトリのファイルを参照するデータが無い）。
     * </p>
     *
     * @param book          ブック
     * @param in            変換に渡すブックの写しを置くディレクトリ
     * @param unconvertible 変換ツールが読めないシート
     * @param blocks        期待を登録したブロック（変換する前に行を消すものは、ブックの写しから消す）
     * @return 変換先のディレクトリ（YAML 用のパーサの取得元パス）
     * @throws Exception 予期しない例外
     */
    private Path convert(Path book, Path in, Set<String> unconvertible, List<RegisteredBlock> blocks)
            throws Exception {
        Path out = folder.newFolder("out").toPath();
        Path copy = in.resolve(book.getFileName());
        Files.copy(book, copy);
        NtfTestData.removeBlocks(copy, blocks);
        SystemRepository.clear();
        TestDataConverter.convert(new ConversionRequest.Builder()
                .sourceFormat(DataFormat.XLS).targetFormat(DataFormat.YAML)
                .inputPath(in).outputPath(out)
                .excludeSheets(new ArrayList<>(unconvertible))
                .build());
        copyBookDirectory(book, out);
        return out.toAbsolutePath();
    }

    /**
     * 変換ツールでシートを読むと、登録した例外になることを確かめる。
     * 変換は、システムリポジトリに何も置かずに行うので、同じ条件で読む。読んだあとは、既定のディレクティブを置き直す。
     *
     * @param excelDir ブックのディレクトリ
     * @param resource リソース名
     * @param failure  登録した例外
     */
    private static void assertConverterFails(String excelDir, String resource, Failure failure) {
        SystemRepository.clear();
        try {
            new XlsFormatReader().read(excelDir, resource);
            fail("変換ツールが読めないものとして登録しているが、読めた: " + resource);
        } catch (RuntimeException e) {
            Throwable cause = ParserComparison.rootCause(e);
            assertThat("変換ツールで読んだときの根本の原因が、登録した例外に当たらない: " + resource + " " + cause
                    + "（登録した例外: " + failure + "）", failure.matches(cause), is(true));
        } finally {
            ParserComparison.loadDefaultDirectives();
        }
    }

    /**
     * 変換ツールが読めないシートとして登録したシートが、変換ツールで読むと登録した例外になることと、Excel 用のパーサ
     * でも登録した例外になるブロックがあることを確かめる。
     * 本体のテストデータを写し直して読めるようになったら、登録から外す必要がある。
     *
     * @param excelDir ブックのディレクトリ
     * @param resource リソース名
     * @param sheet    変換ツールが読めないシートの登録
     * @param excel    Excel 用のパーサで読む側
     */
    private static void assertUnconvertible(String excelDir, String resource, UnconvertibleSheet sheet, Side excel) {
        assertConverterFails(excelDir, resource, sheet.failure);
        List<Throwable> failures = ParserComparison.failures(excelDir, resource, excel);
        boolean failsAsRegistered = false;
        for (Throwable failure : failures) {
            failsAsRegistered |= sheet.failure.matches(failure);
        }
        assertThat("Excel 用のパーサで読んで、登録した例外になるブロックが無い: " + resource + " " + failures
                + "（登録した例外: " + sheet.failure + "）", failsAsRegistered, is(true));
    }
}
