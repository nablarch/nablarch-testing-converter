package nablarch.test.core.reader;

import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.CoreMatchers.nullValue;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThat;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import nablarch.test.core.db.TableData;
import nablarch.test.core.file.DataFile;
import nablarch.test.core.file.FixedLengthFile;
import nablarch.test.core.file.DataFileAccessor;
import nablarch.test.core.file.VariableLengthFile;
import nablarch.test.tool.converter.xls.BlockHeader;
import nablarch.test.tool.converter.xls.MarkerOnlyBlock;
import nablarch.test.tool.converter.xls.MessageData;

import org.junit.Test;

/**
 * {@link XlsParserAccessor}のテストクラス。
 * <p>
 * 本アクセサは本体 Parser を空 interpreters で配線し {@code parse → getResult} で
 * 生の本体器を取り出す。各テストは「本体器を返すこと」と「IN 値が記法のまま（未加工）であること」を検証する。
 * </p>
 *
 * @author kiyobot
 */
public class XlsParserAccessorTest {

    /**
     * テスト用の{@link TestDataReader}実装。
     * resource 名をキーに canned なテストデータを返却し、Excel ファイルを使わずに解析させる。
     */
    private static class FakeTestDataReader implements TestDataReader {

        /** resource 名 → 行データ */
        private final Map<String, List<List<String>>> dataByResource = new HashMap<String, List<List<String>>>();

        /** 現在オープン中のリソースのイテレータ */
        private java.util.Iterator<List<String>> current;

        /**
         * canned データを登録する。
         *
         * @param resource リソース名
         * @param lines    行データ
         * @return 自身
         */
        FakeTestDataReader put(String resource, List<List<String>> lines) {
            dataByResource.put(resource, lines);
            return this;
        }

        @Override
        public void open(String path, String dataName) {
            List<List<String>> lines = dataByResource.get(dataName);
            if (lines == null) {
                lines = new ArrayList<List<String>>();
            }
            current = lines.iterator();
        }

        @Override
        public void close() {
            current = null;
        }

        @Override
        public List<String> readLine() {
            return (current != null && current.hasNext()) ? current.next() : null;
        }

        @Override
        public boolean isResourceExisting(String basePath, String resourceName) {
            return dataByResource.containsKey(resourceName);
        }

        @Override
        public boolean isDataExisting(String basePath, String resourceName) {
            return dataByResource.containsKey(resourceName);
        }
    }

    /** ディレクトリ（ダミー） */
    private static final String DIR = "dummy-dir";

    /**
     * 行データを組み立てるユーティリティ。null セルを含められるよう{@link Arrays#asList}を使う。
     *
     * @param cells セル
     * @return 行データ
     */
    private static List<String> row(String... cells) {
        return Arrays.asList(cells);
    }

    // ------------------------------------------------------------------ readTables

    /**
     * Given: マーカーカラム・{@code ${...}}・空文字・{@code null} 記法・引用符記法を含む SETUP_TABLE ブロック。
     * When : {@code readTables(SETUP_TABLE_DATA)} を呼ぶ。
     * Then : 本体器{@link TableData}が返り、値はテスティングフレームワークが解釈したあとの値になり、
     *        マーカーカラムが除外される。{@code ${...}} は解釈されず記法のまま運ばれる。
     */
    @Test
    public void readTablesReturnsValuesInterpretedByFramework() {
        // Given
        String resource = "readTablesReturnsValuesInterpretedByFramework";
        List<List<String>> lines = new ArrayList<List<String>>();
        lines.add(row("SETUP_TABLE=USERS"));
        lines.add(row("USER_NAME", "AGE", "[NOTE]"));   // [NOTE] はマーカーカラム
        lines.add(row("${userName}", "", "memo"));       // ${...}・空セル
        lines.add(row("\"quoted\"", "null", "memo2"));   // 引用符記法・null 記法

        XlsParserAccessor accessor = new XlsParserAccessor(
                new FakeTestDataReader().put(resource, lines));

        // When
        List<TableData> tables = accessor.readTables(DIR, resource, "", DataType.SETUP_TABLE_DATA);

        // Then
        assertThat(tables.size(), is(1));
        TableData table = tables.get(0);
        assertThat(table.getTableName(), is("USERS"));
        // マーカーカラムは除外される
        assertThat(table.getColumnNames().length, is(2));
        // ${...} は解釈しないインタープリタを渡していないので記法のまま
        assertThat(table.getValue(0, "USER_NAME").toString(), is("${userName}"));
        assertThat(table.getValue(0, "AGE").toString(), is(""));
        // 引用符記法は外側 1 層が外れ、null 記法は Java null になる
        assertThat(table.getValue(1, "USER_NAME").toString(), is("quoted"));
        assertThat(table.getValue(1, "AGE"), is(nullValue()));
    }

    /**
     * Given: 複数テーブルを含む SETUP_TABLE ブロック。
     * When : {@code readTables} を呼ぶ。
     * Then : すべてのテーブルが順に収集される（グループ収集）。
     */
    @Test
    public void readTablesCollectsMultipleTables() {
        // Given
        String resource = "readTablesCollectsMultipleTables";
        List<List<String>> lines = new ArrayList<List<String>>();
        lines.add(row("SETUP_TABLE=USERS"));
        lines.add(row("USER_NAME"));
        lines.add(row("alice"));
        lines.add(row("SETUP_TABLE=ROLES"));
        lines.add(row("ROLE_NAME"));
        lines.add(row("admin"));

        XlsParserAccessor accessor = new XlsParserAccessor(
                new FakeTestDataReader().put(resource, lines));

        // When
        List<TableData> tables = accessor.readTables(DIR, resource, "", DataType.SETUP_TABLE_DATA);

        // Then
        assertThat(tables.size(), is(2));
        assertThat(tables.get(0).getTableName(), is("USERS"));
        assertThat(tables.get(1).getTableName(), is("ROLES"));
    }

