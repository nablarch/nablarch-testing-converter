package nablarch.test.tool.converter;

import java.io.IOException;
import java.io.InputStream;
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

import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;

import nablarch.test.core.reader.DataType;
import nablarch.test.tool.converter.ParserComparison.Block;
import nablarch.test.tool.converter.ParserComparison.Failure;

/**
 * NTF 本体（nablarch-testing）のテストデータの写しの場所と一覧、および全件の比較で特別に扱うものの登録。
 *
 * <p>
 * 本体のテストデータの写しを {@value #DIR} に置く（写し元と写し直す手順は README の「NTF 本体のテストデータの写し」）。
 * 特別に扱うものは、変換ツールが読めないシートと、両方のパーサが例外になるブロックである。どちらも、ブックの、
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
     *   <li>{@code RM11AC0297/message}: 文字コードに存在しない名前（{@code hoge}）を書いている。本体も例外にする異常系のテストデータである。</li>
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
        unconvertible("java/nablarch/test/core/messaging/data/RM11AC0297.xls", "message",
                new Failure(UnsupportedCharsetException.class, "hoge"));
        unconvertible("java/nablarch/test/core/messaging/MessageParserTest.xls", "testParse",
                new Failure(IllegalArgumentException.class, "can't convert value [X]."));
        unconvertible("java/nablarch/test/core/messaging/MessageParserTest.xls", "testParseAddFields",
                new Failure(IllegalArgumentException.class, "can't convert value [moge]."));
    }

    /**
     * 両方のパーサが例外になる、異常系のテストデータのブロック（ブックの、{@value #DIR} からの相対パス → 登録）。
     *
     * <ul>
     *   <li>{@code RM11AC0206/message}・{@code RM11AC0207/message} の要求電文の本文: フィールドの長さに数値でない値
     *       （{@code -}）を書き、長さを求めるためのデータ行が無い。応答の本文をフォーマット定義で変換できない場合の、本体のテスト
     *       （{@code MockMessagingClientTest#testInvalidFormatWith404}・{@code testInvalidFormat}）のテストデータである。</li>
     * </ul>
     */
    private static final Map<String, List<ExceptionBlock>> EXCEPTION_BLOCKS = new HashMap<>();

    static {
        Failure lengthNotNumber = new Failure(NumberFormatException.class, "For input string: \"-\"");
        for (String id : new String[] {"RM11AC0206", "RM11AC0207"}) {
            exceptionBlock("java/nablarch/test/core/messaging/data/" + id + ".xls", id + "/message",
                    new Block(DataType.EXPECTED_REQUEST_BODY_MESSAGES, "", id), lengthNotNumber);
        }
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
     * 両方のパーサが例外になるブロックの登録。
     */
    static final class ExceptionBlock {

        /** リソース名 */
        final String resource;

        /** ブロック */
        final Block block;

        /** 期待する例外 */
        final Failure failure;

        /**
         * コンストラクタ。
         *
         * @param resource リソース名
         * @param block    ブロック
         * @param failure  期待する例外
         */
        ExceptionBlock(String resource, Block block, Failure failure) {
            this.resource = resource;
            this.block = block;
            this.failure = failure;
        }

        @Override
        public String toString() {
            return resource + " " + block + "（" + failure + "）";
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
     * @param book     ブックの、{@value #DIR} からの相対パス
     * @param resource リソース名
     * @param block    ブロック
     * @param failure  期待する例外
     * @throws IllegalStateException 同じブロックを登録済みの場合
     */
    private static void exceptionBlock(String book, String resource, Block block, Failure failure) {
        List<ExceptionBlock> blocks = EXCEPTION_BLOCKS.computeIfAbsent(book, key -> new ArrayList<>());
        for (ExceptionBlock registered : blocks) {
            if (registered.resource.equals(resource) && registered.block.equals(block)) {
                throw new IllegalStateException("同じブロックを 2 回登録した: " + book + " " + resource + " " + block);
            }
        }
        blocks.add(new ExceptionBlock(resource, block, failure));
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
     * ブックの、両方のパーサが例外になるブロックの登録を返す。
     *
     * @param book ブックの、{@value #DIR} からの相対パス
     * @return 登録（無い場合は空）
     */
    static List<ExceptionBlock> exceptionBlocks(String book) {
        return Collections.unmodifiableList(
                EXCEPTION_BLOCKS.getOrDefault(book, Collections.<ExceptionBlock>emptyList()));
    }

    /**
     * 登録のうち、1 つのシートのものを、比べる処理に渡す形にする。
     *
     * @param blocks   ブックの、両方のパーサが例外になるブロックの登録
     * @param resource リソース名
     * @return ブロック → 期待する例外（無い場合は空）
     */
    static Map<Block, Failure> ofSheet(List<ExceptionBlock> blocks, String resource) {
        Map<Block, Failure> sheet = new HashMap<>();
        for (ExceptionBlock block : blocks) {
            if (block.resource.equals(resource)) {
                sheet.put(block.block, block.failure);
            }
        }
        return sheet;
    }

    /**
     * 登録のあるブックを返す（変換ツールが読めないシートか、両方のパーサが例外になるブロックを登録したブック）。
     *
     * @return ブックの、{@value #DIR} からの相対パス
     */
    static Set<String> registeredBooks() {
        Set<String> books = new TreeSet<>(UNCONVERTIBLE_SHEETS.keySet());
        books.addAll(EXCEPTION_BLOCKS.keySet());
        return books;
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
