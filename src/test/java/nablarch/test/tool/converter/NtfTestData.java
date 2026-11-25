package nablarch.test.tool.converter;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.UnsupportedCharsetException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;

import nablarch.test.tool.converter.ParserComparison.Block;
import nablarch.test.tool.converter.ParserComparison.Expectation;
import nablarch.test.tool.converter.ParserComparison.Failure;

/**
 * NTF 本体（nablarch-testing）のテストデータの写しの場所と一覧、および全件の比較で特別に扱うものの登録。
 *
 * <p>
 * 本体のテストデータの写しを {@value #DIR} に置く（写し元と写し直す手順は README の「NTF 本体のテストデータの写し」）。
 * 特別に扱うものは、変換ツールが読めないシートと、期待を登録したブロックである。どちらも、ブックの、
 * {@value #DIR} からの相対パスごとに登録する。
 * </p>
 */
final class NtfTestData {

    /** 本体のテストデータの写しを置いたディレクトリ（カレントディレクトリからの相対パス）。 */
    static final String DIR = "src/test/resources/nablarch/test/tool/converter/ntf-testdata";

    /**
     * 変換ツールが読めないシート（ブックの、{@value #DIR} からの相対パス → 登録）。
     * どのシートも、この比較の設定（本体のテスト専用の設定を読み込まない）では、本体の Excel 用のパーサでも
     * 同じ例外になる。
     *
     * <ul>
     *   <li>{@code test*DuplicateName}: 1 つのレコードにフィールド名が重複している。本体も例外にする異常系のテストデータである。</li>
     *   <li>{@code MessageParserTest/testParse}: フィールドの型を記号（{@code X}）で書いている。本体のテストが専用の型の
     *       変換表（{@code convertorSetting.xml}）を読み込んだときだけ読める。</li>
     *   <li>{@code MessageParserTest/testParseAddFields}: FW 制御ヘッダに項目（{@code addFields}）を足している。本体のテストが
     *       専用の FW 制御ヘッダの定義（{@code reader.xml}）を読み込んだときだけ読める。定義が無いと、足した項目から後ろが
     *       ずれて読まれ、型を変換できずに例外になる。</li>
     * </ul>
     */
    private static final Map<String, List<UnconvertibleSheet>> UNCONVERTIBLE_SHEETS = new HashMap<>();

    static {
        Failure duplicateName = new Failure(IllegalArgumentException.class,
                "Duplicate field names are not permitted in a record.");
        for (String book : new String[] {"java/nablarch/test/core/file/FileSupportTest.xls",
                "java/nablarch/test/core/file/FileSupportWithDbLessTestDataParserTest.xls"}) {
            unconvertible(book, "testFixedDuplicateName", duplicateName);
            unconvertible(book, "testVariableDuplicateName", duplicateName);
        }
        unconvertible("java/nablarch/test/core/messaging/MessageParserTest.xls", "testParse",
                new Failure(IllegalArgumentException.class, "can't convert value [X]."));
        unconvertible("java/nablarch/test/core/messaging/MessageParserTest.xls", "testParseAddFields",
                new Failure(IllegalArgumentException.class, "can't convert value [moge]."));
    }

    /**
     * 期待を登録したブロック（ブックの、{@value #DIR} からの相対パス → 登録）。
     *
     * <ul>
     *   <li>{@code RM11AC0206/message}・{@code RM11AC0207/message} の要求電文の本文: 両方のパーサが例外になる。
     *       フィールドの長さに数値でない値（{@code -}）を書き、長さを求めるためのデータ行が無い。応答の本文を
     *       フォーマット定義で変換できない場合の、本体のテスト（{@code MockMessagingClientTest#testInvalidFormatWith404}・
     *       {@code testInvalidFormat}）のテストデータである。</li>
     *   <li>{@code RM11AC0297/message} の応答電文の本文: 文字コードに存在しない名前（{@code hoge}）を書いている。
     *       本体も例外にする異常系のテストデータである。変換ツールが読めないので、変換する前に、ブックの写しから
     *       このブロックの行を消す。変換ツールで元のブックを読むと登録した例外になることと、Excel 用のパーサでは
     *       登録した例外になり、YAML にはこのブロックが無いことを確かめる。同じシートのほかのブロックは、
     *       ふつうに比べる。</li>
     *   <li>{@code AbstractHttpRequestTestTemplateTest/testGetEmptyTestCase} の {@code LIST_MAP=testCases}・
     *       {@code HttpRequestTestSupportTest/testAssertObjectPropertyEquals2} の {@code LIST_MAP=nullValue}:
     *       両方のパーサの戻り値が空で一致する。どちらも、カラム名の行だけがあり、データの行が 0 件のブロックで、
     *       YAML では {@code rows: []} になる。1 つ目は、テストケースが 0 件の場合を確かめる本体のテスト
     *       （{@code AbstractHttpRequestTestTemplateTest#testGetEmptyTestCase}）のテストデータである。
     *       2 つ目のシートは、今の本体のテストからは参照されていない。</li>
     * </ul>
     */
    private static final Map<String, List<RegisteredBlock>> BLOCKS = new HashMap<>();