    /**
     * Given: 一部カラムのみ宣言した EXPECTED_COMPLETE_TABLE ブロック。
     * When : {@code readTables(EXPECTED_COMPLETED)} を呼ぶ。
     * Then : デフォルト値補完（{@code fillDefaultValues}）が行われない（後処理なし）。
     * <p>
     * {@code TableData#fillDefaultValues()} は「宣言されていない DB カラム」を埋める実装で、
     * その過程で {@code DbInfo#getColumns} を呼び、最後に {@code setColumnNames(allColumns)} で
     * カラムを DB 全カラムへ拡張する。本アクセサの {@code StubDbInfo#getColumns} は番人として
     * 例外を投げるため、補完が走れば本テストは例外で落ちる。「例外なく完了し」かつ
     * 「カラム数が宣言数のまま（拡張されない）」ことで後処理が行われないことを識別的に実証する。
     * </p>
     */
    @Test
    public void readTablesDoesNotPostProcessExpectedCompleted() {
        // Given
        String resource = "readTablesDoesNotPostProcessExpectedCompleted";
        List<List<String>> lines = new ArrayList<List<String>>();
        lines.add(row("EXPECTED_COMPLETE_TABLE=USERS"));
        lines.add(row("USER_NAME"));    // 1 カラムのみ宣言（DB には他カラムがある想定）
        lines.add(row("${u}"));

        XlsParserAccessor accessor = new XlsParserAccessor(
                new FakeTestDataReader().put(resource, lines));

        // When: 補完が走れば StubDbInfo#getColumns が番人として例外を投げる＝ここで落ちる
        List<TableData> tables = accessor.readTables(DIR, resource, "", DataType.EXPECTED_COMPLETED);

        // Then
        assertThat(tables.size(), is(1));
        // 補完が走れば setColumnNames(allColumns) でカラムが増える。宣言数のまま＝後処理なし。
        assertThat(tables.get(0).getColumnNames().length, is(1));
        // IN 値は記法のまま
        assertThat(tables.get(0).getValue(0, "USER_NAME").toString(), is("${u}"));
    }

    /**
     * Given: EXPECTED_TABLE と EXPECTED_COMPLETE_TABLE を併置したリソース。
     * When : {@code readTables(EXPECTED_COMPLETED)} を呼ぶ。
     * Then : 指定タイプ単独（EXPECTED_COMPLETE 分のみ）を返し、EXPECTED_TABLE とマージしない。
     * <p>
     * 本体 {@code getExpectedTableData} は両タイプをマージするが、アクセサは後処理を持ち込まない。
     * </p>
     */
    @Test
    public void readTablesDoesNotMergeExpectedTypes() {
        // Given
        String resource = "readTablesDoesNotMergeExpectedTypes";
        List<List<String>> lines = new ArrayList<List<String>>();
        lines.add(row("EXPECTED_TABLE=PLAIN"));
        lines.add(row("COL"));
        lines.add(row("plain"));
        lines.add(row("EXPECTED_COMPLETE_TABLE=COMP"));
        lines.add(row("COL"));
        lines.add(row("comp"));

        XlsParserAccessor accessor = new XlsParserAccessor(
                new FakeTestDataReader().put(resource, lines));

        // When
        List<TableData> completed = accessor.readTables(DIR, resource, "", DataType.EXPECTED_COMPLETED);

        // Then: EXPECTED_COMPLETED 単独＝COMP のみ（EXPECTED_TABLE の PLAIN を含まない＝マージしない）
        assertThat(completed.size(), is(1));
        assertThat(completed.get(0).getTableName(), is("COMP"));
    }

    /**
     * Given: 対象タイプのブロックが存在しないリソース。
     * When : {@code readTables} を呼ぶ。
     * Then : 空リストが返る。
     */
    @Test
    public void readTablesReturnsEmptyWhenNoBlock() {
        // Given
        String resource = "readTablesReturnsEmptyWhenNoBlock";
        List<List<String>> lines = new ArrayList<List<String>>();
        lines.add(row("LIST_MAP=other"));
        lines.add(row("KEY"));
        lines.add(row("v"));

        XlsParserAccessor accessor = new XlsParserAccessor(
                new FakeTestDataReader().put(resource, lines));

        // When
        List<TableData> tables = accessor.readTables(DIR, resource, "", DataType.SETUP_TABLE_DATA);

        // Then
        assertThat(tables.isEmpty(), is(true));
    }

    /**
     * Given: readTables にファイル系の DataType を渡す。
     * When : 呼び出す。
     * Then : {@link IllegalArgumentException} が送出される（不正タイプの早期検出）。
     */
    @Test
    public void readTablesRejectsNonTableType() {
        // Given
        XlsParserAccessor accessor = new XlsParserAccessor(new FakeTestDataReader());
        // When
        try {
            accessor.readTables(DIR, "x", "", DataType.SETUP_FIXED);
            fail("IllegalArgumentException が送出されるべき");
        } catch (IllegalArgumentException e) {
            // Then
            // OK: IllegalArgumentException が送出されること
        }
    }

    /**
     * Given: EXPECTED_TABLE ブロック。
     * When : {@code readTables(EXPECTED_TABLE_DATA)} を呼ぶ。
     * Then : 当該タイプのテーブルが取得できる（許容タイプの網羅）。
     */
    @Test
    public void readTablesSupportsExpectedTableType() {
        // Given
        String resource = "readTablesSupportsExpectedTableType";
        List<List<String>> lines = new ArrayList<List<String>>();
        lines.add(row("EXPECTED_TABLE=USERS"));
        lines.add(row("USER_NAME"));
        lines.add(row("${u}"));

        XlsParserAccessor accessor = new XlsParserAccessor(
                new FakeTestDataReader().put(resource, lines));

        // When
        List<TableData> tables = accessor.readTables(DIR, resource, "", DataType.EXPECTED_TABLE_DATA);

        // Then
        assertThat(tables.size(), is(1));
        assertThat(tables.get(0).getValue(0, "USER_NAME").toString(), is("${u}"));
    }

