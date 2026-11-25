package nablarch.test.tool.converter;

import java.util.ArrayList;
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
 * 値は {@link #value} で書く（{@code null} と文字列の {@code "null"} を区別する）。シートのブロックの並べ方は、
 * {@link #excelSectionAcrossYaml} を参照。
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
        Map<DataType, List<TestDataBlock>> bySection = new LinkedHashMap<>();
        for (TestDataBlock block : section.getBlocks()) {
            bySection.computeIfAbsent(yamlSection(block.getDataType()), key -> new ArrayList<>()).add(block);
        }
        StringBuilder sb = new StringBuilder();
        for (List<TestDataBlock> blocks : bySection.values()) {
            for (TestDataBlock block : blocks) {
                sb.append(block(block, markEmptyBlockColumns));
            }
        }
        return sb.toString();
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
