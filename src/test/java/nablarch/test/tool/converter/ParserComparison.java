package nablarch.test.tool.converter;

import static org.junit.Assert.fail;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import nablarch.core.repository.SystemRepository;
import nablarch.test.FixedSystemTimeProvider;
import nablarch.test.core.db.BasicDefaultValues;
import nablarch.test.core.db.DbInfo;
import nablarch.test.core.db.TableData;
import nablarch.test.core.file.DataFile;
import nablarch.test.core.file.FixedLengthFile;
import nablarch.test.core.messaging.MessagePool;
import nablarch.test.core.messaging.MessagePoolInspector;
import nablarch.test.core.messaging.RequestTestingMessagePool;
import nablarch.test.core.reader.BasicTestDataParser;
import nablarch.test.core.reader.DataType;
import nablarch.test.core.reader.FrameworkOracle;
import nablarch.test.core.reader.PoiXlsReader;
import nablarch.test.core.reader.YamlTestDataParser;
import nablarch.test.core.reader.yaml.YamlLoader;
import nablarch.test.core.reader.yaml.YamlSection;
import nablarch.test.core.util.generator.BasicJapaneseCharacterGenerator;
import nablarch.test.core.util.generator.CharacterGenerator;
import nablarch.test.core.util.interpreter.BasicJapaneseCharacterInterpreter;
import nablarch.test.core.util.interpreter.CompositeInterpreter;
import nablarch.test.core.util.interpreter.DateTimeInterpreter;
import nablarch.test.core.util.interpreter.LineSeparatorInterpreter;
import nablarch.test.core.util.interpreter.NullInterpreter;
import nablarch.test.core.util.interpreter.QuotationTrimmer;
import nablarch.test.core.util.interpreter.TestDataInterpreter;
import nablarch.test.tool.converter.reader.GroupIdNotation;

/**
 * テストデータの 1 シートを 2 つのパーサで読み、ブロックごとに公開 API の戻り値を比べる。
 *
 * <p>
 * 比べるのは、シートのすべてのブロックである。
 * 電文は、本文に加えて、{@code MESSAGE} の FW 制御ヘッダと、同期応答メッセージ送信の電文のリクエスト ID も比べる。
 * グループ ID のある同期応答メッセージ送信の電文は、グループで読んだ結果に加えて、識別子で読んだ結果も比べる
 * （{@link Query}）。
 * どのパーサ（Excel 用か YAML 用か）で、どこから読むかは、比べる側（{@link Side}）で決める。
 * 2 つの側の取得元パスが同じだと、両方の側が同じ形式のパーサの場合は、同じファイルを読んで必ず一致してしまう。
 * そのため、取得元パスが同じ場合は例外にする。
 * </p>
 *
 * <p>
 * あわせて、存在の判定（{@code isResourceExisting}・{@code isDataSectionExisting}）を、両方のパーサで確かめる。
 * 2 つのパーサを互いに比べるのではなく、それぞれを期待する値と比べる。比べるシート（後で述べる「見出しを読む
 * Excel」のブックにあるシート）では、2 つの判定がどちらも {@code true} になることを確かめる。ブックに無いシート名
 * （{@value #MISSING_SHEET}）では、{@code isDataSectionExisting} だけが {@code false} になることを確かめる。
 * </p>
 *
 * <p>
 * 1 シートの戻り値を比べるとき（{@link #compareSheet}）、比べるブロックの一覧は、変換ツールを通さずに、Excel の
 * 見出しから作る。この Excel を、以下「見出しを読む Excel」と呼ぶ。Excel から始める変換では元の Excel、YAML から
 * 始める変換では、YAML→Excel の変換で作った途中の Excel である。途中の Excel から作る場合は、変換ツールが Excel に
 * 書き落としたブロックが一覧から落ちるので、呼ぶ側が、元の YAML のブロックの一覧と途中の Excel のブロックの一覧を
 * 比べる（{@link #compareBlockLists}）。
 * シートの各行の先頭のセルを、本体と同じく
 * 「データタイプ[グループ ID]=識別子」の形で読む（{@link Header}）。変換ツールがブロックを読み落としても、
 * 比べるブロックからは落ちないようにするためである。
 * </p>
 *
 * <p>
 * あわせて、変換する前と変換した結果のブロックの一覧を、どちらも変換ツールを通さずに作って比べる処理を持つ
 * （{@link #excelBlocks}・{@link #yamlBlocks}・{@link #compareBlockLists}）。変換ツールが落としたブロックと足した
 * ブロックを見つけるためで、YAML から Excel へ戻す変換や、YAML から始める変換の比較でも使う。
 * </p>
 *
 * <p>
 * パーサの設定は、利用者が使う設定（nablarch-testing-default-configuration の {@code test-data-interpreter.xml} と、
 * 解説書の YAML 形式の設定）に合わせる。
 * Excel 用のパーサには {@code null} 記法・引用符記法・日時の記法・改行記法・文字列を作る記法を解釈する
 * インタープリタを、YAML 用のパーサには日時の記法・文字列を作る記法を解釈するインタープリタを渡す。日時の記法は、
 * システム日時を固定して解釈する。文字列を作る記法（{@code ${半角数字,5}} など）は、本体では乱数で文字を選び、
 * 値が毎回変わる。そこで、文字種ごとに決まった 1 文字を繰り返すテスト用の生成器（{@link FixedCharacterGenerator}）で
 * 解釈する。ただし、両方の側が同じ決まった値に解釈するので、変換ツールが記法を実際の値（{@code 00000} など）に
 * 変えて書いても、一致してしまう。そうした変換を見つけるため、文字列を作る記法を解釈しないパーサ
 * （{@link #excelParserKeepingCharacterNotation}・{@link #yamlParserKeepingCharacterNotation}）も用意する。
 * 呼ぶ側は、文字列を作る記法を解釈する組（{@link #excelParser(DbInfo)}・{@link #yamlParser(DbInfo)}）と、解釈しない
 * 組の両方で比べる。
 * {@code ${binaryFile:相対パス}} を解決するインタープリタは、どのパーサも自分で先頭に追加する。
 * </p>
 *
 * <p>
 * 日時の記法（{@code ${systemTime}} など）は、本体のテストデータの写しには書かれていないので、全件比較では
 * 確かめられない。日時の記法の変換は、ほかのテスト（{@code SpecialNotationRoundTripTest} など）で確かめる。
 * </p>
 *
 * <p>
 * 比べる前に、呼ぶ側が {@link #loadDefaultDirectives} で、本体のテストと同じ既定のディレクティブをシステムリポジトリに
 * 置く。期待値のテーブルのうち、データベースのカラムで補完するもの（{@code EXPECTED_COMPLETE_TABLE}）は、両方の
 * パーサに同じ {@link DbInfo}（{@link SheetDbInfo}）を渡して、補完した結果まで比べる。
 * </p>
 *
 * <p>
 * 行が 0 件のテーブルのカラム名は比べない（{@link #tables(List)}）。YAML 形式は行のキーでカラム名を決めるため、
 * 行が 0 件のテーブルはカラム名を持たない。
 * </p>
 *
 * <p>
 * 両方のパーサが例外になったブロックと、両方のパーサの戻り値がどちらも空（ブロックが無いことを表す戻り値）の
 * ブロックは、結果が同じでも一致とはみなさず、違いとして足す。中身を比べられていないためである。例えば、問い合わせが
 * ブロックを外すと、両方の戻り値が空になる。
 * 本体も例外にする異常系のテストデータのブロック、空であることが正しいブロック、比べる環境の都合で一方の側だけが
 * 例外になるブロックだけは、呼ぶ側が期待（{@link Expectation}）を登録して渡し（{@link NtfTestData#ofSheet} など）、
 * その期待どおりかを確かめる。期待は次の 4 つである。
 * </p>
 * <ul>
 *   <li>両方の側が同じ型の例外になり、どちらの例外も登録した例外（{@link Failure}）に当たる。</li>
 *   <li>一方の側だけが、登録した例外に当たる例外になり、もう一方の側にはブロックが無い。</li>
 *   <li>一方の側は例外にならず、空でもなく、もう一方の側だけが、登録した例外に当たる例外になる。</li>
 *   <li>両方の側の戻り値が空で一致する。</li>
 * </ul>
 * <p>
 * 比べたブロックを返すので、呼ぶ側は、比べなかったブロックの登録を見つけられる。
 * </p>
 */
