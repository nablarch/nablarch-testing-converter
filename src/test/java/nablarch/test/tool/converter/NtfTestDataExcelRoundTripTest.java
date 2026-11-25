package nablarch.test.tool.converter;

import static org.hamcrest.CoreMatchers.is;
import static org.junit.Assert.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

import nablarch.core.repository.SystemRepository;
import nablarch.test.tool.converter.NtfTestData.RegisteredBlock;
import nablarch.test.tool.converter.NtfTestData.UnconvertibleSheet;
import nablarch.test.tool.converter.xls.XlsFormatReader;

/**
 * NTF 本体（nablarch-testing）のテストデータの Excel を全件 Excel→YAML→Excel と往復させ、元の Excel と往復した Excel を
 * それぞれ変換ツールで読み、中間モデルが同じになることを確かめる。
 *
 * <p>
 * 本体のテストデータの写し（{@link NtfTestData}）のブックごとに、1 つのテストを実行する。変換に渡すブックの写しを、
 * 以下「元の Excel」と呼ぶ。変換する前に行を消すものとして登録したブロック（{@link NtfTestData#blocks}）があれば、
 * 元の Excel は、そのブロックの行を消したものである。変換ツールが読めないシート
 * （{@link NtfTestData#unconvertibleSheets}）は、変換から除き、比べない。
 * </p>
 *
 * <p>
 * 中間モデルは {@link ModelDump#excelSectionAcrossYaml} で、YAML 形式と Excel 形式の書き方の違い（ブロックの並び、
 * 行が 0 件のテーブル・{@code LIST_MAP} のカラム名）をそろえてから比べる。変換ツールで読み書きした結果どうしを
 * 比べるので、読み込みと書き出しが同じ間違いをした場合は、このテストでは見逃す。往復した Excel のシート名は、
 * 並びを問わず、集合として比べる（YAML はシートごとに別のファイルになり、並びを持たない）。
 * </p>
 */
@RunWith(Parameterized.class)
public class NtfTestDataExcelRoundTripTest {

    /**
     * 本体のテストデータの写しにあるブックを、相対パスの順に返す。
     *
     * @return ブックの、{@value NtfTestData#DIR} からの相対パス
     * @throws IOException 入出力エラー
     */
    @Parameters(name = "{0}")
    public static List<Object[]> books() throws IOException {
        return NtfTestData.books().stream().map(p -> new Object[] {p}).collect(Collectors.toList());
    }

    /** 一時ディレクトリ */
    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    /** ブックの、{@value NtfTestData#DIR} からの相対パス */
    private final String bookPath;

    /**
     * コンストラクタ。
     *
     * @param bookPath ブックの、{@value NtfTestData#DIR} からの相対パス
     */
    public NtfTestDataExcelRoundTripTest(String bookPath) {
        this.bookPath = bookPath;
    }

    /** システムリポジトリを空に戻す。 */
    @After
    public void clearRepository() {
        SystemRepository.clear();
    }