    // ------------------------------------------------------------------ readListMap

    /**
     * Given: マーカーカラム・{@code ${...}}・null を含む LIST_MAP ブロック。
     * When : {@code readListMap} を呼ぶ。
     * Then : {@code List<Map<String,String>>}が返り、IN 値が記法のまま、マーカーカラムが除外される。
     */
    @Test
    public void readListMapReturnsRawRows() {
        // Given
        String resource = "readListMapReturnsRawRows";
        List<List<String>> lines = new ArrayList<List<String>>();
        lines.add(row("LIST_MAP=result"));
        lines.add(row("ID", "NAME", "[MARK]"));
        lines.add(row("${id}", "", "x"));

        XlsParserAccessor accessor = new XlsParserAccessor(
                new FakeTestDataReader().put(resource, lines));

        // When
        List<Map<String, String>> rows = accessor.readListMap(DIR, resource, "result");

        // Then
        assertThat(rows.size(), is(1));
        Map<String, String> r = rows.get(0);
        assertThat(r.containsKey("[MARK]"), is(false));   // マーカーカラム除外
        assertThat(r.get("ID"), is("${id}"));             // 記法のまま
        assertThat(r.get("NAME"), is(""));
    }

    // ------------------------------------------------------------------ readListMapColumnNames

    /**
     * Given: アルファベット逆順（Z, A, M）のカラム名を持つ LIST_MAP ブロック。
     * When : {@code readListMapColumnNames} を呼ぶ。
     * Then : Excel の記述順（Z, A, M）でカラム名が返る（アルファベット順にならない）。
     */
    @Test
    public void readListMapColumnNames_returnsColumnsInDeclarationOrder() {
        // Given
        String resource = "readListMapColumnNames_returnsColumnsInDeclarationOrder";
        List<List<String>> lines = new ArrayList<List<String>>();
        lines.add(row("LIST_MAP=ordered"));
        lines.add(row("Z", "A", "M"));
        lines.add(row("z1", "a1", "m1"));

        XlsParserAccessor accessor = new XlsParserAccessor(
                new FakeTestDataReader().put(resource, lines));

        // When
        List<String> columnNames = accessor.readListMapColumnNames(DIR, resource, "ordered");

        // Then: 記述順（Z, A, M）で返り、アルファベット順（A, M, Z）にならない
        assertThat(columnNames.size(), is(3));
        assertThat(columnNames.get(0), is("Z"));
        assertThat(columnNames.get(1), is("A"));
        assertThat(columnNames.get(2), is("M"));
    }

    /**
     * Given: 指定した id に対応する LIST_MAP ブロックが存在しないリソース。
     * When : {@code readListMapColumnNames} を呼ぶ。
     * Then : 空リストが返る。
     */
    @Test
    public void readListMapColumnNames_returnsEmptyWhenBlockAbsent() {
        // Given
        String resource = "readListMapColumnNames_returnsEmptyWhenBlockAbsent";
        List<List<String>> lines = new ArrayList<List<String>>();
        lines.add(row("LIST_MAP=present"));
        lines.add(row("COL"));
        lines.add(row("v"));

        XlsParserAccessor accessor = new XlsParserAccessor(
                new FakeTestDataReader().put(resource, lines));

        // When
        List<String> columnNames = accessor.readListMapColumnNames(DIR, resource, "absent");

        // Then
        assertThat(columnNames.isEmpty(), is(true));
    }

    // ------------------------------------------------------------------ readFiles

    /**
     * Given: SETUP_FIXED の固定長ファイルブロック（{@code ${...}}を含む）。
     * When : {@code readFiles(SETUP_FIXED)} を呼ぶ。
     * Then : 本体器{@link nablarch.test.core.file.FixedLengthFile}が返り、IN 値が記法のまま。
     */
    @Test
    public void readFilesReturnsRawFixedLengthFile() {
        // Given
        String resource = "readFilesReturnsRawFixedLengthFile";
        List<List<String>> lines = new ArrayList<List<String>>();
        lines.add(row("SETUP_FIXED=test.dat"));
        lines.add(row("data", "field1", "field2"));     // フィールド名行
        lines.add(row("", "半角英字", "半角英字"));        // 型（NTF が受け付ける型名称）
        lines.add(row("", "10", "5"));                   // 長さ
        lines.add(row("", "${value}", "abc"));           // データ行

        XlsParserAccessor accessor = new XlsParserAccessor(
                new FakeTestDataReader().put(resource, lines));

        // When
        List<? extends DataFile> files = accessor.readFiles(DIR, resource, "", DataType.SETUP_FIXED);

        // Then
        assertThat(files.size(), is(1));
        DataFile file = files.get(0);
        assertThat(file.getPath(), is("test.dat"));
        // IN 値は記法のまま（未加工）。値は file 相乗りアクセサ経由で読む。
        Map<String, String> values = DataFileAccessor.read(file).getFragments().get(0).getValues().get(0);
        assertThat(values.get("field1"), is("${value}"));
        assertThat(values.get("field2"), is("abc"));
    }

