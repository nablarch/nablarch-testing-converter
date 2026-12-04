package nablarch.test.tool.converter;

import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.CoreMatchers.not;
import static org.junit.Assert.assertThat;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import org.junit.Test;

import nablarch.test.core.reader.DataType;
import nablarch.test.tool.converter.model.ColumnRowDataBlock;
import nablarch.test.tool.converter.model.FieldDef;
import nablarch.test.tool.converter.model.FileDataBlock;
import nablarch.test.tool.converter.model.ListMapBlock;
import nablarch.test.tool.converter.model.MessageDataBlock;
import nablarch.test.tool.converter.model.RecordLayout;
import nablarch.test.tool.converter.model.TableDataBlock;
import nablarch.test.tool.converter.model.TestDataBlock;
import nablarch.test.tool.converter.model.TestDataSection;

/**
 * {@link ModelDump} のテスト。
 */
public class ModelDumpTest {

    /**
     * Given: 中間モデルのブロックの種類（sealed の継承）。
     * When : 許可されたサブクラス（{@code getPermittedSubclasses}）を集める。
     * Then : テストに書いたクラスの一覧と同じである（{@code TestDataBlock} のサブクラスは、{@link ModelDump} が
     *        ブロックを書くときに書き分けている 3 種類。{@code ColumnRowDataBlock} のサブクラスは、テーブルと
     *        LIST_MAP）。種類が増えたら、ここで気付ける。
     */
    @Test
    public void coversEveryBlockKind() {
        // Given / When
        Set<String> blocks = names(TestDataBlock.class.getPermittedSubclasses());
        Set<String> rows = names(ColumnRowDataBlock.class.getPermittedSubclasses());

        // Then
        assertThat("TestDataBlock のサブクラス", blocks, is(names(new Class<?>[] {
                ColumnRowDataBlock.class, FileDataBlock.class, MessageDataBlock.class})));
        assertThat("ColumnRowDataBlock のサブクラス", rows, is(names(new Class<?>[] {
                ListMapBlock.class, TableDataBlock.class})));
    }

    /**
     * Given: {@code null}、文字列の {@code "null"}、区切りの文字を含む値。
     * When : 値を書く（{@link ModelDump#value}）。
     * Then : どれも書き分けられ、同じ文字列にならない。
     */
    @Test
    public void writesValuesDistinctly() {
        // When / Then
        assertThat(ModelDump.value(null), is("<null>"));
        assertThat(ModelDump.value("null"), is("\"null\""));
        assertThat(ModelDump.value("a\"b\\c\nd\re\tf"), is("\"a\\\"b\\\\c\\nd\\re\\tf\""));
        assertThat("区切りの文字を含む 1 つの値と、2 つの値", ModelDump.value("a, b"),
                not(is(ModelDump.value("a") + ", " + ModelDump.value("b"))));
    }

