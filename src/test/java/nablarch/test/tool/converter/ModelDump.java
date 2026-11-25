package nablarch.test.tool.converter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import nablarch.test.core.reader.DataType;
import nablarch.test.tool.converter.model.ColumnRowDataBlock;
import nablarch.test.tool.converter.model.FieldDef;
import nablarch.test.tool.converter.model.FileDataBlock;
import nablarch.test.tool.converter.model.MessageDataBlock;
import nablarch.test.tool.converter.model.RecordLayout;
import nablarch.test.tool.converter.model.TestDataBlock;
import nablarch.test.tool.converter.model.TestDataSection;

/**
 * 変換ツールの中間モデルを、比べるための文字列にする。
 *
 * <p>
 * 中間モデルのクラスは {@code equals} をオーバーライドしていないので、比べるために、値をすべて文字列にする。
 * ブロックごとに、データタイプ・グループ ID・識別子と、種類ごとの値（テーブル・
 * {@code LIST_MAP} はカラム名と行、ファイルはファイルの種類・ディレクティブ・レコード、電文はディレクティブ・
 * FW 制御ヘッダ・レコード）を書く。ディレクティブと FW 制御ヘッダは、キーの順に並べる（書いた順は意味を持たない）。
 * 値は {@link #value} で書く（{@code null} と文字列の {@code "null"} を区別する）。ブロックの並べ方は、
 * {@link #excelSectionAcrossYaml}（Excel のシート）と {@link #yamlSectionAcrossExcel}（YAML のファイル）を参照。
 * </p>
 */
final class ModelDump {

    /**
     * YAML から Excel に戻したとき、行が 0 件のテーブル・{@code LIST_MAP} のカラム名の行に書かれるマーカー
     * （変換ツールの {@code XlsFormatWriter} の {@code EMPTY_BLOCK_MARKER_COLUMN}）。
     */
    static final String EMPTY_BLOCK_MARKER_COLUMN = "[EMPTY]";

    /** インスタンス化させない。 */
    private ModelDump() {
    }

    /**
     * Excel のシートの中間モデルを、YAML 形式と Excel 形式の書き方の違いをそろえたうえで、比べるための文字列にする。
     *
     * <p>
     * 次の 2 つは、YAML 形式と Excel 形式の書き方の違いであり、意味は変わらないので、そろえる。
     * </p>
     * <ul>
     *   <li>ブロックの並び: YAML は、ブロックをセクション（{@code setup_tables}・{@code setup_files} など）ごとに
     *       まとめて書く。そのため、YAML と同じ規則（セクションは最初に出てきた順、同じセクションの中の並びは
     *       変えない）でまとめ直す（本体は、ブロックをデータタイプ・グループ ID・識別子で探すので、セクションを
     *       またぐ並びは意味を持たない）。</li>
     *   <li>行が 0 件のテーブル・{@code LIST_MAP} のカラム名: YAML は行のキーでカラム名を決めるので、行が 0 件だと
     *       カラム名が残らず、Excel に戻すとカラム名の行には {@value #EMPTY_BLOCK_MARKER_COLUMN} だけが書かれる。
     *       {@code markEmptyBlockColumns} が真なら、カラム名を {@value #EMPTY_BLOCK_MARKER_COLUMN} に置き換える
     *       （YAML を通す前の Excel の側）。偽なら、そのまま書く（YAML を通した後の Excel の側。カラム名が
     *       {@value #EMPTY_BLOCK_MARKER_COLUMN} だけであれば、前の側と一致する）。</li>
     * </ul>
     *
     * @param section               シートの中間モデル
     * @param markEmptyBlockColumns 行が 0 件のテーブル・{@code LIST_MAP} のカラム名を
     *                              {@value #EMPTY_BLOCK_MARKER_COLUMN} に置き換えるなら真
     * @return 比べるための文字列
     */
    static String excelSectionAcrossYaml(TestDataSection section, boolean markEmptyBlockColumns) {
        StringBuilder sb = new StringBuilder();
        for (TestDataBlock block : groupByYamlSection(section.getBlocks())) {
            sb.append(block(block, markEmptyBlockColumns));
        }
        return sb.toString();
    }

