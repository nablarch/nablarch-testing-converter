package nablarch.test.tool.converter;

import static org.hamcrest.CoreMatchers.containsString;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.CoreMatchers.sameInstance;
import static org.junit.Assert.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import nablarch.core.repository.SystemRepository;
import nablarch.test.core.file.BasicDataTypeMapping;
import nablarch.test.core.reader.DataType;
import nablarch.test.tool.converter.model.FieldDef;
import nablarch.test.tool.converter.model.FileDataBlock;
import nablarch.test.tool.converter.model.RecordLayout;
import nablarch.test.tool.converter.model.TestDataBlock;
import nablarch.test.tool.converter.model.TestDataContainer;
import nablarch.test.tool.converter.model.TestDataSection;
import nablarch.test.tool.converter.xls.XlsFormatWriter;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/**
 * データ型の変換表（{@code dataTypeMapping}）を独自の表記にしたプロジェクトで、固定長ファイルのテストデータを変換するときのテストクラス。
 *
 * <p>
 * フィールドのデータ型に、組み込みの変換表に無い表記（{@code ABC}）を書いたデータを、Excel→YAML と YAML→Excel の
 * 両方向で変換する。変換ツールは変換表の変換先を使わず、変換表は未知の表記を止める検査にしか働かないため、
 * 変換の間だけ、どの表記もそのまま返す変換表に置き換える。システムリポジトリの変換表によらず、表記がそのまま残って変換できる。
 * </p>
 */
public class DataTypeMappingConversionTest {

    /** 共通の変換表の登録名。 */
    private static final String COMMON_KEY = DataTypeMappingSetting.DATA_TYPE_MAPPING_KEY;

    /** 文字コード別（UTF-8）の変換表の登録名。 */
    private static final String UTF8_KEY = COMMON_KEY + "_UTF-8";

    /** 一時ディレクトリ */
    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    /** 入力ルート */
    private Path in;

    /** 出力ルート */
    private Path out;

    /** テスト前の共通の変換表。 */
    private Object savedCommon;

    /** テスト前の文字コード別の変換表。 */
    private Object savedUtf8;

    /**
     * 入出力ルートを初期化し、システムリポジトリの変換表を無い状態にする。
     *
     * @throws IOException 入出力エラー
     */
    @Before
    public void setUp() throws IOException {
        in = folder.newFolder("in").toPath();
        out = folder.newFolder("out").toPath();
        savedCommon = SystemRepository.getObject(COMMON_KEY);
        savedUtf8 = SystemRepository.getObject(UTF8_KEY);
        put(null, null);
    }

    /** システムリポジトリの変換表を、テスト前の値に戻す。 */
    @After
    public void restoreRepository() {
        put(savedCommon, savedUtf8);
    }

    /**
     * Given: データ型に組み込みの変換表に無い表記 {@code ABC} を書いた固定長ファイルの Excel。システムリポジトリに変換表は無い。
     * When : Excel→YAML に変換する。
     * Then : 止まらず、表記 {@code ABC} が YAML にそのまま出力される。
     */
    @Test
    public void excelToYaml_withCustomNotation_keepsNotation() throws Exception {
        // Given
        writeExcel();

        // When
        TestDataConverter.convert(DataFormat.XLS, DataFormat.YAML, in, out);

        // Then
        assertThat(readYaml(), containsString("type: \"ABC\""));
    }

    /**
     * Given: Excel→YAML に変換した YAML。
     * When : YAML→Excel に変換する。
     * Then : 止まらず、変換できる。
     */
    @Test
    public void yamlToExcel_withCustomNotation_converts() throws Exception {
        // Given
        writeExcel();
        TestDataConverter.convert(DataFormat.XLS, DataFormat.YAML, in, out);
        Path back = folder.newFolder("back").toPath();

        // When
        TestDataConverter.convert(DataFormat.YAML, DataFormat.XLS, out, back);

        // Then
        assertThat(Files.exists(back.resolve("book.xlsx")), is(true));
    }

    /**
     * Given: システムリポジトリの共通の変換表が、{@code ABC} を持たない。
     * When : Excel→YAML、YAML→Excel の順に変換する。
     * Then : どちらも止まらず、変換後、共通の変換表は元のインスタンスに戻る。
     */
    @Test
    public void bothDirections_withCommonMappingLackingNotation_convertsAndRestoresMapping() throws Exception {
        // Given
        BasicDataTypeMapping project = mapping("XYZ");
        put(project, null);
        writeExcel();
        Path back = folder.newFolder("back").toPath();

        // When
        TestDataConverter.convert(DataFormat.XLS, DataFormat.YAML, in, out);
        TestDataConverter.convert(DataFormat.YAML, DataFormat.XLS, out, back);

        // Then
        assertThat(readYaml(), containsString("type: \"ABC\""));
        assertThat(SystemRepository.getObject(COMMON_KEY), is(sameInstance((Object) project)));
    }

