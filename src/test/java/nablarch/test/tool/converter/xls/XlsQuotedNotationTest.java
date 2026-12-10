package nablarch.test.tool.converter.xls;

import static org.hamcrest.CoreMatchers.containsString;
import static org.hamcrest.CoreMatchers.is;
import static org.junit.Assert.assertThat;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import nablarch.test.tool.converter.ConversionRequest;
import nablarch.test.tool.converter.DataFormat;
import nablarch.test.tool.converter.TestDataConverter;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/**
 * Excel 形式で、フィールド名・レコード種別・LIST_MAP のキー・マーカー行を引用符で囲んだデータを、
 * 囲まないデータと同じに読むことを確かめるテストクラス。
 *
 * <p>
 * 本体は、すべてのセルに引用符を外すインタープリタを掛けてから読むため、フィールド名・レコード種別・
 * {@code LIST_MAP} のキー・セル全体を囲んだマーカー行は、囲んでも囲まなくても同じに読む。
 * このテストでは、実際の {@code .xlsx} を Excel→YAML に変換し、囲まないデータを変換した結果と同じになることを確かめる。
 * 一方、{@code LIST_MAP="p"} のように識別子の部分だけを囲んだものは、本体も引用符を外さず、
 * 引用符を含む名前として読む。変換ツールもそのとおりに読む。
 * </p>
 */
public class XlsQuotedNotationTest {

    /** 引用符 */
    private static final String Q = "\"";

    /** 一時ディレクトリ */
    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    /**
     * Given: フィールド名 {@code "f1"} とレコード種別 {@code "data"} を囲んだ {@code MESSAGE}。
     * When : Excel→YAML に変換する。
     * Then : 囲まないデータと同じ YAML になる。
     */
    @Test
    public void message_quotedFieldNameAndRecordType_sameAsUnquoted() throws Exception {
        assertSameAsUnquoted(
                new String[][] {{"MESSAGE=m1"}, {Q + "data" + Q, Q + "f1" + Q, "f2"},
                        {"", "半角英字", "半角英字"}, {"", "3", "3"}, {"", "abc", "def"}},
                new String[][] {{"MESSAGE=m1"}, {"data", "f1", "f2"},
                        {"", "半角英字", "半角英字"}, {"", "3", "3"}, {"", "abc", "def"}});
    }

    /**
     * Given: フィールド名とレコード種別を囲んだ固定長ファイルと可変長ファイル。
     * When : Excel→YAML に変換する。
     * Then : どちらも、囲まないデータと同じ YAML になる。
     */
    @Test
    public void fixedAndVariableFiles_quotedFieldNameAndRecordType_sameAsUnquoted() throws Exception {
        assertSameAsUnquoted(
                new String[][] {{"SETUP_FIXED=test.dat"}, {Q + "data" + Q, Q + "f1" + Q, "f2"},
                        {"", "半角英字", "半角英字"}, {"", "3", "3"}, {"", "abc", "def"}},
                new String[][] {{"SETUP_FIXED=test.dat"}, {"data", "f1", "f2"},
                        {"", "半角英字", "半角英字"}, {"", "3", "3"}, {"", "abc", "def"}});
        assertSameAsUnquoted(
                new String[][] {{"SETUP_VARIABLE=in.csv"}, {Q + "data" + Q, Q + "f1" + Q},
                        {"", "半角英字"}, {"", "abc"}},
                new String[][] {{"SETUP_VARIABLE=in.csv"}, {"data", "f1"}, {"", "半角英字"}, {"", "abc"}});
    }

    /**
     * Given: フィールド名とレコード種別を囲んだ、送信同期メッセージの電文（{@code RESPONSE_BODY_MESSAGES}）。
     * When : Excel→YAML に変換する。
     * Then : 囲まないデータと同じ YAML になる。
     */
    @Test
    public void sendSyncMessage_quotedFieldNameAndRecordType_sameAsUnquoted() throws Exception {
        assertSameAsUnquoted(
                new String[][] {{"RESPONSE_BODY_MESSAGES[g1]=A"}, {"text-encoding", "UTF-8"},
                        {Q + "no" + Q, Q + "f1" + Q}, {"", "半角英字"}, {"", "5"}, {"1", "v"}},
                new String[][] {{"RESPONSE_BODY_MESSAGES[g1]=A"}, {"text-encoding", "UTF-8"},
                        {"no", "f1"}, {"", "半角英字"}, {"", "5"}, {"1", "v"}});
    }