    /**
     * YAML のファイルの中間モデルを、YAML 形式と Excel 形式の書き方の違いをそろえたうえで、比べるための文字列にする。
     *
     * <p>
     * YAML を YAML→Excel→YAML と往復させると、ブロックの並びが変わることがある。変換ツールは YAML を読むとき、
     * ブロックをセクションごと、セクションの中ではグループ ID ごとにまとめる。固定長と可変長のファイルは、YAML では
     * 同じセクションに書くが、データタイプは違うので、1 つのグループの中で混ざることがある。一方、変換ツールは
     * Excel に書くとき、本体がすべて読めるよう、テーブル・ファイル・同期応答メッセージ送信の電文を、データタイプ・
     * グループ ID の組ごとにまとめる（例: 同じグループの固定長・可変長・固定長は、固定長・固定長・可変長になる）。
     * そこで、両方の側を次の規則でまとめ直してから比べる。
     * </p>
     * <ul>
     *   <li>データタイプ・グループ ID の組ごとにまとめ直す（組は最初に出てきた順、同じ組の中の並びは変えない）。
     *       {@code LIST_MAP}・{@code MESSAGE} は、Excel に書くときも読むときも、識別子ごとのブロックのまま、
     *       まとめない。YAML ではどちらもグループ ID を持たず、セクションの中で、それぞれ 1 つの組になるので、
     *       この規則でまとめ直しても並びは変わらない。</li>
     *   <li>{@link #excelSectionAcrossYaml} と同じ規則で、セクションごとにまとめ直す（今の変換ツールの YAML の
     *       読み込みでは、すでにセクションごとにまとまっているので、念のための処理である）。</li>
     * </ul>
     * <p>
     * 本体は、ブロックをデータタイプ・グループ ID・識別子で探すので、上の 2 つの並びの違いは意味を持たない。ただし、
     * 1 つのグループで、固定長のファイルの間に同じパスの可変長のファイルが挟まると、並びでセットアップの結果（最後に
     * 書かれるファイル）が変わる。このそろえ方はその違いを隠すが、そうしたデータは想定しない。
     * 行が 0 件のテーブル・{@code LIST_MAP} のカラム名は、そのまま書く（どちらの側も YAML から読むので、カラム名が
     * 残らず、そろえなくても一致する）。
     * </p>
     *
     * @param section YAML のファイルの中間モデル
     * @return 比べるための文字列
     */
    static String yamlSectionAcrossExcel(TestDataSection section) {
        StringBuilder sb = new StringBuilder();
        for (TestDataBlock block : groupByYamlSection(groupByDataTypeAndGroupId(section.getBlocks()))) {
            sb.append(block(block, false));
        }
        return sb.toString();
    }

    /**
     * ブロックを YAML のセクションごとにまとめ直す。セクションは最初に出てきた順に並べ、同じセクションの中の並びは
     * 変えない。
     *
     * @param blocks ブロック
     * @return まとめ直したブロック
     */
    private static List<TestDataBlock> groupByYamlSection(List<TestDataBlock> blocks) {
        Map<DataType, List<TestDataBlock>> bySection = new LinkedHashMap<>();
        for (TestDataBlock block : blocks) {
            bySection.computeIfAbsent(yamlSection(block.getDataType()), key -> new ArrayList<>()).add(block);
        }
        List<TestDataBlock> grouped = new ArrayList<>();
        for (List<TestDataBlock> section : bySection.values()) {
            grouped.addAll(section);
        }
        return grouped;
    }

    /**
     * ブロックを、データタイプとグループ ID の組ごとにまとめ直す。組は最初に出てきた順に並べ、同じ組の中の並びは
     * 変えない。
     *
     * @param blocks ブロック
     * @return まとめ直したブロック
     */
    private static List<TestDataBlock> groupByDataTypeAndGroupId(List<TestDataBlock> blocks) {
        Map<List<Object>, List<TestDataBlock>> byKey = new LinkedHashMap<>();
        for (TestDataBlock block : blocks) {
            byKey.computeIfAbsent(Arrays.<Object>asList(block.getDataType(), block.getGroupId()),
                    key -> new ArrayList<>()).add(block);
        }
        List<TestDataBlock> grouped = new ArrayList<>();
        for (List<TestDataBlock> group : byKey.values()) {
            grouped.addAll(group);
        }
        return grouped;
    }

    /**
     * データタイプを、YAML のセクションの代わりにする値へ写す。固定長と可変長のファイルは、同じセクションに書く
     * （変換ツールの {@code YamlFormatWriter} の {@code sectionKey} と同じ規則）。
     *
     * @param type データタイプ
     * @return セクションの代わりにする値
     */
    private static DataType yamlSection(DataType type) {
        switch (type) {
            case SETUP_VARIABLE:
                return DataType.SETUP_FIXED;
            case EXPECTED_VARIABLE:
                return DataType.EXPECTED_FIXED;
            default:
                return type;
        }
    }

