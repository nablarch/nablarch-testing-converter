package nablarch.test.tool.converter;

import static org.hamcrest.CoreMatchers.containsString;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.CoreMatchers.not;
import static org.hamcrest.CoreMatchers.sameInstance;
import static org.junit.Assert.assertThat;
import static org.junit.Assert.fail;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import nablarch.core.repository.SystemRepository;

import org.apache.maven.plugin.MojoExecutionException;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/**
 * FW 制御ヘッダの項目名を変えた電文のテストデータの変換（{@link ConversionRequest.Builder#fwHeaderFields}、
 * {@link ConverterMojo} の {@code fwHeaderFields}）のテストクラス。
 *
 * <p>
 * 電文のテストデータの FW 制御ヘッダに、既定にない項目名（{@code addHeader}）を書いたデータを、
 * Excel→YAML と YAML→Excel の両方向で変換する。項目名を渡さなければ、{@code addHeader} を FW 制御ヘッダの項目名と
 * 認めない。Excel→YAML は、{@code addHeader} をレコードの種別として読んで変換が進み、YAML→Excel は止まる。
 * </p>
 */
public class FwHeaderFieldsConversionTest {

    /** 一時ディレクトリ */
    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    /** 入力ルート */
    private Path in;

    /** 出力ルート */
    private Path out;

    /** テスト前のシステムリポジトリの FW 制御ヘッダの項目名。 */
    private Object savedFwHeaderFields;

    /**
     * 入出力ルートを初期化し、システムリポジトリの FW 制御ヘッダの項目名を無い状態にする。
     *
     * @throws IOException 入出力エラー
     */
    @Before
    public void setUp() throws IOException {
        in = folder.newFolder("in").toPath();
        out = folder.newFolder("out").toPath();
        savedFwHeaderFields = SystemRepository.getObject(FwHeaderFieldsSetting.FW_HEADER_KEY);
        putFwHeaderFields(null);
    }

    /** システムリポジトリの FW 制御ヘッダの項目名を、テスト前の値に戻す。 */
    @After
    public void restoreFwHeaderFields() {
        putFwHeaderFields(savedFwHeaderFields);
    }

    /**
     * システムリポジトリの FW 制御ヘッダの項目名を置き換える。
     *
     * @param value 値（{@code null} なら無い状態）
     */
    private static void putFwHeaderFields(final Object value) {
        SystemRepository.load(() -> Collections.<String, Object>singletonMap(FwHeaderFieldsSetting.FW_HEADER_KEY, value));
    }

