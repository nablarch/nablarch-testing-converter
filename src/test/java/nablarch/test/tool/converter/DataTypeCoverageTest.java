package nablarch.test.tool.converter;

import static org.hamcrest.CoreMatchers.is;
import static org.junit.Assert.assertThat;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

import nablarch.test.core.reader.DataType;
import nablarch.test.tool.converter.model.FieldDef;
import nablarch.test.tool.converter.model.FileDataBlock;
import nablarch.test.tool.converter.model.ListMapBlock;
import nablarch.test.tool.converter.model.MessageDataBlock;
import nablarch.test.tool.converter.model.RecordLayout;
import nablarch.test.tool.converter.model.TableDataBlock;
import nablarch.test.tool.converter.model.TestDataBlock;
import nablarch.test.tool.converter.model.TestDataContainer;
import nablarch.test.tool.converter.model.TestDataSection;
import nablarch.test.tool.converter.xls.XlsFormatReader;
import nablarch.test.tool.converter.xls.XlsFormatWriter;
import nablarch.test.tool.converter.yaml.YamlFormatReader;
import nablarch.test.tool.converter.yaml.YamlFormatWriter;

/**
 * 変換ツールが、{@link DataType} のすべての値（ブロックの見出しにならない {@link DataType#DEFAULT} を除く）を
 * 扱えることを確かめる。
 *
 * <p>
 * {@link DataType#values()} の値ごとにテストを実行する。値ごとのブロックは {@link #blockOf} で作り、作り方が無い値は
 * テストの失敗にする。そのため、本体の {@link DataType} に値が増えると、その値のテストが失敗し、{@link #blockOf} に
 * 扱いを足すべき値が分かる。値ごとの細かな往復の確認（特殊記法・空文字・{@code null} など）は {@link RoundTripTest}
 * が行う。
 * </p>
 */
@RunWith(Parameterized.class)
public class DataTypeCoverageTest {

    /** 一時ディレクトリ */
    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    /** 確かめるデータタイプ */
    private final DataType type;

    /**
     * {@link DataType#DEFAULT} を除く、{@link DataType} のすべての値を返す。
     *
     * @return データタイプ
     */
    @Parameters(name = "{0}")
    public static List<Object[]> types() {
        return Arrays.stream(DataType.values())
                .filter(type -> type != DataType.DEFAULT)
                .map(type -> new Object[] {type})
                .collect(Collectors.toList());
    }

    /**
     * コンストラクタ。
     *
     * @param type 確かめるデータタイプ
     */
    public DataTypeCoverageTest(DataType type) {
        this.type = type;
    }

    /**
     * Given: 確かめるデータタイプのブロックを 1 つ持つ中間モデル。
     * When : 中間モデル → Excel → 中間モデル と往復させる。
     * Then : 読み戻した中間モデルが、元の中間モデルと同じになる（データタイプ・グループ ID・識別子と、ブロックの
     *        種類ごとのすべての項目）。
     */
    @Test
    public void excelRoundTripKeepsBlock() {
        // Given
        TestDataBlock block = blockOf(type);
        String dir = folder.getRoot().getAbsolutePath();

        // When
        new XlsFormatWriter().write(container(block), dir);
        TestDataContainer back = new XlsFormatReader().read(dir, "book/sheet");

        // Then
        assertThat(dump(back), is(dump(container(block))));
    }

    /**
     * Given: 確かめるデータタイプのブロックを 1 つ持つ中間モデル。
     * When : 中間モデル → YAML → 中間モデル と往復させる。
     * Then : 読み戻した中間モデルが、元の中間モデルと同じになる（データタイプ・グループ ID・識別子と、ブロックの
     *        種類ごとのすべての項目）。
     */
    @Test
    public void yamlRoundTripKeepsBlock() {
        // Given
        TestDataBlock block = blockOf(type);
        String dir = folder.getRoot().getAbsolutePath();

        // When
        new YamlFormatWriter().write(container(block), dir);
        TestDataContainer back = new YamlFormatReader().read(dir, "sheet");

        // Then
        assertThat(dump(back), is(dump(container(block))));
    }

