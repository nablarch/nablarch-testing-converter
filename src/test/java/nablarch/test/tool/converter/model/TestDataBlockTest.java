package nablarch.test.tool.converter.model;

import nablarch.test.core.reader.DataType;
import org.junit.Test;

import java.util.List;
import java.util.Map;

import static org.hamcrest.CoreMatchers.containsString;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.junit.Assert.fail;

/**
 * {@link TestDataBlock} の共通契約のテスト。
 *
 * <p>
 * {@code groupId} が {@code null} のブロックを生成できないことを、sealed 階層の 3 つの直接サブクラス
 * （{@link ColumnRowDataBlock} ／ {@link FileDataBlock} ／ {@link MessageDataBlock}）それぞれについて
 * 検証する。契約は「グループ ID は省略時は空文字」であり、{@code null} は呼び出し側のバグである。
 * </p>
 *
 * <p>
 * 不正値は書き出し側でなく中間モデルの生成時に拒否する。書き出し側で落とすのは、持ってはいけない値を
 * 中間モデルが持てる状態をそのままにする暫定対応にあたるため、番人は書き出し（Excel ／ YAML）には置かない。
 * </p>
 */
public class TestDataBlockTest {

    @Test
    public void グループIDがnullのテーブル系ブロックは生成できない() {
        // Given / When
        try {
            new TableDataBlock(DataType.SETUP_TABLE_DATA, null, "emp",
                    List.of("id"), List.of(List.of("1")));
            fail("IllegalArgumentException が送出されるべき");
        } catch (IllegalArgumentException e) {
            // Then
            assertThat(e.getMessage(), containsString("group ID"));
        }
    }

    @Test
    public void グループIDがnullのLISTMAPブロックは生成できない() {
        // Given / When
        try {
            new ListMapBlock(null, "listMapId", List.of("id"), List.of(List.of("1")));
            fail("IllegalArgumentException が送出されるべき");
        } catch (IllegalArgumentException e) {
            // Then
            assertThat(e.getMessage(), containsString("group ID"));
        }
    }

    @Test
    public void グループIDがnullのファイルブロックは生成できない() {
        // Given / When
        try {
            new FileDataBlock(DataType.SETUP_FIXED, null, "in.dat", Map.of(), List.of());
            fail("IllegalArgumentException が送出されるべき");
        } catch (IllegalArgumentException e) {
            // Then
            assertThat(e.getMessage(), containsString("group ID"));
        }
    }

    @Test
    public void グループIDがnullの電文ブロックは生成できない() {
        // Given / When
        try {
            new MessageDataBlock(DataType.MESSAGE, null, "msg1",
                    Map.of(), Map.of(), List.of());
            fail("IllegalArgumentException が送出されるべき");
        } catch (IllegalArgumentException e) {
            // Then
            assertThat(e.getMessage(), containsString("group ID"));
        }
    }

    @Test
    public void データタイプDEFAULTのブロックは生成できない() {
        // Given: DEFAULT は記法のデータタイプ表に載っているが（記法はフレームワーク内部用
        //        （通常は使用しない））、YAML のトップレベルキー対応表（記法）に行が無く、
        //        YAML では表現できない。中間モデルの契約は Excel・YAML の読み込みと書き出しのすべてが
        //        表現できる範囲で定める
        // When
        try {
            new TableDataBlock(DataType.DEFAULT, "", "T", List.of("C1"), List.of(List.of("v1")));
            fail("IllegalArgumentException が送出されるべき");
        } catch (IllegalArgumentException e) {
            // Then
            assertThat(e.getMessage(), containsString("DEFAULT"));
        }
    }