    static {
        Failure lengthNotNumber = new Failure(NumberFormatException.class, "For input string: \"-\"");
        for (String id : new String[] {"RM11AC0206", "RM11AC0207"}) {
            bothFail("java/nablarch/test/core/messaging/data/" + id + ".xls", id + "/message",
                    "EXPECTED_REQUEST_BODY_MESSAGES=" + id, lengthNotNumber);
        }
        removedBeforeConversion("java/nablarch/test/core/messaging/data/RM11AC0297.xls", "RM11AC0297/message",
                "RESPONSE_BODY_MESSAGES=RM11AC0297", new Failure(UnsupportedCharsetException.class, "hoge"));
        bothEmpty("java/nablarch/test/core/http/AbstractHttpRequestTestTemplateTest.xls",
                "AbstractHttpRequestTestTemplateTest/testGetEmptyTestCase", "LIST_MAP=testCases");
        bothEmpty("java/nablarch/test/core/http/HttpRequestTestSupportTest.xls",
                "HttpRequestTestSupportTest/testAssertObjectPropertyEquals2", "LIST_MAP=nullValue");
    }

    /** インスタンス化させない。 */
    private NtfTestData() {
    }

    /**
     * 変換ツールが読めないシートの登録。
     */
    static final class UnconvertibleSheet {

        /** シート名 */
        final String sheet;

        /** 期待する例外（変換ツールで読んでも、本体の Excel 用のパーサで読んでも） */
        final Failure failure;

        /**
         * コンストラクタ。
         *
         * @param sheet   シート名
         * @param failure 期待する例外（変換ツールで読んでも、本体の Excel 用のパーサで読んでも）
         */
        UnconvertibleSheet(String sheet, Failure failure) {
            this.sheet = sheet;
            this.failure = failure;
        }
    }

    /**
     * 期待を登録したブロック。
     */
    static final class RegisteredBlock {

        /** リソース名 */
        final String resource;

        /** 見出しのセル（「データタイプ[グループ ID]=識別子」） */
        private final String headerCell;

        /** ブロック */
        final Block block;

        /** 期待（一方の側は元の Excel、もう一方の側は変換した結果） */
        final Expectation expectation;

        /**
         * 変換する前に、ブックの写しからこのブロックの行を消す場合の、変換ツールで元のブックを読んだときに期待する例外
         * （行を消さない場合は {@code null}）
         */
        final Failure converterFailure;

        /**
         * コンストラクタ。
         *
         * @param resource         リソース名
         * @param headerCell       見出しのセル
         * @param expectation      期待
         * @param converterFailure 行を消す場合の、変換ツールで元のブックを読んだときに期待する例外
         *                         （行を消さない場合は {@code null}）
         * @throws IllegalArgumentException 見出しとして読めない場合
         * @throws AssertionError データタイプ名で始まるのに、見出しの形で読めない場合
         */
        private RegisteredBlock(String resource, String headerCell, Expectation expectation,
                                Failure converterFailure) {
            this.resource = resource;
            this.headerCell = headerCell;
            this.block = ParserComparison.blockOf(headerCell);
            this.expectation = expectation;
            this.converterFailure = converterFailure;
        }

        /**
         * 変換する前に、ブックの写しからこのブロックの行を消すかを返す。
         *
         * @return 行を消す場合は {@code true}
         */
        boolean removedBeforeConversion() {
            return converterFailure != null;
        }