    /**
     * データタイプのブロックを 1 つ作る。そのデータタイプで書ける項目には、どれも値を入れる（グループ ID を持たない
     * {@code LIST_MAP}・{@code MESSAGE}、FW 制御ヘッダを持たない {@code MESSAGE} 以外の電文、長さを持たない可変長の
     * フィールドは除く）。ファイルと電文には {@code file-type} のディレクティブも書く。変換ツールは、読むとき、
     * 書かれていなくても {@code file-type} を残すためである（{@code DirectiveUtil#writtenDirectives}）。
     *
     * @param type データタイプ
     * @return ブロック
     * @throws AssertionError 作り方の無いデータタイプの場合（本体の {@link DataType} に値が増えた場合）
     */
    private static TestDataBlock blockOf(DataType type) {
        switch (type) {
            case SETUP_TABLE_DATA:
            case EXPECTED_TABLE_DATA:
            case EXPECTED_COMPLETED:
                return new TableDataBlock(type, "g", "T", Arrays.asList("ID", "NAME"),
                        Collections.singletonList(Arrays.asList("1", "a")));
            case LIST_MAP:
                return new ListMapBlock("", "l", Arrays.asList("K", "V"),
                        Collections.singletonList(Arrays.asList("k", "v")));
            case SETUP_FIXED:
            case EXPECTED_FIXED:
                return new FileDataBlock(type, "g", "f.dat", map("file-type", "Fixed", "text-encoding", "UTF-8"),
                        Collections.singletonList(record("data", "5", "abc")));
            case SETUP_VARIABLE:
            case EXPECTED_VARIABLE:
                return new FileDataBlock(type, "g", "v.csv", map("file-type", "Variable", "text-encoding", "UTF-8"),
                        Collections.singletonList(record("data", null, "abc")));
            case MESSAGE:
                return new MessageDataBlock(type, "", "RM01", map("file-type", "Fixed", "text-encoding", "UTF-8"),
                        map("requestId", "RM01"), Collections.singletonList(record("data", "5", "abc")));
            case EXPECTED_REQUEST_HEADER_MESSAGES:
            case EXPECTED_REQUEST_BODY_MESSAGES:
            case RESPONSE_HEADER_MESSAGES:
            case RESPONSE_BODY_MESSAGES:
                return new MessageDataBlock(type, "g", "RM01", map("file-type", "Fixed", "text-encoding", "UTF-8"),
                        new LinkedHashMap<String, String>(), Collections.singletonList(record("no", "5", "abc")));
            default:
                throw new AssertionError("ブロックの作り方の無いデータタイプ（blockOf に足す）: " + type);
        }
    }

    /**
     * 1 フィールド・1 行のレコードを作る。
     *
     * @param recordType レコード種別
     * @param length     フィールドの長さ（可変長は {@code null}）
     * @param value      値
     * @return レコード
     */
    private static RecordLayout record(String recordType, String length, String value) {
        return new RecordLayout(recordType, Collections.singletonList(new FieldDef("f1", "半角英字", length)),
                Collections.singletonList(Collections.singletonList(value)));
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
     * ブロックを 1 つ持つ中間モデル（ブック {@code book}、シート {@code sheet}）を作る。
     *
     * @param block ブロック
     * @return 中間モデル
     */
    private static TestDataContainer container(TestDataBlock block) {
        return new TestDataContainer("book", Collections.singletonList(
                new TestDataSection("sheet", Collections.singletonList(block))));
    }

    /**
     * 中間モデルのただ 1 つのシートを、比べるための文字列にする（{@link ModelDump}）。
     *
     * @param container 中間モデル
     * @return 比べるための文字列
     */
    private static String dump(TestDataContainer container) {
        assertThat("シートの数", container.getSections().size(), is(1));
        return ModelDump.excelSectionAcrossYaml(container.getSections().get(0), false);
    }
}
