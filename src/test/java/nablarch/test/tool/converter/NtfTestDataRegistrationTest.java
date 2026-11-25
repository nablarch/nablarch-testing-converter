package nablarch.test.tool.converter;

import static org.hamcrest.CoreMatchers.is;
import static org.junit.Assert.assertThat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.Test;

/**
 * 全件の比較で特別に扱うものの登録（{@link NtfTestData} と、{@link NtfTestDataExcelRoundTripTest} の
 * {@code SELF_REFERENCING_BLOCKS}）が、本体のテストデータの写しにあるブックを指していることを確かめる。あわせて、
 * 写しに、拡張子だけが違う同じ名前のブックが無いことを確かめる。
 *
 * <p>
 * 登録したシートとブロックは、ブックごとのテスト（{@link NtfTestDataExcelToYamlTest}・
 * {@link NtfTestDataExcelRoundTripTest}）が確かめる。ただし、写しからブックごと無くなると、そのブックのテストが
 * 無くなるため、登録は確かめられずに残ってしまう。それを、ここで見つける。
 * </p>
 */
public class NtfTestDataRegistrationTest {

    /**
     * Given: {@link NtfTestData} の登録（変換ツールが読めないシートと、期待を登録したブロック）。
     * When : 登録のあるブックを、写しにあるブックと比べる。
     * Then : 登録のあるブックは、どれも写しにある。
     *
     * @throws Exception 予期しない例外
     */
    @Test
    public void registeredBooksExistInCopy() throws Exception {
        // Given
        List<String> registered = new ArrayList<>(NtfTestData.registeredBooks());

        // When
        registered.removeAll(NtfTestData.books());

        // Then
        assertThat("登録したが、写しに無いブック", registered, is(Collections.<String>emptyList()));
    }

    /**
     * Given: ブック自身を参照するブロックの登録（{@link NtfTestDataExcelRoundTripTest} の
     *        {@code SELF_REFERENCING_BLOCKS}）。
     * When : 登録のあるブックを、写しにあるブックと比べる。
     * Then : 登録のあるブックは、どれも写しにある。
     *
     * @throws Exception 予期しない例外
     */
    @Test
    public void selfReferencingBooksExistInCopy() throws Exception {
        // Given
        List<String> registered = new ArrayList<>(NtfTestDataExcelRoundTripTest.SELF_REFERENCING_BLOCKS.keySet());

        // When
        registered.removeAll(NtfTestData.books());

        // Then
        assertThat("ブック自身を参照するとして登録したが、写しに無いブック", registered,
                is(Collections.<String>emptyList()));
    }

    /**
     * Given: 本体のテストデータの写しにあるブック。
     * When : 同じディレクトリで、拡張子を除いた名前が同じブックを探す。
     * Then : 無い（あると、本体は {@code .xls} を {@code .xlsx} より先に読むので、{@code .xlsx} のブックを比べる
     *        テストが、{@code .xls} のブックを読んでしまう）。
     *
     * @throws Exception 予期しない例外
     */
    @Test
    public void noBooksDifferOnlyInExtension() throws Exception {
        // Given
        List<String> books = NtfTestData.books();

        // When
        Map<String, String> byName = new HashMap<>();
        List<String> duplicates = new ArrayList<>();
        for (String book : books) {
            String name = book.substring(0, book.lastIndexOf('.'));
            String other = byName.put(name, book);
            if (other != null) {
                duplicates.add(other + " と " + book);
            }
        }

        // Then
        assertThat("拡張子だけが違う同じ名前のブック", duplicates, is(Collections.<String>emptyList()));
    }
}