final class ParserComparison {

    /** 存在の判定を比べるときに使う、ブックに無いシート名。 */
    static final String MISSING_SHEET = "存在しないシート";

    /**
     * YAML のセクションのキー → そのセクションの項目を Excel の見出しで書いたときのデータタイプ、の対応表。
     * ファイルの項目は、固定長と可変長のどちらで書いても、{@link Query} で固定長のデータタイプのブロックになるので、
     * 固定長で表す。
     */
    private static final Map<String, DataType> SECTIONS;

    static {
        Map<String, DataType> sections = new HashMap<>();
        sections.put(YamlSection.KEY_SETUP_TABLES, DataType.SETUP_TABLE_DATA);
        sections.put(YamlSection.KEY_EXPECTED_TABLES, DataType.EXPECTED_TABLE_DATA);
        sections.put(YamlSection.KEY_EXPECTED_COMPLETE_TABLES, DataType.EXPECTED_COMPLETED);
        sections.put(YamlSection.KEY_LIST_MAPS, DataType.LIST_MAP);
        sections.put(YamlSection.KEY_SETUP_FILES, DataType.SETUP_FIXED);
        sections.put(YamlSection.KEY_EXPECTED_FILES, DataType.EXPECTED_FIXED);
        sections.put(YamlSection.KEY_MESSAGES, DataType.MESSAGE);
        sections.put(YamlSection.KEY_EXPECTED_REQUEST_HEADER_MESSAGES, DataType.EXPECTED_REQUEST_HEADER_MESSAGES);
        sections.put(YamlSection.KEY_EXPECTED_REQUEST_BODY_MESSAGES, DataType.EXPECTED_REQUEST_BODY_MESSAGES);
        sections.put(YamlSection.KEY_RESPONSE_HEADER_MESSAGES, DataType.RESPONSE_HEADER_MESSAGES);
        sections.put(YamlSection.KEY_RESPONSE_BODY_MESSAGES, DataType.RESPONSE_BODY_MESSAGES);
        SECTIONS = Collections.unmodifiableMap(sections);
    }

    /** インスタンス化させない。 */
    private ParserComparison() {
    }

    /**
     * 比べる側。どのパーサで、どこから読むか。
     *
     * <p>
     * Excel 用のパーサは、同じブックの同じブロックを 2 回読むと、データベースのカラムで補完したテーブルが重複して
     * 返ることがある（取得元パスとリソース名をキーに溜めた読み込み結果に、補完した結果が残るため）。
     * 比べる処理は、1 つの側で 1 つのブロックを 1 回だけ読む。
     * </p>
     */
    static final class Side {

        /** 違いを示すときの名前 */
        private final String label;

        /** {@link DbInfo} からパーサを組み立てる関数 */
        private final Function<DbInfo, BasicTestDataParser> parser;

        /** 取得元パス */
        private final String dir;

        /**
         * コンストラクタ。
         *
         * @param label  違いを示すときの名前
         * @param parser {@link DbInfo} からパーサを組み立てる関数
         * @param dir    取得元パス
         */
        Side(String label, Function<DbInfo, BasicTestDataParser> parser, String dir) {
            this.label = Objects.requireNonNull(label, "label");
            this.parser = Objects.requireNonNull(parser, "parser");
            this.dir = Objects.requireNonNull(dir, "dir");
        }
    }

    /**
     * 比べる 1 つのブロック（パーサへの問い合わせの単位）。データタイプ・グループ ID・識別子で決まる。
     *
     * <p>
     * パーサの API は、ブロックのデータタイプと 1 対 1 に対応しない。そのため、このクラスのデータタイプは、見出しに
     * 書いたものではなく、問い合わせに使うデータタイプ（{@link Query}）である。例えば見出しの
     * {@code EXPECTED_COMPLETE_TABLE}（{@code DataType.EXPECTED_COMPLETED}）は {@code EXPECTED_TABLE_DATA} に、
     * 可変長のファイルは固定長のファイルのデータタイプになる。
     * </p>
     */
    static final class Block {

        /** 問い合わせに使うデータタイプ */
        private final DataType type;

        /** グループ ID（括弧を付けない値。指定なしは空文字） */
        private final String groupId;

        /**
         * 識別子（{@code LIST_MAP}・{@code MESSAGE}・グループ ID の無い同期応答メッセージ送信の電文だけが使う。
         * ほかは空文字）
         */
        private final String id;

        /**
         * コンストラクタ。
         *
         * @param type    問い合わせに使うデータタイプ
         * @param groupId グループ ID（括弧を付けない値。指定なしは空文字）
         * @param id      識別子（使わないデータタイプでは空文字）
         */
        Block(DataType type, String groupId, String id) {
            this.type = Objects.requireNonNull(type, "type");
            this.groupId = Objects.requireNonNull(groupId, "groupId");
            this.id = Objects.requireNonNull(id, "id");
        }

        @Override
        public boolean equals(Object o) {
            if (!(o instanceof Block)) {
                return false;
            }
            Block other = (Block) o;
            return type == other.type && groupId.equals(other.groupId) && id.equals(other.id);
        }

        @Override
        public int hashCode() {
            return Objects.hash(type, groupId, id);
        }

        @Override
        public String toString() {
            return type + " groupId=[" + groupId + "] id=[" + id + "]";
        }
    }

    /**
     * 期待する例外。根本の原因の型と、メッセージに含む文字列で決まる。
     */
    static final class Failure {

        /** 根本の原因の型 */
        private final Class<? extends Throwable> cause;

        /** メッセージに含む文字列 */
        private final String message;

        /**
         * コンストラクタ。
         *
         * @param cause   根本の原因の型
         * @param message メッセージに含む文字列
         */
        Failure(Class<? extends Throwable> cause, String message) {
            this.cause = Objects.requireNonNull(cause, "cause");
            this.message = Objects.requireNonNull(message, "message");
        }

        /**
         * 根本の原因が、期待する例外に当たるかを判定する。型は、サブクラスではなく同じ型であることを求める。
         *
         * @param rootCause 根本の原因（例外にならなかった場合は {@code null}）
         * @return 当たる場合は {@code true}
         */
        boolean matches(Throwable rootCause) {
            return rootCause != null && rootCause.getClass() == cause
                    && rootCause.getMessage() != null && rootCause.getMessage().contains(message);
        }

