package nablarch.test.tool.converter;

import static org.hamcrest.CoreMatchers.is;
import static org.junit.Assert.assertThat;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import nablarch.test.core.file.FixedLengthFile;
import nablarch.test.core.reader.DataType;
import nablarch.test.core.reader.FrameworkOracle;
import nablarch.test.tool.converter.yaml.YamlFrameworkOracle;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/**
 * 送信同期メッセージのパーサ（{@code messagingTestDataParser}）が {@code \r} を CR に戻すかの指定
 * （{@code sendSyncInterpretsLineSeparator}）について、変換の前後で、本体が読む値が同じになることを確かめるテストクラス。
 *
 * <p>
 * 本体は送信同期メッセージを {@code messagingTestDataParser} で読む。このパーサに
 * {@code LineSeparatorInterpreter} を設定した設定（以下「設定 A」）では、セルの {@code \r}（2 文字）が CR になる。
 * 設定していない設定（解説書の設定例。以下「設定 B」）では、2 文字のまま読まれる。
 * 変換ツールは、Excel→YAML・YAML→Excel のどちらも、変換の前後を本体に実際に読ませて値を比べる。
 * Excel 側は、設定ごとのインタープリタ列で読ませる。YAML 側は、インタープリタを掛けずに読ませる。
 * </p>
 */
public class SendSyncLineSeparatorParameterTest {

    /** 2 文字（バックスラッシュと {@code r}）を含む値 */
    private static final String TWO_CHARS = "a\\rb";

    /** CR を含む値 */
    private static final String CR = "a\rb";

    /**
     * セルに CR を持たせる書き方。xlsx の XML は文字列の中の CR を LF に正規化するため、{@code _x000D_} と書く
     * （POI が読むときに CR に戻す）。
     */
    private static final String CR_CELL = "a_x000D_b";

    /** 一時ディレクトリ */
    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    // ------------------------------------------------------------------------
    // Excel → YAML
    // ------------------------------------------------------------------------

    /**
     * Given: セルに 2 文字を書いた Excel。送信同期メッセージのパーサが、2 文字を CR に戻す設定（A）。
     * When : {@code true} を指定して Excel→YAML に変換する。
     * Then : 変換した YAML を読んだ値が、Excel を設定 A で読んだ値（CR）と同じ。
     */
    @Test
    public void excelToYaml_twoCharsCell_settingA_true() throws Exception {
        assertThat(excelToYamlValue(TWO_CHARS, Boolean.TRUE), is(excelValue(TWO_CHARS, true)));
        assertThat(excelValue(TWO_CHARS, true), is(CR));
    }

    /**
     * Given: セルに 2 文字を書いた Excel。パーサが 2 文字を CR に戻さない設定（B）。
     * When : {@code false} を指定して Excel→YAML に変換する。
     * Then : 変換した YAML を読んだ値が、Excel を設定 B で読んだ値（2 文字のまま）と同じ。
     */
    @Test
    public void excelToYaml_twoCharsCell_settingB_false() throws Exception {
        assertThat(excelToYamlValue(TWO_CHARS, Boolean.FALSE), is(excelValue(TWO_CHARS, false)));
        assertThat(excelValue(TWO_CHARS, false), is(TWO_CHARS));
    }

    /**
     * Given: セルに 2 文字を書いた Excel。パーサが 2 文字を CR に戻さない設定（B）。
     * When : 指定せずに（既定で）Excel→YAML に変換する。
     * Then : YAML には CR が入り、設定 B の Excel の値（2 文字）と変わる（指定が合っていないため。警告が出る）。
     */
    @Test
    public void excelToYaml_twoCharsCell_settingB_unspecified_differs() throws Exception {
        assertThat(excelToYamlValue(TWO_CHARS, null), is(CR));
        assertThat(excelValue(TWO_CHARS, false), is(TWO_CHARS));
    }

    /**
     * Given: セルに本物の CR を書いた Excel。設定 B。
     * When : {@code false} を指定して Excel→YAML に変換する。
     * Then : 変換した YAML を読んだ値が、Excel を設定 B で読んだ値（CR）と同じ。
     */
    @Test
    public void excelToYaml_crCell_settingB_false() throws Exception {
        assertThat(excelToYamlValue(CR_CELL, Boolean.FALSE), is(excelValue(CR_CELL, false)));
        assertThat(excelValue(CR_CELL, false), is(CR));
    }

