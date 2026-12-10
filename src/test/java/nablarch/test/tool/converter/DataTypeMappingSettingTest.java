package nablarch.test.tool.converter;

import static org.hamcrest.CoreMatchers.containsString;
import static org.hamcrest.CoreMatchers.instanceOf;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.CoreMatchers.not;
import static org.hamcrest.CoreMatchers.nullValue;
import static org.hamcrest.CoreMatchers.sameInstance;
import static org.junit.Assert.assertThat;
import static org.junit.Assert.fail;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import nablarch.core.repository.SystemRepository;
import nablarch.test.core.file.BasicDataTypeMapping;
import nablarch.test.core.file.DataTypeMapping;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * {@link DataTypeMappingSetting} のテストクラス。
 */
public class DataTypeMappingSettingTest {

    /** 文字コード別の変換表の登録名。 */
    private static final String UTF8_KEY = DataTypeMappingSetting.DATA_TYPE_MAPPING_KEY + "_UTF-8";

    /** 共通の変換表の登録名。 */
    private static final String COMMON_KEY = DataTypeMappingSetting.DATA_TYPE_MAPPING_KEY;

    /** 変換元。 */
    private static final Path SOURCE = Paths.get("in", "book.xlsx");

    /** テスト前の共通の変換表。 */
    private Object savedCommon;

    /** テスト前の文字コード別の変換表。 */
    private Object savedUtf8;

    /** 集めた警告 */
    private final List<String> warnings = new ArrayList<>();

    /** 警告を集めるハンドラ */
    private final Handler handler = new Handler() {
        @Override
        public void publish(LogRecord record) {
            if (record.getLevel().intValue() >= Level.WARNING.intValue()) {
                warnings.add(record.getMessage());
            }
        }

        @Override
        public void flush() {
        }

        @Override
        public void close() {
        }
    };

    /** 警告を出すロガー */
    private final Logger logger = Logger.getLogger(DataTypeMappingSetting.class.getName());

    /** テスト前の値を取っておき、どちらも無い状態にする。警告を集め始める。 */
    @Before
    public void saveRepository() {
        logger.addHandler(handler);
        savedCommon = SystemRepository.getObject(COMMON_KEY);
        savedUtf8 = SystemRepository.getObject(UTF8_KEY);
        put(null, null);
    }

    /** テスト前の値に戻す。 */
    @After
    public void restoreRepository() {
        logger.removeHandler(handler);
        put(savedCommon, savedUtf8);
    }

    /**
     * Given: システムリポジトリに変換表が無い。
     * When : whileReading を呼ぶ。
     * Then : 読むあいだは、どの表記もそのまま返す変換表になる。読み終わると、無い状態に戻る。
     */
    @Test
    public void whileReading_withoutMapping_putsPermissiveMappingAndRemovesItAfterward() {
        // When
        String converted = DataTypeMappingSetting.whileReading(SOURCE,
                () -> ((DataTypeMapping) SystemRepository.getObject(COMMON_KEY)).convertToFrameworkExpression("独自の表記"));

        // Then
        assertThat(converted, is("独自の表記"));
        assertThat(SystemRepository.getObject(COMMON_KEY), is(nullValue()));
        assertThat(SystemRepository.getObject(UTF8_KEY), is(nullValue()));
    }

    /**
     * Given: システムリポジトリに、共通と文字コード別（UTF-8）の変換表がある。
     * When : whileReading を呼ぶ。
     * Then : 読むあいだは、どちらも、どの表記もそのまま返す変換表に置き換わる。読み終わると、元のインスタンスに戻る。
     */
    @Test
    public void whileReading_replacesBothMappingsAndRestoresSameInstances() {
        // Given
        BasicDataTypeMapping common = new BasicDataTypeMapping();
        BasicDataTypeMapping utf8 = new BasicDataTypeMapping();
        put(common, utf8);

        // When
        Object[] during = DataTypeMappingSetting.whileReading(SOURCE,
                () -> new Object[] {SystemRepository.getObject(COMMON_KEY), SystemRepository.getObject(UTF8_KEY)});

        // Then
        assertThat(during[0], is(not(instanceOf(BasicDataTypeMapping.class))));
        assertThat(during[1], is(not(instanceOf(BasicDataTypeMapping.class))));
        assertThat(((DataTypeMapping) during[1]).convertToFrameworkExpression("独自の表記"), is("独自の表記"));
        assertThat(SystemRepository.getObject(COMMON_KEY), is(sameInstance((Object) common)));
        assertThat(SystemRepository.getObject(UTF8_KEY), is(sameInstance((Object) utf8)));
    }

