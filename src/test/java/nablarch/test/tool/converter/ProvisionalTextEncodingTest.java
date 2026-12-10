package nablarch.test.tool.converter;

import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.CoreMatchers.nullValue;
import static org.hamcrest.CoreMatchers.sameInstance;
import static org.junit.Assert.assertThat;
import static org.junit.Assert.fail;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import nablarch.core.repository.SystemRepository;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * {@link ProvisionalTextEncoding} のテストクラス。
 */
public class ProvisionalTextEncodingTest {

    /** テスト前のシステムリポジトリの既定のディレクティブ。 */
    private Object saved;

    /** テスト前の既定のディレクティブを取っておき、無い状態にする。 */
    @Before
    public void saveRepository() {
        saved = SystemRepository.getObject("defaultDirectives");
        SystemRepository.load(() -> Collections.<String, Object>singletonMap("defaultDirectives", null));
    }

    /** 既定のディレクティブを、テスト前の値に戻す。 */
    @After
    public void restoreRepository() {
        final Object previous = saved;
        SystemRepository.load(() -> Collections.<String, Object>singletonMap("defaultDirectives", previous));
    }

    /**
     * Given: システムリポジトリに既定のディレクティブが無い。
     * When : whileReading を呼ぶ。
     * Then : 読むあいだは、既定のディレクティブが仮の文字コードだけになる。読み終わると、無い状態に戻る。
     */
    @Test
    public void whileReading_putsOnlyProvisionalEncodingAndRemovesItAfterward() {
        // When
        Object during = ProvisionalTextEncoding.whileReading(
                () -> SystemRepository.getObject("defaultDirectives"));

        // Then
        assertThat(during, is((Object) Collections.singletonMap("text-encoding", "UTF-8")));
        assertThat(SystemRepository.getObject("defaultDirectives"), is(nullValue()));
    }

    /**
     * Given: システムリポジトリに既定のディレクティブ（文字コードとほかのディレクティブ）がある。
     * When : whileReading を呼ぶ。
     * Then : 読むあいだは、元の既定のディレクティブを使わず、仮の文字コードだけになる。
     *        読み終わると、元のインスタンスに戻る。
     */
    @Test
    public void whileReading_replacesExistingDefaultsAndRestoresSameInstance() {
        // Given
        final Map<String, String> previous = new HashMap<>();
        previous.put("text-encoding", "Windows-31J");
        previous.put("record-separator", "CRLF");
        SystemRepository.load(() -> Collections.<String, Object>singletonMap("defaultDirectives", previous));

        // When
        Object during = ProvisionalTextEncoding.whileReading(
                () -> SystemRepository.getObject("defaultDirectives"));

        // Then
        assertThat(during, is((Object) Collections.singletonMap("text-encoding", "UTF-8")));
        assertThat(SystemRepository.getObject("defaultDirectives"), is(sameInstance((Object) previous)));
    }

    /**
     * Given: システムリポジトリに既定のディレクティブがある。
     * When : 読む処理が例外を投げる。
     * Then : 例外はそのまま伝わり、既定のディレクティブは元のインスタンスに戻る。
     */
    @Test
    public void whileReading_restoresDefaultsWhenReadingThrows() {
        // Given
        final Map<String, String> previous = Collections.singletonMap("text-encoding", "Windows-31J");
        SystemRepository.load(() -> Collections.<String, Object>singletonMap("defaultDirectives", previous));
        final IllegalStateException thrown = new IllegalStateException("broken");

        // When
        try {
            ProvisionalTextEncoding.whileReading(() -> {
                throw thrown;
            });
            fail("例外が伝わること");
        } catch (IllegalStateException e) {
            // Then
            assertThat(e, is(sameInstance(thrown)));
        }
        assertThat(SystemRepository.getObject("defaultDirectives"), is(sameInstance((Object) previous)));
    }
}