        @Override
        public String toString() {
            return resource + " " + block + "（" + expectation + "）";
        }
    }

    /**
     * 変換ツールが読めないシートを登録する。
     *
     * @param book    ブックの、{@value #DIR} からの相対パス
     * @param sheet   シート名
     * @param failure 期待する例外（変換ツールで読んでも、本体の Excel 用のパーサで読んでも）
     * @throws IllegalStateException 同じシートを登録済みの場合
     */
    private static void unconvertible(String book, String sheet, Failure failure) {
        List<UnconvertibleSheet> sheets = UNCONVERTIBLE_SHEETS.computeIfAbsent(book, key -> new ArrayList<>());
        for (UnconvertibleSheet registered : sheets) {
            if (registered.sheet.equals(sheet)) {
                throw new IllegalStateException("同じシートを 2 回登録した: " + book + " " + sheet);
            }
        }
        sheets.add(new UnconvertibleSheet(sheet, failure));
    }

    /**
     * 両方のパーサが例外になるブロックを登録する。
     *
     * @param book       ブックの、{@value #DIR} からの相対パス
     * @param resource   リソース名
     * @param headerCell 見出しのセル（「データタイプ[グループ ID]=識別子」）
     * @param failure    期待する例外
     * @throws IllegalArgumentException 見出しとして読めない場合、またはリソース名がブックと合わない場合
     * @throws AssertionError データタイプ名で始まるのに、見出しの形で読めない場合
     * @throws IllegalStateException 同じブロックを登録済みの場合
     */
    private static void bothFail(String book, String resource, String headerCell, Failure failure) {
        register(book, new RegisteredBlock(resource, headerCell, Expectation.bothFail(failure), null));
    }

    /**
     * 両方のパーサの戻り値が空（ブロックが無いことを表す戻り値）で一致するブロックを登録する。
     * 空であることが正しいブロックに使う。
     *
     * @param book       ブックの、{@value #DIR} からの相対パス
     * @param resource   リソース名
     * @param headerCell 見出しのセル（「データタイプ[グループ ID]=識別子」）
     * @throws IllegalArgumentException 見出しとして読めない場合、またはリソース名がブックと合わない場合
     * @throws AssertionError データタイプ名で始まるのに、見出しの形で読めない場合
     * @throws IllegalStateException 同じブロックを登録済みの場合
     */
    private static void bothEmpty(String book, String resource, String headerCell) {
        register(book, new RegisteredBlock(resource, headerCell, Expectation.BOTH_EMPTY, null));
    }

    /**
     * 変換ツールが読めないため、変換する前に、ブックの写しから行を消すブロックを登録する。
     * 元のブックを変換ツールで読んでも Excel 用のパーサで読んでも期待する例外になり、変換した結果にはこのブロックが
     * 無いことを期待する。行を消すブロックは、1 つのシートに 1 つまでとする（変換ツールでの確認は、シートを読んだ
     * ときの最初の例外だけを見るため）。
     *
     * @param book       ブックの、{@value #DIR} からの相対パス
     * @param resource   リソース名
     * @param headerCell 見出しのセル（「データタイプ[グループ ID]=識別子」）
     * @param failure    期待する例外（変換ツールで読んでも、本体の Excel 用のパーサで読んでも）
     * @throws IllegalArgumentException 見出しとして読めない場合、またはリソース名がブックと合わない場合
     * @throws AssertionError データタイプ名で始まるのに、見出しの形で読めない場合
     * @throws IllegalStateException 同じブロックを登録済みの場合、または同じシートに行を消すブロックを登録済みの場合
     */
    private static void removedBeforeConversion(String book, String resource, String headerCell, Failure failure) {
        register(book, new RegisteredBlock(resource, headerCell, Expectation.onlyLeftFails(failure), failure));
    }