        @Override
        public String toString() {
            return cause.getName() + "、メッセージに [" + message + "] を含む";
        }
    }

    /**
     * パーサに問い合わせた結果。戻り値を比べるための文字列と、例外になった場合はその根本の原因を持つ。
     */
    static final class Outcome {

        /** 戻り値を比べるための文字列（例外になった場合は、例外の型と根本の原因の型） */
        private final String text;

        /** 根本の原因（例外にならなかった場合は {@code null}） */
        private final Throwable failure;

        /**
         * ブロックが無いことを表す結果か。例外にならず、戻り値が {@code null}、空のリスト、{@code null} だけのリストの
         * いずれかの場合に {@code true}。行が 0 件の {@code LIST_MAP} も空のリストになるため、ブロックが無い場合と
         * 区別できない。
         */
        private final boolean absent;

        /**
         * コンストラクタ。
         *
         * @param text    戻り値を比べるための文字列
         * @param failure 根本の原因（例外にならなかった場合は {@code null}）
         * @param absent  ブロックが無いことを表す結果か
         */
        Outcome(String text, Throwable failure, boolean absent) {
            this.text = text;
            this.failure = failure;
            this.absent = absent;
        }
    }

    /**
     * 1 つのブロックについて、2 つの側の結果に期待すること。
     */
    abstract static class Expectation {

        /** 作り方を、このクラスの定数とファクトリに限る。 */
        private Expectation() {
        }

        /**
         * 両方の側の結果が同じで、例外にならず、空（ブロックが無いことを表す戻り値）でもないこと
         * （登録の無いブロックに期待すること）。
         */
        static final Expectation SAME = new Expectation() {
            @Override
            boolean holds(Outcome left, Outcome right) {
                // 2 つ目の側の例外は、文字列の一致で除く（例外の文字列は "exception " で始まり、戻り値と一致しない）。
                return left.failure == null && !left.absent && !right.absent && left.text.equals(right.text);
            }

            @Override
            public String toString() {
                return "両方の側の結果が同じで、例外にならず、空でもない";
            }
        };

        /** 両方の側の戻り値が空（ブロックが無いことを表す戻り値）で一致すること。 */
        static final Expectation BOTH_EMPTY = new Expectation() {
            @Override
            boolean holds(Outcome left, Outcome right) {
                return left.absent && right.absent && left.text.equals(right.text);
            }

            @Override
            public String toString() {
                return "両方の側の戻り値が空で一致する";
            }
        };

        /**
         * 両方の側が同じ型の例外（外側の例外と根本の原因の型が同じ）になり、どちらの例外も {@code failure} に
         * 当たること。
         *
         * @param failure 期待する例外
         * @return 期待
         */
        static Expectation bothFail(Failure failure) {
            return new Expectation() {
                @Override
                boolean holds(Outcome left, Outcome right) {
                    return left.text.equals(right.text) && failure.matches(left.failure)
                            && failure.matches(right.failure);
                }

                @Override
                public String toString() {
                    return "両方の側が例外になり、どちらも登録した例外（" + failure + "）に当たる";
                }
            };
        }

        /**
         * 一方の側（left。1 つ目の側）だけが、{@code failure} に当たる例外になり、もう一方の側（right。2 つ目の側）
         * にはブロックが無いこと。
         *
         * @param failure 一方の側に期待する例外
         * @return 期待
         */
        static Expectation onlyLeftFails(Failure failure) {
            return new Expectation() {
                @Override
                boolean holds(Outcome left, Outcome right) {
                    return failure.matches(left.failure) && right.absent;
                }

                @Override
                public String toString() {
                    return "一方の側（1 つ目の側）だけが、登録した例外（" + failure + "）に当たる例外になり、"
                            + "もう一方の側（2 つ目の側）にはブロックが無い";
                }
            };
        }

        /**
         * 一方の側（left。1 つ目の側）は、例外にならず、空でもなく、もう一方の側（right。2 つ目の側）だけが、
         * {@code failure} に当たる例外になること。
         *
         * @param failure もう一方の側に期待する例外
         * @return 期待
         */
        static Expectation onlyRightFails(Failure failure) {
            return new Expectation() {
                @Override
                boolean holds(Outcome left, Outcome right) {
                    return left.failure == null && !left.absent && failure.matches(right.failure);
                }

                @Override
                public String toString() {
                    return "一方の側（1 つ目の側）は例外にならず、空でもなく、もう一方の側（2 つ目の側）だけが、"
                            + "登録した例外（" + failure + "）に当たる例外になる";
                }
            };
        }

        /**
         * 2 つの側の結果が、期待どおりかを判定する。
         *
         * @param left  一方の側の結果
         * @param right もう一方の側の結果
         * @return 期待どおりの場合は {@code true}
         */
        abstract boolean holds(Outcome left, Outcome right);
    }

    /**
     * セルが、ブロックの見出し（「データタイプ[グループ ID]=識別子」）かを判定する。本体のパーサと同じ規則で読む。
     *
     * @param cell     行の先頭のセル（{@code null} 可）
     * @param resource リソース名（データタイプ名で始まるのに見出しの形で読めない場合の、失敗のメッセージに使う）
     * @return 見出しの場合は {@code true}
     */
    static boolean isHeader(String cell, String resource) {
        return Header.parse(cell, resource) != null;
    }

    /**
     * ブロックの見出し（「データタイプ[グループ ID]=識別子」）から、比べるブロックを作る。
     *
     * @param headerCell 見出しのセル
     * @return ブロック
     * @throws IllegalArgumentException 見出しとして読めない場合
     * @throws AssertionError データタイプ名で始まるのに、見出しの形で読めない場合
     */
    static Block blockOf(String headerCell) {
        Header header = Header.parse(headerCell, "(登録)");
        if (header == null) {
            throw new IllegalArgumentException("見出しとして読めない: " + headerCell);
        }
        return new Query(header).block;
    }

    /**
     * 見出しを読む Excel のブックにある 1 シートを 2 つのパーサで読み、ブロックごとの戻り値と存在の判定を比べる。
     * 呼ぶ前に、{@link #loadDefaultDirectives} で既定のディレクティブを置いておく。
     *
     * @param excelDir        見出しを読む Excel のブックのディレクトリ（比べるブロックの一覧と {@link DbInfo} を
     *                        作るのに使う）
     * @param resource        リソース名
     * @param left            比べる側の一方
     * @param right           比べる側のもう一方
     * @param registered      このシートの、ブロックの登録（ブロック → 期待）。登録の無いブロックは、両方の側の結果が
     *                        同じで、例外にならず、空でもないことを期待する。識別子で問い合わせるブロックの期待は、
     *                        グループ ID の無い見出しで登録する
     * @param differences     違いを足す一覧
     * @return 比べたブロック。グループ ID のある同期応答メッセージ送信の電文は、識別子で問い合わせたブロック
     *         （グループ ID は空）も入る（{@link Query#of}）
     * @throws IllegalArgumentException 2 つの側の取得元パスが同じ場合
     */
    static Set<Block> compareSheet(String excelDir, String resource, Side left, Side right,
                                   Map<Block, Expectation> registered, List<String> differences) {
        requireDifferentDirs(left, right);
        List<Header> headers = Header.scan(excelDir, resource);
        SheetDbInfo dbInfo = new SheetDbInfo(excelDir, resource, headers);
        BasicTestDataParser leftParser = left.parser.apply(dbInfo);
        BasicTestDataParser rightParser = right.parser.apply(dbInfo);
        compareExistence(leftParser, left, rightParser, right, resource, true, differences);
        Set<Block> blocks = new LinkedHashSet<>();
        for (Header header : headers) {
            for (Query query : Query.of(header)) {
                if (!blocks.add(query.block)) {
                    continue;
                }
                Outcome fromLeft = query.read(leftParser, left.dir, resource);
                Outcome fromRight = query.read(rightParser, right.dir, resource);
                Expectation expected = registered.getOrDefault(query.block, Expectation.SAME);
                if (!expected.holds(fromLeft, fromRight)) {
                    String note = expected == Expectation.SAME ? "" : "（登録した期待: " + expected + "）";
                    differences.add(resource + " " + query.block + note
                            + results(left, fromLeft.text, right, fromRight.text));
                }
            }
        }
        return blocks;
    }