    /**
     * Given: システムリポジトリに、共通の変換表だけがある。
     * When : whileReading を呼ぶ。
     * Then : 文字コード別の変換表は、足さない（読んでいるあいだも、読み終わったあとも無い）。
     */
    @Test
    public void whileReading_doesNotAddCharsetSpecificMapping() {
        // Given
        put(new BasicDataTypeMapping(), null);

        // When
        Object during = DataTypeMappingSetting.whileReading(SOURCE, () -> SystemRepository.getObject(UTF8_KEY));

        // Then
        assertThat(during, is(nullValue()));
        assertThat(SystemRepository.getObject(UTF8_KEY), is(nullValue()));
    }

    /**
     * Given: システムリポジトリに変換表が無い（組み込みの変換表になる）。
     * When : 組み込みの変換表にある表記と無い表記（同じ表記を 2 回）を変換する。
     * Then : ある表記は組み込みの変換表で変換し、警告を出さない。無い表記はそのまま返し、警告を表記ごとに 1 回だけ出す。
     */
    @Test
    public void whileReading_delegatesKnownNotationAndWarnsOncePerUnknownNotation() {
        // When
        String[] converted = DataTypeMappingSetting.whileReading(SOURCE, () -> {
            DataTypeMapping mapping = (DataTypeMapping) SystemRepository.getObject(COMMON_KEY);
            return new String[] {
                mapping.convertToFrameworkExpression("半角英字"),
                mapping.convertToFrameworkExpression("独自の表記"),
                mapping.convertToFrameworkExpression("独自の表記")};
        });

        // Then
        assertThat(converted[0], is(new BasicDataTypeMapping().convertToFrameworkExpression("半角英字")));
        assertThat(converted[1], is("独自の表記"));
        assertThat(converted[2], is("独自の表記"));
        assertThat(warnings.size(), is(1));
        assertThat(warnings.get(0), containsString("[独自の表記]"));
        assertThat(warnings.get(0), containsString("fwHeaderFields"));
    }

    /**
     * Given: システムリポジトリに変換表が無い。2 つの変換元がある。
     * When : 変換元ごとに、同じ未知の表記を変換する。
     * Then : 警告は変換元ごとに 1 回出て、それぞれに、その変換元のパスが入る。
     */
    @Test
    public void whileReading_warningHasSourcePathAndIsOncePerSource() {
        // When
        Path first = Paths.get("in", "A.xlsx");
        Path second = Paths.get("in", "B.xlsx");
        for (Path source : new Path[] {first, second}) {
            DataTypeMappingSetting.whileReading(source, () -> {
                DataTypeMapping mapping = (DataTypeMapping) SystemRepository.getObject(COMMON_KEY);
                mapping.convertToFrameworkExpression("独自の表記");
                return mapping.convertToFrameworkExpression("独自の表記");
            });
        }

        // Then
        assertThat(warnings.size(), is(2));
        assertThat(warnings.get(0), containsString("source=[" + first + "]"));
        assertThat(warnings.get(1), containsString("source=[" + second + "]"));
    }

    /**
     * Given: システムリポジトリに、UTF-8 以外の文字コード別（windows-31j）の変換表と、共通の変換表がある。
     * When : 読む処理が例外を投げる。
     * Then : 読むあいだは、windows-31j の変換表も置き換わる。例外はそのまま伝わり、どちらも元のインスタンスに戻る。
     */
    @Test
    public void whileReading_replacesOtherCharsetMappingAndRestoresItWhenReadingThrows() {
        // Given
        final String key = COMMON_KEY + "_windows-31j";
        final Object saved = SystemRepository.getObject(key);
        BasicDataTypeMapping common = new BasicDataTypeMapping();
        BasicDataTypeMapping ms932 = new BasicDataTypeMapping();
        put(common, null);
        SystemRepository.load(() -> Collections.<String, Object>singletonMap(key, ms932));
        try {
            // When
            try {
                DataTypeMappingSetting.whileReading(SOURCE, () -> {
                    assertThat(SystemRepository.getObject(key), is(not(sameInstance((Object) ms932))));
                    throw new IllegalStateException("boom");
                });
                fail("must throw");
            } catch (IllegalStateException e) {
                // Then
                assertThat(e.getMessage(), is("boom"));
            }
            assertThat(SystemRepository.getObject(key), is(sameInstance((Object) ms932)));
            assertThat(SystemRepository.getObject(COMMON_KEY), is(sameInstance((Object) common)));
        } finally {
            SystemRepository.load(() -> Collections.<String, Object>singletonMap(key, saved));
        }
    }

