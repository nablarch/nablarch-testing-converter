package nablarch.test.tool.converter;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.apache.poi.openxml4j.exceptions.InvalidFormatException;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;

import nablarch.test.tool.converter.model.TestDataContainer;
import nablarch.test.tool.converter.model.TestDataSection;
import nablarch.test.tool.converter.xls.XlsFormatReader;
import nablarch.test.tool.converter.xls.XlsFormatWriter;

/**
 * Excel（{@code .xlsx}）形式の入出力を担うハンドラ。
 *
 * <p>変換元の読込単位は 1 ブック（複数シート）、変換先の出力単位は {@code <basePath>/<コンテナ名>.xlsx}。</p>
 *
 * @author kiyobot
 */
final class XlsFormatHandler implements FormatHandler {

    /** Excel ブックの拡張子（小文字） */
    private static final String XLSX_EXTENSION = ".xlsx";

    /** 本体が {@code .xlsx} より先に読む Excel ブックの拡張子。 */
    private static final String XLS_EXTENSION = ".xls";

    @Override
    public List<Path> findSources(ConversionRequest request) {
        return ConverterFileFilter.findXlsFiles(request.getInputPath(), request.getIncludes(), request.getExcludes());
    }

    @Override
    public TestDataContainer read(Path bookFile, ConversionRequest request) {
        List<String> excludeSheets = request.getExcludeSheets();
        XlsFormatReader reader = new XlsFormatReader(request.getSendSyncInterpretsLineSeparator());
        String basePath = parentOf(bookFile);
        String bookName = ConverterPathResolver.stripExtension(bookFile.getFileName().toString());

        List<TestDataSection> sections = new ArrayList<>();
        for (String sheetName : sheetNames(bookFile)) {
            if (excludeSheets.contains(sheetName)) {
                // 中間モデル化できないシートは変換対象外
                continue;
            }
            TestDataContainer single = reader.read(basePath, bookName + "/" + sheetName);
            sections.addAll(single.getSections());
        }
        return new TestDataContainer(bookName, sections);
    }

    /**
     * ブックのシート名を、文字列の昇順に返す。
     *
     * <p>
     * 本体の {@code PoiXlsReader#getSheetNames} は、ファイルのパスをキーにブックをキャッシュし、
     * ファイルの変更を検知しない。同じ JVM でシートを足したり消したりしたブックを変換し直すと、
     * 古いシート名が返るため、このメソッドでブックを開いて取る。
     * 昇順に並べるのは、出力の並びを毎回同じにするためである。
     * </p>
     *
     * @param bookFile ブックのファイル
     * @return シート名（名前の順）
     * @throws ConverterException ブックを開けない場合
     */
    private static List<String> sheetNames(Path bookFile) {
        Workbook book;
        try (InputStream in = Files.newInputStream(bookFile)) {
            book = WorkbookFactory.create(in);
        } catch (IOException | InvalidFormatException | RuntimeException e) {
            // POI は、ブックの壊れ方によってさまざまな実行時例外を送出するため、すべて包んでパスを付ける。
            throw new ConverterException("failed to open the Excel book: " + bookFile + " (" + e + ")", e);
        }
        List<String> names = new ArrayList<>(book.getNumberOfSheets());
        for (int i = 0; i < book.getNumberOfSheets(); i++) {
            names.add(book.getSheetName(i));
        }
        names.sort(null);
        return names;
    }

    @Override
    public TestDataFormatWriter createWriter(ConversionRequest request) {
        return new XlsFormatWriter(request.getExcelFormatConfig(), request.getSendSyncInterpretsLineSeparator());
    }

    @Override
    public Path resolveOutputBase(ConversionRequest request, Path source) {
        return ConverterPathResolver.outputBaseForXls(request.getInputPath(), source, request.getOutputPath());
    }

    /**
     * {@inheritDoc}
     *
     * <p>Excel 形式の読込対象はブックファイルそのものである。</p>
     */
    @Override
    public List<Path> inputPaths(Path bookFile) {
        return Collections.singletonList(bookFile);
    }

    @Override
    public List<Path> outputPaths(TestDataContainer container, Path outputBase) {
        List<Path> paths = new ArrayList<>();
        paths.add(outputBase.resolve(container.getName() + XLSX_EXTENSION));
        return paths;
    }

    /**
     * {@inheritDoc}
     *
     * <p>出力先の同名 {@code .xls} を返す。</p>
     */
    @Override
    public List<Path> shadowingPaths(TestDataContainer container, Path outputBase) {
        return Collections.singletonList(outputBase.resolve(container.getName() + XLS_EXTENSION));
    }

    /**
     * {@inheritDoc}
     *
     * <p>Excel 形式はブックを丸ごと書くため、該当するファイルは無い。</p>
     */
    @Override
    public List<Path> strayPaths(TestDataContainer container, Path outputBase) {
        return Collections.emptyList();
    }

    /**
     * ファイルの親ディレクトリパス文字列を返す（親が無ければカレント）。
     *
     * @param file ファイル
     * @return 親ディレクトリパス文字列
     */
    private static String parentOf(Path file) {
        Path parent = file.getParent();
        return parent == null ? "." : parent.toString();
    }
}
