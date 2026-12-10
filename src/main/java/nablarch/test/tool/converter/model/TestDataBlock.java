package nablarch.test.tool.converter.model;

import nablarch.test.core.reader.DataType;

import java.util.Set;

/**
 * NTF の 1 データブロックを表す中間モデルの抽象基底。
 *
 * <p>
 * データ種別（{@link DataType}）・グループ ID・識別子という全ブロック共通の属性を持つ。
 * 具体ブロックは、カラム／行形式（{@link ColumnRowDataBlock}）・ファイル（{@link FileDataBlock}）・
 * メッセージ（{@link MessageDataBlock}）の 3 系統に限定される（sealed）。
 * </p>
 *
 * <p>
 * <b>{@code groupId} は {@code [ ]} を付けない値である</b>
 * （{@link nablarch.test.tool.converter.reader.GroupIdNotation}）。
 * </p>
 *
 * <p>
 * 生成時に次の不変条件を検査する。いずれも、満たさないブロックは Excel・YAML のどちらかで書けないか、
 * 読み戻すと別のブロックになるためである。{@code null} が入るのは呼び出し側のバグであり、生成時に露見させる。
 * </p>
 * <ul>
 *   <li>{@code dataType} は {@code null} 不可。データタイプの無いブロックはどちらの形式でも書けない。</li>
 *   <li>{@code dataType} に {@link DataType#DEFAULT} は不可。YAML のトップレベルキーに対応が無く表現できない。</li>
 *   <li>データ種別はブロックのクラスの系統に属すること。データタイプとブロックの形は 1:1 に対応し、
 *       系統の違う組は YAML ではスキーマ違反、Excel では読み戻すと別種のブロックになる。</li>
 *   <li>{@code groupId} は {@code null} 不可。どちらの記法も {@code null} と空文字を区別できないため、
 *       省略は空文字で表す。</li>
 *   <li>{@code identifier} は {@code null} 不可（記法上の必須要素）。空文字は往復できるため通す。</li>
 * </ul>
 *
 * @author kiyotis
 */
public abstract sealed class TestDataBlock
        permits ColumnRowDataBlock, FileDataBlock, MessageDataBlock {

    /** データ種別 */
    private final DataType dataType;

    /** グループ ID（{@code [ ]} を付けない値） */
    private final String groupId;

    /** 識別子 */
    private final String identifier;

    /**
     * コンストラクタ。
     *
     * @param dataType   データ種別（{@code null} 不可。{@link DataType#DEFAULT} 不可）
     * @param groupId    グループ ID（省略時は空文字。{@code null} 不可）
     * @param identifier ブロックの識別子（テーブル名／ファイルパス／LIST_MAP ID／メッセージ ID。
     *                   {@code null} 不可）
     * @throws IllegalArgumentException {@code dataType} が {@code null} または
     *                                  {@link DataType#DEFAULT} の場合、
     *                                  または {@code groupId} ／ {@code identifier} が
     *                                  {@code null} の場合
     */
    protected TestDataBlock(DataType dataType, String groupId, String identifier) {
        if (dataType == null) {
            throw new IllegalArgumentException(
                    "A data block whose data type is null cannot be created."
                            + " (A data block always has exactly one data type. In the Excel format the"
                            + " marker, and in the YAML format the top-level key, is determined by the data type,"
                            + " so a block without a data type cannot be written in either format.)"
                            + " group ID=[" + groupId + "] identifier=[" + identifier + "]");
        }
        if (dataType == DataType.DEFAULT) {
            throw new IllegalArgumentException(
                    "A data block with data type DEFAULT cannot be created."
                            + " (DEFAULT is for internal use by the framework, and the YAML top-level key table"
                            + " has no row for it, so it cannot be expressed in the YAML format.)"
                            + " group ID=[" + groupId + "] identifier=[" + identifier + "]");
        }
        if (groupId == null) {
            throw new IllegalArgumentException(
                    "A data block whose group ID is null cannot be created."
                            + " (Neither the Excel notation nor the YAML notation can distinguish null from an empty string,"
                            + " so omission is expressed as an empty string.)"
                            + " data type=[" + dataType + "] identifier=[" + identifier + "]");
        }
        if (identifier == null) {
            throw new IllegalArgumentException(
                    "A data block whose identifier is null cannot be created."
                            + " (The identifier is a required element of the notation. The Excel format writes it as \"data type=identifier value\","
                            + " and the YAML format writes it with a required key such as table, path or id.)"
                            + " data type=[" + dataType + "] group ID=[" + groupId + "]");
        }
        this.dataType = dataType;
        this.groupId = groupId;
        this.identifier = identifier;
    }

    /** @return データ種別 */
    public DataType getDataType() {
        return dataType;
    }

    /** @return グループ ID（{@code [ ]} を付けない値。非 {@code null}。省略時は空文字） */
    public String getGroupId() {
        return groupId;
    }

    /** @return ブロックの識別子（テーブル名／ファイルパス／LIST_MAP ID／メッセージ ID） */
    public String getIdentifier() {
        return identifier;
    }

    /**
     * データ種別が、そのブロックのクラスの系統に属することを確かめる。
     * コンストラクタの外（{@link FileDataBlock#fileTypeOf}）からも呼ばれるため、{@code null} もここで拒む。
     *
     * @param blockClass 具体ブロックのクラス
     * @param permitted  そのクラスが取りうるデータ種別
     * @param dataType   検査するデータ種別（{@code null} 不可）
     * @throws IllegalArgumentException {@code dataType} が {@code null} または {@code permitted} に含まれない場合
     */
    static void requireDataTypeOf(Class<? extends TestDataBlock> blockClass,
                                  Set<DataType> permitted, DataType dataType) {
        if (dataType == null) {
            throw new IllegalArgumentException(
                    "A data block whose data type is null cannot be created as "
                            + blockClass.getSimpleName() + "."
                            + " (A data block always has exactly one data type. In the Excel format the"
                            + " marker, and in the YAML format the top-level key, is determined by the data type,"
                            + " so a block without a data type cannot be written in either format.)");
        }
        if (!permitted.contains(dataType)) {
            throw new IllegalArgumentException(
                    "A data block with data type " + dataType.getName() + " cannot be created as "
                            + blockClass.getSimpleName() + "."
                            + " (Data types and block shapes correspond one to one. The YAML format"
                            + " uses a dedicated top-level key for each data type, and the shape of the block is"
                            + " fixed by the schema for each key, so a mismatched pair can only produce YAML that"
                            + " violates the schema. The Excel format can write it, but reading it back gives a block of a different"
                            + " kind.)"
                            + " " + blockClass.getSimpleName() + " accepts data types=" + permitted);
        }
    }
}
