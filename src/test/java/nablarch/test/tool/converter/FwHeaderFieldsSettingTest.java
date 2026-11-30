package nablarch.test.tool.converter;

import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.CoreMatchers.nullValue;
import static org.hamcrest.CoreMatchers.sameInstance;
import static org.junit.Assert.assertThat;
import static org.junit.Assert.fail;

import java.util.Arrays;
import java.util.Collections;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;

import nablarch.core.repository.SystemRepository;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * {@link FwHeaderFieldsSetting} のテストクラス。
 */
public class FwHeaderFieldsSettingTest {

    /** テスト前のシステムリポジトリの FW 制御ヘッダの項目名。 */
    private Object saved;

    /** テスト前の値を取っておき、無い状態にする。 */
    @Before
    public void saveRepository() {
        saved = SystemRepository.getObject(FwHeaderFieldsSetting.FW_HEADER_KEY);
        put(null);
    }

    /** テスト前の値に戻す。 */
    @After
    public void restoreRepository() {
        put(saved);
    }

    /**
     * Given: システムリポジトリに FW 制御ヘッダの項目名が無い。
     * When : 名前を 2 つ指定して whileReading を呼ぶ。
     * Then : 読むあいだは、カンマ区切りの 1 つの文字列になる。読み終わると、無い状態に戻る。
     */
    @Test
    public void whileReading_putsNamesCommaSeparatedAndRemovesThemAfterward() {
        // When
        Object during = FwHeaderFieldsSetting.whileReading(Arrays.asList("requestId", "addHeader"),
                () -> SystemRepository.getString(FwHeaderFieldsSetting.FW_HEADER_KEY));

        // Then
        assertThat(during, is((Object) "requestId,addHeader"));
        assertThat(SystemRepository.getObject(FwHeaderFieldsSetting.FW_HEADER_KEY), is(nullValue()));
    }

    /**
     * Given: システムリポジトリに FW 制御ヘッダの項目名がある。
     * When : 別の名前を指定して whileReading を呼ぶ。
     * Then : 読むあいだは、既存の値に足さずに置き換わる。読み終わると、元のインスタンスに戻る。
     */
    @Test
    public void whileReading_replacesExistingNamesAndRestoresSameInstance() {
        // Given
        final String previous = new String("userId");
        put(previous);

        // When
        Object during = FwHeaderFieldsSetting.whileReading(Collections.singletonList("addHeader"),
                () -> SystemRepository.getString(FwHeaderFieldsSetting.FW_HEADER_KEY));

        // Then
        assertThat(during, is((Object) "addHeader"));
        assertThat(SystemRepository.getObject(FwHeaderFieldsSetting.FW_HEADER_KEY), is(sameInstance((Object) previous)));
    }

    /**
     * Given: システムリポジトリに FW 制御ヘッダの項目名がある。
     * When : 名前を指定せずに whileReading を呼ぶ。
     * Then : システムリポジトリを書き換えない（既存の値のまま読む）。
     */
    @Test
    public void whileReading_withoutNames_leavesRepositoryUntouched() {
        // Given
        put("userId");

        // When
        Object during = FwHeaderFieldsSetting.whileReading(Collections.<String>emptyList(),
                () -> SystemRepository.getString(FwHeaderFieldsSetting.FW_HEADER_KEY));

        // Then
        assertThat(during, is((Object) "userId"));
        assertThat(SystemRepository.getString(FwHeaderFieldsSetting.FW_HEADER_KEY), is("userId"));
    }

    /**
     * Given: システムリポジトリに FW 制御ヘッダの項目名が無い。
     * When : 読む処理が例外を投げる。
     * Then : 例外はそのまま伝わり、システムリポジトリは元に戻る。
     */
    @Test
    public void whileReading_restoresRepositoryWhenReadingThrows() {
        // When
        try {
            FwHeaderFieldsSetting.whileReading(Collections.singletonList("addHeader"), () -> {
                throw new IllegalStateException("boom");
            });
            fail("must throw");
        } catch (IllegalStateException e) {
            // Then
            assertThat(e.getMessage(), is("boom"));
        }
        assertThat(SystemRepository.getObject(FwHeaderFieldsSetting.FW_HEADER_KEY), is(nullValue()));
    }

    /**
     * Given: 別のスレッドが、{@link ProvisionalTextEncoding} と共有するロックを持っている。
     * When : 項目名を指定せずに whileReading を呼ぶ。
     * Then : ロックが放されるまで待ち、放されたあとで読む処理を実行する
     *        （項目名を指定した別のスレッドの読み込みの途中の値を読まないため）。
     */
    @Test(timeout = 10000)
    public void whileReading_withoutNames_waitsWhileAnotherThreadHoldsSharedLock() throws Exception {
        // Given
        final CountDownLatch held = new CountDownLatch(1);
        final CountDownLatch release = new CountDownLatch(1);
        Thread holder = new Thread(() -> {
            synchronized (ProvisionalTextEncoding.LOCK) {
                held.countDown();
                try {
                    release.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        });
        holder.start();
        held.await();
        final AtomicBoolean ran = new AtomicBoolean();
        Thread reader = new Thread(() -> FwHeaderFieldsSetting.whileReading(Collections.<String>emptyList(), () -> {
            ran.set(true);
            return null;
        }));

        // When
        reader.start();
        while (reader.getState() != Thread.State.BLOCKED) {
            Thread.sleep(10);
        }

        // Then
        assertThat(ran.get(), is(false));
        release.countDown();
        reader.join();
        holder.join();
        assertThat(ran.get(), is(true));
    }

    /**
     * システムリポジトリの FW 制御ヘッダの項目名を置き換える。
     *
     * @param value 値（{@code null} なら無い状態）
     */
    private static void put(final Object value) {
        SystemRepository.load(() -> Collections.<String, Object>singletonMap(FwHeaderFieldsSetting.FW_HEADER_KEY, value));
    }
}