    /**
     * Excel のブックの 1 シートを、変換ツールを通さずに読み、書かれているブロックの一覧を返す。
     * 見出しを本体と同じ規則で読み（{@link Header}）、{@link Query} でブロックにする。
     * グループ ID のある同期応答メッセージ送信の電文は、識別子で問い合わせるブロックも一覧に入れる
     * （{@link Query#of}）。
     *
     * @param excelDir ブックのディレクトリ
     * @param resource リソース名
     * @return ブロックの一覧（書かれた順）
     * @throws IllegalArgumentException シートが無い場合（本体の {@code PoiXlsReader}）
     * @throws AssertionError データタイプ名で始まるのに、見出しの形で読めないセルがある場合
     */
    static Set<Block> excelBlocks(String excelDir, String resource) {
        Set<Block> blocks = new LinkedHashSet<>();
        for (Header header : Header.scan(excelDir, resource)) {
            for (Query query : Query.of(header)) {
                blocks.add(query.block);
            }
        }
        return blocks;
    }

    /**
     * 変換する前のブロックの一覧と、変換した結果のブロックの一覧を比べる。変換ツールが落としたブロックか足した
     * ブロックがあれば、両方をまとめて 1 件の違いとして足す。
     * ブロックは {@link Query} の単位で比べる（テーブルとファイルは、データタイプとグループ ID ごとに 1 つに
     * まとまる）。
     * そのため、同じグループの複数のテーブルのうち 1 つを落とした場合などは、ここではなく、戻り値の比較で見つかる。
     *
     * @param resource    リソース名
     * @param expected    変換する前のブロックの一覧
     * @param actual      変換した結果のブロックの一覧
     * @param differences 違いを足す一覧
     */
    static void compareBlockLists(String resource, Set<Block> expected, Set<Block> actual, List<String> differences) {
        Set<Block> dropped = new LinkedHashSet<>(expected);
        dropped.removeAll(actual);
        Set<Block> added = new LinkedHashSet<>(actual);
        added.removeAll(expected);
        if (!dropped.isEmpty() || !added.isEmpty()) {
            differences.add(resource + " ブロックの一覧\n  変換ツールが落としたブロック: " + dropped
                    + "\n  変換ツールが足したブロック: " + added);
        }
    }

    /**
     * YAML のファイルを、変換ツールを通さずに読み、書かれているブロックの一覧を返す。
     * 項目の {@code group_id} と {@code id} を、Excel の見出しからブロックを作るときと同じ規則（{@link Query#of}）で
     * ブロックにする。
     *
     * @param yamlDir  YAML のあるディレクトリ
     * @param resource リソース名
     * @return ブロックの一覧（書かれた順）
     * @throws IllegalStateException ファイルを読めない場合、YAML として解析できない場合、ルートがマッピングでない場合、
     *                               または {@link #SECTIONS} に無いセクションがある場合
     * @throws RuntimeException      YAML のスキーマに違反する場合（{@code YamlSchemaValidationException}）
     */
    static Set<Block> yamlBlocks(String yamlDir, String resource) {
        Set<Block> blocks = new LinkedHashSet<>();
        for (Map.Entry<String, Object> section : YamlLoader.loadWithoutCache(yamlDir, resource).entrySet()) {
            DataType type = SECTIONS.get(section.getKey());
            if (type == null) {
                // スキーマは知らないキーを許さない。ここに来るのは、スキーマにセクションが増えたのに、
                // 対応表に足していない場合である。
                throw new IllegalStateException("知らないセクション: " + resource + " " + section.getKey());
            }
            for (Object item : (List<?>) section.getValue()) {
                Map<?, ?> entry = (Map<?, ?>) item;
                Header header = new Header(type, text(entry.get(YamlSection.FIELD_GROUP_ID)),
                        text(entry.get(YamlSection.FIELD_ID)));
                for (Query query : Query.of(header)) {
                    blocks.add(query.block);
                }
            }
        }
        return blocks;
    }

    /**
     * YAML の値を文字列にする（無い場合は空文字）。
     *
     * @param value YAML の値
     * @return 文字列
     */
    private static String text(Object value) {
        return value == null ? "" : value.toString();
    }

    /**
     * 元の Excel のブックにある 1 シートの、すべてのブロックを 1 つのパーサで読み、例外になったものの根本の原因を返す。
     * ブロックは、{@link #compareSheet} と同じ問い合わせ（{@link Query#of}）で読む。
     * 呼ぶ前に、{@link #loadDefaultDirectives} で既定のディレクティブを置いておく。
     *
     * @param excelDir 元の Excel のブックのディレクトリ（読むブロックの一覧と {@link DbInfo} を作るのに使う）
     * @param resource リソース名
     * @param side     読む側
     * @return 問い合わせ（{@link Query#of}）ごとの、例外になったものの根本の原因（見出しの順）。グループで読んでも
     *         識別子で読んでも同じブロックが読まれる場合は、同じブロックの例外が 2 件入る
     */
    static List<Throwable> failures(String excelDir, String resource, Side side) {
        List<Header> headers = Header.scan(excelDir, resource);
        BasicTestDataParser parser = side.parser.apply(new SheetDbInfo(excelDir, resource, headers));
        Set<Block> blocks = new LinkedHashSet<>();
        List<Throwable> failures = new ArrayList<>();
        for (Header header : headers) {
            for (Query query : Query.of(header)) {
                if (!blocks.add(query.block)) {
                    continue;
                }
                Throwable failure = query.read(parser, side.dir, resource).failure;
                if (failure != null) {
                    failures.add(failure);
                }
            }
        }
        return failures;
    }

    /**
     * ブックに無いシート名（{@value #MISSING_SHEET}）で、2 つのパーサの存在の判定を確かめる。
     * 呼ぶ前に、{@link #loadDefaultDirectives} で既定のディレクティブを置いておく。
     *
     * @param bookName    ブック名（拡張子なし）
     * @param excelDir    見出しを読む Excel のブックのディレクトリ
     * @param left        比べる側の一方
     * @param right       比べる側のもう一方
     * @param differences 違いを足す一覧
     * @throws IllegalArgumentException 2 つの側の取得元パスが同じ場合
     */
    static void compareMissingSheet(String bookName, String excelDir, Side left, Side right,
                                    List<String> differences) {
        requireDifferentDirs(left, right);
        String missing = bookName + "/" + MISSING_SHEET;
        SheetDbInfo noTables = new SheetDbInfo(excelDir, missing, Collections.<Header>emptyList());
        compareExistence(left.parser.apply(noTables), left, right.parser.apply(noTables), right, missing, false,
                differences);
    }

