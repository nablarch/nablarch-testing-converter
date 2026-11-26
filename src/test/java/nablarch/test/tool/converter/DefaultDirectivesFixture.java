package nablarch.test.tool.converter;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import nablarch.core.repository.SystemRepository;

/**
 * システムリポジトリに既定のディレクティブを置き、元に戻すテスト用の補助クラス。
 *
 * <p>
 * 本体のテストの設定（nablarch-testing の {@code src/test/resources/unit-test.xml}）と同じ 3 つの登録名
 * （{@code defaultDirectives}・{@code fixedLengthDirectives}・{@code variableLengthDirectives}）で置く。
 * 値はテスト用に変えている。
 * なお、{@code defaultDirectives} は、リーダが読むあいだ仮の文字コードだけに置き換わる
 * （{@link ProvisionalTextEncoding}）。
 * </p>
 */
public final class DefaultDirectivesFixture {

    /** インスタンス化させない。 */
    private DefaultDirectivesFixture() {
    }

    /**
     * システムリポジトリに既定のディレクティブを置く。
     * <ul>
     *   <li>{@code defaultDirectives}: {@code text-encoding=Windows-31J}</li>
     *   <li>{@code fixedLengthDirectives}: {@code record-separator=CRLF}</li>
     *   <li>{@code variableLengthDirectives}: {@code field-separator=\t}・{@code quoting-delimiter="}</li>
     * </ul>
     *
     * @return 置く前の値（{@link #restore} に渡す）
     */
    public static Map<String, Object> put() {
        final Map<String, Object> components = new HashMap<>();
        components.put("defaultDirectives", Collections.singletonMap("text-encoding", "Windows-31J"));
        components.put("fixedLengthDirectives", Collections.singletonMap("record-separator", "CRLF"));
        Map<String, String> variable = new HashMap<>();
        variable.put("field-separator", "\\t");
        variable.put("quoting-delimiter", "\"");
        components.put("variableLengthDirectives", variable);
        Map<String, Object> previous = new HashMap<>();
        for (String key : components.keySet()) {
            previous.put(key, SystemRepository.getObject(key));
        }
        SystemRepository.load(() -> components);
        return previous;
    }

    /**
     * システムリポジトリの {@code defaultDirectives} だけを置く。
     *
     * @param directives 置く既定のディレクティブ
     * @return 置く前の値（{@link #restoreDefaultDirectives} に渡す）
     */
    public static Object putDefaultDirectives(Map<String, String> directives) {
        Object previous = SystemRepository.getObject("defaultDirectives");
        final Map<String, Object> components =
                Collections.<String, Object>singletonMap("defaultDirectives", directives);
        SystemRepository.load(() -> components);
        return previous;
    }

    /**
     * システムリポジトリの {@code defaultDirectives} を、{@link #putDefaultDirectives} で置く前の値に戻す。
     *
     * @param previous 置く前の値
     */
    public static void restoreDefaultDirectives(Object previous) {
        final Map<String, Object> components = Collections.singletonMap("defaultDirectives", previous);
        SystemRepository.load(() -> components);
    }

    /**
     * システムリポジトリを、{@link #put} で置く前の値に戻す。
     *
     * @param previous 置く前の値
     */
    public static void restore(final Map<String, Object> previous) {
        SystemRepository.load(() -> previous);
    }
}
