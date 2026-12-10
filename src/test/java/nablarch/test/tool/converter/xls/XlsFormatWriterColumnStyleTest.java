package nablarch.test.tool.converter.xls;

import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.CoreMatchers.notNullValue;
import static org.junit.Assert.assertThat;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;

import nablarch.test.core.reader.DataType;
import nablarch.test.tool.converter.model.TableDataBlock;
import nablarch.test.tool.converter.model.TestDataBlock;
import nablarch.test.tool.converter.model.TestDataContainer;
import nablarch.test.tool.converter.model.TestDataSection;

import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/**
 * 出力した Excel ブックの全列の既定のセルスタイルの書式が、文字列になることを確かめるテストクラス。
 *
 * <p>
 * 人があとから足した行や列のセルにはスタイルがない。Excel では、そのセルの書式はその列の既定のスタイルで決まる
 * （ブックの先頭のスタイルは使われない）。理由は {@link CellStyleCache#applyTextFormatToAllColumns} を参照。
 * </p>
 */
public class XlsFormatWriterColumnStyleTest {

    /** ブック名 */
    private static final String BOOK = "columnStyle";

    /** シート名 */
    private static final String SHEET = "s";

    /** 最後の列（XFD）の 0 始まりの番号 */
    private static final int LAST_COLUMN = 16383;

    /** 一時ディレクトリ */
    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    /**
     * Given: 2 列のテーブルを書き出して開き直したブック。
     * When : 書いた列、書いていない列、最後の列（XFD）の既定のスタイルを調べる。
     * Then : どの列も、書式が文字列（{@code @}）になる。
     */
    @Test
    public void everyColumnIsText() throws Exception {
        Sheet sheet = writeAndOpen(true).getSheet(SHEET);
        for (int column : new int[] {0, 1, 2, 30, 255, LAST_COLUMN}) {
            assertThat("column " + column, sheet.getColumnStyle(column), notNullValue());
            assertThat("column " + column, sheet.getColumnStyle(column).getDataFormatString(), is("@"));
        }
    }

    /**
     * Given: 列幅の自動調整をしないで書き出したブック（列幅の指定がない）。
     * When : 書いた列と書いていない列の既定のスタイルを調べる。
     * Then : どの列も、書式が文字列になる。
     */
    @Test
    public void everyColumnIsTextWithoutColumnWidths() throws Exception {
        Sheet sheet = writeAndOpen(false).getSheet(SHEET);
        for (int column : new int[] {0, 1, 2, 30, LAST_COLUMN}) {
            assertThat("column " + column, sheet.getColumnStyle(column).getDataFormatString(), is("@"));
        }
    }

    /**
     * Given: 列幅を自動調整して書き出したブック。
     * When : 書いた列の幅を調べる。
     * Then : 幅は既定（8 文字ぶん）より広いまま残る。
     */
    @Test
    public void columnWidthsAreKept() throws Exception {
        Sheet sheet = writeAndOpen(true).getSheet(SHEET);
        assertThat(sheet.getColumnWidth(0) > 8 * 256, is(true));
    }

    /**
     * Given: A 列と C 列だけに幅を指定し、B 列には指定しないシート。さらに D 列を非表示にする。
     * When : 全列を文字列にする。
     * Then : 幅を指定した列の間の B 列も文字列になり、D 列の非表示と A 列の幅は残る。
     */
    @Test
    public void gapBetweenWidthColumnsIsTextAndOtherAttributesAreKept() throws Exception {
        XSSFWorkbook book = new XSSFWorkbook();
        XSSFSheet sheet = book.createSheet("g");
        sheet.setColumnWidth(0, 5000);
        sheet.setColumnWidth(2, 6000);
        sheet.setColumnHidden(3, true);
        new CellStyleCache(book, ExcelFormatConfig.defaults()).applyTextFormatToAllColumns(sheet);
        for (int column : new int[] {0, 1, 2, 3, 4, LAST_COLUMN}) {
            assertThat("column " + column, sheet.getColumnStyle(column).getDataFormatString(), is("@"));
        }
        assertThat(sheet.getColumnWidth(0), is(5000));
        assertThat(sheet.getColumnWidth(2), is(6000));
        assertThat(sheet.isColumnHidden(3), is(true));
        assertThat(sheet.isColumnHidden(1), is(false));
    }

    /**
     * Given: 列幅の自動調整をしないで書き出したブック。
     * When : {@code <cols>} の各 {@code <col>} を読む。
     * Then : すべての {@code <col>} に正の幅がある（幅が無いと Excel は列を非表示として開く）。
     */
    @Test
    public void everyColElementHasPositiveWidth() throws Exception {
        writeAndOpen(false);
        String xml;
        try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(
                folder.getRoot().toPath().resolve(BOOK + ".xlsx").toFile())) {
            xml = new String(zip.getInputStream(zip.getEntry("xl/worksheets/sheet1.xml")).readAllBytes(),
                    java.nio.charset.StandardCharsets.UTF_8);
        }
        java.util.regex.Matcher cols = java.util.regex.Pattern.compile("<col [^>]*/>").matcher(xml);
        int count = 0;
        while (cols.find()) {
            count++;
            java.util.regex.Matcher width = java.util.regex.Pattern.compile("width=\"([0-9.]+)\"").matcher(cols.group());
            assertThat(cols.group(), width.find(), is(true));
            assertThat(cols.group(), Double.parseDouble(width.group(1)) > 0, is(true));
        }
        assertThat(count > 0, is(true));
    }

    private Workbook writeAndOpen(boolean autoWidth) {
        TableDataBlock table = new TableDataBlock(DataType.SETUP_TABLE_DATA, "", "T",
                Arrays.asList("KEY", "VALUE_LONG_NAME_COLUMN"), Collections.singletonList(Arrays.asList("1", "001")));
        TestDataContainer container = new TestDataContainer(BOOK, Collections.singletonList(
                new TestDataSection(SHEET, Collections.<TestDataBlock>singletonList(table))));
        XlsFormatWriter writer = autoWidth ? new XlsFormatWriter() : new XlsFormatWriter(ExcelFormatConfig.defaults().withAutoColumnWidth(false));
        writer.write(container, folder.getRoot().getAbsolutePath());
        Path file = folder.getRoot().toPath().resolve(BOOK + ".xlsx");
        return XlsFixture.open(file);
    }
}