    /**
     * Given: セルに本物の CR を書いた Excel。設定 A。
     * When : {@code true} を指定して Excel→YAML に変換する。
     * Then : 変換した YAML を読んだ値が、Excel を設定 A で読んだ値（CR）と同じ。
     */
    @Test
    public void excelToYaml_crCell_settingA_true() throws Exception {
        assertThat(excelToYamlValue(CR_CELL, Boolean.TRUE), is(excelValue(CR_CELL, true)));
    }

    // ------------------------------------------------------------------------
    // YAML → Excel
    // ------------------------------------------------------------------------

    /**
     * Given: 値に CR を書いた YAML。設定 A。
     * When : {@code true} を指定して YAML→Excel に変換する。
     * Then : 変換した Excel を設定 A で読んだ値が、YAML を読んだ値（CR）と同じ。
     */
    @Test
    public void yamlToExcel_crValue_settingA_true() throws Exception {
        assertThat(yamlToExcelValue("a\\rb", Boolean.TRUE, true), is(yamlValue("a\\rb")));
        assertThat(yamlValue("a\\rb"), is(CR));
    }

    /**
     * Given: 値に CR を書いた YAML。設定 B。
     * When : {@code false} を指定して YAML→Excel に変換する。
     * Then : 変換した Excel を設定 B で読んだ値が、YAML を読んだ値（CR）と同じ。
     */
    @Test
    public void yamlToExcel_crValue_settingB_false() throws Exception {
        assertThat(yamlToExcelValue("a\\rb", Boolean.FALSE, false), is(yamlValue("a\\rb")));
    }

    /**
     * Given: 値に CR を書いた YAML。設定 B。
     * When : 指定せずに（既定で）YAML→Excel に変換する。
     * Then : 変換した Excel を設定 B で読むと 2 文字になり、YAML の値（CR）と変わる（指定が合っていないため。警告が出る）。
     */
    @Test
    public void yamlToExcel_crValue_settingB_unspecified_differs() throws Exception {
        assertThat(yamlToExcelValue("a\\rb", null, false), is(TWO_CHARS));
        assertThat(yamlValue("a\\rb"), is(CR));
    }

    /**
     * Given: 値に 2 文字を書いた YAML（YAML の二重引用符の中の {@code \\r}）。設定 B。
     * When : {@code false} を指定して YAML→Excel に変換する。
     * Then : 変換した Excel を設定 B で読んだ値が、YAML を読んだ値（2 文字のまま）と同じ。
     */
    @Test
    public void yamlToExcel_twoCharsValue_settingB_false() throws Exception {
        assertThat(yamlToExcelValue("a\\\\rb", Boolean.FALSE, false), is(yamlValue("a\\\\rb")));
        assertThat(yamlValue("a\\\\rb"), is(TWO_CHARS));
    }

    // ------------------------------------------------------------------------
    // 4 つのデータタイプ・グループ ID の有無（{@code false} を指定したとき）
    // ------------------------------------------------------------------------

    /** 送信同期メッセージの 4 つのデータタイプ */
    private static final DataType[] SEND_SYNC_TYPES = {
        DataType.EXPECTED_REQUEST_HEADER_MESSAGES, DataType.EXPECTED_REQUEST_BODY_MESSAGES,
        DataType.RESPONSE_HEADER_MESSAGES, DataType.RESPONSE_BODY_MESSAGES};

    /**
     * Given: 4 つのデータタイプそれぞれの、グループ ID の無い・ある電文。セルに、2 文字・CR・両方の混在・{@code \r\r}。設定 B。
     * When : {@code false} を指定して Excel→YAML に変換する。
     * Then : 変換した YAML を読んだ行・値が、Excel を設定 B で読んだものと同じ。
     *        グループ ID のある電文は、グループ ID で読む経路（{@code readSendSyncMessages}）でも比べる。
     */
    @Test
    public void excelToYaml_allTypes_groupedOrNot_settingB_false() throws Exception {
        String[] cells = {TWO_CHARS, CR_CELL, "e\\rf" + CR_CELL + "g\\r", "\\r\\r"};
        for (DataType type : SEND_SYNC_TYPES) {
            for (String groupId : new String[] {null, "g1"}) {
                for (String cell : cells) {
                    Path in = excelBook(type, groupId, cell);
                    Path out = folder.newFolder().toPath();
                    TestDataConverter.convert(new ConversionRequest.Builder()
                            .sourceFormat(DataFormat.XLS).targetFormat(DataFormat.YAML)
                            .inputPath(in).outputPath(out).sendSyncInterpretsLineSeparator(Boolean.FALSE).build());
                    String label = type + " group=" + groupId + " cell=" + cell;
                    assertThat(label, yamlRows(out, type, groupId), is(excelRows(in, type, groupId)));
                }
            }
        }
    }

