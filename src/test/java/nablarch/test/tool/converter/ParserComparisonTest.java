package nablarch.test.tool.converter;

import static org.hamcrest.CoreMatchers.containsString;
import static org.hamcrest.CoreMatchers.is;
import static org.junit.Assert.assertThat;
import static org.junit.Assert.fail;

import java.lang.reflect.Field;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.junit.Test;

import nablarch.test.core.reader.DataType;
import nablarch.test.core.util.generator.BasicJapaneseCharacterGenerator;
import nablarch.test.tool.converter.ParserComparison.Block;
import nablarch.test.tool.converter.ParserComparison.Expectation;
import nablarch.test.tool.converter.ParserComparison.Failure;
import nablarch.test.tool.converter.ParserComparison.FixedCharacterGenerator;
import nablarch.test.tool.converter.ParserComparison.Outcome;
import nablarch.test.tool.converter.ParserComparison.Side;

/**
 * {@link ParserComparison} の、比べる部品のテスト。
 *
 * <p>
 * 全件比較（{@link NtfTestDataExcelToYamlTest}）では、本体のテストデータの写しが期待をすべて満たすので、部品の判定が
 * 誤っていても（期待が常に成り立つとみなすなど）気付けない。ここでは、部品ごとに、判定が真になる場合と偽になる
 * 場合を確かめる。偽になる場合は、各条件について、その条件だけを外した結果を含めて確かめる（条件が同時に
 * 2 つ外れる補足のケースもある）。
 * </p>
 */
public class ParserComparisonTest {

    /** 期待する例外 */
    private static final Failure FAILURE = new Failure(IllegalArgumentException.class, "bad value");

    /** 期待する例外に当たる根本の原因 */
    private static final Throwable EXPECTED_CAUSE = new IllegalArgumentException("a bad value here");

    /** 変換の前後の両方にあるブロック */
    private static final Block KEPT = new Block(DataType.LIST_MAP, "", "kept");

    /** 変換する前にだけあるブロック */
    private static final Block DROPPED = new Block(DataType.LIST_MAP, "", "dropped");

    /** 変換した結果にだけあるブロック */
    private static final Block ADDED = new Block(DataType.SETUP_TABLE_DATA, "g", "");

    /**
     * 例外にならず、空でない結果を作る。
     *
     * @param text 戻り値を比べるための文字列
     * @return 結果
     */
    private static Outcome value(String text) {
        return new Outcome(text, null, false);
    }

    /**
     * 例外にならず、空の結果を作る。
     *
     * @param text 戻り値を比べるための文字列
     * @return 結果
     */
    private static Outcome empty(String text) {
        return new Outcome(text, null, true);
    }

    /**
     * 例外になった結果を、比べる処理と同じ形（外側の例外の型と根本の原因の型）の文字列で作る。
     *
     * @param outer     外側の例外の型
     * @param rootCause 根本の原因
     * @return 結果
     */
    private static Outcome failed(Class<?> outer, Throwable rootCause) {
        return new Outcome(failureText(outer, rootCause), rootCause, false);
    }

    /**
     * 例外になった結果の文字列を、比べる処理と同じ形（外側の例外の型と根本の原因の型）で作る。
     *
     * @param outer     外側の例外の型
     * @param rootCause 根本の原因
     * @return 文字列
     */
    private static String failureText(Class<?> outer, Throwable rootCause) {
        return "exception " + outer.getName() + " caused by " + rootCause.getClass().getName();
    }

    /**
     * Given: 型とメッセージの一部で決まる、期待する例外。
     * When : 根本の原因が、期待する例外に当たるかを判定する（{@code matches}）。
     * Then : 同じ型で、メッセージに決めた文字列を含むときだけ当たる。
     */
    @Test
    public void failureMatchesOnlySameTypeWithMessage() {
        // Given
        Failure failure = FAILURE;

        // When / Then
        assertThat("同じ型で、メッセージに文字列を含む", failure.matches(EXPECTED_CAUSE), is(true));
        assertThat("サブクラス", failure.matches(new NumberFormatException("bad value")), is(false));
        assertThat("親クラス", failure.matches(new RuntimeException("bad value")), is(false));
        assertThat("メッセージが違う", failure.matches(new IllegalArgumentException("other")), is(false));
        assertThat("メッセージが無い", failure.matches(new IllegalArgumentException()), is(false));
        assertThat("例外にならなかった", failure.matches(null), is(false));
    }

