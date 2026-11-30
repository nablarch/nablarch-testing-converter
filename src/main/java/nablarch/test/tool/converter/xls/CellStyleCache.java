package nablarch.test.tool.converter.xls;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCol;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCols;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTWorksheet;

/**
 * セルスタイルのキャッシュ。同一構成のスタイルを使い回して POI のスタイル数上限を回避する。
 *
 * <p>
 * このクラスが作るスタイルは、どれも書式を文字列（{@code @}）にする。あとから足したセルのために、全列の既定のスタイルも
 * {@link #applyTextFormatToAllColumns} で文字列にする。書式が「標準」のままだと、人が {@code 001} や {@code 1} と
 * 入力し直したときに Excel が数値のセルにし、本体はそのセルを {@code 1.0} と読むためである。
 * </p>
 */
final class CellStyleCache {

    /** Excel の最大列数（XFD）。 */
    private static final long MAX_COLUMN = 16384;

    /**
     * 幅を指定しない列の {@code <col>} に書く幅。Excel が既定の幅で書く値（Calibri 11 の 8.43 文字ぶん）。
     * {@code <col>} に幅が無いと、Excel は幅 0（非表示）として開く。
     */
    private static final double DEFAULT_COLUMN_WIDTH = 9.140625;

    /** 文字列の書式。 */
    private static final String TEXT_FORMAT = "@";

    /** 罫線・背景色を持たないスタイルのキャッシュキー。 */
    private static final String PLAIN_KEY = "plain";

    /** ブック。 */
    private final Workbook workbook;

    /** 整形設定。 */
    private final ExcelFormatConfig config;

    /** 構成キー → スタイル。 */
    private final Map<String, CellStyle> cache = new HashMap<>();

    /**
     * コンストラクタ。
     *
     * @param workbook ブック
     * @param config   整形設定
     */
    CellStyleCache(Workbook workbook, ExcelFormatConfig config) {
        this.workbook = workbook;
        this.config = config;
    }

    /**
     * シートの全列（A〜XFD）の既定のセルスタイルを、書式が文字列のスタイルにする。
     *
     * <p>
     * 人があとから足した行や列のセルにはスタイルがない。そのセルの書式は、Excel ではその列の既定のスタイルで決まる。
     * 列の既定のスタイルが「標準」のままだと、そのセルに {@code 0001} や {@code 2024/01/01} と入力したとき、
     * Excel が数値や日付のセルにし、本体はそのセルを {@code 1.0} などと読む。そこで、全列に文字列のスタイルを付ける。
     * 列幅を指定した列は、幅を残したままスタイルだけを付ける。指定していない列には、Excel の既定の幅を書く
     * （{@code <col>} に幅が無いと、Excel は幅 0 の非表示の列として開く）。
     * 列ごとに設定すると 16384 列ぶん遅いので、列の範囲（{@code <col min max>}）でまとめて設定する。
     * シートにつき 1 回、セルを書いたあとに呼ぶ。
     * </p>
     *
     * @param sheet 対象シート
     */
    void applyTextFormatToAllColumns(XSSFSheet sheet) {
        long style = ((XSSFCellStyle) getOrCreatePlain()).getIndex();
        CTWorksheet worksheet = sheet.getCTWorksheet();
        List<CTCol> existing = new ArrayList<>();
        for (CTCols cols : worksheet.getColsArray()) {
            existing.addAll(Arrays.asList(cols.getColArray()));
        }
        Collections.sort(existing, (x, y) -> Long.compare(x.getMin(), y.getMin()));
        List<long[]> ranges = new ArrayList<>();
        List<CTCol> kept = new ArrayList<>();
        long next = 1;
        for (CTCol col : existing) {
            if (col.getMin() > next) {
                ranges.add(new long[] {next, col.getMin() - 1});
            }
            kept.add((CTCol) col.copy());
            next = col.getMax() + 1;
        }
        if (next <= MAX_COLUMN) {
            ranges.add(new long[] {next, MAX_COLUMN});
        }
        for (int i = worksheet.sizeOfColsArray() - 1; i >= 0; i--) {
            worksheet.removeCols(i);
        }
        CTCols cols = worksheet.addNewCols();
        List<CTCol> all = new ArrayList<>(kept);
        for (long[] range : ranges) {
            CTCol col = CTCol.Factory.newInstance();
            col.setMin(range[0]);
            col.setMax(range[1]);
            col.setWidth(DEFAULT_COLUMN_WIDTH);
            all.add(col);
        }
        Collections.sort(all, (x, y) -> Long.compare(x.getMin(), y.getMin()));
        for (CTCol col : all) {
            col.setStyle(style);
            cols.addNewCol().set(col);
        }
    }

