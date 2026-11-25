package nablarch.test.tool.converter;

import static org.hamcrest.CoreMatchers.hasItem;
import static org.hamcrest.CoreMatchers.instanceOf;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.CoreMatchers.not;
import static org.junit.Assert.assertThat;
import static org.junit.Assert.fail;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.UnsupportedCharsetException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

import nablarch.core.repository.SystemRepository;
import nablarch.test.FixedSystemTimeProvider;
import nablarch.test.core.db.BasicDefaultValues;
import nablarch.test.core.db.DbInfo;
import nablarch.test.core.db.TableData;
import nablarch.test.core.file.DataFile;
import nablarch.test.core.file.FixedLengthFile;
import nablarch.test.core.messaging.MessagePool;
import nablarch.test.core.messaging.MessagePoolInspector;
import nablarch.test.core.messaging.RequestTestingMessagePool;
import nablarch.test.core.reader.BasicTestDataParser;
import nablarch.test.core.reader.DataType;
import nablarch.test.core.reader.FrameworkOracle;
import nablarch.test.core.reader.PoiXlsReader;
import nablarch.test.core.reader.YamlTestDataParser;
import nablarch.test.core.util.interpreter.DateTimeInterpreter;
import nablarch.test.core.util.interpreter.LineSeparatorInterpreter;
import nablarch.test.core.util.interpreter.NullInterpreter;
import nablarch.test.core.util.interpreter.QuotationTrimmer;
import nablarch.test.core.util.interpreter.TestDataInterpreter;
import nablarch.test.tool.converter.reader.GroupIdNotation;
import nablarch.test.tool.converter.xls.XlsFormatReader;

/**
 * NTF 本体（nablarch-testing）のテストデータの Excel を全件 YAML へ変換し、Excel 用のパーサと YAML 用のパーサの
 * 戻り値が同じになることを確かめる。
 *
 * <p>
 * 本体のテストデータの写しを {@value #NTF_TEST_DATA} に置き、ブックごとに 1 つのテストとして実行する
 * （写し元と写し直す手順は README の「NTF 本体のテストデータの写し」）。
 * 変換前の Excel を Excel 用のパーサ（{@link BasicTestDataParser}）で、変換後の YAML を YAML 用のパーサ
 * （{@link YamlTestDataParser}）で読み、シートのすべてのブロックについて、パーサの公開 API の戻り値を比べる。
 * 電文は、本文に加えて、{@code MESSAGE} の FW 制御ヘッダと、同期応答メッセージ送信の電文のリクエスト ID も比べる。
 * </p>
 *
 * <p>
 * あわせて、存在の判定（{@code isResourceExisting}・{@code isDataSectionExisting}）を、両方のパーサで確かめる。
 * Excel と YAML を互いに比べるのではなく、それぞれを期待する値と比べる。変換したシートでは、2 つの判定がどちらも
 * {@code true} になることを確かめる。ブックに無いシート名（{@value #MISSING_SHEET}）でも 1 回確かめ、
 * {@code isDataSectionExisting} だけが {@code false} になることを確かめる。
 * 無いシート名での確認は、変換したシートが 1 つも無いブックでは行わない。YAML の入れ物ディレクトリができず、
 * YAML 用のパーサの {@code isResourceExisting} が {@code false} になるためである。
 * </p>
 *
 * <p>
 * 比べるブロックの一覧は、変換ツールを通さずに作る。シートの各行の先頭のセルを、本体と同じく
 * 「データタイプ[グループ ID]=識別子」の形で読む（{@link Header}）。変換ツールがブロックを読み落としても、
 * 比べるブロックからは落ちないようにするためである。
 * </p>
 *
 * <p>
 * パーサの設定は、利用者が使う設定（nablarch-testing-default-configuration の {@code test-data-interpreter.xml} と、
 * 解説書の YAML 形式の設定）に合わせる。
 * Excel 用のパーサには {@code null} 記法・引用符記法・日時の記法・改行記法を解釈するインタープリタを、
 * YAML 用のパーサには日時の記法を解釈するインタープリタだけを渡す。日時の記法は、システム日時を固定して解釈する。
 * 乱数を作る記法（{@code ${半角数字,5}} など）を解釈するインタープリタは、両方に渡さない。値が毎回変わり、
 * 比べられないためである。{@code ${binaryFile:相対パス}} を解決するインタープリタは、どちらのパーサも自分で先頭に追加する。
 * </p>
 *
 * <p>
 * パーサで読むときは、本体のテストと同じ既定のディレクティブ（{@code defaultDirectives} など）をシステムリポジトリに
 * 置く。変換は、Maven プラグインと同じく、システムリポジトリに何も置かずに行う。
 * 期待値のテーブルのうち、データベースのカラムで補完するもの（{@code EXPECTED_COMPLETE_TABLE}）は、両方のパーサに
 * 同じ {@link DbInfo}（{@link SheetDbInfo}）を渡して、補完した結果まで比べる。
 * </p>
 *
 * <p>
 * 次のものは比べない。
 * </p>
 * <ul>
 *   <li>変換ツールが読めないシート（{@link #UNCONVERTIBLE_SHEETS}）。変換するときに除き、読めないことだけを確かめる。</li>
 *   <li>行が 0 件のテーブルのカラム名（{@link #tables(List)}）。YAML 形式は行のキーでカラム名を決めるため、
 *       行が 0 件のテーブルはカラム名を持たない。</li>
 * </ul>
 *
 * <p>
 * 両方のパーサが例外になったブロックは、一致とはみなさず、失敗にする。中身を比べられていないためである。
 * 本体も例外にする異常系のテストデータのブロックだけは、理由とあわせて登録し（{@link #EXCEPTION_BLOCKS}）、
 * 両方のパーサが登録した型の例外になることを確かめる。
 * </p>
 */