    /**
     * Given: EXPECTED_VARIABLE の可変長ファイルブロック。
     * When : {@code readFiles(EXPECTED_VARIABLE)} を呼ぶ。
     * Then : 本体器{@link VariableLengthFile}が返る。
     */
    @Test
    public void readFilesReturnsVariableLengthFile() {
        // Given
        String resource = "readFilesReturnsVariableLengthFile";
        List<List<String>> lines = new ArrayList<List<String>>();
        lines.add(row("EXPECTED_VARIABLE=var.csv"));
        lines.add(row("data", "field1"));
        lines.add(row("", "半角英字"));      // 可変長は型のみ（長さなし）
        lines.add(row("", "${v}"));         // データ行

        XlsParserAccessor accessor = new XlsParserAccessor(
                new FakeTestDataReader().put(resource, lines));

        // When
        List<? extends DataFile> files = accessor.readFiles(DIR, resource, "", DataType.EXPECTED_VARIABLE);

        // Then
        assertThat(files.size(), is(1));
        assertThat(files.get(0) instanceof VariableLengthFile, is(true));
        assertThat(DataFileAccessor.read(files.get(0)).getFragments().get(0).getValues().get(0).get("field1"),
                is("${v}"));
    }

    /**
     * Given: EXPECTED_FIXED の固定長ファイルブロック。
     * When : {@code readFiles(EXPECTED_FIXED)} を呼ぶ。
     * Then : 固定長ファイルが取得できる（許容タイプの網羅）。
     */
    @Test
    public void readFilesSupportsExpectedFixed() {
        // Given
        String resource = "readFilesSupportsExpectedFixed";
        List<List<String>> lines = new ArrayList<List<String>>();
        lines.add(row("EXPECTED_FIXED=exp.dat"));
        lines.add(row("data", "field1"));
        lines.add(row("", "半角英字"));
        lines.add(row("", "5"));
        lines.add(row("", "${e}"));

        XlsParserAccessor accessor = new XlsParserAccessor(
                new FakeTestDataReader().put(resource, lines));

        // When
        List<? extends DataFile> files = accessor.readFiles(DIR, resource, "", DataType.EXPECTED_FIXED);

        // Then
        assertThat(files.size(), is(1));
        assertThat(DataFileAccessor.read(files.get(0)).getFragments().get(0).getValues().get(0).get("field1"),
                is("${e}"));
    }

    /**
     * Given: SETUP_VARIABLE の可変長ファイルブロック。
     * When : {@code readFiles(SETUP_VARIABLE)} を呼ぶ。
     * Then : 可変長ファイルが取得できる（許容タイプの網羅）。
     */
    @Test
    public void readFilesSupportsSetupVariable() {
        // Given
        String resource = "readFilesSupportsSetupVariable";
        List<List<String>> lines = new ArrayList<List<String>>();
        lines.add(row("SETUP_VARIABLE=in.csv"));
        lines.add(row("data", "field1"));
        lines.add(row("", "半角英字"));
        lines.add(row("", "${s}"));

        XlsParserAccessor accessor = new XlsParserAccessor(
                new FakeTestDataReader().put(resource, lines));

        // When
        List<? extends DataFile> files = accessor.readFiles(DIR, resource, "", DataType.SETUP_VARIABLE);

        // Then
        assertThat(files.size(), is(1));
        assertThat(files.get(0) instanceof VariableLengthFile, is(true));
        assertThat(DataFileAccessor.read(files.get(0)).getFragments().get(0).getValues().get(0).get("field1"),
                is("${s}"));
    }

    /**
     * Given: readFiles にテーブル系の DataType を渡す。
     * When : 呼び出す。
     * Then : {@link IllegalArgumentException} が送出される。
     */
    @Test
    public void readFilesRejectsNonFileType() {
        // Given
        XlsParserAccessor accessor = new XlsParserAccessor(new FakeTestDataReader());
        // When
        try {
            accessor.readFiles(DIR, "x", "", DataType.LIST_MAP);
            fail("IllegalArgumentException が送出されるべき");
        } catch (IllegalArgumentException e) {
            // Then
            // OK: IllegalArgumentException が送出されること
        }
    }

    // ------------------------------------------------------------------ readMessage

    /**
     * Given: FW 制御ヘッダ（{@code ${...}}を含む）を持つ MESSAGE ブロック。
     * When : {@code readMessage} を呼ぶ。
     * Then : {@link MessageData}が返り、FW ヘッダ値が記法のまま（未加工）。
     */
    @Test
    public void readMessageReturnsRawMessagePool() {
        // Given
        String resource = "readMessageReturnsRawMessagePool";
        List<List<String>> lines = new ArrayList<List<String>>();
        lines.add(row("MESSAGE=msg1"));
        lines.add(row("requestId", "${rid}"));
        lines.add(row("userId", "U001"));

        XlsParserAccessor accessor = new XlsParserAccessor(
                new FakeTestDataReader().put(resource, lines));

        // When
        MessageData message = accessor.readMessage(DIR, resource, "msg1");

        // Then
        assertNotNull(message);
        assertThat(message.getFwHeader().get("requestId"), is("${rid}"));
        assertThat(message.getFwHeader().get("userId"), is("U001"));
        // 本文（固定長ファイル）も取り出せる
        assertNotNull(message.getBody());
    }

    /**
     * Given: MESSAGE ブロックが存在しないリソース。
     * When : {@code readMessage} を呼ぶ。
     * Then : {@code null} が返る（本体 {@link MessageParser} の挙動を踏襲）。
     */
    @Test
    public void readMessageReturnsNullWhenNoBlock() {
        // Given
        String resource = "readMessageReturnsNullWhenNoBlock";
        List<List<String>> lines = new ArrayList<List<String>>();
        lines.add(row("LIST_MAP=x"));
        lines.add(row("K"));
        lines.add(row("v"));

        XlsParserAccessor accessor = new XlsParserAccessor(
                new FakeTestDataReader().put(resource, lines));

        // When
        MessageData message = accessor.readMessage(DIR, resource, "missing");

        // Then
        assertThat(message, is(nullValue()));
    }