    /**
     * 2 つの側の取得元パスが違うことを確かめる。
     *
     * @param left  比べる側の一方
     * @param right 比べる側のもう一方
     * @throws IllegalArgumentException 取得元パスが同じ場合
     */
    private static void requireDifferentDirs(Side left, Side right) {
        Path leftDir = Paths.get(left.dir).toAbsolutePath().normalize();
        if (leftDir.equals(Paths.get(right.dir).toAbsolutePath().normalize())) {
            throw new IllegalArgumentException("2 つの側の取得元パスが同じ: " + leftDir);
        }
    }

    /**
     * 2 つの側の結果を、違いとして足す文字列にする。名前の桁はそろえる。
     *
     * @param left      比べる側の一方
     * @param fromLeft  一方の側の結果
     * @param right     比べる側のもう一方
     * @param fromRight もう一方の側の結果
     * @return 改行で始まる、2 行の結果
     */
    private static String results(Side left, String fromLeft, Side right, String fromRight) {
        String format = "%-" + Math.max(left.label.length(), right.label.length()) + "s";
        return "\n  " + String.format(format, left.label) + ": " + fromLeft
                + "\n  " + String.format(format, right.label) + ": " + fromRight;
    }

    /**
     * 本体のテスト（nablarch-testing の {@code unit-test.xml}）と同じ既定のディレクティブを、システムリポジトリに置く。
     */
    static void loadDefaultDirectives() {
        final Map<String, Object> components = new HashMap<>();
        components.put("defaultDirectives", Collections.singletonMap("text-encoding", "Windows-31J"));
        components.put("fixedLengthDirectives", Collections.singletonMap("record-separator", "NONE"));
        Map<String, String> variable = new HashMap<>();
        variable.put("quoting-delimiter", "\"");
        variable.put("record-separator", "CRLF");
        components.put("variableLengthDirectives", variable);
        SystemRepository.load(() -> components);
    }

    /**
     * 存在の判定（{@code isResourceExisting}・{@code isDataSectionExisting}）を、2 つのパーサで確かめる。
     * どちらかのパーサの判定が期待する値と違えば、違いとして足す。
     * なお、Excel 用のパーサの {@code isResourceExisting} は、前に判定した取得元パスとブックの組を覚えていて、
     * 同じ組ならファイルを見ずに {@code true} を返す（本体の {@code PoiXlsReader}）。そのため、同じ側で続けて
     * 判定する場合は、この判定は違いを見つけるのにほとんど効かない。
     *
     * @param leftParser  一方の側のパーサ
     * @param left        比べる側の一方
     * @param rightParser もう一方の側のパーサ
     * @param right       比べる側のもう一方
     * @param resource    リソース名
     * @param sheetExists シートが見出しを読む Excel のブックにあるか
     * @param differences 違いを足す一覧
     */
    private static void compareExistence(BasicTestDataParser leftParser, Side left,
                                         BasicTestDataParser rightParser, Side right,
                                         String resource, boolean sheetExists, List<String> differences) {
        String expected = existence(true, sheetExists);
        String fromLeft = existence(leftParser.isResourceExisting(left.dir, resource),
                leftParser.isDataSectionExisting(left.dir, resource));
        String fromRight = existence(rightParser.isResourceExisting(right.dir, resource),
                rightParser.isDataSectionExisting(right.dir, resource));
        if (!fromLeft.equals(expected) || !fromRight.equals(expected)) {
            differences.add(resource + " 存在の判定（期待する値: " + expected + "）"
                    + results(left, fromLeft, right, fromRight));
        }
    }

    /**
     * 存在の判定の結果を、比べるための文字列にする。
     *
     * @param resourceExisting    {@code isResourceExisting} の結果
     * @param dataSectionExisting {@code isDataSectionExisting} の結果
     * @return 比べるための文字列
     */
    private static String existence(boolean resourceExisting, boolean dataSectionExisting) {
        return "isResourceExisting=" + resourceExisting + " isDataSectionExisting=" + dataSectionExisting;
    }

    /**
     * 例外の根本の原因を返す。
     *
     * @param e 例外
     * @return 根本の原因
     */
    static Throwable rootCause(Throwable e) {
        Throwable cause = e;
        while (cause.getCause() != null) {
            cause = cause.getCause();
        }
        return cause;
    }

    /**
     * 日時の記法を解釈するインタープリタを、システム日時を固定して作る（{@code test-data-interpreter.config} と同じ {@code setUpDateTime}）。
     *
     * @return インタープリタ
     */
    private static DateTimeInterpreter dateTimeInterpreter() {
        FixedSystemTimeProvider systemTime = new FixedSystemTimeProvider();
        systemTime.setFixedDate("20261124123456");
        DateTimeInterpreter interpreter = new DateTimeInterpreter();
        interpreter.setSystemTimeProvider(systemTime);
        interpreter.setSetUpDateTime("1970-01-01 09:00:00.0");
        return interpreter;
    }

    /**
     * 文字列を作る記法（{@code ${文字種,文字数}}）を、文字列の中に書かれたものも含めて解釈するインタープリタを、
     * {@code test-data-interpreter.xml} の {@code compositeInterpreter} と同じ形で作る。文字は
     * {@link FixedCharacterGenerator} で生成する。
     *
     * @return インタープリタ
     */
    private static CompositeInterpreter compositeInterpreter() {
        BasicJapaneseCharacterInterpreter characters = new BasicJapaneseCharacterInterpreter();
        characters.setCharacterGenerator(new FixedCharacterGenerator());
        CompositeInterpreter interpreter = new CompositeInterpreter();
        interpreter.setInterpreters(Collections.<TestDataInterpreter>singletonList(characters));
        return interpreter;
    }

    /**
     * 文字種ごとに決まった 1 文字を、文字数だけ繰り返すテスト用の生成器。
     *
     * <p>
     * 本体の生成器（{@link BasicJapaneseCharacterGenerator}）は、文字種の文字集合から乱数で文字を選ぶため、値が毎回
     * 変わり、2 つのパーサの戻り値を比べられない。代わりに、文字種ごとに、本体の文字集合に含まれる文字を 1 つ決めて
     * 繰り返す。本体に無い文字種と負の文字数は、本体と同じ例外にする（文字種は本体の生成器で確かめる）。
     * </p>
     */
    static final class FixedCharacterGenerator implements CharacterGenerator {

        /** 文字種 → 繰り返す文字（本体の文字集合に含まれる文字） */
        private static final Map<String, String> CHARACTERS;

        static {
            Map<String, String> characters = new HashMap<>();
            characters.put("半角英字", "A");
            characters.put("半角数字", "0");
            characters.put("半角記号", "!");
            characters.put("半角カナ", "ｱ");
            characters.put("全角英字", "Ａ");
            characters.put("全角数字", "０");
            characters.put("全角ひらがな", "あ");
            characters.put("全角カタカナ", "ア");
            characters.put("全角漢字", "亜");
            characters.put("全角記号その他", "、");
            characters.put("中国語", "你");
            characters.put("サロゲートペア", "\uD867\uDE3D");
            characters.put("改行", "\n");
            characters.put("外字", "㈱");
            CHARACTERS = Collections.unmodifiableMap(characters);
        }

