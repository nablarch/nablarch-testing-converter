package nablarch.test.tool.converter.model;

/**
 * ファイル／メッセージのフィールド定義。不変オブジェクト。
 *
 * <p>
 * 名称・型・長さを、形式の記法を加工せずそのまま保持する（名称は大文字化しない）。
 * 長さは {@code "-"} 等の記法もありうるため、数値化せず {@link String} で保持する。
 * </p>
 *
 * <p>
 * {@code name} と {@code type} は {@code null} 不可で、生成時に拒否する。どちらの記法も名称・データ型を
 * 持たないフィールド定義を認めないためである。空文字は通す（スキーマも {@code minLength} を持たない）。
 * </p>
 *
 * <p>
 * {@code length} は固定長ファイル・電文では必須、可変長ファイルでは持ってはならない。
 * 固定長か可変長かは本クラス単体では判らないため、検査は {@link FileDataBlock} ／
 * {@link MessageDataBlock} が生成時に行う。
 * </p>
 *
 * @author kiyotis
 */
public final class FieldDef {

    /** フィールド名称 */
    private final String name;

    /** データ型 */
    private final String type;

    /** フィールド長（可変長ファイルでは {@code null}） */
    private final String length;

    /**
     * コンストラクタ。
     *
     * @param name   フィールド名称（記述のまま。大文字化なし。必須（{@code null} 不可）。空文字は可）
     * @param type   データ型（記述のまま。必須（{@code null} 不可）。空文字は可）
     * @param length フィールド長（記述のまま。可変長ファイルでは {@code null}、固定長ファイル・電文では必須）
     * @throws IllegalArgumentException {@code name} または {@code type} が {@code null} の場合
     */
    public FieldDef(String name, String type, String length) {
        if (name == null) {
            throw new IllegalArgumentException(
                    "A field definition without a field name cannot be created."
                            + " (The Excel notation requires lists of field names and data types, and"
                            + " the \"required\" array of $defs.field_def in the nablarch-testing-yaml schema includes \"name\".)"
                            + " data type=[" + type + "] field length=[" + length + "]");
        }
        if (type == null) {
            throw new IllegalArgumentException(
                    "A field definition without a data type cannot be created."
                            + " (The Excel notation requires lists of field names and data types, and"
                            + " the \"required\" array of $defs.field_def in the nablarch-testing-yaml schema includes \"type\".)"
                            + " field name=[" + name + "] field length=[" + length + "]");
        }
        this.name = name;
        this.type = type;
        this.length = length;
    }

    /** @return フィールド名称（非 {@code null}） */
    public String getName() {
        return name;
    }

    /** @return データ型（非 {@code null}） */
    public String getType() {
        return type;
    }

    /** @return フィールド長（可変長ファイルでは常に {@code null}。固定長ファイル・電文では非 {@code null}） */
    public String getLength() {
        return length;
    }
}
