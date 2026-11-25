package nablarch.test.tool.converter;

import static org.hamcrest.CoreMatchers.hasItem;
import static org.hamcrest.CoreMatchers.instanceOf;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.CoreMatchers.not;
import static org.junit.Assert.assertThat;
import static org.junit.Assert.fail;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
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
import nablarch.test.tool.converter.ParserComparison.Side;
import nablarch.test.tool.converter.xls.XlsFormatReader;

/**
 * NTF 本体（nablarch-testing）のテストデータの Excel を全件 YAML へ変換し、Excel 用のパーサと YAML 用のパーサの
 * 戻り値が同じになることを確かめる。
 *
 * <p>
 * 本体のテストデータの写し（{@link NtfTestData}）のブックごとに、1 つのテストを実行する。
 * 変換前の Excel を Excel 用のパーサ（{@link BasicTestDataParser}）で、変換後の YAML を YAML 用のパーサ
 * （{@link YamlTestDataParser}）で読み、シートごとに比べる。比べ方は {@link ParserComparison} にある。
 * </p>
 *
 * <p>
 * パーサで読むときは、本体のテストと同じ既定のディレクティブをシステムリポジトリに置く。変換は、Maven プラグインと
 * 同じく、システムリポジトリに何も置かずに行う。
 * </p>
 *
 * <p>
 * 変換ツールが読めないシート（{@link NtfTestData#unconvertibleSheets}）は比べない。変換するときに除き、読めないことだけを
 * 確かめる。ブックに無いシート名で存在の判定を確かめる処理（{@link ParserComparison#compareMissingSheet}）は、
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
     * Then : シートのすべてのブロックで、パーサの戻り値が同じになる。存在の判定は、期待する値になる。
     *
     * @throws Exception 予期しない例外
     */
    @Test
    public void excelAndConvertedYamlAreReadTheSame() throws Exception {
        // Given
        Path book = Paths.get(NtfTestData.DIR, bookPath);
        String fileName = book.getFileName().toString();
        String bookName = fileName.substring(0, fileName.lastIndexOf('.'));
        Map<String, Class<? extends Throwable>> unconvertible = NtfTestData.unconvertibleSheets(bookPath);
        Path yamlDir = convert(book, unconvertible.keySet());

        // When / Then
        ParserComparison.loadDefaultDirectives();
        String excelDir = book.getParent().toAbsolutePath().toString();
        Side excel = new Side("Excel", ParserComparison::excelParser, excelDir);
        Side yaml = new Side("YAML", ParserComparison::yamlParser, yamlDir.toString());
        List<String> differences = new ArrayList<>();
        List<String> sheets = NtfTestData.sheetNames(book);
        assertThat("ブックに無いシート名として使う名前のシートがある", sheets, not(hasItem(ParserComparison.MISSING_SHEET)));
        boolean converted = false;
        for (String sheet : sheets) {
            String resource = bookName + "/" + sheet;
            if (unconvertible.containsKey(sheet)) {
                assertUnconvertible(excelDir, resource, unconvertible.get(sheet));
                continue;
            }
            converted = true;
            ParserComparison.compareSheet(excelDir, resource, excel, yaml,
                    NtfTestData.exceptionBlocks(bookPath, resource), differences);
        }
        if (converted) {
            ParserComparison.compareMissingSheet(bookName, excelDir, excel, yaml, differences);
        }
        assertThat("パーサの戻り値が異なるか両方が例外になったブロックと、存在の判定が期待と違うシート:\n"
                        + String.join("\n", differences),
                differences.size(), is(0));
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
     * @param unconvertible 変換ツールが読めないシート
     * @return 変換先のディレクトリ（YAML 用のパーサの取得元パス）
     * @throws IOException 入出力エラー
     */
    private Path convert(Path book, Set<String> unconvertible) throws IOException {
        Path in = folder.newFolder("in").toPath();
        Path out = folder.newFolder("out").toPath();
        Files.copy(book, in.resolve(book.getFileName()));
        SystemRepository.clear();
        TestDataConverter.convert(new ConversionRequest.Builder()
                .sourceFormat(DataFormat.XLS).targetFormat(DataFormat.YAML)
                .inputPath(in).outputPath(out)
                .excludeSheets(new ArrayList<>(unconvertible))
                .build());
        try (Stream<Path> siblings = Files.list(book.getParent())) {
            for (Path sibling : siblings.filter(Files::isRegularFile).collect(Collectors.toList())) {
                Files.copy(sibling, out.resolve(sibling.getFileName()));
            }
        }
        return out.toAbsolutePath();
    }

    /**
     * 変換ツールが読めないシートとして登録したシートが、登録した理由どおりに読めないことを確かめる。
     * 本体のテストデータを写し直して読めるようになったら、登録から外す必要がある。
     *
     * @param excelDir ブックのディレクトリ
     * @param resource リソース名
     * @param cause    読めない原因の例外の型
     */
    private static void assertUnconvertible(String excelDir, String resource, Class<? extends Throwable> cause) {
        SystemRepository.clear();
        try {
            new XlsFormatReader().read(excelDir, resource);
            fail("変換ツールが読めないシートとして登録しているが、読めた: " + resource);
        } catch (RuntimeException e) {
            assertThat("読めない原因: " + resource, ParserComparison.rootCause(e), instanceOf(cause));
        } finally {
            ParserComparison.loadDefaultDirectives();
        }
    }
}
