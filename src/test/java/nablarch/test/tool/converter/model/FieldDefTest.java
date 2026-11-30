package nablarch.test.tool.converter.model;

import org.junit.Test;

import static org.hamcrest.CoreMatchers.containsString;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.CoreMatchers.nullValue;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.junit.Assert.fail;

/**
 * {@link FieldDef} のテスト。
 *
 * <p>中間モデルのフィールド定義が、形式の記法を加工せずそのまま保持することを検証する。</p>
 */
public class FieldDefTest {

    @Test
    public void 名称型長さを記法のまま保持する() {
        // Given: 日本語型名称と固定長
        // When
        FieldDef sut = new FieldDef("emp_name", "半角英字", "10");

        // Then: 大文字化・型変換なくそのまま
        assertThat(sut.getName(), is("emp_name"));
        assertThat(sut.getType(), is("半角英字"));
        assertThat(sut.getLength(), is("10"));
    }

    @Test
    public void 長さ省略のハイフンをリテラルとして保持する() {
        // Given: 自動拡張指示 "-"
        // When
        FieldDef sut = new FieldDef("body", "全角", "-");

        // Then: 数値化せず "-" のまま
        assertThat(sut.getLength(), is("-"));
    }

    @Test
    public void 大文字混在の名称を大文字化せず保持する() {
        // Given/When: 本体器は大文字化しうるが中間モデルは記法のまま
        FieldDef sut = new FieldDef("EmpName", "半角英字", "10");

        // Then
        assertThat(sut.getName(), is("EmpName"));
    }

    @Test
    public void 長さの省略をnullで保持する() {
        // Given: 可変長ファイル等、長さなし（型は必須なので省略しない）
        // When
        FieldDef sut = new FieldDef("dataKbn", "半角英字", null);

        // Then
        assertThat(sut.getName(), is("dataKbn"));
        assertThat(sut.getType(), is("半角英字"));
        assertThat(sut.getLength(), is(nullValue()));
    }

    @Test
    public void 名称がnullのフィールド定義は生成できない() {
        // Given: name は必須（null 不可）。生成時点で拒否する（不変条件の保証であって入力の検証ではない）
        // When
        try {
            new FieldDef(null, "半角英字", "10");
            fail("IllegalArgumentException が送出されるべき");
        } catch (IllegalArgumentException e) {
            // Then
            assertThat(e.getMessage(), containsString("field names"));
        }
    }

    @Test
    public void 名称が空文字のフィールド定義は生成できる() {
        // Given: nablarch-testing-yaml のスキーマ $defs.field_def.name には minLength が無いため name: "" は適合する。
        //        拒否するのは null だけであり、空文字は通す
        // When
        FieldDef sut = new FieldDef("", "半角英字", "10");

        // Then
        assertThat(sut.getName(), is(""));
    }

    @Test
    public void データ型がnullのフィールド定義は生成できない() {
        // Given: type も name と同じく $defs.field_def.required に含まれる必須項目である
        // When
        try {
            new FieldDef("dataKbn", null, null);
            fail("IllegalArgumentException が送出されるべき");
        } catch (IllegalArgumentException e) {
            // Then
            assertThat(e.getMessage(), containsString("data type"));
        }
    }

    @Test
    public void データ型が空文字のフィールド定義は生成できる() {
        // Given: $defs.field_def.type は minLength ＝ 1 だが、中間モデルの契約は null 不可までとする
        //        （空文字の扱いは記法側の検証に委ねる。中間モデル → YAML の書き出しのテスト
        //        YamlFormatWriterTest#serialize_fieldWithEmptyType_emitsEmptyType が type: "" の
        //        書き出しを担保している）
        // When
        FieldDef sut = new FieldDef("dataKbn", "", null);

        // Then
        assertThat(sut.getType(), is(""));
    }
}
