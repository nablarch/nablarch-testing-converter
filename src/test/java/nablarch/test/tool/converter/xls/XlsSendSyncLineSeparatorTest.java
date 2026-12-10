package nablarch.test.tool.converter.xls;

import static org.hamcrest.CoreMatchers.containsString;
import static org.hamcrest.CoreMatchers.is;
import static org.junit.Assert.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import nablarch.test.tool.converter.ConversionRequest;
import nablarch.test.tool.converter.DataFormat;
import nablarch.test.tool.converter.TestDataConverter;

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
 * 送信同期メッセージ（要求/応答電文）の本文に改行（CR）があるとき、変換が警告することを確かめるテストクラス。
 *
 * <p>
 * 本体は送信同期メッセージを {@code messagingTestDataParser} で読む。解説書の設定例のこのパーサは、
 * セルの {@code \r}（2 文字）を CR に解釈しない。
 * 変換ツールは、Excel→YAML では 2 文字を CR にし、YAML→Excel では CR を 2 文字にするため、本体が読む値と変わる。
 * 変換は止めず、警告する。{@code MESSAGE} など、本体が解釈するデータタイプでは警告しない。
 * </p>
 */
public class XlsSendSyncLineSeparatorTest {

    /** 一時ディレクトリ */
    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    /** {@code sendSyncInterpretsLineSeparator} の指定（{@code null} は指定なし） */
    private Boolean setting;

    /** 出力された警告 */
    private final List<String> warnings = new ArrayList<>();

    /** 警告を集めるハンドラ */
    private final Handler handler = new Handler() {
        @Override
        public void publish(LogRecord record) {
            if (record.getLevel().intValue() >= Level.WARNING.intValue()) {
                warnings.add(record.getMessage());
            }
        }

        @Override
        public void flush() {
        }

        @Override
        public void close() {
        }
    };

    /** 警告の出力元 */
    private final Logger[] loggers = {Logger.getLogger(XlsFormatReader.class.getName()),
            Logger.getLogger(XlsFormatWriter.class.getName())};

    /** 警告を集め始める。 */
    @Before
    public void attach() {
        for (Logger logger : loggers) {
            logger.addHandler(handler);
        }
    }

    /** 警告を集めるのをやめる。 */
    @After
    public void detach() {
        for (Logger logger : loggers) {
            logger.removeHandler(handler);
        }
    }

    /**
     * Given: セルに {@code \r} を含む、グループ ID 付きの応答電文。
     * When : Excel→YAML に変換する。
     * Then : 警告が 1 件出て、変換は成功し、YAML には CR が入る。
     */
    @Test
    public void excelToYaml_groupedSendSync_warns() throws Exception {
        String yaml = excelToYaml("RESPONSE_BODY_MESSAGES[g1]=A", "a\\rb");
        assertThat(warnings.size(), is(1));
        assertThat(warnings.get(0), containsString("RESPONSE_BODY_MESSAGES \"A\""));
        assertThat(warnings.get(0), containsString("\\r"));
        assertThat(yaml, containsString("\"a\\rb\""));
    }

    /**
     * Given: セルに {@code \r} を含む応答電文。{@code sendSyncInterpretsLineSeparator} を指定する（{@code true}・{@code false}）。
     * When : Excel→YAML に変換する。
     * Then : 値の扱いを指定したので、警告しない。
     */
    @Test
    public void excelToYaml_specified_noWarning() throws Exception {
        for (Boolean value : new Boolean[] {Boolean.TRUE, Boolean.FALSE}) {
            setting = value;
            excelToYaml("RESPONSE_BODY_MESSAGES[g1]=A", "a\\rb");
            excelToYaml("EXPECTED_REQUEST_BODY_MESSAGES=A", "a\\rb");
            assertThat("setting=" + value, warnings.size(), is(0));
        }
    }

    /**
     * Given: 値に CR を含む応答電文の YAML。{@code sendSyncInterpretsLineSeparator} を指定する（{@code true}・{@code false}）。
     * When : YAML→Excel に変換する。
     * Then : 値の扱いを指定したので、警告しない。
     */
    @Test
    public void yamlToExcel_specified_noWarning() throws Exception {
        for (Boolean value : new Boolean[] {Boolean.TRUE, Boolean.FALSE}) {
            setting = value;
            yamlToExcelCell("response_body_messages", "a\\rb", "\"g1\"");
            yamlToExcelCell("expected_request_body_messages", "a\\rb", null);
            assertThat("setting=" + value, warnings.size(), is(0));
        }
    }