        /** 文字種を確かめるための本体の生成器 */
        private final CharacterGenerator ntf = new BasicJapaneseCharacterGenerator();

        @Override
        public String generate(String type, int length) {
            // 本体に無い文字種は、本体の生成器で、本体と同じ例外にする（文字数が 0 なので、文字種だけを確かめる）。
            ntf.generate(type, 0);
            // 負の文字数は、本体と同じ例外にする（インタープリタからは来ないが、CharacterGenerator の契約に合わせる）。
            if (length < 0) {
                throw new IllegalArgumentException("argument must not be negative.");
            }
            String character = CHARACTERS.get(type);
            if (character == null) {
                throw new IllegalStateException("本体にある文字種なのに、繰り返す文字を決めていない: " + type);
            }
            StringBuilder result = new StringBuilder();
            for (int i = 0; i < length; i++) {
                result.append(character);
            }
            return result.toString();
        }
    }

    /**
     * Excel 用のパーサを、{@code test-data-interpreter.xml} の設定と同じ形で組み立てる（日時の記法と文字列を作る
     * 記法は、値が決まるように解釈する）。
     *
     * @param dbInfo データベースの情報
     * @return パーサ
     */
    static BasicTestDataParser excelParser(DbInfo dbInfo) {
        return excelParser(dbInfo, Arrays.<TestDataInterpreter>asList(new NullInterpreter(), new QuotationTrimmer(),
                dateTimeInterpreter(), new LineSeparatorInterpreter(), compositeInterpreter()));
    }

    /**
     * Excel 用のパーサを、文字列を作る記法を解釈しない形で組み立てる（{@link #excelParser(DbInfo)} から、文字列を
     * 作る記法のインタープリタを除いたもの）。
     *
     * @param dbInfo データベースの情報
     * @return パーサ
     */
    static BasicTestDataParser excelParserKeepingCharacterNotation(DbInfo dbInfo) {
        return excelParser(dbInfo, Arrays.<TestDataInterpreter>asList(new NullInterpreter(), new QuotationTrimmer(),
                dateTimeInterpreter(), new LineSeparatorInterpreter()));
    }

    /**
     * Excel 用のパーサを組み立てる。
     *
     * @param dbInfo       データベースの情報
     * @param interpreters インタープリタ
     * @return パーサ
     */
    private static BasicTestDataParser excelParser(DbInfo dbInfo, List<TestDataInterpreter> interpreters) {
        BasicTestDataParser parser = new BasicTestDataParser();
        parser.setTestDataReader(new PoiXlsReader());
        parser.setDbInfo(dbInfo);
        parser.setDefaultValues(new BasicDefaultValues());
        parser.setInterpreters(interpreters);
        return parser;
    }

    /**
     * YAML 用のパーサを、解説書の YAML 形式の設定と同じ形で組み立てる（日時の記法と文字列を作る記法は、値が
     * 決まるように解釈する）。
     *
     * @param dbInfo データベースの情報
     * @return パーサ
     */
    static BasicTestDataParser yamlParser(DbInfo dbInfo) {
        return yamlParser(dbInfo, Arrays.<TestDataInterpreter>asList(dateTimeInterpreter(), compositeInterpreter()));
    }

    /**
     * YAML 用のパーサを、文字列を作る記法を解釈しない形で組み立てる（{@link #yamlParser(DbInfo)} から、文字列を作る
     * 記法のインタープリタを除いたもの）。
     *
     * @param dbInfo データベースの情報
     * @return パーサ
     */
    static BasicTestDataParser yamlParserKeepingCharacterNotation(DbInfo dbInfo) {
        return yamlParser(dbInfo, Collections.<TestDataInterpreter>singletonList(dateTimeInterpreter()));
    }

    /**
     * YAML 用のパーサを組み立てる。
     *
     * @param dbInfo       データベースの情報
     * @param interpreters インタープリタ
     * @return パーサ
     */
    private static BasicTestDataParser yamlParser(DbInfo dbInfo, List<TestDataInterpreter> interpreters) {
        YamlTestDataParser parser = new YamlTestDataParser();
        parser.setDbInfo(dbInfo);
        parser.setDefaultValues(new BasicDefaultValues());
        parser.setInterpreters(interpreters);
        return parser;
    }

    /**
     * テーブルの一覧を、比べるための文字列にする。
     *
     * <p>
     * 行が 0 件のテーブルは、カラム名を文字列に含めない。YAML 形式は行のキーでカラム名を決めるため、行が 0 件のテーブルは
     * カラム名を持たない（Excel 形式ではカラム名の行だけを書ける）。形式の違いであり、どちらも「行が 0 件」の意味は同じである。
     * </p>
     *
     * @param tables テーブルの一覧
     * @return 比べるための文字列
     */
    private static String tables(List<TableData> tables) {
        List<TableData> normalized = new ArrayList<>();
        for (TableData table : tables) {
            if (table.size() == 0) {
                TableData empty = new TableData();
                empty.setTableName(table.getTableName());
                empty.setColumnNames(new String[0]);
                normalized.add(empty);
            } else {
                normalized.add(table);
            }
        }
        return FrameworkReadDump.tables(normalized);
    }

    /**
     * ファイル・電文の一覧を、値と値以外（ディレクティブ・レコード種別・型・長さ）を合わせた文字列にする。
     *
     * @param files ファイル・電文の一覧
     * @return 比べるための文字列
     */
    private static String files(List<? extends DataFile> files) {
        return FrameworkReadDump.files(files) + FrameworkReadDump.fileLayouts(files);
    }

    /**
     * 電文の一覧を、リクエスト ID・FW 制御ヘッダ・本文の値・本文の値以外を合わせた文字列にする。
     *
     * <p>
     * リクエスト ID は、同期応答メッセージ送信の電文で、本体が電文を選ぶのに使う（{@code MESSAGE} の電文では {@code null}）。
     * FW 制御ヘッダは、{@code MESSAGE} の電文だけが持つ（同期応答メッセージ送信の電文は、どちらのパーサでも空）。
     * </p>
     *
     * @param pools 電文の一覧
     * @return 比べるための文字列
     */
    private static String messages(List<? extends MessagePool> pools) {
        StringBuilder sb = new StringBuilder();
        List<FixedLengthFile> bodies = new ArrayList<>();
        for (MessagePool pool : pools) {
            if (pool instanceof RequestTestingMessagePool) {
                sb.append("requestId=").append(((RequestTestingMessagePool) pool).getRequestId()).append('\n');
            }
            sb.append("fwHeader=").append(FrameworkReadDump.markNulls(MessagePoolInspector.fwHeaderOf(pool)))
                    .append('\n');
            bodies.add(MessagePoolInspector.sourceOf(pool));
        }
        return sb.append(files(bodies)).toString();
    }

    /**
     * シートの各行の先頭のセルに書かれたブロックの見出し（「データタイプ[グループ ID]=識別子」）。
     *
     * <p>
     * 変換ツールを通さずに、本体のパーサと同じ規則で見出しを読む。本体は、先頭のセルがデータタイプ名で始まるかで
     * データタイプを決め（宣言順に前方一致で試す）、識別子を最初の {@code =} より後ろとする。グループ ID は、
     * データタイプ名に続く {@code [} と {@code ]=} の間とする。
     * データタイプ名で始まるのに見出しの形で読めないセルがあれば、そのブロックが比べる対象から気づかれずに漏れないよう、
     * テストを失敗にする。
     * </p>
     */
    private static final class Header {