@RunWith(Parameterized.class)
public class NtfTestDataExcelToYamlTest {

    /** 本体のテストデータの写しを置いたディレクトリ（カレントディレクトリからの相対パス）。 */
    static final String NTF_TEST_DATA = "src/test/resources/nablarch/test/tool/converter/ntf-testdata";

    /** 存在の判定を比べるときに使う、ブックに無いシート名。 */
    private static final String MISSING_SHEET = "存在しないシート";

    /**
     * 変換ツールが読めないシート（ブックの、{@value #NTF_TEST_DATA} からの相対パス → シート名 → 読めない原因の例外の型）。
     *
     * <ul>
     *   <li>{@code test*DuplicateName}: 1 つのレコードにフィールド名が重複している。本体も例外にする異常系のテストデータである。</li>
     *   <li>{@code RM11AC0297/message}: 文字コードに存在しない名前（{@code hoge}）を書いている。本体も例外にする異常系のテストデータである。</li>
     *   <li>{@code MessageParserTest/testParse}: フィールドの型を記号（{@code X}）で書いている。本体のテストが専用の型の
     *       変換表（{@code convertorSetting.xml}）を読み込んだときだけ読める。</li>
     *   <li>{@code MessageParserTest/testParseAddFields}: FW 制御ヘッダに項目（{@code addFields}）を足している。本体のテストが
     *       専用の FW 制御ヘッダの定義（{@code reader.xml}）を読み込んだときだけ読める。定義が無いと、足した項目から後ろが
     *       ずれて読まれ、型を変換できずに例外になる。</li>
     * </ul>
     */
    private static final Map<String, Map<String, Class<? extends Throwable>>> UNCONVERTIBLE_SHEETS = new HashMap<>();

    static {
        unconvertible("java/nablarch/test/core/file/FileSupportTest.xls", IllegalArgumentException.class,
                "testFixedDuplicateName", "testVariableDuplicateName");
        unconvertible("java/nablarch/test/core/file/FileSupportWithDbLessTestDataParserTest.xls",
                IllegalArgumentException.class, "testFixedDuplicateName", "testVariableDuplicateName");
        unconvertible("java/nablarch/test/core/messaging/data/RM11AC0297.xls",
                UnsupportedCharsetException.class, "message");
        unconvertible("java/nablarch/test/core/messaging/MessageParserTest.xls", IllegalArgumentException.class,
                "testParse", "testParseAddFields");
    }

    /**
     * 両方のパーサが例外になる、異常系のテストデータのブロック
     * （ブックの、{@value #NTF_TEST_DATA} からの相対パス・リソース名・問い合わせ → 原因の例外の型）。
     *
     * <ul>
     *   <li>{@code RM11AC0206/message}・{@code RM11AC0207/message} の要求電文の本文: フィールドの長さに数値でない値
     *       （{@code -}）を書き、長さを求めるためのデータ行が無い。応答の本文をフォーマット定義で変換できない場合の、本体のテスト
     *       （{@code MockMessagingClientTest#testInvalidFormatWith404}・{@code testInvalidFormat}）のテストデータである。</li>
     * </ul>
     */
    private static final Map<String, Class<? extends Throwable>> EXCEPTION_BLOCKS = new HashMap<>();