    /**
     * Given: 登録の無いブロックに期待すること（SAME）。
     * When : 2 つの側の結果で、期待が成り立つかを判定する（{@code holds}）。
     * Then : 両方が同じで、例外にならず、どちらも空でないときだけ成り立つ。
     */
    @Test
    public void sameHoldsOnlyForEqualNonEmptyValues() {
        // Given
        Expectation same = Expectation.SAME;

        // When / Then
        assertThat("同じで、空でない", same.holds(value("a"), value("a")), is(true));
        assertThat("文字列が違う", same.holds(value("a"), value("b")), is(false));
        assertThat("1 つ目の側だけが空", same.holds(empty("[]"), value("[]")), is(false));
        assertThat("2 つ目の側だけが空", same.holds(value("[]"), empty("[]")), is(false));
        // 補足: 2 つの条件（1 つ目の側も 2 つ目の側も空でない）が同時に外れる場合
        assertThat("両方が空", same.holds(empty("[]"), empty("[]")), is(false));
        Outcome failed = failed(RuntimeException.class, EXPECTED_CAUSE);
        assertThat("両方が同じ例外", same.holds(failed, failed), is(false));
    }

    /**
     * Given: 両方の側の戻り値が空で一致する期待（BOTH_EMPTY）。
     * When : 2 つの側の結果で、期待が成り立つかを判定する（{@code holds}）。
     * Then : 両方が空で、比べるための文字列も同じときだけ成り立つ。
     */
    @Test
    public void bothEmptyHoldsOnlyWhenBothAreEmptyAndEqual() {
        // Given
        Expectation bothEmpty = Expectation.BOTH_EMPTY;

        // When / Then
        assertThat("両方が空で、同じ", bothEmpty.holds(empty("[]"), empty("[]")), is(true));
        assertThat("文字列が違う", bothEmpty.holds(empty("[]"), empty("null")), is(false));
        assertThat("1 つ目の側が空でない", bothEmpty.holds(value("[]"), empty("[]")), is(false));
        assertThat("2 つ目の側が空でない", bothEmpty.holds(empty("[]"), value("[]")), is(false));
    }

    /**
     * Given: 両方の側が例外になる期待（bothFail）。
     * When : 2 つの側の結果で、期待が成り立つかを判定する（{@code holds}）。
     * Then : 両方が同じ型の例外（外側の例外と根本の原因の型が同じ）になり、どちらの例外も期待する例外に当たるとき
     *        だけ成り立つ。
     */
    @Test
    public void bothFailHoldsOnlyWhenBothFailAsExpected() {
        // Given
        Expectation bothFail = Expectation.bothFail(FAILURE);
        Outcome expected = failed(RuntimeException.class, EXPECTED_CAUSE);

        // When / Then
        assertThat("両方が期待する例外", bothFail.holds(expected, expected), is(true));
        assertThat("外側の例外の型が違う",
                bothFail.holds(expected, failed(IllegalStateException.class, EXPECTED_CAUSE)), is(false));
        // 文字列は同じで、根本の原因だけが期待する例外に当たらない結果
        Outcome otherCause = failed(RuntimeException.class, new IllegalArgumentException("other"));
        assertThat("1 つ目の側の例外が当たらない", bothFail.holds(otherCause, expected), is(false));
        assertThat("2 つ目の側の例外が当たらない", bothFail.holds(expected, otherCause), is(false));
        assertThat("2 つ目の側が例外にならない（文字列は同じ）",
                bothFail.holds(expected, value(failureText(RuntimeException.class, EXPECTED_CAUSE))), is(false));
    }

    /**
     * Given: 1 つ目の側（left）だけが例外になり、2 つ目の側にはブロックが無い期待（onlyLeftFails）。
     * When : 2 つの側の結果で、期待が成り立つかを判定する（{@code holds}）。
     * Then : 1 つ目の側の例外が期待する例外に当たり、2 つ目の側にブロックが無い（空）ときだけ成り立つ。
     */
    @Test
    public void onlyLeftFailsHoldsOnlyWhenLeftFailsAndRightIsAbsent() {
        // Given
        Expectation onlyLeftFails = Expectation.onlyLeftFails(FAILURE);
        Outcome expected = failed(RuntimeException.class, EXPECTED_CAUSE);

        // When / Then
        assertThat("1 つ目の側が期待する例外で、2 つ目の側が空",
                onlyLeftFails.holds(expected, empty("null")), is(true));
        assertThat("2 つ目の側が空でない", onlyLeftFails.holds(expected, value("a")), is(false));
        assertThat("1 つ目の側の例外が当たらない",
                onlyLeftFails.holds(failed(RuntimeException.class, new IllegalArgumentException("other")),
                        empty("null")), is(false));
    }