        /** データタイプ（本体と同じく宣言順。見出しにならない {@link DataType#DEFAULT} は除く） */
        private static final List<DataType> TYPES = Arrays.stream(DataType.values())
                .filter(type -> type != DataType.DEFAULT)
                .collect(Collectors.toList());

        /** データタイプ */
        final DataType type;

        /** グループ ID（括弧を付けない値。指定なしは空文字） */
        final String groupId;

        /** 識別子 */
        final String id;

        /**
         * コンストラクタ。
         *
         * @param type    データタイプ
         * @param groupId グループ ID
         * @param id      識別子
         */
        private Header(DataType type, String groupId, String id) {
            this.type = type;
            this.groupId = groupId;
            this.id = id;
        }

        /**
         * シートの見出しを、上から順に読む。
         *
         * @param dir      ブックのディレクトリ
         * @param resource リソース名
         * @return 見出しの一覧
         */
        static List<Header> scan(String dir, String resource) {
            PoiXlsReader reader = new PoiXlsReader();
            reader.setUseCache(false);
            reader.open(dir, resource);
            try {
                List<Header> headers = new ArrayList<>();
                for (List<String> line = reader.readLine(); line != null; line = reader.readLine()) {
                    Header header = line.isEmpty() ? null : parse(line.get(0), resource);
                    if (header != null) {
                        headers.add(header);
                    }
                }
                return headers;
            } finally {
                reader.close();
            }
        }

        /**
         * 先頭のセルを見出しとして読む。
         *
         * @param cell     先頭のセル
         * @param resource リソース名（失敗のメッセージに使う）
         * @return 見出し。データタイプ名で始まらないセルの場合は {@code null}
         */
        private static Header parse(String cell, String resource) {
            if (cell == null) {
                return null;
            }
            for (DataType type : TYPES) {
                if (!cell.startsWith(type.getName())) {
                    continue;
                }
                String rest = cell.substring(type.getName().length());
                int equals = cell.indexOf('=');
                if (rest.startsWith("=")) {
                    return new Header(type, "", cell.substring(equals + 1));
                }
                int close = rest.indexOf("]=");
                if (rest.startsWith("[") && close > 0) {
                    return new Header(type, rest.substring(1, close), cell.substring(equals + 1));
                }
                fail("データタイプ名で始まるが、見出しの形で読めないセル: " + resource + " [" + cell + "]");
            }
            return null;
        }
    }

    /**
     * 1 つのブロックに対して、パーサの公開 API を呼ぶ問い合わせ。
     *
     * <p>
     * パーサの API は、ブロックのデータタイプと 1 対 1 に対応しない。{@code EXPECTED_TABLE} と
     * {@code EXPECTED_COMPLETE_TABLE} は同じ API で、固定長と可変長のファイルも同じ API で取得するため、
     * それぞれ 1 つの問い合わせにまとめる。
     * </p>
     *
     * <p>
     * 同期応答メッセージ送信の電文は、本体と同じ API で問い合わせる。グループ ID のあるものは、リクエスト単体テスト
     * （{@code RequestTestingSendSyncSupport}）と同じく {@code getSendSyncMessage} で、グループ ID の無いものは、
     * 取引単体テスト（{@code SendSyncSupport}）と同じく {@code getMessageWithoutCache} でリクエスト ID を指定して問い合わせる。
     * グループ ID のあるものは、見出しの識別子をリクエスト ID として、{@code getMessageWithoutCache} でも
     * 問い合わせる（{@link #of}）。この API はグループ ID を問わないため、グループ ID のある電文も、取引単体テストの
     * 読み方で読まれうる。
     * </p>
     */
    private static final class Query {

        /** 例外になった場合の戻り値の先頭 */
        private static final String EXCEPTION = "exception ";

        /** 問い合わせるブロック */
        private final Block block;

        /**
         * 見出しから問い合わせを作る。
         *
         * @param header 見出し
         */
        Query(Header header) {
            DataType type = queryType(header.type);
            String groupId = type == DataType.LIST_MAP || type == DataType.MESSAGE ? "" : header.groupId;
            String id = type == DataType.LIST_MAP || type == DataType.MESSAGE || isSendSyncWithoutGroup(type, groupId)
                    ? header.id : "";
            this.block = new Block(type, groupId, id);
        }

        /**
         * 問い合わせるブロックを指定して、問い合わせを作る。
         *
         * @param block 問い合わせるブロック
         */
        private Query(Block block) {
            this.block = block;
        }

        /**
         * 見出しのブロックを比べるための問い合わせを作る。ふつうは 1 つで、グループ ID のある同期応答メッセージ送信の
         * 電文だけは 2 つになる。2 つ目は、グループ ID を空にし、見出しの識別子をリクエスト ID として
         * {@code getMessageWithoutCache} で問い合わせる。本体のこの API は、グループ ID を問わず、同じデータタイプ・
         * 識別子の最初のブロックを読む（取引単体テストの読み方）。グループ ID のある電文も、この読み方で読まれうる。
         * 変換ツールは、グループとしては読まれず、この読み方でだけ読まれるブロックを、グループ ID を外して
         * 出力するので、ブロックの一覧を比べるときも、この問い合わせを一覧に入れる。
         *
         * @param header 見出し
         * @return 問い合わせの一覧（グループで問い合わせるもの、識別子で問い合わせるものの順）
         */
        static List<Query> of(Header header) {
            Query query = new Query(header);
            if (!isSendSync(query.block.type) || query.block.groupId.isEmpty()) {
                return Collections.singletonList(query);
            }
            return Arrays.asList(query, new Query(new Block(query.block.type, "", header.id)));
        }

        /**
         * グループ ID の無い、同期応答メッセージ送信の電文か（取引単体テストの電文か）を判定する。
         *
         * @param type    問い合わせに使うデータタイプ
         * @param groupId グループ ID
         * @return グループ ID の無い同期応答メッセージ送信の電文の場合は {@code true}
         */
        private static boolean isSendSyncWithoutGroup(DataType type, String groupId) {
            return isSendSync(type) && groupId.isEmpty();
        }

        /**
         * 同期応答メッセージ送信の電文のデータタイプかを判定する。
         *
         * @param type 問い合わせに使うデータタイプ
         * @return 同期応答メッセージ送信の電文のデータタイプの場合は {@code true}
         */
        private static boolean isSendSync(DataType type) {
            switch (type) {
                case EXPECTED_REQUEST_HEADER_MESSAGES:
                case EXPECTED_REQUEST_BODY_MESSAGES:
                case RESPONSE_HEADER_MESSAGES:
                case RESPONSE_BODY_MESSAGES:
                    return true;
                default:
                    return false;
            }
        }

        /**
         * 問い合わせに使うデータタイプを返す。
         *
         * @param type ブロックのデータタイプ
         * @return 問い合わせに使うデータタイプ
         */
        private static DataType queryType(DataType type) {
            switch (type) {
                case EXPECTED_COMPLETED:
                    return DataType.EXPECTED_TABLE_DATA;
                case SETUP_VARIABLE:
                    return DataType.SETUP_FIXED;
                case EXPECTED_VARIABLE:
                    return DataType.EXPECTED_FIXED;
                default:
                    return type;
            }
        }