    /**
     * Given: 4 つのデータタイプそれぞれの、グループ ID の無い・ある電文の YAML。値に、2 文字・CR・両方の混在。設定 B。
     * When : {@code false} を指定して YAML→Excel に変換する。
     * Then : 変換した Excel を設定 B で読んだ行・値が、YAML を読んだものと同じ。
     */
    @Test
    public void yamlToExcel_allTypes_groupedOrNot_settingB_false() throws Exception {
        String[] values = {"a\\\\rb", "a\\rb", "e\\\\rf\\rg\\\\r"};
        for (DataType type : SEND_SYNC_TYPES) {
            for (String groupId : new String[] {null, "g1"}) {
                for (String escaped : values) {
                    Path in = yamlDir(type, groupId, escaped);
                    Path out = folder.newFolder().toPath();
                    TestDataConverter.convert(new ConversionRequest.Builder()
                            .sourceFormat(DataFormat.YAML).targetFormat(DataFormat.XLS)
                            .inputPath(in).outputPath(out).sendSyncInterpretsLineSeparator(Boolean.FALSE).build());
                    String label = type + " group=" + groupId + " value=" + escaped;
                    assertThat(label, excelRows(out, type, groupId), is(yamlRows(in, type, groupId)));
                }
            }
        }
    }

    /**
     * Excel のブックを設定 B（{@code LineSeparatorInterpreter} なし）で読んだ、電文の行ごとの値を返す。
     *
     * @param dir     ブックを置いたディレクトリ
     * @param type    データタイプ
     * @param groupId グループ ID（無ければ {@code null}）
     * @return 行ごとの値
     */
    private static java.util.List<java.util.List<String>> excelRows(Path dir, DataType type, String groupId) {
        if (groupId == null) {
            return FrameworkOracle.recordValues(FrameworkOracle.sendSyncBodyByIdentifier(
                    dir.toString(), "FooTest/case1", "A", type, false));
        }
        java.util.List<FixedLengthFile> bodies = FrameworkOracle.sendSyncBodies(
                dir.toString(), "FooTest/case1", "[" + groupId + "]", type, false);
        assertThat(bodies.size(), is(1));
        return FrameworkOracle.recordValues(bodies.get(0));
    }

    /**
     * YAML を本体に読ませた、電文の行ごとの値を返す。
     *
     * @param dir     YAML を置いたディレクトリ
     * @param type    データタイプ
     * @param groupId グループ ID（無ければ {@code null}）
     * @return 行ごとの値
     */
    private static java.util.List<java.util.List<String>> yamlRows(Path dir, DataType type, String groupId) {
        if (groupId == null) {
            return YamlFrameworkOracle.recordValues(YamlFrameworkOracle.sendSyncBodyByIdentifier(
                    dir.toString(), "FooTest/case1", "A", type));
        }
        java.util.List<FixedLengthFile> bodies = YamlFrameworkOracle.sendSyncBodies(
                dir.toString(), "FooTest/case1", "[" + groupId + "]", type);
        assertThat(bodies.size(), is(1));
        return YamlFrameworkOracle.recordValues(bodies.get(0));
    }

    /**
     * 1 つの電文を持つブックを作る。
     *
     * @param type    データタイプ
     * @param groupId グループ ID（無ければ {@code null}）
     * @param cell    データ行のセルの値
     * @return ブックを置いたディレクトリ
     */
    private Path excelBook(DataType type, String groupId, String cell) throws IOException {
        Path in = folder.newFolder().toPath();
        String marker = type.name() + (groupId == null ? "" : "[" + groupId + "]") + "=A";
        String[][] rows = {{marker}, {"text-encoding", "UTF-8"}, {"no", "f1", "f2"}, {"", "半角英字", "半角英字"},
            {"", "20", "20"}, {"1", cell, "x"}, {"2", "y", cell}};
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
        return in;
    }