    /**
     * Given: 1 つ目の側（left）は例外にならず、2 つ目の側だけが例外になる期待（onlyRightFails）。
     * When : 2 つの側の結果で、期待が成り立つかを判定する（{@code holds}）。
     * Then : 1 つ目の側が例外にならず空でもなく、2 つ目の側の例外が期待する例外に当たるときだけ成り立つ。
     */
    @Test
    public void onlyRightFailsHoldsOnlyWhenLeftHasValueAndRightFails() {
        // Given
        Expectation onlyRightFails = Expectation.onlyRightFails(FAILURE);
        Outcome expected = failed(RuntimeException.class, EXPECTED_CAUSE);

        // When / Then
        assertThat("1 つ目の側に値があり、2 つ目の側が期待する例外",
                onlyRightFails.holds(value("a"), expected), is(true));
        assertThat("1 つ目の側が空", onlyRightFails.holds(empty("null"), expected), is(false));
        assertThat("1 つ目の側も例外", onlyRightFails.holds(expected, expected), is(false));
        assertThat("2 つ目の側の例外が当たらない",
                onlyRightFails.holds(value("a"), failed(RuntimeException.class, new IllegalArgumentException("other"))),
                is(false));
        assertThat("2 つ目の側が例外にならない", onlyRightFails.holds(value("a"), value("a")), is(false));
    }

    /**
     * Given: 取得元パスが同じ 2 つの側（書き方だけが違う）。
     * When : ブックに無いシートで存在の判定を比べる（{@code compareMissingSheet}）。
     * Then : 同じファイルを読んで必ず一致してしまうので、例外になる。
     */
    @Test
    public void rejectsSidesReadingTheSameDirectory() {
        // Given
        Side left = new Side("left", ParserComparison::excelParser, "build/dir");
        Side right = new Side("right", ParserComparison::excelParser, "build/./dir");

        // When / Then
        try {
            ParserComparison.compareMissingSheet("Book", "build/dir", left, right, new ArrayList<String>());
            fail("取得元パスが同じなのに、例外にならなかった");
        } catch (IllegalArgumentException e) {
            assertThat(e.getMessage(), containsString("取得元パスが同じ"));
        }
    }

    /**
     * Given: 取得元パスが同じ 2 つの側（相対パスと絶対パス）。
     * When : ブックに無いシートで存在の判定を比べる（{@code compareMissingSheet}）。
     * Then : 例外になる。
     */
    @Test
    public void rejectsSidesReadingTheSameDirectoryByRelativeAndAbsolutePaths() {
        // Given
        Side left = new Side("left", ParserComparison::excelParser, "build/dir");
        Side right = new Side("right", ParserComparison::excelParser,
                Paths.get("build/dir").toAbsolutePath().toString());

        // When / Then
        try {
            ParserComparison.compareMissingSheet("Book", "build/dir", left, right, new ArrayList<String>());
            fail("取得元パスが同じなのに、例外にならなかった");
        } catch (IllegalArgumentException e) {
            assertThat(e.getMessage(), containsString("取得元パスが同じ"));
        }
    }

    /**
     * Given: 変換する前と変換した結果で、同じブロックの一覧。
     * When : 比べる（{@code compareBlockLists}）。
     * Then : 違いを足さない。
     */
    @Test
    public void compareBlockListsAddsNothingForSameLists() {
        // Given
        List<String> differences = new ArrayList<>();

        // When
        ParserComparison.compareBlockLists("Book/sheet", blocks(KEPT, DROPPED), blocks(KEPT, DROPPED), differences);

        // Then
        assertThat(differences, is(Collections.<String>emptyList()));
    }

    /**
     * Given: 変換した結果で、ブロックが 1 つ落ちた一覧。
     * When : 比べる（{@code compareBlockLists}）。
     * Then : 落としたブロックだけを、1 件の違いとして足す。
     */
    @Test
    public void compareBlockListsReportsDroppedBlock() {
        // Given
        List<String> differences = new ArrayList<>();

        // When
        ParserComparison.compareBlockLists("Book/sheet", blocks(KEPT, DROPPED), blocks(KEPT), differences);

        // Then
        assertThat(differences.size(), is(1));
        assertThat(differences.get(0), containsString("変換ツールが落としたブロック: [" + DROPPED + "]"));
        assertThat(differences.get(0), containsString("変換ツールが足したブロック: []"));
    }