    /**
     * Given: セルに {@code \r} を含む、グループ ID の無い要求電文。
     * When : Excel→YAML に変換する。
     * Then : 警告が 1 件出る。
     */
    @Test
    public void excelToYaml_ungroupedSendSync_warns() throws Exception {
        excelToYaml("EXPECTED_REQUEST_BODY_MESSAGES=A", "a\\rb");
        assertThat(warnings.size(), is(1));
        assertThat(warnings.get(0), containsString("EXPECTED_REQUEST_BODY_MESSAGES \"A\""));
    }

    /**
     * Given: Windows のパス {@code C:\run} のように、{@code \r} で始まる語を含む電文。
     * When : Excel→YAML に変換する。
     * Then : {@code \r} を含むセルとして警告する（語の途中でも区別せず、変換後の YAML では CR になるため）。
     */
    @Test
    public void excelToYaml_backslashRAtWordStart_warns() throws Exception {
        excelToYaml("RESPONSE_BODY_MESSAGES[g1]=A", "C:\\run");
        assertThat(warnings.size(), is(1));
    }

    /**
     * Given: {@code \r} を含まない電文。
     * When : Excel→YAML に変換する。
     * Then : 警告しない。
     */
    @Test
    public void excelToYaml_noCr_noWarning() throws Exception {
        excelToYaml("RESPONSE_BODY_MESSAGES[g1]=A", "abc");
        assertThat(warnings.size(), is(0));
    }

    /**
     * Given: セルに {@code \r} を含む {@code MESSAGE}（本体が CR に解釈する）。
     * When : Excel→YAML に変換する。
     * Then : 警告しない。
     */
    @Test
    public void excelToYaml_message_noWarning() throws Exception {
        excelToYaml("MESSAGE=A", "a\\rb");
        assertThat(warnings.size(), is(0));
    }

    /**
     * Given: 値に CR を含む、グループ ID 付きの応答電文の YAML。
     * When : YAML→Excel に変換する。
     * Then : 警告が 1 件出て、変換は成功し、セルは {@code \r}（2 文字）になる。
     */
    @Test
    public void yamlToExcel_sendSync_warns() throws Exception {
        String cell = yamlToExcelCell("response_body_messages", "a\\rb", "\"g1\"");
        assertThat(warnings.size(), is(1));
        assertThat(warnings.get(0), containsString("RESPONSE_BODY_MESSAGES \"A\""));
        assertThat(cell, is("a\\rb"));
    }

    /**
     * Given: 値に CR を含む、グループ ID の無い要求電文の YAML。
     * When : YAML→Excel に変換する。
     * Then : 警告が 1 件出る。
     */
    @Test
    public void yamlToExcel_ungroupedSendSync_warns() throws Exception {
        yamlToExcelCell("expected_request_body_messages", "a\\rb", null);
        assertThat(warnings.size(), is(1));
    }

    /**
     * Given: 値に CR を含む {@code MESSAGE} の YAML。
     * When : YAML→Excel に変換する。
     * Then : 警告しない。
     */
    @Test
    public void yamlToExcel_message_noWarning() throws Exception {
        yamlToExcelCell("messages", "a\\rb", null);
        assertThat(warnings.size(), is(0));
    }

    /**
     * Given: CR を含まない応答電文の YAML。
     * When : YAML→Excel に変換する。
     * Then : 警告しない。
     */
    @Test
    public void yamlToExcel_noCr_noWarning() throws Exception {
        yamlToExcelCell("response_body_messages", "abc", "\"g1\"");
        assertThat(warnings.size(), is(0));
    }

    /**
     * Given: 4 種すべての送信同期メッセージ（グループ ID 付き）に {@code \r} を含むブロック。
     * When : Excel→YAML に変換する。
     * Then : どのデータタイプでも、ブロックごとに警告が 1 件出る。
     */
    @Test
    public void excelToYaml_allSendSyncTypes_warn() throws Exception {
        for (String type : new String[] {"EXPECTED_REQUEST_HEADER_MESSAGES", "EXPECTED_REQUEST_BODY_MESSAGES",
                "RESPONSE_HEADER_MESSAGES", "RESPONSE_BODY_MESSAGES"}) {
            warnings.clear();
            excelToYaml(type + "[g1]=A", "a\\rb");
            assertThat(type, warnings.size(), is(1));
            assertThat(warnings.get(0), containsString(type + " \"A\""));
        }
    }