    /**
     * Given: FW 制御ヘッダに既定にない項目 {@code addHeader} を書いた MESSAGE の Excel。項目名を渡さない。
     * When : Excel→YAML に変換する。
     * Then : {@code addHeader} を FW 制御ヘッダの項目名と認めず、レコードの種別として読む
     *        （{@code fw_header} は出力されず、{@code addHeader} がレコードの種別になる）。
     *        データ型の変換表では止めないため（{@link DataTypeMappingSetting}）、変換は止まらない。
     *        代わりに、誤ってデータ型として読んだ値について、警告が出る。
     */
    @Test
    public void excelToYaml_withoutFwHeaderFields_readsAddHeaderAsRecord() throws Exception {
        // Given
        writeExcelWithAddHeader();

        // When
        final List<String> warnings = new ArrayList<>();
        Handler handler = new Handler() {
            @Override
            public void publish(LogRecord record) {
                warnings.add(record.getMessage());
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        Logger logger = Logger.getLogger(DataTypeMappingSetting.class.getName());
        logger.addHandler(handler);
        try {
            TestDataConverter.convert(request(DataFormat.XLS, DataFormat.YAML, null));
        } finally {
            logger.removeHandler(handler);
        }

        // Then
        String yaml = new String(Files.readAllBytes(out.resolve("FooTest/case1.yaml")), StandardCharsets.UTF_8);
        assertThat(yaml, not(containsString("fw_header")));
        assertThat(yaml, containsString("record_type: \"addHeader\""));
        assertThat("誤って読んだデータ型の表記について、警告が出る", warnings.toString(), containsString("the data type [f1]"));
    }

    /**
     * Given: 同じ Excel。{@code requestId}・{@code addHeader} を渡す。
     * When : Excel→YAML に変換する。
     * Then : {@code addHeader} が {@code fw_header} に出力される。変換後、システムリポジトリは元に戻る。
     */
    @Test
    public void excelToYaml_withFwHeaderFields_writesAddHeaderToFwHeader() throws Exception {
        // Given
        writeExcelWithAddHeader();
        Object before = SystemRepository.getObject(FwHeaderFieldsSetting.FW_HEADER_KEY);

        // When
        TestDataConverter.convert(request(DataFormat.XLS, DataFormat.YAML, Arrays.asList("requestId", "addHeader")));

        // Then
        String yaml = new String(Files.readAllBytes(out.resolve("FooTest/case1.yaml")), StandardCharsets.UTF_8);
        assertThat(yaml, containsString("fw_header:"));
        assertThat(yaml, containsString("\"addHeader\": \"v\""));
        assertThat(SystemRepository.getObject(FwHeaderFieldsSetting.FW_HEADER_KEY), is(before));
    }

    /**
     * Given: {@code fw_header} に {@code addHeader} を書いた YAML。項目名を渡さない。
     * When : YAML→Excel に変換する。
     * Then : {@code addHeader} が FW 制御ヘッダの項目名にないため、変換が止まる。
     */
    @Test
    public void yamlToExcel_withoutFwHeaderFields_fails() throws Exception {
        // Given
        writeYamlWithAddHeader();

        // When
        try {
            TestDataConverter.convert(request(DataFormat.YAML, DataFormat.XLS, null));
            fail("must throw");
        } catch (IllegalStateException e) {
            // Then
            assertThat(e.getMessage(), containsString("unknown key 'addHeader'"));
        }
    }

    /**
     * Given: 同じ YAML。{@code requestId}・{@code addHeader} を渡す。
     * When : YAML→Excel に変換する。
     * Then : シートに {@code addHeader} の行（項目名と値）が書かれる。
     */
    @Test
    public void yamlToExcel_withFwHeaderFields_writesAddHeaderRow() throws Exception {
        // Given
        writeYamlWithAddHeader();

        // When
        TestDataConverter.convert(request(DataFormat.YAML, DataFormat.XLS, Arrays.asList("requestId", "addHeader")));

        // Then
        assertThat(firstTwoColumns(out.resolve("FooTest.xlsx")).contains("addHeader|v"), is(true));
    }

    /**
     * Given: FW 制御ヘッダに既定の {@code userId} を書いた MESSAGE の Excel。
     * When : 項目名を渡さずに変換する。{@code requestId}・{@code addHeader} を渡して変換する。
     * Then : 渡さなければ、{@code userId} を {@code fw_header} に出力する。渡すと既定の項目名に足されず置き換わるため、
     *        {@code userId} が FW 制御ヘッダの項目名でなくなり、レコードの種別として読む
     *        （変換表では検査しないため、変換は止まらない）。
     */
    @Test
    public void excelToYaml_fwHeaderFields_replacesDefaultNames() throws Exception {
        // Given
        writeExcel("userId");

        // When: 渡さない
        TestDataConverter.convert(request(DataFormat.XLS, DataFormat.YAML, null));

        // Then
        String yaml = new String(Files.readAllBytes(out.resolve("FooTest/case1.yaml")), StandardCharsets.UTF_8);
        assertThat(yaml, containsString("\"userId\": \"v\""));

        // When: 渡す
        Files.delete(out.resolve("FooTest/case1.yaml"));
        TestDataConverter.convert(request(DataFormat.XLS, DataFormat.YAML, Arrays.asList("requestId", "addHeader")));

        // Then
        String replaced = new String(Files.readAllBytes(out.resolve("FooTest/case1.yaml")), StandardCharsets.UTF_8);
        assertThat(replaced, not(containsString("fw_header")));
        assertThat(replaced, containsString("record_type: \"userId\""));
    }

    /**
     * Given: {@code fw_header} に既定の {@code userId} を書いた YAML。
     * When : 項目名を渡さずに変換する。{@code requestId}・{@code addHeader} を渡して変換する。
     * Then : 渡さなければ変換できる。渡すと {@code userId} が項目名でなくなり、変換が止まる。
     */
    @Test
    public void yamlToExcel_fwHeaderFields_replacesDefaultNames() throws Exception {
        // Given
        writeYaml("userId");

        // When: 渡さない
        TestDataConverter.convert(request(DataFormat.YAML, DataFormat.XLS, null));

        // Then
        assertThat(Files.exists(out.resolve("FooTest.xlsx")), is(true));

        // When: 渡す
        try {
            TestDataConverter.convert(request(DataFormat.YAML, DataFormat.XLS, Arrays.asList("requestId", "addHeader")));
            fail("must throw");
        } catch (IllegalStateException e) {
            // Then
            assertThat(e.getMessage(), containsString("unknown key 'userId'"));
        }
    }

    /**
     * Given: {@code addHeader} を FW 制御ヘッダに書いた MESSAGE の Excel。{@code requestId}・{@code addHeader} を渡す。
     * When : Excel→Excel に変換する。
     * Then : 変換でき、出力の Excel に {@code addHeader} の行が残る。
     */
    @Test
    public void excelToExcel_withFwHeaderFields_keepsAddHeaderRow() throws Exception {
        // Given
        writeExcelWithAddHeader();

        // When
        TestDataConverter.convert(request(DataFormat.XLS, DataFormat.XLS, Arrays.asList("requestId", "addHeader")));

        // Then
        assertThat(firstTwoColumns(out.resolve("FooTest.xlsx")).contains("addHeader|v"), is(true));
    }

    /**
     * Given: {@code fw_header} に {@code addHeader} を書いた YAML。{@code requestId}・{@code addHeader} を渡す。
     * When : YAML→YAML に変換する。
     * Then : 変換でき、出力の YAML の {@code fw_header} に {@code addHeader} が残る。
     */
    @Test
    public void yamlToYaml_withFwHeaderFields_keepsAddHeader() throws Exception {
        // Given
        writeYamlWithAddHeader();

        // When
        TestDataConverter.convert(request(DataFormat.YAML, DataFormat.YAML, Arrays.asList("requestId", "addHeader")));

        // Then
        String yaml = new String(Files.readAllBytes(out.resolve("FooTest/case1.yaml")), StandardCharsets.UTF_8);
        assertThat(yaml, containsString("\"addHeader\": \"v\""));
    }

    /**
     * Given: 項目名を渡す。システムリポジトリに別の項目名がある。グループ ID に {@code =} を含むマーカー行があり、
     *        読む途中で例外になる Excel。
     * When : 変換する。
     * Then : 例外になり、システムリポジトリは元の項目名（同じインスタンス）に戻る。
     */
    @Test
    public void convert_failingWhileReadingWithFwHeaderFields_restoresRepository() throws Exception {
        // Given
        String[][] rows = {{"SETUP_TABLE[a=b]=T"}, {"ID"}, {"1"}};
        Workbook book = new XSSFWorkbook();
        Sheet sheet = book.createSheet("case1");
        for (int r = 0; r < rows.length; r++) {
            Row row = sheet.createRow(r);
            row.createCell(0).setCellValue(rows[r][0]);
        }
        try (OutputStream stream = Files.newOutputStream(in.resolve("FooTest.xlsx"))) {
            book.write(stream);
        }
        final Object previous = new String("userId");
        putFwHeaderFields(previous);

        // When
        try {
            TestDataConverter.convert(request(DataFormat.XLS, DataFormat.YAML, Collections.singletonList("addHeader")));
            fail("must throw");
        } catch (IllegalArgumentException e) {
            // Then
            assertThat(e.getMessage(), containsString("group ID must not contain '='"));
        } finally {
            assertThat(SystemRepository.getObject(FwHeaderFieldsSetting.FW_HEADER_KEY), is(sameInstance(previous)));
        }
    }

    /**
     * Given: 既定の状態のビルダ。
     * When : 項目名を指定しない・{@code null} を渡す・空のリストを渡す。
     * Then : 項目名は空（本体の既定）になる。
     */
    @Test
    public void builder_defaultAndNullAndEmpty_giveEmptyList() {
        assertThat(baseBuilder().build().getFwHeaderFields().isEmpty(), is(true));
        assertThat(baseBuilder().fwHeaderFields(null).build().getFwHeaderFields().isEmpty(), is(true));
        assertThat(baseBuilder().fwHeaderFields(Collections.<String>emptyList()).build()
                .getFwHeaderFields().isEmpty(), is(true));
    }

    /**
     * Given: 前後に空白がある・空・null・カンマを含む名前。
     * When : ビルダに渡す。
     * Then : {@link IllegalArgumentException} になり、メッセージに原因（項目名の誤り）が入る。
     */
    @Test
    public void builder_invalidName_isRejected() {
        String[][] cases = {{" a", "leading or trailing whitespace. name=[ a]"},
                {"a ", "leading or trailing whitespace. name=[a ]"},
                {"", "an empty name"},
                {"a,b", "must not contain ','"}};
        for (String[] c : cases) {
            try {
                baseBuilder().fwHeaderFields(Collections.singletonList(c[0]));
                fail("must throw: [" + c[0] + "]");
            } catch (IllegalArgumentException e) {
                assertThat(e.getMessage(), containsString(c[1]));
            }
        }
        try {
            baseBuilder().fwHeaderFields(Collections.<String>singletonList(null));
            fail("must throw: null");
        } catch (IllegalArgumentException e) {
            assertThat(e.getMessage(), containsString("a null element"));
        }
    }

    /**
     * Given: 名前を設定済みのビルダ。
     * When : 不正な名前を含むリストを渡して例外になる。
     * Then : 設定済みの名前は変わらない。
     */
    @Test
    public void builder_invalidName_keepsPreviousNames() {
        ConversionRequest.Builder builder = baseBuilder().fwHeaderFields(Collections.singletonList("a"));
        try {
            builder.fwHeaderFields(Arrays.asList("b", "c,d"));
            fail("must throw");
        } catch (IllegalArgumentException e) {
            assertThat(builder.build().getFwHeaderFields(), is(Collections.singletonList("a")));
        }
    }

    /**
     * Given: 1 回目に渡した名前。
     * When : 2 回目に別の名前を渡す。
     * Then : 置き換わる（足されない）。
     */
    @Test
    public void builder_secondCall_replacesPreviousNames() {
        ConversionRequest request = baseBuilder().fwHeaderFields(Arrays.asList("a", "b"))
                .fwHeaderFields(Collections.singletonList("c")).build();
        assertThat(request.getFwHeaderFields(), is(Collections.singletonList("c")));
    }

    /**
     * Given: Mojo の {@code fwHeaderFields} に {@code requestId}・{@code addHeader} を設定する。
     * When : Excel→YAML を execute する。
     * Then : 変換でき、{@code fw_header} に {@code addHeader} が出力される。
     */
    @Test
    public void mojo_withFwHeaderFields_convertsExcelWithAddHeader() throws Exception {
        // Given
        writeExcelWithAddHeader();
        ConverterMojo mojo = mojo("xls", "yaml");
        inject(mojo, "fwHeaderFields", Arrays.asList("requestId", "addHeader"));

        // When
        mojo.execute();

        // Then
        String yaml = new String(Files.readAllBytes(out.resolve("FooTest/case1.yaml")), StandardCharsets.UTF_8);
        assertThat(yaml, containsString("\"addHeader\": \"v\""));
    }

    /**
     * Given: Mojo の {@code fwHeaderFields} に、カンマを含む名前を設定する。
     * When : execute する。
     * Then : {@link MojoExecutionException} になり、メッセージに設定名が入る。
     */
    @Test
    public void mojo_invalidFwHeaderFields_throwsMojoExecutionException() throws Exception {
        // Given
        ConverterMojo mojo = mojo("xls", "yaml");
        inject(mojo, "fwHeaderFields", Collections.singletonList("a,b"));

        // When
        try {
            mojo.execute();
            fail("must throw");
        } catch (MojoExecutionException e) {
            // Then
            assertThat(e.getMessage(), containsString("Invalid <fwHeaderFields> configuration"));
        }
    }

    /**
     * Given: 項目名を渡さない Mojo。
     * When : {@code addHeader} を含まない Excel を変換する。
     * Then : 変換でき、システムリポジトリを書き換えない。
     */
    @Test
    public void mojo_withoutFwHeaderFields_convertsAsBefore() throws Exception {
        // Given
        writeExcel("requestId");
        ConverterMojo mojo = mojo("xls", "yaml");
        Object before = SystemRepository.getObject(FwHeaderFieldsSetting.FW_HEADER_KEY);

        // When
        mojo.execute();

        // Then
        assertThat(Files.exists(out.resolve("FooTest/case1.yaml")), is(true));
        assertThat(SystemRepository.getObject(FwHeaderFieldsSetting.FW_HEADER_KEY), is(before));
    }

    // ---- ヘルパ ----

    /**
     * Excel の 1 シート目の各行を、1 列目と 2 列目を {@code |} でつないだ文字列にして返す。
     *
     * @param book Excel のブック
     * @return 行ごとの文字列
     * @throws IOException 入出力エラー
     */
    private static List<String> firstTwoColumns(Path book) throws IOException {
        List<String> rows = new ArrayList<>();
        try (InputStream stream = Files.newInputStream(book)) {
            Sheet sheet = new XSSFWorkbook(stream).getSheetAt(0);
            for (Row row : sheet) {
                rows.add(row.getCell(0).getStringCellValue() + "|"
                        + (row.getCell(1) == null ? "" : row.getCell(1).getStringCellValue()));
            }
        }
        return rows;
    }

    /**
     * 必須項目を設定したビルダを返す。
     *
     * @return ビルダ
     */
    private ConversionRequest.Builder baseBuilder() {
        return new ConversionRequest.Builder()
                .sourceFormat(DataFormat.XLS).targetFormat(DataFormat.YAML).inputPath(in).outputPath(out);
    }

    /**
     * 変換リクエストを作る。
     *
     * @param from           変換元形式
     * @param to             変換先形式
     * @param fwHeaderFields FW 制御ヘッダの項目名（{@code null} なら指定しない）
     * @return リクエスト
     */
    private ConversionRequest request(DataFormat from, DataFormat to, List<String> fwHeaderFields) {
        return new ConversionRequest.Builder().sourceFormat(from).targetFormat(to)
                .inputPath(in).outputPath(out).fwHeaderFields(fwHeaderFields).build();
    }

    /**
     * 入出力を設定した Mojo を返す。
     *
     * @param from 変換元形式
     * @param to   変換先形式
     * @return Mojo
     * @throws ReflectiveOperationException リフレクションエラー
     */
    private ConverterMojo mojo(String from, String to) throws ReflectiveOperationException {
        ConverterMojo mojo = new ConverterMojo();
        inject(mojo, "from", from);
        inject(mojo, "to", to);
        inject(mojo, "input", in.toFile());
        inject(mojo, "output", out.toFile());
        return mojo;
    }

    /**
     * Mojo にフィールドをリフレクションで注入する。
     *
     * @param mojo  対象 Mojo
     * @param name  フィールド名
     * @param value 注入値
     * @throws ReflectiveOperationException リフレクションエラー
     */
    private static void inject(ConverterMojo mojo, String name, Object value) throws ReflectiveOperationException {
        Field field = ConverterMojo.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(mojo, value);
    }

    /**
     * FW 制御ヘッダに {@code addHeader} の行を書いた MESSAGE の Excel を、入力ルートに作る。
     *
     * @throws IOException 入出力エラー
     */
    private void writeExcelWithAddHeader() throws IOException {
        writeExcel("addHeader");
    }

    /**
     * FW 制御ヘッダに指定した項目の行（値は {@code v}）を書いた MESSAGE の Excel を、入力ルートに作る。
     *
     * @param headerName FW 制御ヘッダの項目名
     * @throws IOException 入出力エラー
     */
    private void writeExcel(String headerName) throws IOException {
        String[][] rows = {{"MESSAGE=m1"}, {headerName, "v"}, {"data", "f1"}, {"", "半角英字"}, {"", "3"}, {"", "abc"}};
        Workbook book = new XSSFWorkbook();
        Sheet sheet = book.createSheet("case1");
        for (int r = 0; r < rows.length; r++) {
            Row row = sheet.createRow(r);
            for (int c = 0; c < rows[r].length; c++) {
                row.createCell(c).setCellValue(rows[r][c]);
            }
        }
        try (OutputStream stream = Files.newOutputStream(in.resolve("FooTest.xlsx"))) {
            book.write(stream);
        }
    }

    /**
     * {@code fw_header} に {@code addHeader} を書いた YAML を、入力ルートに作る。
     *
     * @throws IOException 入出力エラー
     */
    private void writeYamlWithAddHeader() throws IOException {
        writeYaml("addHeader");
    }

    /**
     * {@code fw_header} に指定した項目（値は {@code v}）を書いた YAML を、入力ルートに作る。
     *
     * @param headerName FW 制御ヘッダの項目名
     * @throws IOException 入出力エラー
     */
    private void writeYaml(String headerName) throws IOException {
        Path dir = Files.createDirectories(in.resolve("FooTest"));
        String yaml = "messages:\n"
                + "  - id: \"m1\"\n"
                + "    directives:\n"
                + "      \"file-type\": \"Fixed\"\n"
                + "    fw_header:\n"
                + "      \"" + headerName + "\": \"v\"\n"
                + "    records:\n"
                + "      - record_type: \"data\"\n"
                + "        fields:\n"
                + "          - {name: \"f1\", type: \"半角英字\", length: \"3\"}\n"
                + "        rows:\n"
                + "          - [\"abc\"]\n";
        Files.write(dir.resolve("case1.yaml"), yaml.getBytes(StandardCharsets.UTF_8));
    }
}