        /**
         * パーサに問い合わせ、結果を返す。
         * パーサが例外になった場合は、例外の型と根本の原因の型を文字列にする（メッセージはファイルのパスなど、形式に
         * よって異なる情報を含むため、文字列には入れない）。戻り値を文字列にする処理の例外は、受け止めずにテストの
         * 失敗にする。
         *
         * @param parser   パーサ
         * @param dir      取得元パス（Excel のブックのあるディレクトリ、または YAML のあるディレクトリ）
         * @param resource リソース名
         * @return 結果
         */
        Outcome read(BasicTestDataParser parser, String dir, String resource) {
            Object result;
            try {
                result = fetch(parser, dir, resource);
            } catch (RuntimeException e) {
                Throwable rootCause = rootCause(e);
                return new Outcome(EXCEPTION + e.getClass().getName() + " caused by " + rootCause.getClass().getName(),
                        rootCause, false);
            }
            return new Outcome(dump(result), null, isAbsent(result));
        }

        /**
         * パーサの戻り値が、ブロックが無いことを表すか（{@code null}、空のリスト、{@code null} だけのリスト）を
         * 判定する。
         *
         * @param result パーサの戻り値
         * @return ブロックが無いことを表す場合は {@code true}
         */
        private static boolean isAbsent(Object result) {
            if (result == null) {
                return true;
            }
            if (!(result instanceof List)) {
                return false;
            }
            for (Object element : (List<?>) result) {
                if (element != null) {
                    return false;
                }
            }
            return true;
        }

        /**
         * パーサの公開 API を呼ぶ。
         *
         * @param parser   パーサ
         * @param dir      取得元パス（Excel のブックのあるディレクトリ、または YAML のあるディレクトリ）
         * @param resource リソース名
         * @return パーサの戻り値
         */
        private Object fetch(BasicTestDataParser parser, String dir, String resource) {
            DataType type = block.type;
            String groupId = block.groupId;
            String id = block.id;
            String[] group = groupId.isEmpty() ? new String[0] : new String[] {groupId};
            switch (type) {
                case SETUP_TABLE_DATA:
                    return parser.getSetupTableData(dir, resource, group);
                case EXPECTED_TABLE_DATA:
                    return parser.getExpectedTableData(dir, resource, group);
                case LIST_MAP:
                    return parser.getListMap(dir, resource, id);
                case SETUP_FIXED:
                    return parser.getSetupFile(dir, resource, group);
                case EXPECTED_FIXED:
                    return parser.getExpectedFile(dir, resource, group);
                case MESSAGE:
                    return parser.getMessage(dir, resource, id);
                case EXPECTED_REQUEST_HEADER_MESSAGES:
                case EXPECTED_REQUEST_BODY_MESSAGES:
                case RESPONSE_HEADER_MESSAGES:
                case RESPONSE_BODY_MESSAGES:
                    if (groupId.isEmpty()) {
                        return Collections.singletonList(parser.getMessageWithoutCache(dir, resource, type, id));
                    }
                    // RequestTestingSendSyncSupport と同じく、括弧を付けたグループ ID で問い合わせる。
                    return parser.getSendSyncMessage(dir, resource, GroupIdNotation.format(groupId), type);
                default:
                    throw new IllegalArgumentException("unsupported data type: " + type);
            }
        }

        /**
         * パーサの戻り値を、比べるための文字列にする。
         *
         * @param result パーサの戻り値
         * @return 比べるための文字列
         */
        @SuppressWarnings("unchecked")
        private String dump(Object result) {
            switch (block.type) {
                case SETUP_TABLE_DATA:
                case EXPECTED_TABLE_DATA:
                    return tables((List<TableData>) result);
                case LIST_MAP:
                    return FrameworkReadDump.listMap((List<Map<String, String>>) result);
                case SETUP_FIXED:
                case EXPECTED_FIXED:
                    return files((List<DataFile>) result);
                case MESSAGE:
                    return result == null ? "null" : messages(Collections.singletonList((MessagePool) result));
                default:
                    if (result == null) {
                        return "null";
                    }
                    List<MessagePool> pools = new ArrayList<>();
                    for (MessagePool pool : (List<? extends MessagePool>) result) {
                        if (pool == null) {
                            return "null";
                        }
                        pools.add(pool);
                    }
                    return messages(pools);
            }
        }
    }

    /**
     * シートに書かれたテーブルのカラムを、データベースのカラムとして返す {@link DbInfo}。
     *
     * <p>
     * データベースのカラムで補完する期待値のテーブルを読むために、両方のパーサに同じものを渡す。
     * カラムは、変換ツールを通さずに、本体のパーサ（{@link FrameworkOracle}）で Excel から読む。
     * どのテーブルにも、シートに書かれていないカラム（{@value #EXTRA_COLUMN}）を 1 つ足し、補完が起きるようにする。
     * カラムは、どれも長さ 10 の文字列のカラムとして扱う。
     * </p>
     */
    private static final class SheetDbInfo implements DbInfo {

        /** シートに書かれていない、補完が起きるように足すカラム */
        private static final String EXTRA_COLUMN = "NTF_TEST_DATA_EXTRA_COLUMN";

        /** テーブル名（大文字）→ カラム名（大文字） */
        private final Map<String, Set<String>> columns = new HashMap<>();

        /**
         * シートに書かれたテーブルのカラムを集める。
         *
         * @param dir      ブックのディレクトリ
         * @param resource リソース名
         * @param headers  シートの見出し
         */
        SheetDbInfo(String dir, String resource, List<Header> headers) {
            for (Header header : headers) {
                if (header.type != DataType.SETUP_TABLE_DATA && header.type != DataType.EXPECTED_TABLE_DATA
                        && header.type != DataType.EXPECTED_COMPLETED) {
                    continue;
                }
                for (TableData table : FrameworkOracle.tables(dir, resource,
                        GroupIdNotation.format(header.groupId), header.type)) {
                    Set<String> names = columns.computeIfAbsent(table.getTableName().toUpperCase(),
                            key -> new LinkedHashSet<>());
                    for (String column : table.getColumnNames()) {
                        names.add(column.toUpperCase());
                    }
                }
            }
        }

        @Override
        public String[] getColumns(String tableName) {
            Set<String> names = new LinkedHashSet<>(
                    columns.getOrDefault(tableName.toUpperCase(), Collections.<String>emptySet()));
            names.add(EXTRA_COLUMN);
            return names.toArray(new String[0]);
        }

        @Override
        public String[] getPrimaryKeys(String tableName) {
            return new String[] {getColumns(tableName)[0]};
        }

        @Override
        public int getColumnType(String tableName, String columnName) {
            return Types.VARCHAR;
        }

        @Override
        public boolean isUniqueIndex(String tableName, String columnName) {
            return false;
        }

        @Override
        public int getColumnLength(String tableName, String columnName) {
            return 10;
        }

        @Override
        public boolean isComputedColumn(String tableName, String columnName) {
            return false;
        }

        @Override
        public boolean isNumberTypeColumn(String tableName, String columnName) {
            return false;
        }

        @Override
        public boolean isDateTypeColumn(String tableName, String columnName) {
            return false;
        }

        @Override
        public boolean isBinaryTypeColumn(String tableName, String columnName) {
            return false;
        }

        @Override
        public boolean isBooleanTypeColumn(String tableName, String columnName) {
            return false;
        }
    }
}
