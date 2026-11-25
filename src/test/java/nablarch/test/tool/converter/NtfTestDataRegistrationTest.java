package nablarch.test.tool.converter;

import static org.hamcrest.CoreMatchers.is;
import static org.junit.Assert.assertThat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.junit.Test;

/**
 * 全件の比較で特別に扱うものの登録（{@link NtfTestData}）が、本体のテストデータの写しにあるブックを指していることを
 * 確かめる。
 *
 * <p>
 * 登録したシートとブロックは、ブックごとのテスト（{@link NtfTestDataExcelToYamlTest}）が確かめる。ただし、写しから
 * ブックごと無くなると、そのブックのテストが無くなるため、登録は確かめられずに残ってしまう。それを、ここで見つける。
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
}