    static {
        EXCEPTION_BLOCKS.put("java/nablarch/test/core/messaging/data/RM11AC0206.xls RM11AC0206/message "
                + "EXPECTED_REQUEST_BODY_MESSAGES groupId=[] id=[RM11AC0206]", NumberFormatException.class);
        EXCEPTION_BLOCKS.put("java/nablarch/test/core/messaging/data/RM11AC0207.xls RM11AC0207/message "
                + "EXPECTED_REQUEST_BODY_MESSAGES groupId=[] id=[RM11AC0207]", NumberFormatException.class);
    }

    /**
     * 変換ツールが読めないシートを登録する。
     *
     * @param book   ブックの、{@value #NTF_TEST_DATA} からの相対パス
     * @param cause  読めない原因の例外の型
     * @param sheets シート名
     */
    private static void unconvertible(String book, Class<? extends Throwable> cause, String... sheets) {
        Map<String, Class<? extends Throwable>> map =
                UNCONVERTIBLE_SHEETS.computeIfAbsent(book, key -> new LinkedHashMap<>());
        for (String sheet : sheets) {
            map.put(sheet, cause);
        }
    }

    /**
     * 本体のテストデータの写しにあるブックを、相対パスの順に返す。
     *
     * @return ブックの、{@value #NTF_TEST_DATA} からの相対パス
     * @throws IOException 入出力エラー
     */
    @Parameters(name = "{0}")
    public static List<Object[]> books() throws IOException {
        Path root = Paths.get(NTF_TEST_DATA);
        try (Stream<Path> paths = Files.walk(root)) {
            return paths.filter(NtfTestDataExcelToYamlTest::isBook)
                    .map(p -> root.relativize(p).toString().replace('\\', '/'))
                    .sorted()
                    .map(p -> new Object[] {p})
                    .collect(Collectors.toList());
        }
    }

    /** 一時ディレクトリ */
    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    /** ブックの、{@value #NTF_TEST_DATA} からの相対パス */
    private final String bookPath;