    /**
     * 1 つの電文を持つ YAML のディレクトリを作る。
     *
     * @param type    データタイプ
     * @param groupId グループ ID（無ければ {@code null}）
     * @param escaped YAML の二重引用符の中に書く値
     * @return YAML を置いたディレクトリ
     */
    private Path yamlDir(DataType type, String groupId, String escaped) throws IOException {
        Path in = folder.newFolder().toPath();
        Files.createDirectories(in.resolve("FooTest"));
        String yaml = type.name().toLowerCase(java.util.Locale.ROOT) + ":\n"
                + (groupId == null ? "  - id: \"A\"\n" : "  - group_id: \"" + groupId + "\"\n    id: \"A\"\n")
                + "    directives:\n      \"text-encoding\": \"UTF-8\"\n"
                + "    records:\n      - record_type: \"no\"\n        fields:\n"
                + "          - {name: \"f1\", type: \"半角英字\", length: \"20\"}\n"
                + "          - {name: \"f2\", type: \"半角英字\", length: \"20\"}\n"
                + "        rows:\n          - [\"" + escaped + "\", \"x\"]\n          - [\"y\", \"" + escaped + "\"]\n";
        Files.write(in.resolve("FooTest/case1.yaml"), yaml.getBytes(StandardCharsets.UTF_8));
        return in;
    }

    // ------------------------------------------------------------------------
    // Maven プラグイン
    // ------------------------------------------------------------------------

    /**
     * Given: Mojo の {@code sendSyncInterpretsLineSeparator} に {@code false} を設定し、セルに 2 文字を書いた Excel。
     * When : Excel→YAML を execute する。
     * Then : YAML を読んだ値が、Excel を設定 B で読んだ値（2 文字のまま）と同じ。
     */
    @Test
    public void mojo_false_keepsTwoChars() throws Exception {
        Path in = excelBook(TWO_CHARS);
        Path out = folder.newFolder().toPath();
        ConverterMojo mojo = new ConverterMojo();
        inject(mojo, "from", "xls");
        inject(mojo, "to", "yaml");
        inject(mojo, "input", in.toFile());
        inject(mojo, "output", out.toFile());
        inject(mojo, "sendSyncInterpretsLineSeparator", Boolean.FALSE);

        mojo.execute();

        FixedLengthFile file = YamlFrameworkOracle.sendSyncBodyByIdentifier(
                out.toString(), "FooTest/case1", "A", DataType.RESPONSE_BODY_MESSAGES);
        assertThat(YamlFrameworkOracle.recordValues(file).get(0).get(0), is(TWO_CHARS));
    }

    /**
     * Given: Mojo の {@code sendSyncInterpretsLineSeparator} を省略し、セルに 2 文字を書いた Excel。
     * When : Excel→YAML を execute する。
     * Then : 2 文字は CR になる（今までの動作）。
     */
    @Test
    public void mojo_omitted_interpretsTwoCharsAsCr() throws Exception {
        Path in = excelBook(TWO_CHARS);
        Path out = folder.newFolder().toPath();
        ConverterMojo mojo = new ConverterMojo();
        inject(mojo, "from", "xls");
        inject(mojo, "to", "yaml");
        inject(mojo, "input", in.toFile());
        inject(mojo, "output", out.toFile());

        mojo.execute();

        FixedLengthFile file = YamlFrameworkOracle.sendSyncBodyByIdentifier(
                out.toString(), "FooTest/case1", "A", DataType.RESPONSE_BODY_MESSAGES);
        assertThat(YamlFrameworkOracle.recordValues(file).get(0).get(0), is(CR));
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
        java.lang.reflect.Field field = ConverterMojo.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(mojo, value);
    }

    // ------------------------------------------------------------------------
    // ヘルパー
    // ------------------------------------------------------------------------

    /**
     * Excel のセルに値を書いたブックを作り、設定 A または B で本体に読ませた値を返す。
     *
     * @param cell              セルに書く値
     * @param withLineSeparator 設定 A（{@code LineSeparatorInterpreter} あり）なら {@code true}
     * @return 本体が読んだ値
     */
    private String excelValue(String cell, boolean withLineSeparator) throws IOException {
        Path in = excelBook(cell);
        FixedLengthFile file = FrameworkOracle.sendSyncBodyByIdentifier(
                in.toString(), "FooTest/case1", "A", DataType.RESPONSE_BODY_MESSAGES, withLineSeparator);
        return FrameworkOracle.recordValues(file).get(0).get(0);
    }