    @Test
    public void データ種別がnullのデータブロックは生成できない() {
        // Given: データブロックは必ず 1 つのデータタイプを持つ。Excel はマーカー（
        //        「データタイプ=識別子の値」）、YAML はトップレベルキー（記法）が
        //        データタイプから決まるため、データタイプの無いブロックはどちらの形式でも書けない
        // When
        try {
            new TableDataBlock(null, "", "emp", List.of("id"), List.of(List.of("1")));
            fail("IllegalArgumentException が送出されるべき");
        } catch (IllegalArgumentException e) {
            // Then
            assertThat(e.getMessage(), containsString("data type"));
        }
    }

    @Test
    public void 識別子がnullのデータブロックは生成できない() {
        // Given: 識別子は記法上の必須要素である（データタイプ=識別子の値）。
        //        nablarch-testing-yaml のスキーマも $defs.table_data の required に table を含み、
        //        type: string としている
        // When
        try {
            new TableDataBlock(DataType.SETUP_TABLE_DATA, "", null,
                    List.of("id"), List.of(List.of("1")));
            fail("IllegalArgumentException が送出されるべき");
        } catch (IllegalArgumentException e) {
            // Then
            assertThat(e.getMessage(), containsString("identifier"));
        }
    }

    @Test
    public void 識別子が空文字のデータブロックは生成できる() {
        // Given: 拒否するのは null だけである。空文字は Excel では id=[] として往復し、
        //        YAML では table: "" となる（$defs.table_data.table に minLength は無い）
        // When
        TableDataBlock sut = new TableDataBlock(DataType.SETUP_TABLE_DATA, "", "",
                List.of("id"), List.of(List.of("1")));

        // Then
        assertThat(sut.getIdentifier(), is(""));
    }

    @Test
    public void テーブル系でないデータ種別のテーブルブロックは生成できない() {
        // Given: データタイプと、そのブロックが取りうる記述の形は 1:1 に対応する
        //        （記法のデータタイプ ⇔ トップレベルキー対応表。nablarch-testing-yaml のスキーマも
        //        table_data ／ file_data ／ message_data を別の $defs として定義し、
        //        いずれも additionalProperties: false としている）
        // When
        try {
            new TableDataBlock(DataType.SETUP_FIXED, "", "emp",
                    List.of("id"), List.of(List.of("1")));
            fail("IllegalArgumentException が送出されるべき");
        } catch (IllegalArgumentException e) {
            // Then
            assertThat(e.getMessage(), containsString("TableDataBlock"));
        }
    }

    @Test
    public void ファイル系でないデータ種別のファイルブロックは生成できない() {
        // Given: Excel への書き出しは SETUP_TABLE_DATA のマーカーでファイルブロックを書けてしまい、
        //        読み戻すと別種のブロック（テーブル）になる
        // When
        try {
            new FileDataBlock(DataType.SETUP_TABLE_DATA, "", "in.dat", Map.of(), List.of());
            fail("IllegalArgumentException が送出されるべき");
        } catch (IllegalArgumentException e) {
            // Then
            assertThat(e.getMessage(), containsString("FileDataBlock"));
        }
    }

    @Test
    public void 電文系でないデータ種別の電文ブロックは生成できない() {
        // Given: YAML への書き出しは messages: の配下に table: を書いてしまう（スキーマ違反）
        // When
        try {
            new MessageDataBlock(DataType.SETUP_TABLE_DATA, "", "msg1",
                    Map.of(), Map.of(), List.of());
            fail("IllegalArgumentException が送出されるべき");
        } catch (IllegalArgumentException e) {
            // Then
            assertThat(e.getMessage(), containsString("MessageDataBlock"));
        }
    }

    @Test
    public void グループID省略は空文字で表しデフォルトグループとする() {
        // Given: 省略は空文字（記法はグループIDを省略した場合は、グループIDを持たない
        //        データブロック（デフォルトグループ）が対象になる）
        // When
        TableDataBlock sut = new TableDataBlock(DataType.SETUP_TABLE_DATA, "", "emp",
                List.of("id"), List.of(List.of("1")));

        // Then: 空文字は拒否せず、そのまま保持する
        assertThat(sut.getGroupId(), is(""));
    }
}