    /**
     * Given: キー {@code "k"} を囲んだ {@code LIST_MAP}（値は {@code 1}・{@code 2}）。
     * When : Excel→YAML に変換する。
     * Then : 囲まないデータと同じ YAML になり、キー {@code k} の値が {@code null} にならず {@code 1} になる。
     */
    @Test
    public void listMap_quotedKey_sameAsUnquotedAndKeepsValue() throws Exception {
        String yaml = assertSameAsUnquoted(
                new String[][] {{"LIST_MAP=p"}, {Q + "k" + Q, "v"}, {"1", "2"}},
                new String[][] {{"LIST_MAP=p"}, {"k", "v"}, {"1", "2"}});
        assertThat(yaml, containsString("\"k\": \"1\""));
    }

    /**
     * Given: セル全体を囲んだマーカー行（テーブル・{@code LIST_MAP}・グループ ID 付きのテーブル）。
     * When : Excel→YAML に変換する。
     * Then : 囲まないデータと同じ YAML になり、ブロックが落ちない。
     */
    @Test
    public void markerRow_wholeCellQuoted_sameAsUnquoted() throws Exception {
        String table = assertSameAsUnquoted(
                new String[][] {{Q + "SETUP_TABLE=T" + Q}, {"ID"}, {"1"}},
                new String[][] {{"SETUP_TABLE=T"}, {"ID"}, {"1"}});
        assertThat(table, containsString("table: \"T\""));
        String listMap = assertSameAsUnquoted(
                new String[][] {{Q + "LIST_MAP=p" + Q}, {"k"}, {"1"}},
                new String[][] {{"LIST_MAP=p"}, {"k"}, {"1"}});
        assertThat(listMap, containsString("id: \"p\""));
        String group = assertSameAsUnquoted(
                new String[][] {{Q + "SETUP_TABLE[g]=T" + Q}, {"ID"}, {"1"}},
                new String[][] {{"SETUP_TABLE[g]=T"}, {"ID"}, {"1"}});
        assertThat(group, containsString("group_id: \"g\""));
    }

    /**
     * Given: セル全体を囲んだマーカー行（{@code SETUP_FIXED}・{@code MESSAGE}・送信同期の電文・小文字のテーブル名・
     *        {@code EXPECTED_TABLE}）。
     * When : Excel→YAML に変換する。
     * Then : どれも、囲まないデータと同じ YAML になる。
     */
    @Test
    public void markerRow_wholeCellQuoted_otherDataTypes_sameAsUnquoted() throws Exception {
        assertSameAsUnquoted(
                new String[][] {{Q + "SETUP_FIXED=test.dat" + Q}, {"data", "f1"}, {"", "半角英字"}, {"", "3"}, {"", "abc"}},
                new String[][] {{"SETUP_FIXED=test.dat"}, {"data", "f1"}, {"", "半角英字"}, {"", "3"}, {"", "abc"}});
        assertSameAsUnquoted(
                new String[][] {{Q + "MESSAGE=m1" + Q}, {"data", "f1"}, {"", "半角英字"}, {"", "3"}, {"", "abc"}},
                new String[][] {{"MESSAGE=m1"}, {"data", "f1"}, {"", "半角英字"}, {"", "3"}, {"", "abc"}});
        assertSameAsUnquoted(
                new String[][] {{Q + "RESPONSE_BODY_MESSAGES[g1]=A" + Q}, {"text-encoding", "UTF-8"},
                        {"no", "f1"}, {"", "半角英字"}, {"", "5"}, {"1", "v"}},
                new String[][] {{"RESPONSE_BODY_MESSAGES[g1]=A"}, {"text-encoding", "UTF-8"},
                        {"no", "f1"}, {"", "半角英字"}, {"", "5"}, {"1", "v"}});
        String lower = assertSameAsUnquoted(
                new String[][] {{Q + "SETUP_TABLE=t" + Q}, {"ID"}, {"1"}},
                new String[][] {{"SETUP_TABLE=t"}, {"ID"}, {"1"}});
        assertThat(lower, containsString("table: \"T\""));
        assertSameAsUnquoted(
                new String[][] {{Q + "EXPECTED_TABLE=T" + Q}, {"ID"}, {"1"}},
                new String[][] {{"EXPECTED_TABLE=T"}, {"ID"}, {"1"}});
    }