    // ------------------------------------------------------------- readSendSyncMessages

    /**
     * Given: グループ {@code [case1]} に属する EXPECTED_REQUEST_HEADER_MESSAGES ブロック 1 件。
     * When : {@code readSendSyncMessages} をそのグループ・データタイプで呼ぶ。
     * Then : 本文（固定長ファイル）が 1 件返り、{@link DataFile#getPath()} がマーカー識別子に一致する。
     */
    @Test
    public void readSendSyncMessagesReturnsRawBodiesForGroup() {
        // Given
        String resource = "readSendSyncMessagesReturnsRawBodiesForGroup";
        List<List<String>> lines = new ArrayList<List<String>>();
        lines.add(row("EXPECTED_REQUEST_HEADER_MESSAGES[case1]=RM21AA0104_01"));
        lines.add(row("no", "requestId"));
        lines.add(row("", "半角"));
        lines.add(row("", "20"));
        lines.add(row("1", "RM21AA0104_01"));

        XlsParserAccessor accessor = new XlsParserAccessor(
                new FakeTestDataReader().put(resource, lines));

        // When
        List<FixedLengthFile> bodies = accessor.readSendSyncMessages(
                DIR, resource, "case1", DataType.EXPECTED_REQUEST_HEADER_MESSAGES);

        // Then
        assertThat(bodies.size(), is(1));
        assertThat(bodies.get(0).getPath(), is("RM21AA0104_01"));
    }

    /**
     * Given: 同一グループ {@code [case1]} に識別子の異なる 2 ブロック。
     * When : {@code readSendSyncMessages} を呼ぶ。
     * Then : 識別子ごとに本文が 1 件ずつ（計 2 件）返る。
     */
    @Test
    public void readSendSyncMessagesReturnsAllBlocksInGroup() {
        // Given
        String resource = "readSendSyncMessagesReturnsAllBlocksInGroup";
        List<List<String>> lines = new ArrayList<List<String>>();
        lines.add(row("EXPECTED_REQUEST_HEADER_MESSAGES[case1]=RM21AA0104_01"));
        lines.add(row("no", "requestId"));
        lines.add(row("", "半角"));
        lines.add(row("", "20"));
        lines.add(row("1", "RM21AA0104_01"));
        lines.add(row("EXPECTED_REQUEST_HEADER_MESSAGES[case1]=RM21AA0104_02"));
        lines.add(row("no", "requestId"));
        lines.add(row("", "半角"));
        lines.add(row("", "20"));
        lines.add(row("1", "RM21AA0104_02"));

        XlsParserAccessor accessor = new XlsParserAccessor(
                new FakeTestDataReader().put(resource, lines));

        // When
        List<FixedLengthFile> bodies = accessor.readSendSyncMessages(
                DIR, resource, "case1", DataType.EXPECTED_REQUEST_HEADER_MESSAGES);

        // Then
        assertThat(bodies.size(), is(2));
        assertThat(bodies.get(0).getPath(), is("RM21AA0104_01"));
        assertThat(bodies.get(1).getPath(), is("RM21AA0104_02"));
    }

    /**
     * Given: 対象グループのブロックが存在しないリソース。
     * When : {@code readSendSyncMessages} を呼ぶ。
     * Then : 空リストが返る。
     */
    @Test
    public void readSendSyncMessagesEmptyWhenNoMatch() {
        // Given
        String resource = "readSendSyncMessagesEmptyWhenNoMatch";
        List<List<String>> lines = new ArrayList<List<String>>();
        lines.add(row("EXPECTED_REQUEST_HEADER_MESSAGES[case1]=RM21AA0104_01"));
        lines.add(row("no", "requestId"));
        lines.add(row("", "半角"));
        lines.add(row("", "20"));
        lines.add(row("1", "RM21AA0104_01"));

        XlsParserAccessor accessor = new XlsParserAccessor(
                new FakeTestDataReader().put(resource, lines));

        // When
        List<FixedLengthFile> bodies = accessor.readSendSyncMessages(
                DIR, resource, "other", DataType.EXPECTED_REQUEST_HEADER_MESSAGES);

        // Then
        assertTrue(bodies.isEmpty());
    }

    // ------------------------------------------------------------------ readHeaders

    /**
     * Given: 複数のデータタイプ（テーブル・ファイル・LIST_MAP・メッセージ）が混在するリソース。
     * When : {@code readHeaders} を呼ぶ。
     * Then : 全マーカー行が記述順に列挙され、データタイプ・グループ ID・識別子が分解される。
     */
    @Test
    public void readHeadersEnumeratesAllBlocksInDescriptionOrder() {
        // Given
        String resource = "readHeadersEnumeratesAllBlocksInDescriptionOrder";
        List<List<String>> lines = new ArrayList<List<String>>();
        lines.add(row("SETUP_TABLE=USERS"));
        lines.add(row("USER_NAME"));
        lines.add(row("alice"));
        lines.add(row("SETUP_FIXED=in.dat"));
        lines.add(row("data", "f1"));
        lines.add(row("", "半角英字"));
        lines.add(row("", "5"));
        lines.add(row("", "x"));
        lines.add(row("LIST_MAP=result"));
        lines.add(row("ID"));
        lines.add(row("1"));
        lines.add(row("MESSAGE=msg1"));
        lines.add(row("requestId", "R001"));

        XlsParserAccessor accessor = new XlsParserAccessor(
                new FakeTestDataReader().put(resource, lines));

        // When
        List<BlockHeader> headers = accessor.readHeaders(DIR, resource);

        // Then
        assertThat(headers.size(), is(4));
        assertThat(headers.get(0).getType(), is(DataType.SETUP_TABLE_DATA));
        assertThat(headers.get(0).getGroupId(), is(""));
        assertThat(headers.get(0).getIdentifier(), is("USERS"));
        assertThat(headers.get(1).getType(), is(DataType.SETUP_FIXED));
        assertThat(headers.get(1).getIdentifier(), is("in.dat"));
        assertThat(headers.get(2).getType(), is(DataType.LIST_MAP));
        assertThat(headers.get(2).getIdentifier(), is("result"));
        assertThat(headers.get(3).getType(), is(DataType.MESSAGE));
        assertThat(headers.get(3).getIdentifier(), is("msg1"));
    }