    /**
     * Given: システムリポジトリに、{@code ABC} だけを持つ共通の変換表と、{@code DEF} だけを持つ UTF-8 の変換表がある。
     * When : それぞれの変換表にある表記と、無い表記を変換する。
     * Then : ある表記は、元の変換表の変換先になり、警告を出さない。無い表記は、そのまま返し、警告を出す。
     */
    @Test
    public void whileReading_delegatesToProjectMappingsAndWarnsOnlyForNotationsTheyLack() {
        // Given
        BasicDataTypeMapping common = new BasicDataTypeMapping();
        common.setMappingTable(Collections.singletonMap("ABC", "C1"));
        BasicDataTypeMapping utf8 = new BasicDataTypeMapping();
        utf8.setMappingTable(Collections.singletonMap("DEF", "U1"));
        put(common, utf8);

        // When
        String[] converted = DataTypeMappingSetting.whileReading(SOURCE, () -> {
            DataTypeMapping c = (DataTypeMapping) SystemRepository.getObject(COMMON_KEY);
            DataTypeMapping u = (DataTypeMapping) SystemRepository.getObject(UTF8_KEY);
            return new String[] {
                c.convertToFrameworkExpression("ABC"), u.convertToFrameworkExpression("DEF"),
                c.convertToFrameworkExpression("半角英字"), u.convertToFrameworkExpression("ABC")};
        });

        // Then
        assertThat(converted[0], is("C1"));
        assertThat(converted[1], is("U1"));
        assertThat(converted[2], is("半角英字"));
        assertThat(converted[3], is("ABC"));
        assertThat(warnings.size(), is(2));
        assertThat(warnings.get(0), containsString("[半角英字]"));
        assertThat(warnings.get(1), containsString("[ABC]"));
        assertThat("共通の変換表の警告にも変換元が入る", warnings.get(0), containsString("source=[" + SOURCE + "]"));
        assertThat("文字コード別の変換表の警告にも変換元が入る", warnings.get(1), containsString("source=[" + SOURCE + "]"));
    }

    /**
     * Given: システムリポジトリに変換表が無い。
     * When : 読む処理が例外を投げる。
     * Then : 例外はそのまま伝わり、システムリポジトリは元に戻る。
     */
    @Test
    public void whileReading_restoresRepositoryWhenReadingThrows() {
        // When
        try {
            DataTypeMappingSetting.whileReading(SOURCE, () -> {
                throw new IllegalStateException("boom");
            });
            fail("must throw");
        } catch (IllegalStateException e) {
            // Then
            assertThat(e.getMessage(), is("boom"));
        }
        assertThat(SystemRepository.getObject(COMMON_KEY), is(nullValue()));
    }

    /**
     * Given: 別のスレッドが、{@link ProvisionalTextEncoding} と共有するロックを持っている。
     * When : whileReading を呼ぶ。
     * Then : ロックが放されるまで待ち、放されたあとで読む処理を実行する。
     */
    @Test(timeout = 10000)
    public void whileReading_waitsWhileAnotherThreadHoldsSharedLock() throws Exception {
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
        Thread reader = new Thread(() -> DataTypeMappingSetting.whileReading(SOURCE, () -> {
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
     * システムリポジトリの変換表を置き換える。
     *
     * @param common 共通の変換表（{@code null} なら無い状態）
     * @param utf8   文字コード別（UTF-8）の変換表（{@code null} なら無い状態）
     */
    private static void put(final Object common, final Object utf8) {
        final Map<String, Object> objects = new HashMap<>();
        objects.put(COMMON_KEY, common);
        objects.put(UTF8_KEY, utf8);
        SystemRepository.load(() -> Collections.unmodifiableMap(objects));
    }
}