    /**
     * ブロックの登録を足す。
     *
     * @param book  ブックの、{@value #DIR} からの相対パス
     * @param block 登録
     * @throws IllegalArgumentException リソース名がブックと合わない場合
     * @throws IllegalStateException 同じブロックを登録済みの場合、または同じシートに行を消すブロックを登録済みの場合
     */
    private static void register(String book, RegisteredBlock block) {
        String fileName = book.substring(book.lastIndexOf('/') + 1);
        if (!block.resource.startsWith(fileName.substring(0, fileName.lastIndexOf('.')) + "/")) {
            throw new IllegalArgumentException("リソース名がブックと合わない: " + book + " " + block.resource);
        }
        List<RegisteredBlock> blocks = BLOCKS.computeIfAbsent(book, key -> new ArrayList<>());
        for (RegisteredBlock registered : blocks) {
            if (!registered.resource.equals(block.resource)) {
                continue;
            }
            if (registered.block.equals(block.block)) {
                throw new IllegalStateException(
                        "同じブロックを 2 回登録した: " + book + " " + block.resource + " " + block.block);
            }
            if (registered.removedBeforeConversion() && block.removedBeforeConversion()) {
                throw new IllegalStateException("同じシートに、行を消すブロックを 2 つ登録した: " + book + " "
                        + block.resource);
            }
        }
        blocks.add(block);
    }

    /**
     * ブックの、変換ツールが読めないシートの登録を返す。
     *
     * @param book ブックの、{@value #DIR} からの相対パス
     * @return 登録（無い場合は空）
     */
    static List<UnconvertibleSheet> unconvertibleSheets(String book) {
        return Collections.unmodifiableList(
                UNCONVERTIBLE_SHEETS.getOrDefault(book, Collections.<UnconvertibleSheet>emptyList()));
    }

    /**
     * ブックの、期待を登録したブロックを返す。
     *
     * @param book ブックの、{@value #DIR} からの相対パス
     * @return 登録（無い場合は空）
     */
    static List<RegisteredBlock> blocks(String book) {
        return Collections.unmodifiableList(BLOCKS.getOrDefault(book, Collections.<RegisteredBlock>emptyList()));
    }

    /**
     * 登録のうち、1 つのシートのものを、比べる処理に渡す形にする。
     *
     * @param blocks   ブックの、期待を登録したブロック
     * @param resource リソース名
     * @return ブロック → 期待（無い場合は空）
     */
    static Map<Block, Expectation> ofSheet(List<RegisteredBlock> blocks, String resource) {
        Map<Block, Expectation> sheet = new HashMap<>();
        for (RegisteredBlock block : blocks) {
            if (block.resource.equals(resource)) {
                sheet.put(block.block, block.expectation);
            }
        }
        return sheet;
    }

    /**
     * 登録のあるブックを返す（変換ツールが読めないシートか、期待を登録したブロックのあるブック）。
     *
     * @return ブックの、{@value #DIR} からの相対パス
     */
    static Set<String> registeredBooks() {
        Set<String> books = new TreeSet<>(UNCONVERTIBLE_SHEETS.keySet());
        books.addAll(BLOCKS.keySet());
        return books;
    }

    /**
     * ブックの写しから、変換する前に行を消すものとして登録したブロックの行を消す。
     * 見出しの行から、次の見出しの行の前（無ければシートの終わり）までを消す。
     * 行を消すブロックがあるブックは、POI で書き直したものを変換することになる。
     *
     * @param copy   ブックの写し
     * @param blocks ブックの、期待を登録したブロック
     * @throws IllegalStateException 登録したブロックのシートか見出しが、ブックに無い場合
     * @throws Exception 予期しない例外
     */
    static void removeBlocks(Path copy, List<RegisteredBlock> blocks) throws Exception {
        List<RegisteredBlock> removed = new ArrayList<>();
        for (RegisteredBlock block : blocks) {
            if (block.removedBeforeConversion()) {
                removed.add(block);
            }
        }
        if (removed.isEmpty()) {
            return;
        }
        Workbook workbook;
        try (InputStream in = Files.newInputStream(copy)) {
            workbook = WorkbookFactory.create(in);
        }
        // 見出しは文字列のセルなので、本体の PoiXlsReader と同じ値に読める。
        DataFormatter formatter = new DataFormatter();
        for (RegisteredBlock block : removed) {
            Sheet sheet = workbook.getSheet(block.resource.substring(block.resource.lastIndexOf('/') + 1));
            if (sheet == null) {
                throw new IllegalStateException("行を消すものとして登録したブロックのシートが無い: " + block);
            }
            int start = -1;
            int end = sheet.getLastRowNum() + 1;
            for (int i = 0; i <= sheet.getLastRowNum(); i++) {
                Row row = sheet.getRow(i);
                String cell = row == null || row.getCell(0) == null ? null : formatter.formatCellValue(row.getCell(0));
                if (start < 0 && block.headerCell.equals(cell)) {
                    start = i;
                } else if (start >= 0 && ParserComparison.isHeader(cell, block.resource)) {
                    end = i;
                    break;
                }
            }
            if (start < 0) {
                throw new IllegalStateException("行を消すものとして登録したブロックの見出しが無い: " + block);
            }
            for (int i = start; i < end; i++) {
                Row row = sheet.getRow(i);
                if (row != null) {
                    sheet.removeRow(row);
                }
            }
        }
        try (OutputStream out = Files.newOutputStream(copy)) {
            workbook.write(out);
        }
    }

