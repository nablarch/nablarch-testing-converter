package nablarch.test.tool.converter;

import static org.hamcrest.CoreMatchers.containsString;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.CoreMatchers.not;
import static org.junit.Assert.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;

import nablarch.test.tool.converter.xls.ExcelFormatConfig;

import org.apache.poi.ss.usermodel.IndexedColors;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/**
 * <b>変換ツールの入口の振る舞い</b>を押さえるテスト。
 *
 * <p>
 * 多くは<b>負のテスト</b>である。すなわち「起こらないこと」「効かないこと」を押さえる。
 * </p>
 *
 * @author kiyobot
 */
public class ConverterDocumentedBehaviorTest {

    /** コンテナ名（Excel ではブック名、YAML ではディレクトリ名）。 */
    private static final String CONTAINER = "SampleTest";

    /** 読み込み単位名（Excel ではシート名、YAML ではファイル名）。 */
    private static final String UNIT = "td";

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    /** 入力ルート。 */
    private Path in;

    /** 出力ルート。 */
    private Path out;

    @Before
    public void setUp() throws IOException {
        in = folder.newFolder("in").toPath();
        out = folder.newFolder("out").toPath();
    }

    // ------------------------------------------------------------------ helpers

    /**
     * YAML の読み込み単位を書き出す。
     *
     * @param containerDir コンテナディレクトリ
     * @param unitName     読み込み単位名（拡張子なし）
     * @param yamlText     内容
     */
    private static void writeYaml(Path containerDir, String unitName, String yamlText) {
        try {
            Files.createDirectories(containerDir);
            Files.write(containerDir.resolve(unitName + ".yaml"), yamlText.getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException("failed to write fixture: " + containerDir, e);
        }
    }

    /**
     * 書き出された YAML の全文を返す。
     *
     * @param containerDir コンテナディレクトリ
     * @param unitName     読み込み単位名（拡張子なし）
     * @return 全文
     */
    private static String readText(Path containerDir, String unitName) {
        try {
            return new String(Files.readAllBytes(containerDir.resolve(unitName + ".yaml")),
                    StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("failed to read: " + containerDir, e);
        }
    }

    /** テーブル 1 つを持つ最小の YAML。 */
    private static String minimalTableYaml() {
        return ""
                + "setup_tables:\n"
                + "  - table: \"T\"\n"
                + "    rows:\n"
                + "      - A: \"1\"\n"
                + "        B: \"2\"\n";
    }

    // ------------------------------------------------------------------ YAML のコメントは残らない

    /**
     * Given: コメント行を含む YAML。
     * When : YAML→YAML で変換する。
     * Then : 往復後の YAML に<b>コメントが無い</b>（<b>負のテスト</b>）。
     *
     * <p>
     * 変換ツールの仕様形式に固有で、テスティングフレームワークの仕様上の意味を
     * 持たない情報は中間モデルに保持されないため、往復しても再現されない。……YAML 形式のコメントが
     * これにあたる。
     * </p>
     */
    @Test
    public void dropsYamlCommentsOnRoundTrip() {
        // Given
        Path container = in.resolve(CONTAINER);
        writeYaml(container, UNIT, ""
                + "# 先頭のコメント\n"
                + "setup_tables:\n"
                + "  - table: \"T\"   # 行末のコメント\n"
                + "    rows:\n"
                + "      # 行の間のコメント\n"
                + "      - A: \"1\"\n"
                + "        B: \"2\"\n");

        // When
        int count = TestDataConverter.convert(DataFormat.YAML, DataFormat.YAML, in, out);

        // Then
        assertThat(count, is(1));
        String written = readText(out.resolve(CONTAINER), UNIT);
        assertThat("コメント記号が残らない", written, not(containsString("#")));
        assertThat("先頭のコメント", written, not(containsString("先頭のコメント")));
        assertThat("行末のコメント", written, not(containsString("行末のコメント")));
        assertThat("行の間のコメント", written, not(containsString("行の間のコメント")));
        assertThat("値は保たれる", written, containsString("\"A\": \"1\""));
    }

    // ------------------------------------------------------------------ YAML からの変換では excludeSheets を使わない

    /**
     * Given: 変換元が YAML 形式のテストデータ。
     * When : {@code excludeSheet} を指定した場合としない場合で変換する。
     * Then : 変換件数と出力内容が一致し、エラーにもならない（<b>負のテスト</b>）。
     *
     * <p>
     * 変換ツールの仕様
     * 変換元が YAML 形式のときはシートの概念がないため無視される。
     * </p>
     */
    @Test
    public void ignoresExcludeSheetsWhenSourceIsYaml() throws IOException {
        // Given
        writeYaml(in.resolve(CONTAINER), UNIT, minimalTableYaml());
        Path withoutOption = folder.newFolder("out-plain").toPath();
        Path withOption = folder.newFolder("out-excluded").toPath();

        // When
        int plain = TestDataConverter.convert(new ConversionRequest.Builder()
                .sourceFormat(DataFormat.YAML).targetFormat(DataFormat.YAML)
                .inputPath(in).outputPath(withoutOption).build());
        int excluded = TestDataConverter.convert(new ConversionRequest.Builder()
                .sourceFormat(DataFormat.YAML).targetFormat(DataFormat.YAML)
                .inputPath(in).outputPath(withOption)
                // 読み込み単位名そのものを除外指定しても無視される
                .excludeSheet(UNIT).excludeSheet("abnormalCase").build());

        // Then
        assertThat("変換件数が一致する", excluded, is(plain));
        assertThat("変換件数は 1", plain, is(1));
        assertThat("出力内容が一致する",
                readText(withOption.resolve(CONTAINER), UNIT),
                is(readText(withoutOption.resolve(CONTAINER), UNIT)));
    }

    // ------------------------------------------------------------------ Excel 形式の整形設定は YAML の出力に効かない

    /**
     * Given: {@code ExcelFormatConfig} を設定した {@code ConversionRequest}。
     * When : {@code to=yaml} の変換を実行する。
     * Then : 出力 YAML の中身が設定なしの場合と一致する（<b>負のテスト</b>）。
     *
     * <p>
     * 変換ツールの仕様
     * YAML 形式へ書き出す場合、本ツールは記法どおりに書くだけで、整形の設定を持たない。
     * </p>
     */
    @Test
    public void excelFormatConfigDoesNotAffectYamlOutput() throws IOException {
        // Given
        writeYaml(in.resolve(CONTAINER), UNIT, minimalTableYaml());
        Path withoutConfig = folder.newFolder("out-noconfig").toPath();
        Path withConfig = folder.newFolder("out-config").toPath();
        ExcelFormatConfig config = ExcelFormatConfig.defaults()
                .withTestShotsHeaderColor(IndexedColors.RED.getIndex())
                .withSetupHeaderColor(IndexedColors.RED.getIndex())
                .withExpectedHeaderColor(IndexedColors.RED.getIndex())
                .withOtherHeaderColor(IndexedColors.RED.getIndex())
                .withMarkerColumnColor(IndexedColors.RED.getIndex())
                .withAutoColumnWidth(false)
                .withMaxColumnWidthChars(3)
                .withBlockBorder(false)
                .withCellBorder(false)
                .withDisplayGridlines(true)
                .withBlankRowsBetweenBlocks(5);

        // When
        TestDataConverter.convert(new ConversionRequest.Builder()
                .sourceFormat(DataFormat.YAML).targetFormat(DataFormat.YAML)
                .inputPath(in).outputPath(withoutConfig).build());
        TestDataConverter.convert(new ConversionRequest.Builder()
                .sourceFormat(DataFormat.YAML).targetFormat(DataFormat.YAML)
                .inputPath(in).outputPath(withConfig)
                .excelFormatConfig(config).build());

        // Then
        assertThat("出力 YAML の中身が一致する",
                readText(withConfig.resolve(CONTAINER), UNIT),
                is(readText(withoutConfig.resolve(CONTAINER), UNIT)));
        assertThat("出力されたファイルはこの 1 つだけ",
                Arrays.asList(withConfig.resolve(CONTAINER).toFile().list()),
                is(Collections.singletonList(UNIT + ".yaml")));
    }
}