    /**
     * Given: レコード種別を 2 つ持つ電文で、2 つ目の名前行（フィールド名とレコード種別）を囲んだもの。
     * When : Excel→YAML に変換する。
     * Then : 囲まないデータと同じ YAML になる。
     */
    @Test
    public void message_secondRecordQuoted_sameAsUnquoted() throws Exception {
        assertSameAsUnquoted(
                new String[][] {{"MESSAGE=m1"}, {"head", "h1"}, {"", "半角英字"}, {"", "2"}, {"", "ab"},
                        {Q + "data" + Q, Q + "f1" + Q}, {"", "半角英字"}, {"", "3"}, {"", "abc"}},
                new String[][] {{"MESSAGE=m1"}, {"head", "h1"}, {"", "半角英字"}, {"", "2"}, {"", "ab"},
                        {"data", "f1"}, {"", "半角英字"}, {"", "3"}, {"", "abc"}});
    }

    /**
     * Given: 名前行の行末に、空文字を表す記法（{@code ""}。解釈すると空になる）のセルがある電文。
     * When : Excel→YAML に変換する。
     * Then : 本体と同じく、解釈してから行末の空セルを取り除くため、そのセルは名前に入らず、
     *        行末のセルが無いデータと同じ YAML になる。
     */
    @Test
    public void message_trailingEmptyNotationInNameRow_sameAsWithout() throws Exception {
        assertSameAsUnquoted(
                new String[][] {{"MESSAGE=m1"}, {"data", "f1", Q + Q}, {"", "半角英字"}, {"", "3"}, {"", "abc"}},
                new String[][] {{"MESSAGE=m1"}, {"data", "f1"}, {"", "半角英字"}, {"", "3"}, {"", "abc"}});
    }

    /**
     * Given: ディレクティブ行（{@code file-type} など）を持つ固定長ファイルで、名前行を囲んだもの。
     * When : Excel→YAML に変換する。
     * Then : 囲まないデータと同じ YAML になる（ディレクティブ行を名前行と取り違えない）。
     */
    @Test
    public void fixedFileWithDirective_quotedNameRow_sameAsUnquoted() throws Exception {
        assertSameAsUnquoted(
                new String[][] {{"SETUP_FIXED=test.dat"}, {"text-encoding", "UTF-8"},
                        {Q + "data" + Q, Q + "f1" + Q}, {"", "半角英字"}, {"", "3"}, {"", "abc"}},
                new String[][] {{"SETUP_FIXED=test.dat"}, {"text-encoding", "UTF-8"},
                        {"data", "f1"}, {"", "半角英字"}, {"", "3"}, {"", "abc"}});
    }

    /**
     * Given: マーカーカラムだけのブロック（カラム名が {@code [ ]} で囲まれた列だけ）で、マーカー行のセル全体を囲んだもの。
     * When : Excel→YAML に変換する。
     * Then : 囲まないデータと同じ YAML になる。
     */
    @Test
    public void markerOnlyBlock_wholeCellQuotedMarkerRow_sameAsUnquoted() throws Exception {
        assertSameAsUnquoted(
                new String[][] {{Q + "SETUP_TABLE=T" + Q}, {"[memo]"}, {"x"}},
                new String[][] {{"SETUP_TABLE=T"}, {"[memo]"}, {"x"}});
    }

    /**
     * Given: カラム名が {@code null} 記法（本体は解釈すると null にする）の {@code LIST_MAP} で、データ行が無い。
     * When : Excel→YAML に変換する。
     * Then : 本体はデータ行が無ければ空として読めるため、変換も止まらず、行が 0 件で出力される。
     */
    @Test
    public void listMap_nullNotationColumnNameWithoutRows_converts() throws Exception {
        String yaml = toYaml(new String[][] {{"LIST_MAP=p"}, {"null", "v"}});
        assertThat(yaml, containsString("id: \"p\""));
        assertThat(yaml, containsString("rows: []"));
    }

    /**
     * Given: フィールド名・レコード種別・マーカー行・キーを、全角の引用符 {@code ”} で囲んだデータ
     *        （本体の QuotationTrimmer は全角の引用符も外す）。
     * When : Excel→YAML に変換する。
     * Then : どれも、囲まないデータと同じ YAML になる。
     */
    @Test
    public void fullWidthQuotes_sameAsUnquoted() throws Exception {
        String q = "\u201d";
        assertSameAsUnquoted(
                new String[][] {{q + "MESSAGE=m1" + q}, {q + "data" + q, q + "f1" + q}, {"", "半角英字"}, {"", "3"}, {"", "abc"}},
                new String[][] {{"MESSAGE=m1"}, {"data", "f1"}, {"", "半角英字"}, {"", "3"}, {"", "abc"}});
        assertSameAsUnquoted(
                new String[][] {{q + "LIST_MAP=p" + q}, {q + "k" + q, "v"}, {"1", "2"}},
                new String[][] {{"LIST_MAP=p"}, {"k", "v"}, {"1", "2"}});
    }