    /**
     * Given: グループ ID 付きマーカー（{@code SETUP_TABLE[g1]=USERS}）。
     * When : {@code readHeaders} を呼ぶ。
     * Then : グループ ID が<b>生値の</b> {@code g1}、識別子が {@code USERS} として切り出される
     *        （半角角括弧は Excel 形式の書式であり、{@code markerGroupId} が外す）。
     */
    @Test
    public void readHeadersExtractsGroupId() {
        // Given
        String resource = "readHeadersExtractsGroupId";
        List<List<String>> lines = new ArrayList<List<String>>();
        lines.add(row("SETUP_TABLE[g1]=USERS"));
        lines.add(row("USER_NAME"));
        lines.add(row("alice"));

        XlsParserAccessor accessor = new XlsParserAccessor(
                new FakeTestDataReader().put(resource, lines));

        // When
        List<BlockHeader> headers = accessor.readHeaders(DIR, resource);

        // Then
        assertThat(headers.size(), is(1));
        assertThat(headers.get(0).getType(), is(DataType.SETUP_TABLE_DATA));
        assertThat(headers.get(0).getGroupId(), is("g1"));
        assertThat(headers.get(0).getIdentifier(), is("USERS"));
    }

    /**
     * Given: 同一データタイプ・同一グループの複数ブロック。
     * When : {@code readHeaders} を呼ぶ。
     * Then : 各ブロックが個別のヘッダとして記述順に列挙される（重複排除は呼び出し側の責務）。
     */
    @Test
    public void readHeadersListsEachBlockEvenWhenSameTypeAndGroup() {
        // Given
        String resource = "readHeadersListsEachBlockEvenWhenSameTypeAndGroup";
        List<List<String>> lines = new ArrayList<List<String>>();
        lines.add(row("SETUP_TABLE=USERS"));
        lines.add(row("USER_NAME"));
        lines.add(row("alice"));
        lines.add(row("SETUP_TABLE=ROLES"));
        lines.add(row("ROLE_NAME"));
        lines.add(row("admin"));

        XlsParserAccessor accessor = new XlsParserAccessor(
                new FakeTestDataReader().put(resource, lines));

        // When
        List<BlockHeader> headers = accessor.readHeaders(DIR, resource);

        // Then
        assertThat(headers.size(), is(2));
        assertThat(headers.get(0).getIdentifier(), is("USERS"));
        assertThat(headers.get(1).getIdentifier(), is("ROLES"));
    }

    /**
     * Given: マーカー行が存在しないリソース。
     * When : {@code readHeaders} を呼ぶ。
     * Then : 空リストが返る。
     */
    @Test
    public void readHeadersReturnsEmptyWhenNoMarker() {
        // Given
        String resource = "readHeadersReturnsEmptyWhenNoMarker";
        List<List<String>> lines = new ArrayList<List<String>>();
        lines.add(row("just", "some", "data"));

        XlsParserAccessor accessor = new XlsParserAccessor(
                new FakeTestDataReader().put(resource, lines));

        // When
        List<BlockHeader> headers = accessor.readHeaders(DIR, resource);

        // Then
        assertThat(headers.isEmpty(), is(true));
    }
    /**
     * Given: 角括弧が開いたまま閉じていないマーカー（{@code SETUP_TABLE[g1=USERS}）。
     * When : {@code readHeaders} を呼ぶ。
     * Then : 角括弧を外さず、データタイプ名と {@code =} の間をそのままグループ ID にする。
     *
     * <p>
     * 担保：{@code markerGroupId} の「先頭が {@code [} だが末尾が {@code ]} でない」側。
     * 外すのは<b>対になっている</b>角括弧だけであり、片方だけの角括弧は書式ではなく値として扱う。
     * </p>
     */
    @Test
    public void readHeadersKeepsUnclosedBracketAsPartOfGroupId() {
        // Given
        String resource = "readHeadersKeepsUnclosedBracketAsPartOfGroupId";
        List<List<String>> lines = new ArrayList<List<String>>();
        lines.add(row("SETUP_TABLE[g1=USERS"));
        lines.add(row("USER_NAME"));
        lines.add(row("alice"));

        XlsParserAccessor accessor = new XlsParserAccessor(
                new FakeTestDataReader().put(resource, lines));

        // When
        List<BlockHeader> headers = accessor.readHeaders(DIR, resource);

        // Then
        assertThat(headers.size(), is(1));
        assertThat(headers.get(0).getGroupId(), is("[g1"));
        assertThat(headers.get(0).getIdentifier(), is("USERS"));
    }

    /**
     * Given: グループ ID に {@code =} を含むマーカー（{@code SETUP_TABLE[a=b]=FOO}）。
     * When : {@code readHeaders} を呼ぶ。
     * Then : {@link IllegalArgumentException} で止まる。
     *
     * <p>担保：{@code groupIdContainsEquals} の「角括弧の中に {@code =} がある」側。</p>
     */
    @Test
    public void readHeadersRejectsEqualsSignInGroupId() {
        // Given
        String resource = "readHeadersRejectsEqualsSignInGroupId";
        List<List<String>> lines = new ArrayList<List<String>>();
        lines.add(row("SETUP_TABLE[a=b]=FOO"));
        lines.add(row("ID"));
        lines.add(row("1"));
        XlsParserAccessor accessor = new XlsParserAccessor(
                new FakeTestDataReader().put(resource, lines));

        // When
        try {
            accessor.readHeaders(DIR, resource);
            fail("IllegalArgumentException が送出されるべき");
        } catch (IllegalArgumentException e) {
            // Then
            assertThat(e.getMessage().contains("marker=[SETUP_TABLE[a=b]=FOO]"), is(true));
        }
    }