    /**
     * Given: システムリポジトリに、{@code ABC} を持たない文字コード別（UTF-8）の変換表がある（本体は、これを先に探す）。
     * When : Excel→YAML、YAML→Excel の順に変換する。
     * Then : どちらも止まらず、変換後、文字コード別の変換表は元のインスタンスに戻る。
     */
    @Test
    public void bothDirections_withCharsetSpecificMappingLackingNotation_convertsAndRestoresMapping() throws Exception {
        // Given
        BasicDataTypeMapping project = mapping("XYZ");
        put(null, project);
        writeExcel();
        Path back = folder.newFolder("back").toPath();

        // When
        TestDataConverter.convert(DataFormat.XLS, DataFormat.YAML, in, out);
        TestDataConverter.convert(DataFormat.YAML, DataFormat.XLS, out, back);

        // Then
        assertThat(readYaml(), containsString("type: \"ABC\""));
        assertThat(SystemRepository.getObject(UTF8_KEY), is(sameInstance((Object) project)));
    }

    /**
     * Given: データ型に組み込みの変換表に無い表記 {@code ABC} を書いた固定長ファイルの Excel。
     * When : Excel→YAML、YAML→Excel の順に変換する。
     * Then : 警告に、変換元のパスが入る。Excel→YAML はブックのファイル（ファイル名まで）、YAML→Excel は YAML のディレクトリ。
     */
    @Test
    public void warning_hasSourcePathOfEachDirection() throws Exception {
        // Given
        writeExcel();
        Path back = folder.newFolder("back").toPath();
        final List<String> warnings = new ArrayList<>();
        Handler handler = new Handler() {
            @Override
            public void publish(LogRecord record) {
                warnings.add(record.getMessage());
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        Logger logger = Logger.getLogger(DataTypeMappingSetting.class.getName());
        logger.addHandler(handler);

        // When
        try {
            TestDataConverter.convert(DataFormat.XLS, DataFormat.YAML, in, out);
            TestDataConverter.convert(DataFormat.YAML, DataFormat.XLS, out, back);
        } finally {
            logger.removeHandler(handler);
        }

        // Then
        assertThat(warnings.size(), is(2));
        assertThat(warnings.get(0), containsString("the data type [ABC]"));
        assertThat(warnings.get(0), containsString("source=[" + in.resolve("book.xlsx") + "]"));
        assertThat(warnings.get(1), containsString("the data type [ABC]"));
        assertThat(warnings.get(1), containsString("source=[" + out.resolve("book") + "]"));
    }

    /**
     * データ型の表記が {@code ABC} と {@code 半角数字} のフィールドを持つ固定長ファイルの Excel を、入力ルートに書く。
     *
     * @throws IOException 入出力エラー
     */
    private void writeExcel() throws IOException {
        RecordLayout record = new RecordLayout("data",
                Arrays.asList(new FieldDef("f1", "ABC", "5"), new FieldDef("f2", "半角数字", "3")),
                Collections.singletonList(Arrays.asList("abc", "123")));
        Map<String, String> directives = new LinkedHashMap<>();
        directives.put("file-type", "Fixed");
        directives.put("text-encoding", "UTF-8");
        FileDataBlock block = new FileDataBlock(DataType.SETUP_FIXED, "g", "f.dat", directives,
                Collections.singletonList(record));
        TestDataContainer container = new TestDataContainer("book", Collections.singletonList(
                new TestDataSection("sheet", Collections.<TestDataBlock>singletonList(block))));
        new XlsFormatWriter().write(container, in.toString());
    }

    /**
     * 変換した YAML を読む。
     *
     * @return YAML の内容
     * @throws IOException 入出力エラー
     */
    private String readYaml() throws IOException {
        return new String(Files.readAllBytes(out.resolve("book/sheet.yaml")), StandardCharsets.UTF_8);
    }

    /**
     * 指定した表記だけを持つ変換表を作る。
     *
     * @param notations 表記
     * @return 変換表
     */
    private static BasicDataTypeMapping mapping(String... notations) {
        BasicDataTypeMapping mapping = new BasicDataTypeMapping();
        Map<String, String> table = new HashMap<>();
        for (String notation : notations) {
            table.put(notation, "X");
        }
        mapping.setMappingTable(table);
        return mapping;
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
        SystemRepository.load(() -> objects);
    }
}