    /**
     * ブロックの中間モデルを、比べるための文字列にする。
     *
     * @param block                 ブロックの中間モデル
     * @param markEmptyBlockColumns 行が 0 件のテーブル・{@code LIST_MAP} のカラム名を
     *                              {@value #EMPTY_BLOCK_MARKER_COLUMN} に置き換えるなら真
     * @return 比べるための文字列
     * @throws IllegalArgumentException 知らない種類のブロックの場合
     */
    private static String block(TestDataBlock block, boolean markEmptyBlockColumns) {
        StringBuilder sb = new StringBuilder();
        sb.append(block.getDataType()).append(" groupId=").append(value(block.getGroupId()))
                .append(" id=").append(value(block.getIdentifier())).append('\n');
        if (block instanceof ColumnRowDataBlock) {
            ColumnRowDataBlock rows = (ColumnRowDataBlock) block;
            List<String> columns = markEmptyBlockColumns && rows.getRows().isEmpty()
                    ? Collections.singletonList(EMPTY_BLOCK_MARKER_COLUMN) : rows.getColumnNames();
            sb.append("  columns=").append(values(columns)).append('\n');
            for (List<String> row : rows.getRows()) {
                sb.append("  row=").append(values(row)).append('\n');
            }
        } else if (block instanceof FileDataBlock) {
            FileDataBlock file = (FileDataBlock) block;
            sb.append("  fileType=").append(file.getFileType()).append('\n');
            sb.append("  directives=").append(map(file.getDirectives())).append('\n');
            appendRecords(sb, file.getRecords());
        } else if (block instanceof MessageDataBlock) {
            MessageDataBlock message = (MessageDataBlock) block;
            sb.append("  directives=").append(map(message.getDirectives())).append('\n');
            sb.append("  fwHeader=").append(map(message.getFwHeaderFields())).append('\n');
            appendRecords(sb, message.getRecords());
        } else {
            throw new IllegalArgumentException("知らない種類のブロック: " + block.getClass().getName());
        }
        return sb.toString();
    }

    /**
     * レコードを書く。
     *
     * @param sb      書き先
     * @param records レコード
     */
    private static void appendRecords(StringBuilder sb, List<RecordLayout> records) {
        for (RecordLayout record : records) {
            sb.append("  record=").append(value(record.getRecordType())).append('\n');
            for (FieldDef field : record.getFields()) {
                sb.append("    field=").append(value(field.getName())).append(' ').append(value(field.getType()))
                        .append(' ').append(value(field.getLength())).append('\n');
            }
            for (List<String> row : record.getRows()) {
                sb.append("    row=").append(values(row)).append('\n');
            }
        }
    }

    /**
     * 値の並びを書く。
     *
     * @param values 値の並び
     * @return 書いた文字列
     */
    private static String values(List<String> values) {
        List<String> written = new ArrayList<>(values.size());
        for (String v : values) {
            written.add(value(v));
        }
        return written.toString();
    }

    /**
     * Map を、キーの順に並べて書く。
     *
     * @param map Map
     * @return 書いた文字列
     */
    private static String map(Map<String, String> map) {
        if (map == null) {
            return value(null);
        }
        StringBuilder sb = new StringBuilder("{");
        for (Map.Entry<String, String> entry : new TreeMap<>(map).entrySet()) {
            if (sb.length() > 1) {
                sb.append(", ");
            }
            sb.append(value(entry.getKey())).append('=').append(value(entry.getValue()));
        }
        return sb.append('}').toString();
    }

    /**
     * 1 つの値を書く。{@code null} は {@code <null>} と書き、文字列は {@code "} で囲む（{@code \}・{@code "}・
     * 改行・復帰・タブは逃がす）。{@code null} と文字列の {@code "null"} を区別し、区切りの文字を含む 1 つの値を、
     * 区切った 2 つの値と区別するためである。
     *
     * @param value 値
     * @return 書いた文字列
     */
    static String value(String value) {
        if (value == null) {
            return "<null>";
        }
        StringBuilder sb = new StringBuilder("\"");
        for (char c : value.toCharArray()) {
            switch (c) {
                case '\\':
                    sb.append("\\\\");
                    break;
                case '"':
                    sb.append("\\\"");
                    break;
                case '\n':
                    sb.append("\\n");
                    break;
                case '\r':
                    sb.append("\\r");
                    break;
                case '\t':
                    sb.append("\\t");
                    break;
                default:
                    sb.append(c);
            }
        }
        return sb.append('"').toString();
    }
}
