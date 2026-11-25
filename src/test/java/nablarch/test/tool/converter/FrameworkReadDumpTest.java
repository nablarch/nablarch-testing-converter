package nablarch.test.tool.converter;

import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.CoreMatchers.not;
import static org.junit.Assert.assertThat;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.Test;

/**
 * {@link FrameworkReadDump} のテスト。
 */
public class FrameworkReadDumpTest {

    /**
     * Given: {@code null} と文字列の {@code "null"} を値に持つ行。
     * When : 行の一覧の値の {@code null} を置き換える（{@link FrameworkReadDump#markNulls(List)}）。
     * Then : {@code null} だけが {@code <null>} になり、2 つの値の文字列表現が別になる。
     */
    @Test
    public void marksNullsInRows() {
        // Given
        List<List<String>> rows = Collections.singletonList(Arrays.asList(null, "null", ""));

        // When
        List<List<String>> marked = FrameworkReadDump.markNulls(rows);

        // Then
        assertThat(marked, is(Collections.singletonList(Arrays.asList("<null>", "null", ""))));
        assertThat(FrameworkReadDump.markNulls(Collections.singletonList(Collections.<String>singletonList(null)))
                        .toString(),
                not(is(FrameworkReadDump.markNulls(Collections.singletonList(Collections.singletonList("null")))
                        .toString())));
    }

    /**
     * Given: {@code null} と文字列の {@code "null"} を値に持つ Map（FW 制御ヘッダ・{@code LIST_MAP} の行）。
     * When : Map の値の {@code null} を置き換える（{@link FrameworkReadDump#markNulls(Map)}）。
     * Then : {@code null} だけが {@code <null>} になり、キーの辞書順に並ぶ。{@code LIST_MAP} の行も同じく書く。
     */
    @Test
    public void marksNullsInMaps() {
        // Given
        // 辞書順と逆の順で入れる（並べ替えが壊れたら気付けるように）。
        Map<String, String> row = new LinkedHashMap<>();
        row.put("b", null);
        row.put("a", "null");

        // When / Then
        assertThat(FrameworkReadDump.markNulls(row).toString(), is("{a=null, b=<null>}"));
        assertThat(FrameworkReadDump.listMap(Collections.singletonList(row)), is("[{a=null, b=<null>}]"));
    }
}