    /**
     * Given: どの種類のブロックも、すべての項目に値を入れたシート。テーブル・LIST_MAP はカラム名と 2 行、固定長の
     *        ファイルはディレクティブと、レコード種別・フィールドの名前・型・長さ・行を持つ 2 つのレコード、
     *        可変長のファイルはディレクティブと、長さの無いフィールドを持つレコード、電文はディレクティブ・
     *        FW 制御ヘッダ・レコード。ディレクティブと FW 制御ヘッダは、キーの逆順に入れる。
     * When : YAML 形式と Excel 形式の書き方の違いをそろえる（{@link ModelDump#excelSectionAcrossYaml}）。
     * Then : すべての項目の値が書かれ、ディレクティブと FW 制御ヘッダはキーの順に並ぶ。
     */
    @Test
    public void writesEveryValueOfEachBlockKind() {
        // Given
        RecordLayout header = new RecordLayout("header", Arrays.asList(
                new FieldDef("kind", "X", "1"), new FieldDef("date", "X", "8")),
                Collections.singletonList(Arrays.asList("H", "20261126")));
        RecordLayout data = new RecordLayout("data", Collections.singletonList(new FieldDef("amount", "Z", "5")),
                Arrays.asList(Collections.singletonList("1"), Collections.singletonList("2")));
        RecordLayout body = new RecordLayout("body", Collections.singletonList(new FieldDef("name", "N", "10")),
                Collections.singletonList(Collections.singletonList("abc")));
        RecordLayout variable = new RecordLayout("rec", Collections.singletonList(new FieldDef("code", "X", null)),
                Collections.singletonList(Collections.singletonList("c1")));
        TestDataSection section = new TestDataSection("s", Arrays.<TestDataBlock>asList(
                new TableDataBlock(DataType.SETUP_TABLE_DATA, "G", "T", Arrays.asList("ID", "NAME"),
                        Arrays.asList(Arrays.asList("1", "a"), Arrays.asList("2", "b"))),
                new ListMapBlock("", "l", Arrays.asList("K", "V"),
                        Arrays.asList(Arrays.asList("k1", "v1"), Arrays.asList("k2", "v2"))),
                new FileDataBlock(DataType.SETUP_FIXED, "", "f.dat",
                        map("text-encoding", "UTF-8", "record-separator", "LF"), Arrays.asList(header, data)),
                new FileDataBlock(DataType.SETUP_VARIABLE, "", "v.csv", map("text-encoding", "MS932"),
                        Collections.singletonList(variable)),
                new MessageDataBlock(DataType.MESSAGE, "", "m", map("text-encoding", "UTF-8", "file-type", "Fixed"),
                        map("requestId", "R1", "messageId", "M1"), Collections.singletonList(body))));

        // When
        String dump = ModelDump.excelSectionAcrossYaml(section, false);

        // Then
        assertThat(dump, is(String.join("",
                "SETUP_TABLE_DATA groupId=\"G\" id=\"T\"\n",
                "  columns=[\"ID\", \"NAME\"]\n",
                "  row=[\"1\", \"a\"]\n",
                "  row=[\"2\", \"b\"]\n",
                "LIST_MAP groupId=\"\" id=\"l\"\n",
                "  columns=[\"K\", \"V\"]\n",
                "  row=[\"k1\", \"v1\"]\n",
                "  row=[\"k2\", \"v2\"]\n",
                "SETUP_FIXED groupId=\"\" id=\"f.dat\"\n",
                "  fileType=FIXED\n",
                "  directives={\"record-separator\"=\"LF\", \"text-encoding\"=\"UTF-8\"}\n",
                "  record=\"header\"\n",
                "    field=\"kind\" \"X\" \"1\"\n",
                "    field=\"date\" \"X\" \"8\"\n",
                "    row=[\"H\", \"20261126\"]\n",
                "  record=\"data\"\n",
                "    field=\"amount\" \"Z\" \"5\"\n",
                "    row=[\"1\"]\n",
                "    row=[\"2\"]\n",
                "SETUP_VARIABLE groupId=\"\" id=\"v.csv\"\n",
                "  fileType=VARIABLE\n",
                "  directives={\"text-encoding\"=\"MS932\"}\n",
                "  record=\"rec\"\n",
                "    field=\"code\" \"X\" <null>\n",
                "    row=[\"c1\"]\n",
                "MESSAGE groupId=\"\" id=\"m\"\n",
                "  directives={\"file-type\"=\"Fixed\", \"text-encoding\"=\"UTF-8\"}\n",
                "  fwHeader={\"messageId\"=\"M1\", \"requestId\"=\"R1\"}\n",
                "  record=\"body\"\n",
                "    field=\"name\" \"N\" \"10\"\n",
                "    row=[\"abc\"]\n")));
    }