    /**
     * コンストラクタ。
     *
     * @param bookPath ブックの、{@value #NTF_TEST_DATA} からの相対パス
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
        Path book = Paths.get(NTF_TEST_DATA, bookPath);
        String fileName = book.getFileName().toString();
        String bookName = fileName.substring(0, fileName.lastIndexOf('.'));
        Map<String, Class<? extends Throwable>> unconvertible =
                UNCONVERTIBLE_SHEETS.getOrDefault(bookPath, Collections.<String, Class<? extends Throwable>>emptyMap());
        Path yamlDir = convert(book, unconvertible.keySet());

        // When / Then
        loadDefaultDirectives();
        String excelDir = book.getParent().toAbsolutePath().toString();
        List<String> differences = new ArrayList<>();
        List<String> sheets = sheetNames(book);
        assertThat("ブックに無いシート名として使う名前のシートがある", sheets, not(hasItem(MISSING_SHEET)));
        boolean converted = false;
        for (String sheet : sheets) {
            String resource = bookName + "/" + sheet;
            if (unconvertible.containsKey(sheet)) {
                assertUnconvertible(excelDir, resource, unconvertible.get(sheet));
                continue;
            }
            converted = true;
            List<Header> headers = Header.scan(excelDir, resource);
            SheetDbInfo dbInfo = new SheetDbInfo(excelDir, resource, headers);
            BasicTestDataParser excelParser = excelParser(dbInfo);
            BasicTestDataParser yamlParser = yamlParser(dbInfo);
            compareExistence(excelParser, excelDir, yamlParser, yamlDir.toString(), resource, true, differences);
            Set<String> queries = new LinkedHashSet<>();
            for (Header header : headers) {
                Query query = new Query(header);
                if (!queries.add(query.toString())) {
                    continue;
                }
                String fromExcel = query.read(excelParser, excelDir, resource);
                String fromYaml = query.read(yamlParser, yamlDir.toString(), resource);
                Class<? extends Throwable> expectedCause = EXCEPTION_BLOCKS.get(bookPath + " " + resource + " " + query);
                boolean same = fromExcel.equals(fromYaml);
                boolean asRegistered = expectedCause == null
                        ? !fromExcel.startsWith(Query.EXCEPTION)
                        : fromExcel.endsWith(" caused by " + expectedCause.getName());
                if (!same || !asRegistered) {
                    differences.add(resource + " " + query + "\n  Excel: " + fromExcel + "\n  YAML : " + fromYaml);
                }
            }
        }
        if (converted) {
            String missing = bookName + "/" + MISSING_SHEET;
            SheetDbInfo noTables = new SheetDbInfo(excelDir, missing, Collections.<Header>emptyList());
            compareExistence(excelParser(noTables), excelDir, yamlParser(noTables), yamlDir.toString(), missing, false,
                    differences);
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
     * 本体のテスト（nablarch-testing の {@code unit-test.xml}）と同じ既定のディレクティブを、システムリポジトリに置く。
     */
    private static void loadDefaultDirectives() {
        final Map<String, Object> components = new HashMap<>();
        components.put("defaultDirectives", Collections.singletonMap("text-encoding", "Windows-31J"));
        components.put("fixedLengthDirectives", Collections.singletonMap("record-separator", "NONE"));
        Map<String, String> variable = new HashMap<>();
        variable.put("quoting-delimiter", "\"");
        variable.put("record-separator", "CRLF");
        components.put("variableLengthDirectives", variable);
        SystemRepository.load(() -> components);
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
            assertThat("読めない原因: " + resource, rootCause(e), instanceOf(cause));
        } finally {
            loadDefaultDirectives();
        }
    }

    /**
     * 存在の判定（{@code isResourceExisting}・{@code isDataSectionExisting}）を、Excel 用と YAML 用のパーサで確かめる。
     * どちらかのパーサの判定が期待する値と違えば、違いとして足す。
     * なお、Excel 用のパーサの {@code isResourceExisting} は、前に判定したブックを覚えていて、同じブックなら
     * ファイルを見ずに {@code true} を返す（本体の {@code PoiXlsReader}）。違いを見つけるのに効くのは、主に YAML 用の
     * パーサの判定である。
     *
     * @param excelParser Excel 用のパーサ
     * @param excelDir    ブックのディレクトリ
     * @param yamlParser  YAML 用のパーサ
     * @param yamlDir     変換先のディレクトリ
     * @param resource    リソース名
     * @param sheetExists シートがブックにあるか
     * @param differences 違いを足す一覧
     */
    private static void compareExistence(BasicTestDataParser excelParser, String excelDir,
                                         BasicTestDataParser yamlParser, String yamlDir,
                                         String resource, boolean sheetExists, List<String> differences) {
        String expected = existence(true, sheetExists);
        String fromExcel = existence(excelParser.isResourceExisting(excelDir, resource),
                excelParser.isDataSectionExisting(excelDir, resource));
        String fromYaml = existence(yamlParser.isResourceExisting(yamlDir, resource),
                yamlParser.isDataSectionExisting(yamlDir, resource));
        if (!fromExcel.equals(expected) || !fromYaml.equals(expected)) {
            differences.add(resource + " 存在の判定（期待する値: " + expected + "）\n  Excel: " + fromExcel
                    + "\n  YAML : " + fromYaml);
        }
    }

    /**
     * 存在の判定の結果を、比べるための文字列にする。
     *
     * @param resourceExisting    {@code isResourceExisting} の結果
     * @param dataSectionExisting {@code isDataSectionExisting} の結果
     * @return 比べるための文字列
     */
    private static String existence(boolean resourceExisting, boolean dataSectionExisting) {
        return "isResourceExisting=" + resourceExisting + " isDataSectionExisting=" + dataSectionExisting;
    }

    /**
     * 例外の根本の原因を返す。
     *
     * @param e 例外
     * @return 根本の原因
     */
    private static Throwable rootCause(Throwable e) {
        Throwable cause = e;
        while (cause.getCause() != null) {
            cause = cause.getCause();
        }
        return cause;
    }

    /**
     * ブックのシート名を、ブックに並んだ順に返す。
     *
     * @param book ブック
     * @return シート名
     * @throws Exception 予期しない例外
     */
    private static List<String> sheetNames(Path book) throws Exception {
        try (InputStream in = Files.newInputStream(book)) {
            Workbook workbook = WorkbookFactory.create(in);
            List<String> names = new ArrayList<>();
            for (int i = 0; i < workbook.getNumberOfSheets(); i++) {
                names.add(workbook.getSheetName(i));
            }
            return names;
        }
    }

    /**
     * Excel のブックか（拡張子が {@code .xls}・{@code .xlsx}）を判定する。
     *
     * @param path パス
     * @return Excel のブックの場合は {@code true}
     */
    private static boolean isBook(Path path) {
        String name = path.getFileName().toString();
        return name.endsWith(".xls") || name.endsWith(".xlsx");
    }

    /**
     * 日時の記法を解釈するインタープリタを、システム日時を固定して作る（{@code test-data-interpreter.config} と同じ {@code setUpDateTime}）。
     *
     * @return インタープリタ
     */
    private static DateTimeInterpreter dateTimeInterpreter() {
        FixedSystemTimeProvider systemTime = new FixedSystemTimeProvider();
        systemTime.setFixedDate("20261124123456");
        DateTimeInterpreter interpreter = new DateTimeInterpreter();
        interpreter.setSystemTimeProvider(systemTime);
        interpreter.setSetUpDateTime("1970-01-01 09:00:00.0");
        return interpreter;
    }

    /**
     * Excel 用のパーサを、{@code test-data-interpreter.xml} の設定（乱数を作る記法を除く）と同じ形で組み立てる。
     *
     * @param dbInfo データベースの情報
     * @return パーサ
     */
    private static BasicTestDataParser excelParser(DbInfo dbInfo) {
        BasicTestDataParser parser = new BasicTestDataParser();
        parser.setTestDataReader(new PoiXlsReader());
        parser.setDbInfo(dbInfo);
        parser.setDefaultValues(new BasicDefaultValues());
        parser.setInterpreters(Arrays.<TestDataInterpreter>asList(new NullInterpreter(), new QuotationTrimmer(),
                dateTimeInterpreter(), new LineSeparatorInterpreter()));
        return parser;
    }

    /**
     * YAML 用のパーサを、解説書の YAML 形式の設定（乱数を作る記法を除く）と同じ形で組み立てる。
     *
     * @param dbInfo データベースの情報
     * @return パーサ
     */
    private static BasicTestDataParser yamlParser(DbInfo dbInfo) {
        YamlTestDataParser parser = new YamlTestDataParser();
        parser.setDbInfo(dbInfo);
        parser.setDefaultValues(new BasicDefaultValues());
        parser.setInterpreters(Collections.<TestDataInterpreter>singletonList(dateTimeInterpreter()));
        return parser;
    }

    /**
     * テーブルの一覧を、比べるための文字列にする。
     *
     * <p>
     * 行が 0 件のテーブルは、カラム名を文字列に含めない。YAML 形式は行のキーでカラム名を決めるため、行が 0 件のテーブルは
     * カラム名を持たない（Excel 形式ではカラム名の行だけを書ける）。形式の違いであり、どちらも「行が 0 件」の意味は同じである。
     * </p>
     *
     * @param tables テーブルの一覧
     * @return 比べるための文字列
     */
    static String tables(List<TableData> tables) {
        List<TableData> normalized = new ArrayList<>();
        for (TableData table : tables) {
            if (table.size() == 0) {
                TableData empty = new TableData();
                empty.setTableName(table.getTableName());
                empty.setColumnNames(new String[0]);
                normalized.add(empty);
            } else {
                normalized.add(table);
            }
        }
        return FrameworkReadDump.tables(normalized);
    }

    /**
     * ファイル・電文の一覧を、値と値以外（ディレクティブ・レコード種別・型・長さ）を合わせた文字列にする。
     *
     * @param files ファイル・電文の一覧
     * @return 比べるための文字列
     */
    private static String files(List<? extends DataFile> files) {
        return FrameworkReadDump.files(files) + FrameworkReadDump.fileLayouts(files);
    }

    /**
     * 電文の一覧を、リクエスト ID・FW 制御ヘッダ・本文の値・本文の値以外を合わせた文字列にする。
     *
     * <p>
     * リクエスト ID は、同期応答メッセージ送信の電文で、本体が電文を選ぶのに使う（{@code MESSAGE} の電文では {@code null}）。
     * FW 制御ヘッダは、{@code MESSAGE} の電文だけが持つ（同期応答メッセージ送信の電文は、どちらのパーサでも空）。
     * </p>
     *
     * @param pools 電文の一覧
     * @return 比べるための文字列
     */
    private static String messages(List<? extends MessagePool> pools) {
        StringBuilder sb = new StringBuilder();
        List<FixedLengthFile> bodies = new ArrayList<>();
        for (MessagePool pool : pools) {
            if (pool instanceof RequestTestingMessagePool) {
                sb.append("requestId=").append(((RequestTestingMessagePool) pool).getRequestId()).append('\n');
            }
            sb.append("fwHeader=").append(new TreeMap<>(MessagePoolInspector.fwHeaderOf(pool))).append('\n');
            bodies.add(MessagePoolInspector.sourceOf(pool));
        }
        return sb.append(files(bodies)).toString();
    }

    /**
     * シートの各行の先頭のセルに書かれたブロックの見出し（「データタイプ[グループ ID]=識別子」）。
     *
     * <p>
     * 変換ツールを通さずに、本体のパーサと同じ規則で見出しを読む。本体は、先頭のセルがデータタイプ名で始まるかで
     * データタイプを決め（宣言順に前方一致で試す）、識別子を最初の {@code =} より後ろとする。グループ ID は、
     * データタイプ名に続く {@code [} と {@code ]=} の間とする。
     * データタイプ名で始まるのに見出しの形で読めないセルがあれば、そのブロックが比べる対象から気づかれずに漏れないよう、
     * テストを失敗にする。
     * </p>
     */
    private static final class Header {

        /** データタイプ（本体と同じく宣言順。見出しにならない {@link DataType#DEFAULT} は除く） */
        private static final List<DataType> TYPES = Arrays.stream(DataType.values())
                .filter(type -> type != DataType.DEFAULT)
                .collect(Collectors.toList());

        /** データタイプ */
        final DataType type;

        /** グループ ID（括弧を付けない値。指定なしは空文字） */
        final String groupId;

        /** 識別子 */
        final String id;

        /**
         * コンストラクタ。
         *
         * @param type    データタイプ
         * @param groupId グループ ID
         * @param id      識別子
         */
        private Header(DataType type, String groupId, String id) {
            this.type = type;
            this.groupId = groupId;
            this.id = id;
        }

        /**
         * シートの見出しを、上から順に読む。
         *
         * @param dir      ブックのディレクトリ
         * @param resource リソース名
         * @return 見出しの一覧
         */
        static List<Header> scan(String dir, String resource) {
            PoiXlsReader reader = new PoiXlsReader();
            reader.setUseCache(false);
            reader.open(dir, resource);
            try {
                List<Header> headers = new ArrayList<>();
                for (List<String> line = reader.readLine(); line != null; line = reader.readLine()) {
                    Header header = line.isEmpty() ? null : parse(line.get(0), resource);
                    if (header != null) {
                        headers.add(header);
                    }
                }
                return headers;
            } finally {
                reader.close();
            }
        }

        /**
         * 先頭のセルを見出しとして読む。
         *
         * @param cell     先頭のセル
         * @param resource リソース名（失敗のメッセージに使う）
         * @return 見出し。データタイプ名で始まらないセルの場合は {@code null}
         */
        private static Header parse(String cell, String resource) {
            if (cell == null) {
                return null;
            }
            for (DataType type : TYPES) {
                if (!cell.startsWith(type.getName())) {
                    continue;
                }
                String rest = cell.substring(type.getName().length());
                int equals = cell.indexOf('=');
                if (rest.startsWith("=")) {
                    return new Header(type, "", cell.substring(equals + 1));
                }
                int close = rest.indexOf("]=");
                if (rest.startsWith("[") && close > 0) {
                    return new Header(type, rest.substring(1, close), cell.substring(equals + 1));
                }
                fail("データタイプ名で始まるが、見出しの形で読めないセル: " + resource + " [" + cell + "]");
            }
            return null;
        }
    }

    /**
     * 1 つのブロックに対して、パーサの公開 API を呼ぶ問い合わせ。
     *
     * <p>
     * パーサの API は、ブロックのデータタイプと 1 対 1 に対応しない。{@code EXPECTED_TABLE} と
     * {@code EXPECTED_COMPLETE_TABLE} は同じ API で、固定長と可変長のファイルも同じ API で取得するため、
     * それぞれ 1 つの問い合わせにまとめる。
     * </p>
     *
     * <p>
     * 同期応答メッセージ送信の電文は、本体と同じ API で問い合わせる。グループ ID のあるものは、リクエスト単体テスト
     * （{@code RequestTestingSendSyncSupport}）と同じく {@code getSendSyncMessage} で、グループ ID のないものは、
     * 取引単体テスト（{@code SendSyncSupport}）と同じく {@code getMessageWithoutCache} でリクエスト ID を指定して問い合わせる。
     * </p>
     */
    private static final class Query {

        /** 例外になった場合の戻り値の先頭 */
        static final String EXCEPTION = "exception ";

        /** 問い合わせに使うデータタイプ */
        private final DataType type;

        /** グループ ID（括弧を付けない値。指定なしは空文字） */
        private final String groupId;

        /** 識別子（{@code LIST_MAP} と電文だけが使う。ほかは空文字） */
        private final String id;

        /**
         * 見出しから問い合わせを作る。
         *
         * @param header 見出し
         */
        Query(Header header) {
            this.type = queryType(header.type);
            this.groupId = type == DataType.LIST_MAP || type == DataType.MESSAGE ? "" : header.groupId;
            this.id = type == DataType.LIST_MAP || type == DataType.MESSAGE || isSendSyncWithoutGroup(type, groupId)
                    ? header.id : "";
        }

        /**
         * グループ ID のない、同期応答メッセージ送信の電文か（取引単体テストの電文か）を判定する。
         *
         * @param type    問い合わせに使うデータタイプ
         * @param groupId グループ ID
         * @return グループ ID のない同期応答メッセージ送信の電文の場合は {@code true}
         */
        private static boolean isSendSyncWithoutGroup(DataType type, String groupId) {
            switch (type) {
                case EXPECTED_REQUEST_HEADER_MESSAGES:
                case EXPECTED_REQUEST_BODY_MESSAGES:
                case RESPONSE_HEADER_MESSAGES:
                case RESPONSE_BODY_MESSAGES:
                    return groupId.isEmpty();
                default:
                    return false;
            }
        }

        /**
         * 問い合わせに使うデータタイプを返す。
         *
         * @param type ブロックのデータタイプ
         * @return 問い合わせに使うデータタイプ
         */
        private static DataType queryType(DataType type) {
            switch (type) {
                case EXPECTED_COMPLETED:
                    return DataType.EXPECTED_TABLE_DATA;
                case SETUP_VARIABLE:
                    return DataType.SETUP_FIXED;
                case EXPECTED_VARIABLE:
                    return DataType.EXPECTED_FIXED;
                default:
                    return type;
            }
        }

        /**
         * パーサに問い合わせ、戻り値を比べるための文字列にする。
         * パーサが例外になった場合は、例外の型と原因の型を文字列にする（メッセージはファイルのパスなど、形式によって
         * 異なる情報を含むため比べない）。戻り値を文字列にする処理の例外は、受け止めずにテストの失敗にする。
         *
         * @param parser   パーサ
         * @param dir      取得元パス（Excel のブック、または YAML のあるディレクトリ）
         * @param resource リソース名
         * @return 戻り値を表す文字列
         */
        String read(BasicTestDataParser parser, String dir, String resource) {
            Object result;
            try {
                result = fetch(parser, dir, resource);
            } catch (RuntimeException e) {
                return EXCEPTION + e.getClass().getName() + " caused by " + rootCause(e).getClass().getName();
            }
            return dump(result);
        }

        /**
         * パーサの公開 API を呼ぶ。
         *
         * @param parser   パーサ
         * @param dir      取得元パス（Excel のブック、または YAML のあるディレクトリ）
         * @param resource リソース名
         * @return パーサの戻り値
         */
        private Object fetch(BasicTestDataParser parser, String dir, String resource) {
            String[] group = groupId.isEmpty() ? new String[0] : new String[] {groupId};
            switch (type) {
                case SETUP_TABLE_DATA:
                    return parser.getSetupTableData(dir, resource, group);
                case EXPECTED_TABLE_DATA:
                    return parser.getExpectedTableData(dir, resource, group);
                case LIST_MAP:
                    return parser.getListMap(dir, resource, id);
                case SETUP_FIXED:
                    return parser.getSetupFile(dir, resource, group);
                case EXPECTED_FIXED:
                    return parser.getExpectedFile(dir, resource, group);
                case MESSAGE:
                    return parser.getMessage(dir, resource, id);
                case EXPECTED_REQUEST_HEADER_MESSAGES:
                case EXPECTED_REQUEST_BODY_MESSAGES:
                case RESPONSE_HEADER_MESSAGES:
                case RESPONSE_BODY_MESSAGES:
                    if (groupId.isEmpty()) {
                        return Collections.singletonList(parser.getMessageWithoutCache(dir, resource, type, id));
                    }
                    // RequestTestingSendSyncSupport と同じく、括弧を付けたグループ ID で問い合わせる。
                    return parser.getSendSyncMessage(dir, resource, GroupIdNotation.format(groupId), type);
                default:
                    throw new IllegalArgumentException("unsupported data type: " + type);
            }
        }

        /**
         * パーサの戻り値を、比べるための文字列にする。
         *
         * @param result パーサの戻り値
         * @return 比べるための文字列
         */
        @SuppressWarnings("unchecked")
        private String dump(Object result) {
            switch (type) {
                case SETUP_TABLE_DATA:
                case EXPECTED_TABLE_DATA:
                    return tables((List<TableData>) result);
                case LIST_MAP:
                    return FrameworkReadDump.listMap((List<Map<String, String>>) result);
                case SETUP_FIXED:
                case EXPECTED_FIXED:
                    return files((List<DataFile>) result);
                case MESSAGE:
                    return result == null ? "null" : messages(Collections.singletonList((MessagePool) result));
                default:
                    if (result == null) {
                        return "null";
                    }
                    List<MessagePool> pools = new ArrayList<>();
                    for (MessagePool pool : (List<? extends MessagePool>) result) {
                        if (pool == null) {
                            return "null";
                        }
                        pools.add(pool);
                    }
                    return messages(pools);
            }
        }

        @Override
        public String toString() {
            return type + " groupId=[" + groupId + "] id=[" + id + "]";
        }
    }

    /**
     * シートに書かれたテーブルのカラムを、データベースのカラムとして返す {@link DbInfo}。
     *
     * <p>
     * データベースのカラムで補完する期待値のテーブルを読むために、両方のパーサに同じものを渡す。
     * カラムは、変換ツールを通さずに、本体のパーサ（{@link FrameworkOracle}）で Excel から読む。
     * どのテーブルにも、シートに書かれていないカラム（{@value #EXTRA_COLUMN}）を 1 つ足し、補完が起きるようにする。
     * カラムは、どれも長さ 10 の文字列のカラムとして扱う。
     * </p>
     */
    private static final class SheetDbInfo implements DbInfo {

        /** シートに書かれていない、補完が起きるように足すカラム */
        private static final String EXTRA_COLUMN = "NTF_TEST_DATA_EXTRA_COLUMN";

        /** テーブル名（大文字）→ カラム名（大文字） */
        private final Map<String, Set<String>> columns = new HashMap<>();

        /**
         * シートに書かれたテーブルのカラムを集める。
         *
         * @param dir      ブックのディレクトリ
         * @param resource リソース名
         * @param headers  シートの見出し
         */
        SheetDbInfo(String dir, String resource, List<Header> headers) {
            for (Header header : headers) {
                if (header.type != DataType.SETUP_TABLE_DATA && header.type != DataType.EXPECTED_TABLE_DATA
                        && header.type != DataType.EXPECTED_COMPLETED) {
                    continue;
                }
                for (TableData table : FrameworkOracle.tables(dir, resource,
                        GroupIdNotation.format(header.groupId), header.type)) {
                    Set<String> names = columns.computeIfAbsent(table.getTableName().toUpperCase(),
                            key -> new LinkedHashSet<>());
                    for (String column : table.getColumnNames()) {
                        names.add(column.toUpperCase());
                    }
                }
            }
        }

        @Override
        public String[] getColumns(String tableName) {
            Set<String> names = new LinkedHashSet<>(
                    columns.getOrDefault(tableName.toUpperCase(), Collections.<String>emptySet()));
            names.add(EXTRA_COLUMN);
            return names.toArray(new String[0]);
        }

        @Override
        public String[] getPrimaryKeys(String tableName) {
            return new String[] {getColumns(tableName)[0]};
        }

        @Override
        public int getColumnType(String tableName, String columnName) {
            return Types.VARCHAR;
        }

        @Override
        public boolean isUniqueIndex(String tableName, String columnName) {
            return false;
        }

        @Override
        public int getColumnLength(String tableName, String columnName) {
            return 10;
        }

        @Override
        public boolean isComputedColumn(String tableName, String columnName) {
            return false;
        }

        @Override
        public boolean isNumberTypeColumn(String tableName, String columnName) {
            return false;
        }

        @Override
        public boolean isDateTypeColumn(String tableName, String columnName) {
            return false;
        }

        @Override
        public boolean isBinaryTypeColumn(String tableName, String columnName) {
            return false;
        }

        @Override
        public boolean isBooleanTypeColumn(String tableName, String columnName) {
            return false;
        }
    }
}
