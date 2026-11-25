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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;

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
     * 変換ツールが読めないシート（ブックの、{@value #DIR} からの相対パス → シート名 → 読めない原因の例外の型）。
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
    private static final Map<String, Map<String, Class<? extends Throwable>>> UNCONVERTIBLE_SHEETS = new HashMap<>();

    static {
        unconvertible("java/nablarch/test/core/file/FileSupportTest.xls", IllegalArgumentException.class,
                "testFixedDuplicateName", "testVariableDuplicateName");
        unconvertible("java/nablarch/test/core/file/FileSupportWithDbLessTestDataParserTest.xls",
                IllegalArgumentException.class, "testFixedDuplicateName", "testVariableDuplicateName");
        unconvertible("java/nablarch/test/core/messaging/data/RM11AC0297.xls",
                UnsupportedCharsetException.class, "message");
        unconvertible("java/nablarch/test/core/messaging/MessageParserTest.xls", IllegalArgumentException.class,
                "testParse", "testParseAddFields");
    }

    /**
     * 両方のパーサが例外になる、異常系のテストデータのブロック
     * （ブックの、{@value #DIR} からの相対パス・リソース名・問い合わせ → 原因の例外の型）。
     *
     * <ul>
     *   <li>{@code RM11AC0206/message}・{@code RM11AC0207/message} の要求電文の本文: フィールドの長さに数値でない値
     *       （{@code -}）を書き、長さを求めるためのデータ行が無い。応答の本文をフォーマット定義で変換できない場合の、本体のテスト
     *       （{@code MockMessagingClientTest#testInvalidFormatWith404}・{@code testInvalidFormat}）のテストデータである。</li>
     * </ul>
     */
    private static final Map<String, Class<? extends Throwable>> EXCEPTION_BLOCKS = new HashMap<>();

    static {
        EXCEPTION_BLOCKS.put("java/nablarch/test/core/messaging/data/RM11AC0206.xls RM11AC0206/message "
                + "EXPECTED_REQUEST_BODY_MESSAGES groupId=[] id=[RM11AC0206]", NumberFormatException.class);
        EXCEPTION_BLOCKS.put("java/nablarch/test/core/messaging/data/RM11AC0207.xls RM11AC0207/message "
                + "EXPECTED_REQUEST_BODY_MESSAGES groupId=[] id=[RM11AC0207]", NumberFormatException.class);
    }

    /** インスタンス化させない。 */
    private NtfTestData() {
    }

    /**
     * 変換ツールが読めないシートを登録する。
     *
     * @param book   ブックの、{@value #DIR} からの相対パス
     * @param cause  読めない原因の例外の型
     * @param sheets シート名
     */
    private static void unconvertible(String book, Class<? extends Throwable> cause, String... sheets) {
        Map<String, Class<? extends Throwable>> map =
                UNCONVERTIBLE_SHEETS.computeIfAbsent(book, key -> new LinkedHashMap<>());
        for (String sheet : sheets) {
            map.put(sheet, cause);
        }
    }

    /**
     * ブックの、変換ツールが読めないシートを返す。
     *
     * @param book ブックの、{@value #DIR} からの相対パス
     * @return シート名 → 読めない原因の例外の型（無い場合は空）
     */
    static Map<String, Class<? extends Throwable>> unconvertibleSheets(String book) {
        return UNCONVERTIBLE_SHEETS.getOrDefault(book, Collections.<String, Class<? extends Throwable>>emptyMap());
    }

    /**
     * シートの、両方のパーサが例外になるブロックの登録を返す。
     *
     * @param book     ブックの、{@value #DIR} からの相対パス
     * @param resource リソース名
     * @return 問い合わせ（例: {@code EXPECTED_REQUEST_BODY_MESSAGES groupId=[] id=[RM11AC0206]}）→ 原因の例外の型
     *         （無い場合は空）
     */
    static Map<String, Class<? extends Throwable>> exceptionBlocks(String book, String resource) {
        String prefix = book + " " + resource + " ";
        Map<String, Class<? extends Throwable>> blocks = new HashMap<>();
        for (Map.Entry<String, Class<? extends Throwable>> entry : EXCEPTION_BLOCKS.entrySet()) {
            if (entry.getKey().startsWith(prefix)) {
                blocks.put(entry.getKey().substring(prefix.length()), entry.getValue());
            }
        }
        return blocks;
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