    /**
     * Given: 変換した結果で、ブロックが 1 つ増えた一覧。
     * When : 比べる（{@code compareBlockLists}）。
     * Then : 足したブロックだけを、1 件の違いとして足す。
     */
    @Test
    public void compareBlockListsReportsAddedBlock() {
        // Given
        List<String> differences = new ArrayList<>();

        // When
        ParserComparison.compareBlockLists("Book/sheet", blocks(KEPT), blocks(KEPT, ADDED), differences);

        // Then
        assertThat(differences.size(), is(1));
        assertThat(differences.get(0), containsString("変換ツールが落としたブロック: []"));
        assertThat(differences.get(0), containsString("変換ツールが足したブロック: [" + ADDED + "]"));
    }

    /**
     * Given: 変換した結果で、ブロックが 1 つ落ち、別のブロックが 1 つ増えた一覧。
     * When : 比べる（{@code compareBlockLists}）。
     * Then : 落としたブロックと足したブロックを、まとめて 1 件の違いとして足す。
     */
    @Test
    public void compareBlockListsReportsDroppedAndAddedBlocksTogether() {
        // Given
        List<String> differences = new ArrayList<>();

        // When
        ParserComparison.compareBlockLists("Book/sheet", blocks(KEPT, DROPPED), blocks(KEPT, ADDED), differences);

        // Then
        assertThat(differences.size(), is(1));
        assertThat(differences.get(0), containsString("変換ツールが落としたブロック: [" + DROPPED + "]"));
        assertThat(differences.get(0), containsString("変換ツールが足したブロック: [" + ADDED + "]"));
    }

    /**
     * Given: 文字種ごとに決まった 1 文字を繰り返すテスト用の生成器。
     * When : 文字を生成する。
     * Then : 文字種ごとに決まった 1 文字を、文字数（コードポイント）だけ繰り返す。本体に無い文字種と負の文字数は、
     *        本体と同じ例外になる。
     */
    @Test
    public void fixedCharacterGeneratorRepeatsOneCharacterLikeNtf() {
        // Given
        FixedCharacterGenerator generator = new FixedCharacterGenerator();

        // When / Then
        assertThat("半角数字", generator.generate("半角数字", 3), is("000"));
        assertThat("文字数 0", generator.generate("半角数字", 0), is(""));
        assertThat("サロゲートペア", generator.generate("サロゲートペア", 2), is("\uD867\uDE3D\uD867\uDE3D"));
        try {
            generator.generate("無い文字種", 1);
            fail("本体に無い文字種なのに、例外にならなかった");
        } catch (IllegalArgumentException e) {
            assertThat(e.getMessage(), containsString("unknown charsetName"));
        }
        try {
            generator.generate("半角数字", -1);
            fail("負の文字数なのに、例外にならなかった");
        } catch (IllegalArgumentException e) {
            assertThat(e.getMessage(), containsString("must not be negative"));
        }
    }

    /**
     * Given: テスト用の生成器と、本体の生成器の文字種と文字集合の組（{@code BasicJapaneseCharacterGenerator}）。
     * When : 本体のすべての文字種で、1 文字を生成する。
     * Then : どの文字種でも例外にならず、生成した文字は本体の文字集合に含まれる。本体に文字種が増えても、
     *        テスト用の生成器に文字を決め忘れていれば、ここで気付ける。
     *
     * @throws Exception 予期しない例外
     */
    @Test
    public void fixedCharacterGeneratorCoversEveryNtfTypeWithNtfCharacters() throws Exception {
        // Given
        FixedCharacterGenerator generator = new FixedCharacterGenerator();
        Field field = BasicJapaneseCharacterGenerator.class.getDeclaredField("TYPE_CHARS_PAIRS");
        field.setAccessible(true);
        String[][] typeCharsPairs = (String[][]) field.get(null);

        // When / Then
        assertThat("本体の文字種の数", typeCharsPairs.length, is(14));
        for (String[] pair : typeCharsPairs) {
            String generated = generator.generate(pair[0], 1);
            assertThat("本体の文字集合に含まれる: " + pair[0], pair[1].contains(generated), is(true));
        }
    }

    /**
     * ブロックの一覧を作る。
     *
     * @param blocks ブロック
     * @return ブロックの一覧
     */
    private static Set<Block> blocks(Block... blocks) {
        return new LinkedHashSet<>(Arrays.asList(blocks));
    }
}