    /**
     * Given: グループ ID に {@code =} を含むマーカーを、正しいブロックの後ろ（同じシートの 2 つ目のブロック）に置いた
     *        シート。データタイプ（ファイル・電文・同期応答メッセージ送信の電文）と、角括弧の中の形
     *        （{@code [=]}・{@code [a=b=c]}・{@code [a=b]]}・{@code [a]b=c]}）を変えて試す。
     * When : {@code readHeaders} を呼ぶ。
     * Then : どれも {@link IllegalArgumentException} で止まり、メッセージにそのマーカーの原文が入る。
     */
    @Test
    public void readHeadersRejectsEqualsSignInGroupIdOfAnyDataTypeAndPosition() {
        for (String marker : new String[] {"SETUP_FIXED[a=b]=f.dat", "MESSAGE[a=b]=RM01",
                "EXPECTED_REQUEST_HEADER_MESSAGES[a=b]=REQ", "SETUP_TABLE[=]=X", "SETUP_TABLE[a=b=c]=X",
                "SETUP_TABLE[a=b]]=X", "SETUP_TABLE[a]b=c]=X"}) {
            // Given
            String resource = "readHeadersRejectsEqualsSignInGroupIdOfAnyDataTypeAndPosition" + marker;
            List<List<String>> lines = new ArrayList<List<String>>();
            lines.add(row("SETUP_TABLE[g1]=OK"));
            lines.add(row("ID"));
            lines.add(row("1"));
            lines.add(row(marker));
            lines.add(row("ID"));
            lines.add(row("1"));
            XlsParserAccessor accessor = new XlsParserAccessor(
                    new FakeTestDataReader().put(resource, lines));

            // When
            try {
                accessor.readHeaders(DIR, resource);
                fail("IllegalArgumentException が送出されるべき: " + marker);
            } catch (IllegalArgumentException e) {
                // Then
                assertThat(marker, e.getMessage().contains("marker=[" + marker + "]"), is(true));
            }
        }
    }

    /**
     * Given: グループ ID の後ろの識別子に {@code ]=} を含むマーカー（{@code SETUP_TABLE[a]=X]=Y}）。
     * When : {@code readHeaders} を呼ぶ。
     * Then : 止めず、グループ ID を {@code a}、識別子を {@code X]=Y} として読む。
     *
     * <p>
     * 担保：{@code groupIdContainsEquals} が止めるのは、角括弧の中に {@code =} がある場合だけであること。
     * 識別子は本体と同じく最初の {@code =} より後ろである。
     * </p>
     */
    @Test
    public void readHeadersAcceptsEqualsSignOnlyAfterGroupId() {
        // Given
        String resource = "readHeadersAcceptsEqualsSignOnlyAfterGroupId";
        List<List<String>> lines = new ArrayList<List<String>>();
        lines.add(row("SETUP_TABLE[a]=X]=Y"));
        lines.add(row("ID"));
        lines.add(row("1"));
        XlsParserAccessor accessor = new XlsParserAccessor(
                new FakeTestDataReader().put(resource, lines));

        // When
        List<BlockHeader> headers = accessor.readHeaders(DIR, resource);

        // Then
        assertThat(headers.size(), is(1));
        assertThat(headers.get(0).getGroupId(), is("a"));
        assertThat(headers.get(0).getIdentifier(), is("X]=Y"));
    }

    /**
     * Given: 先頭が角括弧でなく、{@code ]=} より前に {@code =} があるマーカー（{@code SETUP_TABLE a=b]=X}）。
     * When : {@code readHeaders} を呼ぶ。
     * Then : 止めず、データタイプ名と最初の {@code =} の間をグループ ID（{@code " a"}）、その後ろを識別子
     *        （{@code b]=X}）として読む。
     *
     * <p>
     * 担保：{@code groupIdContainsEquals} が止めるのは、{@code [} で始まる場合だけであること。{@code [} で
     * 始まらないマーカーは、本体がグループで読むことは無いので、止めてはいけない。
     * </p>
     */
    @Test
    public void readHeadersAcceptsEqualsSignWhenNotBracketed() {
        // Given
        String resource = "readHeadersAcceptsEqualsSignWhenNotBracketed";
        List<List<String>> lines = new ArrayList<List<String>>();
        lines.add(row("SETUP_TABLE a=b]=X"));
        lines.add(row("ID"));
        lines.add(row("1"));
        XlsParserAccessor accessor = new XlsParserAccessor(
                new FakeTestDataReader().put(resource, lines));

        // When
        List<BlockHeader> headers = accessor.readHeaders(DIR, resource);

        // Then
        assertThat(headers.size(), is(1));
        assertThat(headers.get(0).getGroupId(), is(" a"));
        assertThat(headers.get(0).getIdentifier(), is("b]=X"));
    }