    /**
     * Given: 次の順に並んだシート（括弧の中は識別子）。SETUP_TABLE_DATA（T1）・SETUP_VARIABLE（v.csv）・
     *        EXPECTED_VARIABLE（ev.csv）・EXPECTED_TABLE_DATA（T2）・SETUP_FIXED（f.dat）・SETUP_TABLE_DATA（T3）・
     *        EXPECTED_FIXED（ef.dat）。
     * When : YAML 形式と Excel 形式の書き方の違いをそろえる（{@link ModelDump#excelSectionAcrossYaml}）。
     * Then : YAML のセクションごとにまとめ直される。セクションは最初に出てきた順に並び、固定長と可変長のファイルは
     *        同じセクションに入り、同じセクションの中は元の順で並ぶ（T1・T3・v.csv・f.dat・ev.csv・ef.dat・T2）。
     */
    @Test
    public void groupsBlocksByYamlSection() {
        // Given
        TestDataSection section = new TestDataSection("s", Arrays.asList(
                table(DataType.SETUP_TABLE_DATA, "T1", "A"),
                file(DataType.SETUP_VARIABLE, "v.csv"),
                file(DataType.EXPECTED_VARIABLE, "ev.csv"),
                table(DataType.EXPECTED_TABLE_DATA, "T2", "B"),
                file(DataType.SETUP_FIXED, "f.dat"),
                table(DataType.SETUP_TABLE_DATA, "T3", "C"),
                file(DataType.EXPECTED_FIXED, "ef.dat")));

        // When
        String dump = ModelDump.excelSectionAcrossYaml(section, false);

        // Then
        assertThat(headers(dump), is(Arrays.asList(
                "SETUP_TABLE_DATA groupId=\"\" id=\"T1\"",
                "SETUP_TABLE_DATA groupId=\"\" id=\"T3\"",
                "SETUP_VARIABLE groupId=\"\" id=\"v.csv\"",
                "SETUP_FIXED groupId=\"\" id=\"f.dat\"",
                "EXPECTED_VARIABLE groupId=\"\" id=\"ev.csv\"",
                "EXPECTED_FIXED groupId=\"\" id=\"ef.dat\"",
                "EXPECTED_TABLE_DATA groupId=\"\" id=\"T2\"")));
    }

    /**
     * Given: 次の順に並んだ YAML のファイル（[ ] の中はグループ ID、（ ）の中は識別子。[ ] の無いものはグループ ID
     *        が空）。SETUP_TABLE_DATA[A]（T1）・SETUP_FIXED（f.dat）・SETUP_TABLE_DATA[B]（T2）・
     *        SETUP_TABLE_DATA[A]（T3）・SETUP_VARIABLE（v.csv）・SETUP_FIXED（g.dat）。
     * When : YAML 形式と Excel 形式の書き方の違いをそろえる（{@link ModelDump#yamlSectionAcrossExcel}）。
     * Then : セクションの中で、データタイプ・グループ ID の組ごとにまとめ直され（組は最初に出てきた順、組の中は元の
     *        順）、セクションごとに並ぶ（T1・T3・T2・f.dat・g.dat・v.csv。組ごとにまとめる規則は、変換ツールが Excel に
     *        書くときと同じ。Excel に書くときは、セクションごとにはまとめない）。
     */
    @Test
    public void groupsYamlBlocksByDataTypeAndGroupIdInSection() {
        // Given
        TestDataSection section = new TestDataSection("s", Arrays.asList(
                table(DataType.SETUP_TABLE_DATA, "A", "T1", "C"),
                file(DataType.SETUP_FIXED, "f.dat"),
                table(DataType.SETUP_TABLE_DATA, "B", "T2", "C"),
                table(DataType.SETUP_TABLE_DATA, "A", "T3", "C"),
                file(DataType.SETUP_VARIABLE, "v.csv"),
                file(DataType.SETUP_FIXED, "g.dat")));

        // When
        String dump = ModelDump.yamlSectionAcrossExcel(section);

        // Then
        assertThat(headers(dump), is(Arrays.asList(
                "SETUP_TABLE_DATA groupId=\"A\" id=\"T1\"",
                "SETUP_TABLE_DATA groupId=\"A\" id=\"T3\"",
                "SETUP_TABLE_DATA groupId=\"B\" id=\"T2\"",
                "SETUP_FIXED groupId=\"\" id=\"f.dat\"",
                "SETUP_FIXED groupId=\"\" id=\"g.dat\"",
                "SETUP_VARIABLE groupId=\"\" id=\"v.csv\"")));
    }

