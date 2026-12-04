package nablarch.test.tool.converter;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.UnsupportedCharsetException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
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

import nablarch.test.core.reader.DataType;
import nablarch.test.tool.converter.ParserComparison.Block;
import nablarch.test.tool.converter.ParserComparison.Expectation;
import nablarch.test.tool.converter.ParserComparison.Failure;

/**
 * NTF 本体（nablarch-testing）のテストデータの写しの場所と一覧、および全件の比較で特別に扱うものの登録。
 *
 * <p>
 * 本体のテストデータの写しを {@value #DIR} に置く（写し元と写し直す手順は、下の「写し」）。
 * 特別に扱うものは次の 3 つで、どれも、ブックの、{@value #DIR} からの相対パスごとに登録する。全件の比較の登録は、
 * ここだけに置く（Excel→YAML の比較と、Excel→YAML→Excel の往復の比較で、別々に持たない）。
 * </p>
 * <ul>
 *   <li>変換ツールが読めないシート（{@link #unconvertibleSheets}）。どちらの比較でも使う。</li>
 *   <li>期待を登録したブロック（{@link #blocks}）。どちらの比較でも使う。変換ツールが読めないブロックは、変換する
 *       前に、比べるために複製したブックから、そのブロックの行を消すものとして登録する。</li>
 *   <li>ブック自身を参照するブロック（{@link #selfReferencingBlocks}）。往復の比較のうち、本体の Excel 用の
 *       パーサで読む比べ方だけで使う。</li>
 * </ul>
 * <p>
 * 登録する理由は、次の 3 つに分かれる。
 * </p>
 * <ul>
 *   <li>本体の異常系のテストのデータで、本体のパーサも例外になるもの: 変換ツールが読めないシートの
 *       {@code test*DuplicateName}、期待を登録したブロックの {@code RM11AC0206}・{@code RM11AC0207}・
 *       {@code RM11AC0297}。{@code RM11AC0206}・{@code RM11AC0207} の本体のテストが確かめるのは応答の本文の異常で、
 *       例外になる要求電文の本文は、それに付いているデータである。</li>
 *   <li>比べる環境の都合: 変換ツールが読めないシートの {@code MessageParserTest} の 2 シート（この比較では、本体の
 *       テスト専用の設定を読み込まない）と、ブック自身を参照するブロック（往復した Excel のディレクトリに、参照先の
 *       元のブックを置けない）。</li>
 *   <li>空であることが正しいブロック: 期待を登録したブロックの、データの行が 0 件の {@code LIST_MAP}（両方の
 *       パーサの戻り値が空で一致する）。</li>
 * </ul>
 * <p>
 * YAML 形式と Excel 形式の書き方の違い（ブロックの並び、行が 0 件のテーブル・{@code LIST_MAP} のカラム名など）は、
 * 登録ではなく、比べ方の中でそろえる（{@link ModelDump}、{@link ParserComparison}）。
 * </p>
 * <p>
 * <b>写し</b>: 本体の {@code src/test} にある Excel と、Excel の {@code ${binaryFile:...}} が参照するファイルを、
 * 相対パスのまま写している。写し元のコミットは、nablarch-testing の {@code 7e601a9} である。本体のテストデータが
 * 変更されたときは、nablarch-testing のリポジトリのルートで次のコマンドを実行して写し直し、ここの写し元の
 * コミットを更新する。{@code CONVERTER} は、このリポジトリのパスに書き換える。コマンドが写し直すのは Excel
 * だけなので、{@code ${binaryFile:...}} の参照先のファイルが変わった場合は、手で写し直す。
 * </p>
 * <pre>{@code
 * CONVERTER=/path/to/nablarch-testing-converter
 * DEST="$CONVERTER/src/test/resources/nablarch/test/tool/converter/ntf-testdata"
 * find "$DEST" \( -name '*.xls' -o -name '*.xlsx' \) -delete
 * git -c core.quotePath=false ls-files -- 'src/test/*.xls' 'src/test/*.xlsx' | while IFS= read -r f; do
 *   mkdir -p "$DEST/$(dirname "${f#src/test/}")" && cp "$f" "$DEST/${f#src/test/}"
 * done
 * }</pre>
 * <p>
 * 写し直したときなど、次の場合は、{@code NtfTestDataExcelToYamlTest}・{@code NtfTestDataExcelRoundTripTest}・
 * {@code NtfTestDataRegistrationTest} のどれかが失敗する。その場合は、このクラスの登録や写しを見直す。
 * </p>
 * <ul>
 *   <li>Excel の {@code ${binaryFile:...}} の参照先が写しに無い。参照先のファイルも、本体の {@code src/test} からの
 *       相対パスのまま写す。登録の見直しではない。</li>
 *   <li>変換ツールが読めないシートとして登録したシートが、変換ツールで読めるようになった、または別の例外になった。
 *       あるいは、そのシートを本体の Excel 用のパーサで読んだとき、登録した例外になるブロックが無くなった。</li>
 *   <li>期待を登録したブロックが、期待どおりにならなくなった。たとえば、例外にならなくなった場合、根本の原因の型や
 *       メッセージが変わった場合、行を消すものとして登録したブロックが変換ツールで元のブックから読めるようになった
 *       場合である。</li>
 *   <li>ブック自身を参照するとして登録したブロックが、往復した Excel の側で登録した例外にならなくなった。</li>
 *   <li>新しく写したブックに、ブック自身を {@code ${binaryFile:...}} で参照するシートがある（登録の無いブロックが、
 *       往復した Excel の側だけで例外になる）。そのシートのブロックを {@link #selfReferencingBlocks} の登録に足す。
 *       往復した Excel の側で期待する例外（{@code SELF_REFERENCE_FAILURE}）は、今は
 *       {@code BasicTestDataParserTest.xls} のブック名で決め打ちしているので、ブックごとに持つ形に変える。</li>
 *   <li>登録したブック・シート・ブロックが、写しから無くなった。</li>
 *   <li>登録の無いブロックで、比べる 2 つの読み方の戻り値が、どちらも空になった（Excel→YAML の比較では Excel 用と
 *       YAML 用のパーサ、往復の比較では元の Excel と往復した Excel を読んだ結果）。空であることが正しい場合は、
 *       空で一致するものとして登録する。</li>
 *   <li>写しの同じディレクトリに、名前が同じで拡張子だけが違うブックがある（{@code NtfTestDataRegistrationTest} が
 *       失敗する）。
 *       本体は {@code .xls} を先に読むので、比べるほうを決め、もう片方を写しから除く。登録の見直しではない。</li>
 * </ul>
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

    /**
     * ブック自身を参照するブロックの、往復した Excel の側で期待する例外。メッセージはブック名で決め打ちしている
     * （今の登録は {@code BasicTestDataParserTest.xls} だけ。ほかのブックを登録するときは、ブックごとに持つ形にする）。
     */
    private static final Failure SELF_REFERENCE_FAILURE =
            new Failure(FileNotFoundException.class, "BasicTestDataParserTest.xls");

    /**
     * ブック自身を {@code ${binaryFile:相対パス}} で参照するブロック（ブックの、{@value #DIR} からの相対パス →
     * リソース名 → ブロック）。
     *
     * <p>
     * 往復の比較のうち、本体の Excel 用のパーサで読む比べ方では、これらのブロックは、往復した Excel の側で例外になる。
     * 本体は、参照先を読み込み元のディレクトリを起点に探す。また、テストデータのブックを読むとき、同じディレクトリに
     * 同じ名前の {@code .xls} と {@code .xlsx} があれば {@code .xls} を読む。そのため、往復した Excel
     * （{@code .xlsx}）のディレクトリには、参照先の元のブック（{@code .xls}）を置けない。本体のパーサは、ブロックを
     * 探す前に、シートのすべての行の記法を解釈するので、参照するセルが 1 つでもあるシートでは、すべてのブロックが
     * 例外になる。そのため、参照するセルのあるシートの、すべてのブロックを登録する。
     * </p>
     */
    private static final Map<String, Map<String, List<Block>>> SELF_REFERENCING_BLOCKS = new HashMap<>();

    static {
        Map<String, List<Block>> basic = new LinkedHashMap<>();
        basic.put("BasicTestDataParserTest/withoutGroupId", Collections.unmodifiableList(Arrays.asList(
                new Block(DataType.SETUP_TABLE_DATA, "", ""),
                new Block(DataType.EXPECTED_TABLE_DATA, "", ""))));
        basic.put("BasicTestDataParserTest/withGroupId", Collections.unmodifiableList(Arrays.asList(
                new Block(DataType.SETUP_TABLE_DATA, "case01", ""),
                new Block(DataType.SETUP_TABLE_DATA, "case02", ""),
                new Block(DataType.EXPECTED_TABLE_DATA, "case01", ""),
                new Block(DataType.EXPECTED_TABLE_DATA, "case02", ""))));
        basic.put("BasicTestDataParserTest/convertedValues", Collections.singletonList(
                new Block(DataType.LIST_MAP, "", "expectedUgroup")));
        SELF_REFERENCING_BLOCKS.put("java/nablarch/test/core/reader/BasicTestDataParserTest.xls", basic);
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
     * ブックの、ブック自身を参照するブロックの登録を返す（{@link #SELF_REFERENCING_BLOCKS}）。
     *
     * @param book ブックの、{@value #DIR} からの相対パス
     * @return リソース名 → ブロック（無い場合は空）
     */
    static Map<String, List<Block>> selfReferencingBlocks(String book) {
        return Collections.unmodifiableMap(
                SELF_REFERENCING_BLOCKS.getOrDefault(book, Collections.<String, List<Block>>emptyMap()));
    }

    /**
     * ブック自身を参照するブロックの期待を返す。往復した Excel の側だけが、参照先の無い例外になる。
     *
     * @return 期待（元の Excel の側を左、往復した Excel の側を右に置いて比べる）
     */
    static Expectation selfReferenceExpectation() {
        return Expectation.onlyRightFails(SELF_REFERENCE_FAILURE);
    }

    /**
     * 登録のあるブックを返す（変換ツールが読めないシート、期待を登録したブロック、ブック自身を参照するブロックの
     * どれかがあるブック）。
     *
     * @return ブックの、{@value #DIR} からの相対パス
     */
    static Set<String> registeredBooks() {
        Set<String> books = new TreeSet<>(UNCONVERTIBLE_SHEETS.keySet());
        books.addAll(BLOCKS.keySet());
        books.addAll(SELF_REFERENCING_BLOCKS.keySet());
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