    /**
     * Given: 先頭が角括弧でないマーカー（{@code SETUP_TABLE g1]=USERS}）。
     * When : {@code readHeaders} を呼ぶ。
     * Then : 末尾の {@code ]} を外さず、データタイプ名と {@code =} の間をそのままグループ ID にする。
     *
     * <p>担保：{@code markerGroupId} の「先頭が {@code [} でない」側。</p>
     */
    @Test
    public void readHeadersKeepsTrailingBracketWhenNotOpened() {
        // Given
        String resource = "readHeadersKeepsTrailingBracketWhenNotOpened";
        List<List<String>> lines = new ArrayList<List<String>>();
        lines.add(row("SETUP_TABLE g1]=USERS"));
        lines.add(row("USER_NAME"));
        lines.add(row("alice"));

        XlsParserAccessor accessor = new XlsParserAccessor(
                new FakeTestDataReader().put(resource, lines));

        // When
        List<BlockHeader> headers = accessor.readHeaders(DIR, resource);

        // Then
        assertThat(headers.size(), is(1));
        assertThat(headers.get(0).getGroupId(), is(" g1]"));
        assertThat(headers.get(0).getIdentifier(), is("USERS"));
    }

    /**
     * Given: 収集対象ブロックの本体に、データタイプ名で始まるが {@code =} を含まないデータ行がある。
     * When : {@code readBlockBodyLines} を呼ぶ。
     * Then : その行はマーカー行でなくデータ行として本体に含まれ、収集は途切れない。
     *
     * <p>担保：{@code BodyLineCollector#parse} の {@code groupId == null}（マーカー行でない）側。</p>
     */
    @Test
    public void readBlockBodyLinesTreatsTypeNamedRowWithoutEqualsAsData() {
        // Given —— 3 行目の先頭セルはデータタイプ名（MESSAGE）で始まるが '=' を含まない
        String resource = "readBlockBodyLinesTreatsTypeNamedRowWithoutEqualsAsData";
        List<List<String>> lines = new ArrayList<List<String>>();
        lines.add(row("LIST_MAP=testShots"));
        lines.add(row("zcol", "acol"));
        lines.add(row("MESSAGE", "v1"));
        lines.add(row("plain", "v2"));

        XlsParserAccessor accessor = new XlsParserAccessor(
                new FakeTestDataReader().put(resource, lines));

        // When
        List<List<String>> body = accessor.readBlockBodyLines(DIR, resource, "", "testShots", DataType.LIST_MAP);

        // Then
        assertThat(body.size(), is(3));
        assertThat(body.get(0), is(row("zcol", "acol")));
        assertThat("データタイプ名で始まる行もデータ行として残る", body.get(1), is(row("MESSAGE", "v1")));
        assertThat("その後の行の収集も途切れない", body.get(2), is(row("plain", "v2")));
    }

    // ------------------------------------------------------------------ readMarkerOnlyBlock

    /**
     * Given: 対象の識別子を持つブロックが存在しないリソース。
     * When : {@code readMarkerOnlyBlock} を呼ぶ。
     * Then : {@code null} が返る。
     *
     * <p>版面が 1 行も取れないブロックは、マーカーカラムだけのブロックとして扱いようがない。</p>
     */
    @Test
    public void readMarkerOnlyBlock_returnsNullWhenBlockAbsent() {
        // Given
        String resource = "readMarkerOnlyBlock_returnsNullWhenBlockAbsent";
        List<List<String>> lines = new ArrayList<List<String>>();
        lines.add(row("LIST_MAP=present"));
        lines.add(row("[no]"));
        lines.add(row("1"));

        XlsParserAccessor accessor = new XlsParserAccessor(
                new FakeTestDataReader().put(resource, lines));

        // When
        MarkerOnlyBlock block = accessor.readMarkerOnlyBlock(DIR, resource, "", "absent", DataType.LIST_MAP);

        // Then
        assertThat(block, is(nullValue()));
    }

    /**
     * Given: カラム名の行がマーカーカラム 2 件で、データ行の 2 行目が 1 セルしかないブロック。
     * When : {@code readMarkerOnlyBlock} を呼ぶ。
     * Then : 足りない位置が空文字で埋まり、どの行もカラム名と同じ要素数になる。
     *
     * <p>本体 {@code HeaderLine} がマーカーカラムを除くときの埋め方と同じにするためである。</p>
     */
    @Test
    public void readMarkerOnlyBlock_padsShortRowWithEmptyString() {
        // Given
        String resource = "readMarkerOnlyBlock_padsShortRowWithEmptyString";
        List<List<String>> lines = new ArrayList<List<String>>();
        lines.add(row("LIST_MAP=lm"));
        lines.add(row("[no]", "[memo]"));
        lines.add(row("2", "b"));
        lines.add(row("1"));

        XlsParserAccessor accessor = new XlsParserAccessor(
                new FakeTestDataReader().put(resource, lines));

        // When
        MarkerOnlyBlock block = accessor.readMarkerOnlyBlock(DIR, resource, "", "lm", DataType.LIST_MAP);

        // Then
        assertNotNull(block);
        assertThat(block.getColumnNames(), is(row("[no]", "[memo]")));
        assertThat(block.getRows(), is(Arrays.asList(row("2", "b"), row("1", ""))));
    }

    /**
     * Given: カラム名の行に非マーカーのカラムを 1 つ含むブロック。
     * When : {@code readMarkerOnlyBlock} を呼ぶ。
     * Then : {@code null} が返る（マーカーカラムだけのブロックではない）。
     */
    @Test
    public void readMarkerOnlyBlock_returnsNullWhenColumnRowHasDataColumn() {
        // Given
        String resource = "readMarkerOnlyBlock_returnsNullWhenColumnRowHasDataColumn";
        List<List<String>> lines = new ArrayList<List<String>>();
        lines.add(row("LIST_MAP=lm"));
        lines.add(row("[no]", "id"));
        lines.add(row("1", "U0001"));

        XlsParserAccessor accessor = new XlsParserAccessor(
                new FakeTestDataReader().put(resource, lines));

        // When / Then
        assertThat(accessor.readMarkerOnlyBlock(DIR, resource, "", "lm", DataType.LIST_MAP), is(nullValue()));
    }
}