    /**
     * 罫線・背景色を持たない、書式だけを文字列にしたセルスタイルを返す（識別行のセル用）。
     *
     * @return セルスタイル
     */
    CellStyle getOrCreatePlain() {
        CellStyle style = cache.get(PLAIN_KEY);
        if (style == null) {
            style = createTextStyle();
            cache.put(PLAIN_KEY, style);
        }
        return style;
    }

    /**
     * 指定構成のセルスタイルを返す。まだ無ければ作ってキャッシュする。
     *
     * @param top    上辺に罫線を引くか
     * @param bottom 下辺に罫線を引くか
     * @param left   左辺に罫線を引くか
     * @param right  右辺に罫線を引くか
     * @param fill   背景色
     * @return セルスタイル
     */
    CellStyle getOrCreate(boolean top, boolean bottom, boolean left, boolean right, Fill fill) {
        String key = (top ? 1 : 0) + "" + (bottom ? 1 : 0) + (left ? 1 : 0) + (right ? 1 : 0) + "|" + fill;
        CellStyle style = cache.get(key);
        if (style == null) {
            style = createTextStyle();
            // 内部グリッド線（全辺）
            if (config.isDrawCellBorder()) {
                style.setBorderTop(CellStyle.BORDER_THIN);
                style.setBorderBottom(CellStyle.BORDER_THIN);
                style.setBorderLeft(CellStyle.BORDER_THIN);
                style.setBorderRight(CellStyle.BORDER_THIN);
            }
            // 外枠罫線（ブロック外周の辺のみ）
            if (config.isDrawBlockBorder()) {
                if (top) {
                    style.setBorderTop(CellStyle.BORDER_THIN);
                }
                if (bottom) {
                    style.setBorderBottom(CellStyle.BORDER_THIN);
                }
                if (left) {
                    style.setBorderLeft(CellStyle.BORDER_THIN);
                }
                if (right) {
                    style.setBorderRight(CellStyle.BORDER_THIN);
                }
            }
            if (fill != Fill.NONE) {
                short color;
                switch (fill) {
                    case HEADER_TEST_SHOTS:
                        color = config.getTestShotsHeaderColorIndex();
                        break;
                    case HEADER_SETUP:
                        color = config.getSetupHeaderColorIndex();
                        break;
                    case HEADER_EXPECTED:
                        color = config.getExpectedHeaderColorIndex();
                        break;
                    case HEADER_OTHER:
                        color = config.getOtherHeaderColorIndex();
                        break;
                    case MARKER:
                        color = config.getMarkerColumnColorIndex();
                        break;
                    default:
                        // 到達しない。color を確定させるため、および Fill が増えたときの検出のため残す。
                        throw new IllegalStateException("Unhandled Fill: " + fill);
                }
                style.setFillForegroundColor(color);
                style.setFillPattern(CellStyle.SOLID_FOREGROUND);
            }
            cache.put(key, style);
        }
        return style;
    }

    /**
     * 書式を文字列にしたセルスタイルを新しく作る。
     *
     * @return セルスタイル
     */
    private CellStyle createTextStyle() {
        CellStyle style = workbook.createCellStyle();
        style.setDataFormat(workbook.createDataFormat().getFormat(TEXT_FORMAT));
        return style;
    }
}