    /**
     * Excel のセルに値を書いたブックを Excel→YAML に変換し、変換した YAML を本体に読ませた値を返す。
     *
     * @param cell    セルに書く値
     * @param setting {@code sendSyncInterpretsLineSeparator} の指定
     * @return 本体が YAML から読んだ値
     */
    private String excelToYamlValue(String cell, Boolean setting) throws IOException {
        Path in = excelBook(cell);
        Path out = folder.newFolder().toPath();
        TestDataConverter.convert(new ConversionRequest.Builder()
                .sourceFormat(DataFormat.XLS).targetFormat(DataFormat.YAML).inputPath(in).outputPath(out)
                .sendSyncInterpretsLineSeparator(setting).build());
        FixedLengthFile file = YamlFrameworkOracle.sendSyncBodyByIdentifier(
                out.toString(), "FooTest/case1", "A", DataType.RESPONSE_BODY_MESSAGES);
        return YamlFrameworkOracle.recordValues(file).get(0).get(0);
    }

    /**
     * YAML を作り、本体に読ませた値を返す。
     *
     * @param escaped YAML の二重引用符の中に書く値
     * @return 本体が YAML から読んだ値
     */
    private String yamlValue(String escaped) throws IOException {
        Path in = yamlDir(escaped);
        FixedLengthFile file = YamlFrameworkOracle.sendSyncBodyByIdentifier(
                in.toString(), "FooTest/case1", "A", DataType.RESPONSE_BODY_MESSAGES);
        return YamlFrameworkOracle.recordValues(file).get(0).get(0);
    }

    /**
     * YAML を YAML→Excel に変換し、変換した Excel を、設定 A または B で本体に読ませた値を返す。
     *
     * @param escaped           YAML の二重引用符の中に書く値
     * @param setting           {@code sendSyncInterpretsLineSeparator} の指定
     * @param withLineSeparator Excel を読む設定が A（{@code LineSeparatorInterpreter} あり）なら {@code true}
     * @return 本体が Excel から読んだ値
     */
    private String yamlToExcelValue(String escaped, Boolean setting, boolean withLineSeparator) throws IOException {
        Path in = yamlDir(escaped);
        Path out = folder.newFolder().toPath();
        TestDataConverter.convert(new ConversionRequest.Builder()
                .sourceFormat(DataFormat.YAML).targetFormat(DataFormat.XLS).inputPath(in).outputPath(out)
                .sendSyncInterpretsLineSeparator(setting).build());
        FixedLengthFile file = FrameworkOracle.sendSyncBodyByIdentifier(
                out.toString(), "FooTest/case1", "A", DataType.RESPONSE_BODY_MESSAGES, withLineSeparator);
        return FrameworkOracle.recordValues(file).get(0).get(0);
    }

    /**
     * 1 つの応答電文（グループ ID なし）を持つブックを作る。
     *
     * @param cell データ行のセルの値
     * @return ブックを置いたディレクトリ
     */
    private Path excelBook(String cell) throws IOException {
        Path in = folder.newFolder().toPath();
        String[][] rows = {{"RESPONSE_BODY_MESSAGES=A"}, {"text-encoding", "UTF-8"}, {"no", "f1"}, {"", "半角英字"}, {"", "20"}, {"1", cell}};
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
        return in;
    }

    /**
     * 1 つの応答電文（グループ ID なし）を持つ YAML のディレクトリを作る。
     *
     * @param escaped YAML の二重引用符の中に書く値
     * @return YAML を置いたディレクトリ
     */
    private Path yamlDir(String escaped) throws IOException {
        Path in = folder.newFolder().toPath();
        Files.createDirectories(in.resolve("FooTest"));
        String yaml = "response_body_messages:\n"
                + "  - id: \"A\"\n"
                + "    directives:\n      \"text-encoding\": \"UTF-8\"\n"
                + "    records:\n      - record_type: \"no\"\n        fields:\n"
                + "          - {name: \"f1\", type: \"半角英字\", length: \"20\"}\n"
                + "        rows:\n          - [\"" + escaped + "\"]\n";
        Files.write(in.resolve("FooTest/case1.yaml"), yaml.getBytes(StandardCharsets.UTF_8));
        return in;
    }
}