    /**
     * Given: 次の順に並んだ YAML のファイル（[ ] の中はグループ ID、（ ）の中は識別子。[ ] の無いものはグループ ID
     *        が空）。LIST_MAP（l1）・MESSAGE（m1）・LIST_MAP（l2）・MESSAGE（m2）・
     *        EXPECTED_REQUEST_BODY_MESSAGES[A]（r1）・EXPECTED_REQUEST_BODY_MESSAGES[A]（r2）。
     * When : YAML 形式と Excel 形式の書き方の違いをそろえる（{@link ModelDump#yamlSectionAcrossExcel}）。
     * Then : セクションごとにまとめ直されるが、同じセクションの中の並びは変わらない（l1・l2・m1・m2・r1・r2）。
     */
    @Test
    public void keepsOrderOfListMapsAndMessagesInSection() {
        // Given
        TestDataSection section = new TestDataSection("s", Arrays.asList(
                listMap("l1"),
                message(DataType.MESSAGE, "", "m1"),
                listMap("l2"),
                message(DataType.MESSAGE, "", "m2"),
                message(DataType.EXPECTED_REQUEST_BODY_MESSAGES, "A", "r1"),
                message(DataType.EXPECTED_REQUEST_BODY_MESSAGES, "A", "r2")));

        // When
        String dump = ModelDump.yamlSectionAcrossExcel(section);

        // Then
        assertThat(headers(dump), is(Arrays.asList(
                "LIST_MAP groupId=\"\" id=\"l1\"",
                "LIST_MAP groupId=\"\" id=\"l2\"",
                "MESSAGE groupId=\"\" id=\"m1\"",
                "MESSAGE groupId=\"\" id=\"m2\"",
                "EXPECTED_REQUEST_BODY_MESSAGES groupId=\"A\" id=\"r1\"",
                "EXPECTED_REQUEST_BODY_MESSAGES groupId=\"A\" id=\"r2\"")));
    }

    /**
     * 1 カラム・1 行の {@code LIST_MAP} を作る。
     *
     * @param id 識別子
     * @return {@code LIST_MAP} のブロック
     */
    private static ListMapBlock listMap(String id) {
        return new ListMapBlock("", id, Collections.singletonList("c"),
                Collections.singletonList(Collections.singletonList("1")));
    }

    /**
     * 1 フィールド・1 行の電文を作る。
     *
     * @param type    データタイプ（電文）
     * @param groupId グループ ID
     * @param id      識別子
     * @return 電文のブロック
     */
    private static MessageDataBlock message(DataType type, String groupId, String id) {
        RecordLayout record = new RecordLayout("data", Collections.singletonList(new FieldDef("f", "半角", "1")),
                Collections.singletonList(Collections.singletonList("x")));
        return new MessageDataBlock(type, groupId, id, new LinkedHashMap<String, String>(),
                Collections.<String, String>emptyMap(), Collections.singletonList(record));
    }

    /**
     * Given: 行が 0 件のテーブル、行が 1 件のテーブル、行が 0 件の LIST_MAP。
     * When : 行が 0 件のカラム名を置き換える場合と、置き換えない場合で、書き方の違いをそろえる。
     * Then : 置き換える場合は、行が 0 件のブロックのカラム名だけが [EMPTY] になる。置き換えない場合は、
     *        カラム名をそのまま書く。
     */
    @Test
    public void marksColumnsOfOnlyEmptyBlocks() {
        // Given
        TestDataSection section = new TestDataSection("s", Arrays.asList(
                new TableDataBlock(DataType.SETUP_TABLE_DATA, "", "EMPTY_T",
                        Arrays.asList("A", "B"), Collections.<List<String>>emptyList()),
                table(DataType.SETUP_TABLE_DATA, "T", "D"),
                new ListMapBlock("", "emptyList", Collections.singletonList("C"),
                        Collections.<List<String>>emptyList())));

        // When
        String marked = ModelDump.excelSectionAcrossYaml(section, true);
        String asIs = ModelDump.excelSectionAcrossYaml(section, false);

        // Then
        assertThat(columns(marked), is(Arrays.asList("[\"[EMPTY]\"]", "[\"D\"]", "[\"[EMPTY]\"]")));
        assertThat(columns(asIs), is(Arrays.asList("[\"A\", \"B\"]", "[\"D\"]", "[\"C\"]")));
    }

