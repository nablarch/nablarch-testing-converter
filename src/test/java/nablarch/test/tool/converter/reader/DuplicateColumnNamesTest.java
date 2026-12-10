package nablarch.test.tool.converter.reader;

import static org.hamcrest.CoreMatchers.is;
import static org.junit.Assert.assertThat;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.Test;

/**
 * {@link DuplicateColumnNames} のテストクラス。
 */
public class DuplicateColumnNamesTest {

    /**
     * Given: 重複の無いカラム名。
     * When : remove を呼ぶ。
     * Then : 同じカラム名が同じ順序で返り、コールバックは呼ばれない。
     */
    @Test
    public void remove_withoutDuplicates_returnsSameNamesInOrder() {
        // Given
        final List<String> reported = new ArrayList<>();

        // When
        List<String> result = DuplicateColumnNames.remove(Arrays.asList("B", "A", "C"),
                (name, column) -> reported.add(name + "@" + column));

        // Then
        assertThat(result, is(Arrays.asList("B", "A", "C")));
        assertThat(reported, is(Collections.<String>emptyList()));
    }

    /**
     * Given: 同じカラム名が 3 つ（1・3・4 列目）と、別のカラム名。
     * When : remove を呼ぶ。
     * Then : 最後の位置（4 列目）のカラムを採用し、前のものを除く。残りの順序は保つ。
     *        重複したカラム名ごとに 1 回だけ、採用する位置（1 始まり）を渡してコールバックを呼ぶ。
     */
    @Test
    public void remove_withDuplicates_keepsLastAndReportsOncePerName() {
        // Given
        final List<String> reported = new ArrayList<>();

        // When
        List<String> result = DuplicateColumnNames.remove(Arrays.asList("ID", "NAME", "ID", "ID"),
                (name, column) -> reported.add(name + "@" + column));

        // Then
        assertThat(result, is(Arrays.asList("NAME", "ID")));
        assertThat(reported, is(Collections.singletonList("ID@4")));
    }

    /**
     * Given: 別のカラム名の重複が 2 組ある（{@code A} が 1・3 列目、{@code B} が 2・4 列目）。
     * When : remove を呼ぶ。
     * Then : どちらも後ろのカラムを採用し、コールバックは重複を見つけた順に、カラム名ごとに 1 回ずつ呼ばれる。
     */
    @Test
    public void remove_twoDuplicatedNames_reportsEachInOrder() {
        // Given
        final List<String> reported = new ArrayList<>();

        // When
        List<String> result = DuplicateColumnNames.remove(Arrays.asList("A", "B", "A", "B"),
                (name, column) -> reported.add(name + "@" + column));

        // Then
        assertThat(result, is(Arrays.asList("A", "B")));
        assertThat(reported, is(Arrays.asList("A@3", "B@4")));
    }

    /**
     * Given: 空のカラム名リスト。
     * When : remove を呼ぶ。
     * Then : 空のリストが返る。
     */
    @Test
    public void remove_empty_returnsEmpty() {
        assertThat(DuplicateColumnNames.remove(Collections.<String>emptyList(), (name, column) -> { }),
                is(Collections.<String>emptyList()));
    }
}