    /**
     * Given: グループ ID 付きの期待値の固定長ファイル（{@code EXPECTED_FIXED[g]}）で、マーカー行・フィールド名・
     *        レコード種別を囲んだもの。
     * When : Excel→YAML に変換する。
     * Then : 囲まないデータと同じ YAML になる。
     */
    @Test
    public void groupedExpectedFixed_quoted_sameAsUnquoted() throws Exception {
        assertSameAsUnquoted(
                new String[][] {{Q + "EXPECTED_FIXED[g]=out.dat" + Q}, {Q + "data" + Q, Q + "f1" + Q},
                        {"", "半角英字"}, {"", "3"}, {"", "abc"}},
                new String[][] {{"EXPECTED_FIXED[g]=out.dat"}, {"data", "f1"}, {"", "半角英字"}, {"", "3"}, {"", "abc"}});
    }

    /**
     * Given: 同じシートに、{@code LIST_MAP} のブロックが 2 つあり、2 つ目のマーカー行とキーを囲んだもの。
     * When : Excel→YAML に変換する。
     * Then : 囲まないデータと同じ YAML になる（2 つ目のブロックが落ちない・1 つ目に混ざらない）。
     */
    @Test
    public void twoListMaps_secondQuoted_sameAsUnquoted() throws Exception {
        assertSameAsUnquoted(
                new String[][] {{"LIST_MAP=p"}, {"k"}, {"1"}, {Q + "LIST_MAP=q" + Q}, {Q + "k" + Q}, {"2"}},
                new String[][] {{"LIST_MAP=p"}, {"k"}, {"1"}, {"LIST_MAP=q"}, {"k"}, {"2"}});
    }

    /**
     * Given: マーカーカラムだけのブロックで、データ行の先頭セルが二重に囲まれている
     *        （{@code ""SETUP_TABLE=X""}。本体は 1 回だけ外すため、マーカー行ではなくデータ行になる）。
     * When : Excel→YAML に変換する。
     * Then : データ行として読まれ、マーカー行と誤検出されない（先頭セルを 2 回解釈しない）。
     */
    @Test
    public void markerOnlyBlock_doublyQuotedDataRow_isNotMarker() throws Exception {
        String yaml = toYaml(new String[][] {{"LIST_MAP=p"}, {"[m]"}, {Q + Q + "LIST_MAP=q" + Q + Q}, {"y"}});
        assertThat(yaml, containsString("LIST_MAP=q"));
        assertThat(yaml, containsString("\"y\""));
    }

    /**
     * Given: 識別子の部分だけを囲んだマーカー行（{@code LIST_MAP="p"}・{@code SETUP_TABLE="T"}・
     *        {@code SETUP_TABLE["g"]=T}）。本体は、セル全体が囲まれていないため引用符を外さない。
     * When : Excel→YAML に変換する。
     * Then : 引用符を含む名前のまま出力される（本体と同じ読み方）。
     */
    @Test
    public void markerRow_partiallyQuoted_keepsQuotesInName() throws Exception {
        assertThat(toYaml(new String[][] {{"LIST_MAP=" + Q + "p" + Q}, {"k"}, {"1"}}),
                containsString("id: \"\\\"p\\\"\""));
        assertThat(toYaml(new String[][] {{"SETUP_TABLE=" + Q + "T" + Q}, {"ID"}, {"1"}}),
                containsString("table: \"\\\"T\\\"\""));
        assertThat(toYaml(new String[][] {{"SETUP_TABLE[" + Q + "g" + Q + "]=T"}, {"ID"}, {"1"}}),
                containsString("group_id: \"\\\"g\\\"\""));
    }

    // ---- ヘルパ ----

    /**
     * 囲んだデータと囲まないデータを変換し、同じ YAML になることを確かめる。
     *
     * @param quoted   引用符で囲んだデータ
     * @param unquoted 囲まないデータ
     * @return 変換後の YAML
     * @throws IOException 入出力エラー
     */
    private String assertSameAsUnquoted(String[][] quoted, String[][] unquoted) throws IOException {
        String expected = toYaml(unquoted);
        assertThat(toYaml(quoted), is(expected));
        return expected;
    }

    /**
     * 1 シートのブックを作り、Excel→YAML に変換した YAML を返す。
     *
     * @param rows シートの行
     * @return 変換後の YAML
     * @throws IOException 入出力エラー
     */
    private String toYaml(String[][] rows) throws IOException {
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
                .sourceFormat(DataFormat.XLS).targetFormat(DataFormat.YAML).inputPath(in).outputPath(out).build());
        return new String(Files.readAllBytes(out.resolve("FooTest/case1.yaml")), StandardCharsets.UTF_8);
    }
}