    /**
     * Given: レコードの行が 0 件のファイルと電文のブロック。
     * When : 行が 0 件のカラム名を置き換える場合と、置き換えない場合で、書き方の違いをそろえる。
     * Then : どちらも同じ文字列になる（置き換えは、テーブル・LIST_MAP にだけ効く）。レコードの行が 0 件でも、
     *        ファイルと電文のどちらのブロックにもフィールドが書かれる。
     */
    @Test
    public void doesNotMarkFileOrMessageBlocks() {
        // Given
        RecordLayout noRows = new RecordLayout("data",
                Collections.singletonList(new FieldDef("f", "半角", "1")), Collections.<List<String>>emptyList());
        Map<String, String> directives = new LinkedHashMap<>();
        directives.put("text-encoding", "UTF-8");
        TestDataSection section = new TestDataSection("s", Arrays.asList(
                new FileDataBlock(DataType.SETUP_FIXED, "", "f.dat", directives,
                        Collections.singletonList(noRows)),
                new MessageDataBlock(DataType.MESSAGE, "", "msg", directives,
                        Collections.<String, String>emptyMap(), Collections.singletonList(noRows))));

        // When
        String marked = ModelDump.excelSectionAcrossYaml(section, true);
        String asIs = ModelDump.excelSectionAcrossYaml(section, false);

        // Then
        assertThat(marked, is(asIs));
        assertThat("フィールドを書いた行の数", marked.split("    field=\"f\"", -1).length - 1, is(2));
    }

    /**
     * グループ ID を持つ、1 カラム・1 行のテーブルを作る。
     *
     * @param type    データタイプ
     * @param groupId グループ ID
     * @param table   テーブル名
     * @param column  カラム名
     * @return テーブルのブロック
     */
    private static TableDataBlock table(DataType type, String groupId, String table, String column) {
        return new TableDataBlock(type, groupId, table, Collections.singletonList(column),
                Collections.singletonList(Collections.singletonList("1")));
    }

    /**
     * 1 カラム・1 行のテーブルを作る。
     *
     * @param type   データタイプ
     * @param table  テーブル名
     * @param column カラム名
     * @return テーブルのブロック
     */
    private static TableDataBlock table(DataType type, String table, String column) {
        return new TableDataBlock(type, "", table, Collections.singletonList(column),
                Collections.singletonList(Collections.singletonList("1")));
    }

    /**
     * 1 フィールド・1 行のファイルを作る。
     *
     * @param type データタイプ（ファイル）
     * @param path ファイルパス
     * @return ファイルのブロック
     */
    private static FileDataBlock file(DataType type, String path) {
        String length = type == DataType.SETUP_FIXED || type == DataType.EXPECTED_FIXED ? "1" : null;
        RecordLayout record = new RecordLayout("data",
                Collections.singletonList(new FieldDef("f", "半角", length)),
                Collections.singletonList(Collections.singletonList("x")));
        return new FileDataBlock(type, "", path, new LinkedHashMap<String, String>(),
                Collections.singletonList(record));
    }

    /**
     * 書いた文字列から、ブロックの見出しの行を取り出す。
     *
     * @param dump 書いた文字列
     * @return 見出しの行
     */
    private static List<String> headers(String dump) {
        List<String> headers = new ArrayList<>();
        for (String line : dump.split("\n")) {
            if (!line.startsWith(" ")) {
                headers.add(line);
            }
        }
        return headers;
    }

    /**
     * 書いた文字列から、カラム名の値を取り出す。
     *
     * @param dump 書いた文字列
     * @return カラム名の値
     */
    private static List<String> columns(String dump) {
        List<String> columns = new ArrayList<>();
        for (String line : dump.split("\n")) {
            if (line.startsWith("  columns=")) {
                columns.add(line.substring("  columns=".length()));
            }
        }
        return columns;
    }

    /**
     * キーと値を交互に並べた引数から、入れた順を保つ Map を作る。
     *
     * @param keysAndValues キーと値（交互に並べる）
     * @return Map
     */
    private static Map<String, String> map(String... keysAndValues) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i < keysAndValues.length; i += 2) {
            map.put(keysAndValues[i], keysAndValues[i + 1]);
        }
        return map;
    }

    /**
     * クラスの名前の集合を作る。
     *
     * @param classes クラス
     * @return 名前の集合
     */
    private static Set<String> names(Class<?>[] classes) {
        Set<String> names = new TreeSet<>();
        for (Class<?> c : classes) {
            names.add(c.getName());
        }
        return names;
    }
}
