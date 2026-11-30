package nablarch.test.tool.converter.xls;

import static org.hamcrest.CoreMatchers.containsString;
import static org.hamcrest.CoreMatchers.is;
import static org.junit.Assert.assertThat;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import nablarch.test.core.reader.DataType;
import nablarch.test.tool.converter.model.TableDataBlock;
import nablarch.test.tool.converter.model.TestDataBlock;
import nablarch.test.tool.converter.model.TestDataContainer;
import nablarch.test.tool.converter.model.TestDataSection;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/**
 * 出力した Excel ブックの既定のセルスタイルの書式が、文字列になることを確かめるテストクラス。
 *
 * <p>
 * 人があとから足した行や列のセルにはスタイルがなく、既定のセルスタイル（スタイル番号 0。{@code styles.xml} の
 * {@code cellXfs} の先頭）になる。理由は {@link CellStyleCache#applyTextFormatToDefaultStyle} を参照。
 * </p>
 */
public class XlsFormatWriterDefaultStyleTest {

    /** ブック名 */
    private static final String BOOK = "defaultStyle";

    /** シート名 */
    private static final String SHEET = "s";

    /** 一時ディレクトリ */
    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    /**
     * Given: 1 テーブルのコンテナを書き出して開き直したブック。
     * When : 既定のセルスタイル（スタイル番号 0）を取り出す。
     * Then : 既定のセルスタイル（スタイル番号 0）の書式が文字列（{@code @}）になる。
     */
    @Test
    public void defaultCellStyleIsText() throws Exception {
        Workbook book = writeAndOpen();
        assertThat(book.getCellStyleAt((short) 0).getDataFormatString(), is("@"));
    }

    /**
     * Given: 1 テーブルのコンテナを書き出して開き直したブック。
     * When : 書いた範囲の外（50 行目・30 列目）に、スタイルを指定せずにセルを足す。
     * Then : そのセルは既定のスタイル（番号 0）になり、書式が文字列（{@code @}）になる。
     */
    @Test
    public void cellAddedOutsideWrittenAreaIsText() throws Exception {
        Workbook book = writeAndOpen();
        Sheet sheet = book.getSheet(SHEET);
        Row row = sheet.createRow(50);
        Cell cell = row.createCell(30);
        assertThat(cell.getCellStyle().getIndex(), is((short) 0));
        assertThat(cell.getCellStyle().getDataFormatString(), is("@"));
    }

    /**
     * Given: 書き出した {@code .xlsx}。
     * When : {@code styles.xml} の最初のセルスタイル（{@code cellXfs} の先頭）を読む。
     * Then : 表示形式の番号が、文字列（{@code @}）の組み込み書式 49 になり、{@code applyNumberFormat} が真になる。
     */
    @Test
    public void firstCellXfInStylesXmlUsesTextFormat() throws Exception {
        Path file = write();
        String styles;
        try (ZipFile zip = new ZipFile(file.toFile())) {
            ZipEntry entry = zip.getEntry("xl/styles.xml");
            try (InputStream in = zip.getInputStream(entry)) {
                styles = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
        }
        int cellXfs = styles.indexOf("<cellXfs");
        int firstXf = styles.indexOf("<xf ", cellXfs);
        int end = styles.indexOf(">", firstXf);
        assertThat(styles.substring(firstXf, end), containsString("numFmtId=\"49\""));
        assertThat("Excel が表示形式を使うために必要な属性", styles.substring(firstXf, end),
                containsString("applyNumberFormat=\"true\""));
    }

    /**
     * ブックを書き出し、そのパスを返す。
     *
     * @return 書き出した {@code .xlsx} のパス
     */
    private Path write() {
        TableDataBlock table = new TableDataBlock(DataType.SETUP_TABLE_DATA, "", "T",
                Arrays.asList("KEY", "V"), Collections.singletonList(Arrays.asList("1", "001")));
        TestDataContainer container = new TestDataContainer(BOOK, Collections.singletonList(
                new TestDataSection(SHEET, Collections.<TestDataBlock>singletonList(table))));
        new XlsFormatWriter().write(container, folder.getRoot().getAbsolutePath());
        return folder.getRoot().toPath().resolve(BOOK + ".xlsx");
    }

    /**
     * ブックを書き出し、POI で開き直す。
     *
     * @return 開き直したブック
     */
    private Workbook writeAndOpen() {
        return XlsFixture.open(write());
    }
}