    /**
     * Given: {@code \r} を含まないが、{@code r}・バックスラッシュ・{@code \n} を含む値。
     * When : Excel→YAML に変換する。
     * Then : 警告しない（{@code \r} の 2 文字が並んだときだけ警告する）。
     */
    @Test
    public void excelToYaml_similarButNotBackslashR_noWarning() throws Exception {
        for (String value : new String[] {"r", "\\", "C:\\x", "a\\nb", "r\\"}) {
            excelToYaml("RESPONSE_BODY_MESSAGES[g1]=A", value);
        }
        assertThat(warnings.size(), is(0));
    }

    /**
     * Given: 1 ブロックに {@code \r} を含むセルが複数ある応答電文。
     * When : Excel→YAML に変換する。
     * Then : 警告は、ブロックにつき 1 件だけ出る。
     */
    @Test
    public void excelToYaml_manyCellsInOneBlock_warnsOnce() throws Exception {
        excelToYaml(new String[][] {{"RESPONSE_BODY_MESSAGES[g1]=A"}, {"no", "f1", "f2"},
                {"", "半角英字", "半角英字"}, {"", "20", "20"}, {"1", "a\\rb", "c\\rd"}, {"2", "e\\rf", "g"}});
        assertThat(warnings.size(), is(1));
    }

    /**
     * Given: 同じグループの 2 ブロックの間に別グループのブロックが挟まる応答電文で、後ろのブロックに {@code \r} がある
     *        （後ろのブロック（識別子 C）は、グループ ID を外して出力される）。
     * When : Excel→YAML に変換する。
     * Then : 識別子 C のブロックについて、{@code \r} の警告が 1 件出る。
     */
    @Test
    public void excelToYaml_interleavedBlock_warns() throws Exception {
        excelToYaml(new String[][] {
                {"RESPONSE_BODY_MESSAGES[g1]=A"}, {"no", "f1"}, {"", "半角英字"}, {"", "20"}, {"1", "x"},
                {"RESPONSE_BODY_MESSAGES[g2]=B"}, {"no", "f1"}, {"", "半角英字"}, {"", "20"}, {"1", "y"},
                {"RESPONSE_BODY_MESSAGES[g1]=C"}, {"no", "f1"}, {"", "半角英字"}, {"", "20"}, {"1", "a\\rb"}});
        int count = 0;
        for (String warning : warnings) {
            if (warning.contains("RESPONSE_BODY_MESSAGES \"C\" contains \\r.")) {
                count++;
            }
        }
        assertThat(count, is(1));
    }

    /**
     * Given: 値に CR を含む行が複数あり、{@code null} の値もある応答電文の YAML。
     * When : YAML→Excel に変換する。
     * Then : 警告は 1 件だけ出る。
     */
    @Test
    public void yamlToExcel_manyValuesAndNull_warnsOnce() throws Exception {
        Path in = folder.newFolder().toPath();
        Path out = folder.newFolder().toPath();
        Files.createDirectories(in.resolve("FooTest"));
        String yaml = "response_body_messages:\n  - group_id: \"g1\"\n    id: \"A\"\n"
                + "    directives:\n      \"file-type\": \"Fixed\"\n"
                + "    records:\n      - record_type: \"no\"\n        fields:\n"
                + "          - {name: \"f1\", type: \"半角英字\", length: \"20\"}\n"
                + "        rows:\n          - [null]\n          - [\"a\\rb\"]\n          - [\"c\\rd\"]\n";
        Files.write(in.resolve("FooTest/case1.yaml"), yaml.getBytes(StandardCharsets.UTF_8));
        TestDataConverter.convert(new ConversionRequest.Builder()
                .sourceFormat(DataFormat.YAML).targetFormat(DataFormat.XLS).inputPath(in).outputPath(out).build());
        assertThat(warnings.size(), is(1));
    }