    /**
     * 本体のテストデータの写しにあるブックを、相対パスの順に返す。
     *
     * @return ブックの、{@value #DIR} からの相対パス
     * @throws IOException 入出力エラー
     */
    static List<String> books() throws IOException {
        Path root = Paths.get(DIR);
        try (Stream<Path> paths = Files.walk(root)) {
            return paths.filter(NtfTestData::isBook)
                    .map(p -> root.relativize(p).toString().replace('\\', '/'))
                    .sorted()
                    .collect(Collectors.toList());
        }
    }

    /**
     * ブックのシート名を、ブックに並んだ順に返す。
     *
     * @param book ブック
     * @return シート名
     * @throws Exception 予期しない例外
     */
    static List<String> sheetNames(Path book) throws Exception {
        try (InputStream in = Files.newInputStream(book)) {
            Workbook workbook = WorkbookFactory.create(in);
            List<String> names = new ArrayList<>();
            for (int i = 0; i < workbook.getNumberOfSheets(); i++) {
                names.add(workbook.getSheetName(i));
            }
            return names;
        }
    }

    /**
     * ブックのあるディレクトリの直下のファイル（{@code ${binaryFile:相対パス}} の参照先を含む）を、別のディレクトリに
     * 写す。
     *
     * <p>
     * 参照先には、Excel のブックもある（例: {@code ${binaryFile:BasicTestDataParserTest.xls}}）ので、ファイルの種類で
     * 絞らずに写す。サブディレクトリのファイルは写さない（本体のテストデータの写しには、サブディレクトリの
     * ファイルを参照するデータが無い）。
     * </p>
     *
     * @param book     ブック
     * @param to       写す先のディレクトリ
     * @param withBook ブック自身も写すなら真。偽なら、ブック自身は写さない（写す先に、別に用意したブックを置く場合）
     * @throws IOException 入出力エラー
     * @throws IllegalStateException ブック自身を写さないのに、拡張子だけが違う同じ名前のブックがある場合（本体は
     *                               {@code .xls} を {@code .xlsx} より先に読むので、写す先に別に用意したブックの
     *                               代わりに、そのブックを読んでしまう）
     */
    static void copyBookDirectory(Path book, Path to, boolean withBook) throws IOException {
        String bookName = baseName(book);
        try (Stream<Path> siblings = Files.list(book.getParent())) {
            for (Path sibling : siblings.filter(Files::isRegularFile).collect(Collectors.toList())) {
                if (!withBook && !sibling.getFileName().equals(book.getFileName()) && isBook(sibling)
                        && baseName(sibling).equals(bookName)) {
                    throw new IllegalStateException("拡張子だけが違う同じ名前のブックがある: " + sibling);
                }
                if (withBook || !sibling.getFileName().equals(book.getFileName())) {
                    Files.copy(sibling, to.resolve(sibling.getFileName()));
                }
            }
        }
    }

    /**
     * ファイル名から拡張子を除いた名前を返す。
     *
     * @param path パス
     * @return 拡張子を除いた名前
     */
    private static String baseName(Path path) {
        String name = path.getFileName().toString();
        int dot = name.lastIndexOf('.');
        return dot < 0 ? name : name.substring(0, dot);
    }

    /**
     * Excel のブックか（拡張子が {@code .xls}・{@code .xlsx}）を判定する。
     *
     * @param path パス
     * @return Excel のブックの場合は {@code true}
     */
    private static boolean isBook(Path path) {
        String name = path.getFileName().toString();
        return name.endsWith(".xls") || name.endsWith(".xlsx");
    }
}