    /**
     * Given: 本体のテストデータの写しの 1 ブック。
     * When : Excel→YAML→Excel と往復させ、元の Excel と往復した Excel を、それぞれ変換ツールで読む。
     * Then : 往復した Excel のシート名は、元の Excel の変換したシートのシート名と同じである（並びは問わない）。
     *        変換したシートのすべてで、中間モデルが同じになる。
     *
     * @throws Exception 予期しない例外
     */
    @Test
    public void roundTripExcelIsReadAsOriginalByConverter() throws Exception {
        // Given
        Path book = Paths.get(NtfTestData.DIR, bookPath);
        String fileName = book.getFileName().toString();
        String bookName = fileName.substring(0, fileName.lastIndexOf('.'));
        Set<String> unconvertible = new TreeSet<>();
        for (UnconvertibleSheet sheet : NtfTestData.unconvertibleSheets(bookPath)) {
            unconvertible.add(sheet.sheet);
        }
        List<RegisteredBlock> blocks = NtfTestData.blocks(bookPath);
        Path original = folder.newFolder("original").toPath().toAbsolutePath();
        Path yaml = folder.newFolder("yaml").toPath().toAbsolutePath();
        Path roundTrip = folder.newFolder("round-trip").toPath().toAbsolutePath();
        Path copy = original.resolve(book.getFileName());
        Files.copy(book, copy);
        NtfTestData.removeBlocks(copy, blocks);
        List<String> converted = new ArrayList<>();
        for (String sheet : NtfTestData.sheetNames(book)) {
            if (!unconvertible.contains(sheet)) {
                converted.add(sheet);
            }
        }

        // When
        SystemRepository.clear();
        TestDataConverter.convert(new ConversionRequest.Builder()
                .sourceFormat(DataFormat.XLS).targetFormat(DataFormat.YAML)
                .inputPath(original).outputPath(yaml)
                .excludeSheets(new ArrayList<>(unconvertible))
                .build());
        TestDataConverter.convert(new ConversionRequest.Builder()
                .sourceFormat(DataFormat.YAML).targetFormat(DataFormat.XLS)
                .inputPath(yaml).outputPath(roundTrip)
                .build());

        // Then
        Path roundTripBook = roundTrip.resolve(bookName + ".xlsx");
        List<String> roundTripSheets = Files.exists(roundTripBook)
                ? NtfTestData.sheetNames(roundTripBook) : Collections.<String>emptyList();
        assertThat("往復した Excel のシート名", new TreeSet<>(roundTripSheets), is(new TreeSet<>(converted)));
        Map<String, String> fromOriginal = readAll(original, bookName, converted, true);
        Map<String, String> fromRoundTrip = readAll(roundTrip, bookName, converted, false);
        List<String> differences = new ArrayList<>();
        for (String sheet : converted) {
            String expected = fromOriginal.get(sheet);
            String actual = fromRoundTrip.get(sheet);
            if (!expected.equals(actual)) {
                differences.add(bookName + "/" + sheet + "\n  元の Excel:\n" + indent(expected)
                        + "  往復した Excel:\n" + indent(actual));
            }
        }
        assertThat("元の Excel と往復した Excel で、中間モデルが違うシート:\n" + String.join("\n", differences),
                differences.size(), is(0));
    }

    /**
     * ブックのシートを変換ツールで読み、YAML 形式と Excel 形式の書き方の違いをそろえた文字列にする。変換と同じく、
     * システムリポジトリに何も置かずに読む。
     *
     * <p>
     * 元の Excel は、変換で読めているので、読むと例外になれば、ブック名とシート名を添えた例外で包んで投げる。
     * 往復した Excel で読むと例外になったシートは、例外（原因を含む）を文字列にする（違いとして報告し、ほかの
     * シートは読み続ける）。
     * </p>
     *
     * @param dir        ブックのディレクトリ
     * @param bookName   ブック名（拡張子なし）
     * @param sheets     読むシートの名前
     * @param original   元の Excel なら真、往復した Excel なら偽。元の Excel の側だけ、読んだ中間モデルの、行が
     *                   0 件のテーブル・{@code LIST_MAP} のカラム名を {@code [EMPTY]} に置き換える（YAML では
     *                   カラム名が残らないため）
     * @return シート名 → 比べるための文字列
     */
    private static Map<String, String> readAll(Path dir, String bookName, List<String> sheets, boolean original) {
        boolean markEmptyBlockColumns = original;
        Map<String, String> result = new LinkedHashMap<>();
        for (String sheet : sheets) {
            SystemRepository.clear();
            try {
                result.put(sheet, ModelDump.excelSectionAcrossYaml(
                        new XlsFormatReader().read(dir.toString(), bookName + "/" + sheet).getSections().get(0),
                        markEmptyBlockColumns));
            } catch (RuntimeException e) {
                if (original) {
                    throw new IllegalStateException("元の Excel で読むと例外になった: " + bookName + "/" + sheet, e);
                }
                result.put(sheet, "読むと例外になった: " + causes(e) + "\n");
            }
        }
        return result;
    }

    /**
     * 例外と、その原因を順にたどって書く。
     *
     * @param e 例外
     * @return 書いた文字列
     */
    private static String causes(Throwable e) {
        StringBuilder sb = new StringBuilder(e.toString());
        for (Throwable cause = e.getCause(); cause != null; cause = cause.getCause()) {
            sb.append(" <- ").append(cause);
        }
        return sb.toString();
    }

    /**
     * 文字列の各行を字下げする。
     *
     * @param text 文字列
     * @return 字下げした文字列
     */
    private static String indent(String text) {
        try (Stream<String> lines = text.lines()) {
            return lines.map(line -> "    " + line + "\n").collect(Collectors.joining());
        }
    }
}