    /**
     * Given: {@code null} の値だけで、CR を含まない応答電文の YAML。
     * When : YAML→Excel に変換する。
     * Then : 警告しない。
     */
    @Test
    public void yamlToExcel_onlyNull_noWarning() throws Exception {
        Path in = folder.newFolder().toPath();
        Path out = folder.newFolder().toPath();
        Files.createDirectories(in.resolve("FooTest"));
        String yaml = "response_body_messages:\n  - group_id: \"g1\"\n    id: \"A\"\n"
                + "    directives:\n      \"file-type\": \"Fixed\"\n"
                + "    records:\n      - record_type: \"no\"\n        fields:\n"
                + "          - {name: \"f1\", type: \"半角英字\", length: \"20\"}\n"
                + "        rows:\n          - [null]\n";
        Files.write(in.resolve("FooTest/case1.yaml"), yaml.getBytes(StandardCharsets.UTF_8));
        TestDataConverter.convert(new ConversionRequest.Builder()
                .sourceFormat(DataFormat.YAML).targetFormat(DataFormat.XLS).inputPath(in).outputPath(out).build());
        assertThat(warnings.size(), is(0));
    }

    /**
     * 1 ブロックのブックを作り、Excel→YAML に変換した YAML を返す。
     *
     * @param marker マーカー行
     * @param value  データ行のセルの値
     * @return 変換後の YAML
     * @throws IOException 入出力エラー
     */
    private String excelToYaml(String marker, String value) throws IOException {
        return excelToYaml(new String[][] {{marker}, {"no", "f1"}, {"", "半角英字"}, {"", "20"}, {"1", value}});
    }

    /**
     * 1 シートのブックを作り、Excel→YAML に変換した YAML を返す。
     *
     * @param rows シートの行
     * @return 変換後の YAML
     * @throws IOException 入出力エラー
     */
    private String excelToYaml(String[][] rows) throws IOException {
        Path in = folder.newFolder().toPath();
        Path out = folder.newFolder().toPath();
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
        TestDataConverter.convert(new ConversionRequest.Builder()
                .sourceFormat(DataFormat.XLS).targetFormat(DataFormat.YAML).inputPath(in).outputPath(out)
                .sendSyncInterpretsLineSeparator(setting).build());
        return new String(Files.readAllBytes(out.resolve("FooTest/case1.yaml")), StandardCharsets.UTF_8);
    }

    /**
     * 1 ブロックの YAML を YAML→Excel に変換し、データ行の {@code f1} のセルの値を返す。
     *
     * @param section YAML のセクションキー
     * @param escaped YAML の二重引用符内に書く値（YAML の二重引用符内で CR を表す {@code \r}）
     * @param groupId グループ ID（YAML の記述。無ければ {@code null}）
     * @return セルの値
     * @throws IOException 入出力エラー
     */
    private String yamlToExcelCell(String section, String escaped, String groupId) throws IOException {
        Path in = folder.newFolder().toPath();
        Path out = folder.newFolder().toPath();
        Files.createDirectories(in.resolve("FooTest"));
        String yaml = section + ":\n"
                + (groupId == null ? "  - id: \"A\"\n" : "  - group_id: " + groupId + "\n    id: \"A\"\n")
                + "    directives:\n      \"file-type\": \"Fixed\"\n"
                + "    records:\n      - record_type: \"no\"\n        fields:\n"
                + "          - {name: \"f1\", type: \"半角英字\", length: \"20\"}\n"
                + "        rows:\n          - [\"" + escaped + "\"]\n";
        Files.write(in.resolve("FooTest/case1.yaml"), yaml.getBytes(StandardCharsets.UTF_8));
        TestDataConverter.convert(new ConversionRequest.Builder()
                .sourceFormat(DataFormat.YAML).targetFormat(DataFormat.XLS).inputPath(in).outputPath(out)
                .sendSyncInterpretsLineSeparator(setting).build());
        try (InputStream stream = Files.newInputStream(out.resolve("FooTest.xlsx"))) {
            Sheet sheet = new XSSFWorkbook(stream).getSheet("case1");
            for (Row row : sheet) {
                if (row.getCell(0) != null && "1".equals(row.getCell(0).getStringCellValue())) {
                    return row.getCell(1).getStringCellValue();
                }
            }
        }
        throw new AssertionError("data row not found");
    }
}
