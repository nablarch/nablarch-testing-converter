package nablarch.test.tool.converter;

import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.CoreMatchers.sameInstance;
import static org.junit.Assert.assertThat;
import static org.junit.Assert.fail;

import org.junit.Test;

/**
 * {@link DataFormat} のテストクラス。
 *
 * <p>識別子（{@code "xls"}／{@code "yaml"}）から列挙値への変換と、未知識別子の扱いを検証する。</p>
 *
 * @author kiyobot
 */
public class DataFormatTest {

    /**
     * Given: 既知の識別子。
     * When : fromArgument。
     * Then : 対応する列挙値を返す。
     */
    @Test
    public void resolvesFromKnownArgument() {
        // When / Then
        assertThat(DataFormat.fromArgument("xls"), sameInstance(DataFormat.XLS));
        assertThat(DataFormat.fromArgument("yaml"), sameInstance(DataFormat.YAML));
    }

    /**
     * Given: 未知の識別子。
     * When : fromArgument。
     * Then : IllegalArgumentException。
     */
    @Test
    public void rejectsUnknownArgument() {
        // When / Then
        try {
            DataFormat.fromArgument("json");
            fail("should throw");
        } catch (IllegalArgumentException e) {
            assertThat(e.getMessage(), is("unknown data format: json"));
        }
    }

    /**
     * Given: 大文字（厳密一致でない）識別子。
     * When : fromArgument。
     * Then : 受理せず IllegalArgumentException（識別子は小文字厳密一致）。
     */
    @Test
    public void rejectsUppercaseArgument() {
        // When / Then
        try {
            DataFormat.fromArgument("XLS");
            fail("should throw");
        } catch (IllegalArgumentException e) {
            assertThat(e.getMessage(), is("unknown data format: XLS"));
        }
    }
}
