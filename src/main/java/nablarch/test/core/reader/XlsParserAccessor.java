package nablarch.test.core.reader;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import nablarch.test.NablarchTestUtils;
import nablarch.test.core.db.BasicDefaultValues;
import nablarch.test.core.db.DbInfo;
import nablarch.test.core.db.DefaultValues;
import nablarch.test.core.db.TableData;
import nablarch.test.core.file.DataFile;
import nablarch.test.core.file.FixedLengthFile;
import nablarch.test.core.messaging.MessagePool;
import nablarch.test.core.util.interpreter.InterpretationContext;
import nablarch.test.core.util.interpreter.LineSeparatorInterpreter;
import nablarch.test.core.util.interpreter.NullInterpreter;
import nablarch.test.core.util.interpreter.QuotationTrimmer;
import nablarch.test.core.util.interpreter.TestDataInterpreter;
import nablarch.test.tool.converter.reader.GroupIdNotation;
import nablarch.test.tool.converter.reader.StubDbInfo;
import nablarch.test.tool.converter.xls.BlockHeader;
import nablarch.test.tool.converter.xls.MarkerOnlyBlock;
import nablarch.test.tool.converter.xls.MessageData;

/**
 * 本体の Excel 構造解析を再利用して、生の器を取り出すアクセサ。
 * <p>
 * 本体 Parser の取り出し口や一部コンストラクタがパッケージプライベートのため、本体と同じパッケージに置いている。
 * </p>
 * <p>
 * 値の意味を本体と揃えるため、インタープリタ列には、{@code nablarch-testing-default-configuration} の既定の
 * インタープリタ列（{@code test-data-interpreter.xml}）から、特殊記法を扱う
 * {@code DateTimeInterpreter}・{@code CompositeInterpreter} を除いたもの（順は同じ）を使う。
 * {@code ${...}} などの特殊記法は記法のまま運ぶ。デフォルト値補完などの後処理はしない。
 * </p>
 *
 * @author kiyobot
 */
public class XlsParserAccessor {

    /** 空の interpreters（生行を原文のまま取り出す用） */
    private static final List<TestDataInterpreter> EMPTY_INTERPRETERS = Collections.emptyList();

    /**
     * {@code nablarch-testing-default-configuration} の既定のインタープリタ列
     * （{@code test-data-interpreter.xml}）から、特殊記法を扱う
     * {@code DateTimeInterpreter}・{@code CompositeInterpreter} を除いたもの（順は同じ）
     */
    private static final List<TestDataInterpreter> INTERPRETERS = Collections.unmodifiableList(
            Arrays.<TestDataInterpreter>asList(new NullInterpreter(), new QuotationTrimmer(),
                                               new LineSeparatorInterpreter()));

    /**
     * 送信同期メッセージを、パーサが {@code LineSeparatorInterpreter} を持たない設定で読むときのインタープリタ列
     * （{@link #INTERPRETERS} から {@code LineSeparatorInterpreter} を除いたもの）
     */
    private static final List<TestDataInterpreter> SEND_SYNC_INTERPRETERS_WITHOUT_LINE_SEPARATOR =
            Collections.unmodifiableList(
                    Arrays.<TestDataInterpreter>asList(new NullInterpreter(), new QuotationTrimmer()));

    /** テストデータリーダ */
    private final TestDataReader reader;

    /**
     * 送信同期メッセージの値に掛けるインタープリタ列。送信同期メッセージのパーサ（{@code messagingTestDataParser}）が
     * {@code LineSeparatorInterpreter} を持たない設定のときだけ、{@link #INTERPRETERS} と異なる。
     */
    private final List<TestDataInterpreter> sendSyncInterpreters;

    /** スタブの{@link DbInfo}（DB に接続しないため） */
    private final DbInfo dbInfo = new StubDbInfo();

    /** デフォルト値（{@link TableData}生成に必要なだけで、補完は実行しない） */
    private final DefaultValues defaultValues = new BasicDefaultValues();

    /**
     * コンストラクタ。
     *
     * @param reader テストデータリーダ
     */
    public XlsParserAccessor(TestDataReader reader) {
        this(reader, true);
    }

    /**
     * コンストラクタ。
     *
     * <p>
     * 本体は、送信同期メッセージを、プロジェクトが {@code messagingTestDataParser} の名前で登録したパーサで読む。
     * 解説書の設定例のように、このパーサが {@code LineSeparatorInterpreter} を持たない設定では、セルの {@code \r}
     * （バックスラッシュと {@code r} の 2 文字）は CR に戻されず、2 文字のまま読まれる。この設定は
     * {@code sendSyncInterpretsLineSeparator = false} で指定され、送信同期メッセージの値だけ、
     * {@code LineSeparatorInterpreter} を掛けずに読む。ほかのデータタイプと、データ行以外（名前・レコード種別・
     * {@code LIST_MAP} のキーなど）は、この指定によらず、{@code LineSeparatorInterpreter} を掛けて読む。
     * </p>
     *
     * @param reader                          テストデータリーダ
     * @param sendSyncInterpretsLineSeparator 送信同期メッセージのパーサが {@code \r} を CR に戻すなら {@code true}
     */
    public XlsParserAccessor(TestDataReader reader, boolean sendSyncInterpretsLineSeparator) {
        this.reader = reader;
        this.sendSyncInterpreters = sendSyncInterpretsLineSeparator
                ? INTERPRETERS : SEND_SYNC_INTERPRETERS_WITHOUT_LINE_SEPARATOR;
    }

    /**
     * テーブルデータを、デフォルト値補完などの後処理をせずに取り出す。
     *
     * @param path     取得元パス
     * @param resource 取得元リソース名
     * @param id       グループID（{@code [ ]} を付けない値。{@link GroupIdNotation}）
     * @param type     データタイプ（{@link DataType#SETUP_TABLE_DATA}／
     *                 {@link DataType#EXPECTED_TABLE_DATA}／{@link DataType#EXPECTED_COMPLETED}）
     * @return テーブルデータ一覧
     * @throws IllegalArgumentException データタイプがテーブル系でない場合
     */
    public List<TableData> readTables(String path, String resource, String id, DataType type) {
        switch (type) {
            case SETUP_TABLE_DATA:
            case EXPECTED_TABLE_DATA:
            case EXPECTED_COMPLETED:
                break;
            default:
                throw new IllegalArgumentException(
                        "unsupported data type for readTables. type=[" + type + "]");
        }
        TableDataParser parser = new TableDataParser(reader, INTERPRETERS, dbInfo, defaultValues, type);
        // 本体の静的キャッシュを汚染しない
        parser.parse(path, resource, GroupIdNotation.format(id), false);
        return parser.getResult();
    }

    /**
     * {@code List<Map<String, String>>}形式のデータを取り出す。
     *
     * @param path     取得元パス
     * @param resource 取得元リソース名
     * @param id       LIST_MAP の ID（{@code =}以降の識別子）
     * @return 行データ一覧（キーはヘッダ行のカラム名）
     */
    public List<Map<String, String>> readListMap(String path, String resource, String id) {
        ListMapParser parser = new ListMapParser(reader, INTERPRETERS);
        parser.parse(path, resource, id, false); // 変換器経路: 本体静的キャッシュを汚染しない
        return parser.getResult();
    }

    /**
     * LIST_MAP ブロックのカラム名を記述順（マーカーカラム除外済み）で取得する。
     * {@link #readListMap} の結果はキーがアルファベット順になり、記述順が分からないため用いる。
     *
     * @param path     取得元パス
     * @param resource 取得元リソース名
     * @param id       識別子（{@code =}以降の識別子）
     * @return Excel 記述順のカラム名一覧（マーカーカラム除外済み）
     */
    public List<String> readListMapColumnNames(String path, String resource, String id) {
        // 1 行目がカラム名の行
        List<List<String>> bodyLines = readBlockBodyLines(path, resource, "", id, DataType.LIST_MAP);
        if (bodyLines.isEmpty()) {
            return Collections.emptyList();
        }
        // 本体は引用符で囲んだカラム名も囲みを外して読むため、カラム名は本体と同じく解釈してから取り出す。
        HeaderLine header = new HeaderLine(interpretLine(bodyLines.get(0)));
        // null 記法（null）のカラム名は、解釈すると Java の null になる。本体はデータ行があると、この
        // カラム名で読めず例外になる。データ行が無いときは、本体は空として読めるため、変換も止めず、
        // 文字列 "null" のカラム名として扱う（解釈する前と同じ）。
        List<String> names = new ArrayList<>();
        for (String name : header.getEffectiveColumnNames()) {
            names.add(name == null ? "null" : name);
        }
        return names;
    }

    /**
     * ファイル（固定長／可変長）を取り出す。
     *
     * @param path     取得元パス
     * @param resource 取得元リソース名
     * @param id       グループID（{@code [ ]} を付けない値）
     * @param type     データタイプ（{@link DataType#SETUP_FIXED}／{@link DataType#EXPECTED_FIXED}／
     *                 {@link DataType#SETUP_VARIABLE}／{@link DataType#EXPECTED_VARIABLE}）
     * @return ファイル一覧
     * @throws IllegalArgumentException データタイプがファイル系でない場合
     */
    public List<? extends DataFile> readFiles(String path, String resource, String id, DataType type) {
        DataFileParser<? extends DataFile> parser;
        switch (type) {
            case SETUP_FIXED:
            case EXPECTED_FIXED:
                parser = new FixedLengthFileParser(reader, INTERPRETERS, type);
                break;
            case SETUP_VARIABLE:
            case EXPECTED_VARIABLE:
                parser = new VariableLengthFileParser(reader, INTERPRETERS, type);
                break;
            default:
                throw new IllegalArgumentException(
                        "unsupported data type for readFiles. type=[" + type + "]");
        }
        // 本体の静的キャッシュを汚染しない
        parser.parse(path, resource, GroupIdNotation.format(id), false);
        return parser.getResult();
    }

    /**
     * メッセージ（{@link DataType#MESSAGE}）を取り出す。
     *
     * @param path     取得元パス
     * @param resource 取得元リソース名
     * @param id       メッセージ ID（{@code =}以降の識別子）
     * @return メッセージ。対象が存在しない場合は{@code null}
     */
    public MessageData readMessage(String path, String resource, String id) {
        MessageParser parser = new MessageParser(reader, INTERPRETERS, DataType.MESSAGE);
        parser.parse(path, resource, id, false); // 変換器経路: 本体静的キャッシュを汚染しない
        // 本文は MessagePool#getSource() が protected で読めないため、パーサから直接取り出す。
        List<FixedLengthFile> bodies = parser.getDelegate().getResult();
        if (bodies.isEmpty()) {
            return null;
        }
        return new MessageData(parser.getFwHeader(), bodies.get(0));
    }

    /**
     * 送信同期メッセージ（要求/応答電文 4 種）のうち、指定グループに属する全ブロックの本文を取り出す。
     *
     * @param path     取得元パス
     * @param resource 取得元リソース名
     * @param groupId  グループ ID（{@code [ ]} を付けない値）
     * @param type     データタイプ（送信系 4 種のいずれか）
     * @return 指定グループに属する本文（固定長ファイル）一覧（記述順。対象が無ければ空）
     */
    public List<FixedLengthFile> readSendSyncMessages(String path, String resource, String groupId, DataType type) {
        SendSyncBodyCollector collector = new SendSyncBodyCollector(reader, sendSyncInterpreters, type);
        // 本体の静的キャッシュを汚染しない
        collector.parse(path, resource, GroupIdNotation.format(groupId), false);
        return collector.getResult();
    }

    /**
     * 送信同期メッセージ（要求/応答電文 4 種）のうち、グループ ID を問わず、指定したデータタイプ・識別子の最初の
     * ブロックの本文を取り出す。本体の {@code BasicTestDataParser#getMessageWithoutCache}（取引単体テストの読み方）と
     * 同じ規則で読む。
     *
     * @param path       取得元パス
     * @param resource   取得元リソース名
     * @param identifier 識別子（リクエスト ID）
     * @param type       データタイプ（送信系 4 種のいずれか）
     * @return 本文（固定長ファイル）。対象が無ければ {@code null}
     */
    public FixedLengthFile readSendSyncMessageByIdentifier(String path, String resource, String identifier,
                                                           DataType type) {
        SendSyncMessageParser parser = new SendSyncMessageParser(reader, sendSyncInterpreters, type);
        parser.parse(path, resource, identifier, false); // 変換器経路: 本体静的キャッシュを汚染しない
        List<FixedLengthFile> bodies = parser.getDelegate().getResult();
        return bodies.isEmpty() ? null : bodies.get(0);
    }

    /**
     * リソース内の全データブロックのヘッダ（データタイプ・グループ ID・識別子）を記述順に列挙する。
     *
     * <p>
     * グループ ID に {@code =} を含むマーカー行（{@code SETUP_TABLE[a=b]=FOO}）があれば、変換を止める。グループ ID に
     * {@code =} を含む値は禁止されている（YAML 形式ではスキーマが拒否する）。本体は最初の {@code =} より後ろを
     * 識別子として読むため、このブロックは本体にも意図どおりには読まれず、変換すると黙って落ちるか、識別子が
     * 化ける。
     * </p>
     *
     * @param path     取得元パス
     * @param resource 取得元リソース名
     * @return ブロックヘッダ一覧（記述順。マーカー行が無ければ空）
     * @throws IllegalArgumentException グループ ID に {@code =} を含むマーカー行がある場合
     */
    public List<BlockHeader> readHeaders(String path, String resource) {
        HeaderCollector collector = new HeaderCollector(reader);
        collector.parse(path, resource, "", false); // 変換器経路: 本体静的キャッシュを汚染しない
        if (collector.groupIdWithEquals != null) {
            // 本体の解析の外で投げる（中で投げると、本体が別の例外に包むため）。
            throw new IllegalArgumentException("group ID must not contain '=' (the testing framework reads the text"
                    + " after the first '=' as the identifier). resource=[" + resource + "] marker=["
                    + collector.groupIdWithEquals + "]");
        }
        return collector.getResult();
    }

    /**
     * 指定したブロックの生のボディ行を、マーカー行を除いて記述順に取り出す。
     * <p>
     * 本体の器は長さ省略や型記法を正規化してしまうため、原文の復元に用いる。
     * 行末の空セルは本体と同じく除去する。
     * </p>
     *
     * @param path       取得元パス
     * @param resource   取得元リソース名
     * @param groupId    グループ ID（{@code [ ]} を付けない値。無指定は空文字）
     * @param identifier 識別子（ファイルパス／メッセージ ID 等）
     * @param type       データタイプ
     * @return 生のボディ行（記述順。マーカー行は含まない。対象ブロックが無ければ空）
     */
    public List<List<String>> readBlockBodyLines(String path, String resource, String groupId,
                                                 String identifier, DataType type) {
        BodyLineCollector collector =
                new BodyLineCollector(reader, EMPTY_INTERPRETERS, type, groupId, identifier, true);
        collector.parse(path, resource, "", false); // 変換器経路: 本体静的キャッシュを汚染しない
        return collector.getResult();
    }

    /**
     * セルの値に、本体のパーサと同じインタープリタ列を掛ける。
     * <p>
     * 生のボディ行（{@link #readBlockBodyLines}）のセルを、本体が読んだ値と比べるときに使う。
     * 本体は、引用符で囲んだ値などを解釈してから読むためである。
     * </p>
     *
     * @param value セルの値（{@code null} 可）
     * @return 本体が読む値（{@code value} が {@code null} なら {@code null}）
     */
    public String interpretCell(String value) {
        return interpret(value);
    }

    /**
     * セルの値に、本体のパーサと同じインタープリタ列を掛ける（インスタンスに依らない、クラス内部用）。
     *
     * @param value セルの値（{@code null} 可）
     * @return 本体が読む値（{@code value} が {@code null} なら {@code null}）
     */
    private static String interpret(String value) {
        if (value == null) {
            return null;
        }
        return new InterpretationContext(value, INTERPRETERS).invokeNext();
    }

    /**
     * 生の 1 行の各セルに、本体のパーサと同じインタープリタ列を掛け、行末の空セルを取り除く。
     * 本体は、解釈してから行末の空セルを取り除くため、その順に合わせる。
     *
     * @param line 生のボディ行の 1 行
     * @return 本体が読む値の行（新しいリスト）
     */
    public List<String> interpretLine(List<String> line) {
        List<String> interpreted = new ArrayList<>(line.size());
        for (String cell : line) {
            interpreted.add(interpret(cell));
        }
        return NablarchTestUtils.trimTailCopy(interpreted);
    }

    /**
     * カラムがマーカーカラムだけのブロックの版面（カラム名と各行の値）を取り出す。
     * <p>
     * 値は、ほかのブロックと同じインタープリタ列（{@link #INTERPRETERS}）で解釈する
     * （本体はマーカーカラムにも同じ解釈を掛けるため）。
     * カラム名の数に満たない行は、足りない位置を空文字で埋める。
     * </p>
     *
     * @param path       取得元パス
     * @param resource   取得元リソース名
     * @param groupId    グループ ID（{@code [ ]} を付けない値。無指定は空文字）
     * @param identifier 識別子（テーブル名／{@code LIST_MAP} の ID）
     * @param type       データタイプ（テーブル系／{@code LIST_MAP}）
     * @return 版面。対象ブロックが無い場合と、カラム名の行に有効なカラム名が 1 つでもある場合は {@code null}
     */
    public MarkerOnlyBlock readMarkerOnlyBlock(String path, String resource, String groupId,
                                               String identifier, DataType type) {
        BodyLineCollector collector =
                new BodyLineCollector(reader, INTERPRETERS, type, groupId, identifier, false);
        collector.parse(path, resource, "", false); // 変換器経路: 本体静的キャッシュを汚染しない
        // マーカーカラムは本体の器に残らないため、行から直接取り出す。
        // 行末の空セル除去は、解釈で null になったセルまで落とすため、カラム名の行だけに掛ける。
        List<List<String>> lines = collector.getResult();
        if (lines.isEmpty()) {
            return null;
        }
        List<String> columnNames = NablarchTestUtils.trimTailCopy(lines.get(0));
        if (columnNames.isEmpty() || new HeaderLine(columnNames).getEffectiveColumnNames().length > 0) {
            return null;
        }
        List<List<String>> rows = new ArrayList<>(lines.size() - 1);
        for (int r = 1; r < lines.size(); r++) {
            List<String> line = lines.get(r);
            List<String> row = new ArrayList<>(columnNames.size());
            for (int c = 0; c < columnNames.size(); c++) {
                row.add(c < line.size() ? line.get(c) : "");
            }
            rows.add(row);
        }
        return new MarkerOnlyBlock(columnNames, rows);
    }

    /**
     * ブロックの識別子を、本体の器が持つ形へ揃える。
     * テーブル名は本体の {@link TableData} が trim して大文字化するため、同じ正規化を掛ける。
     *
     * @param type       データタイプ
     * @param identifier 識別子
     * @return 揃えた識別子
     */
    private static String normalizeIdentifier(DataType type, String identifier) {
        switch (type) {
            case SETUP_TABLE_DATA:
            case EXPECTED_TABLE_DATA:
            case EXPECTED_COMPLETED:
                return identifier.trim().toUpperCase();
            default:
                return identifier;
        }
    }

    /**
     * マーカー行の先頭セルから、{@code [ ]} を外したグループ ID（無指定は空文字）を切り出す
     * （{@link GroupIdNotation}）。
     * {@code =} を含まない場合はマーカー行でないとみなす。
     *
     * @param type      先頭セルから判定済みのデータタイプ（{@link DataType#DEFAULT} 以外）
     * @param firstCell マーカー行の先頭セル
     * @return グループ ID（無指定は空文字）。マーカー行でなければ {@code null}
     */
    private static String markerGroupId(DataType type, String firstCell) {
        String afterName = firstCell.substring(type.getName().length());
        int eq = afterName.indexOf('=');
        if (eq < 0) {
            return null;
        }
        String marker = afterName.substring(0, eq);
        int last = marker.length() - 1;
        if (last > 0 && marker.charAt(0) == '[' && marker.charAt(last) == ']') {
            return marker.substring(1, last);
        }
        return marker;
    }

    /**
     * マーカー行の先頭セルのグループ ID に {@code =} が含まれるかを判定する。{@code [} で始まり、最初の {@code ]=}
     * より前に {@code =} がある場合（{@code SETUP_TABLE[a=b]=FOO}・{@code SETUP_TABLE[a=b]]=X}）である。
     *
     * <p>
     * 本体は、グループで読むとき、{@code データタイプ[g]=} で始まるかを前方一致で比べるので、先頭セルの中の
     * {@code ]=} のどれかで区切った {@code g} を指定されれば、このブロックを読む。2 つ目以降の {@code ]=} で
     * 区切った {@code g} には必ず {@code =} が入る（禁止値）ので、最初の {@code ]=} より前を正しいグループ ID と
     * みなす。グループで読むデータタイプ（テーブル・ファイル、およびリクエスト単体テストでの
     * 同期応答メッセージ送信の電文）では、本体は、グループ ID（{@code a=b} など）で問い合わせたときにこのブロックを
     * 読む（識別子は最初の {@code =} より後ろになる）。一方、変換ツールは最初の {@code =} で切ってグループ ID を
     * 読むため、ブロックを落とす。
     * 識別子で読むデータタイプ（{@code LIST_MAP}・{@code MESSAGE}）は、本体も変換ツールも最初の {@code =} より後ろを
     * 識別子として読むので食い違わないが、グループ ID に {@code =} を含む値は禁止されている（YAML 形式では
     * スキーマが拒否する）ので、同じく止める。
     * {@code ]=} を含まない崩れた形（{@code SETUP_TABLE[g1=USERS}）は、本体のグループの問い合わせ
     * （{@code データタイプ[グループID]=}）と前方一致しないので本体も読まず、止めない。
     * </p>
     *
     * @param type      先頭セルから判定済みのデータタイプ（{@link DataType#DEFAULT} 以外）
     * @param firstCell マーカー行の先頭セル
     * @return グループ ID に {@code =} が含まれる場合は {@code true}
     */
    private static boolean groupIdContainsEquals(DataType type, String firstCell) {
        String afterName = firstCell.substring(type.getName().length());
        int close = afterName.indexOf("]=");
        return afterName.startsWith("[") && close > 0 && afterName.substring(1, close).indexOf('=') >= 0;
    }

    /**
     * 送信同期メッセージの本文（固定長ファイル）をグループ単位で収集する。
     * 本体の {@link GroupMessageParser} は結果を {@link MessagePool} に包み本文を取り出せないため、
     * 同じ構成で本文をそのまま返す。
     */
    private static final class SendSyncBodyCollector extends GroupDataParsingTemplate<List<FixedLengthFile>> {

        /** 解析を委譲する送信同期メッセージパーサ */
        private final SendSyncMessageParser delegate;

        /**
         * コンストラクタ。
         *
         * @param reader       テストデータリーダ
         * @param interpreters 値に掛けるインタープリタ列
         * @param targetType   対象データタイプ（送信系 4 種のいずれか）
         */
        SendSyncBodyCollector(TestDataReader reader, List<TestDataInterpreter> interpreters, DataType targetType) {
            // セルを解釈するのはこのテンプレート側であり、委譲先ではない。
            super(reader, interpreters, targetType);
            delegate = new SendSyncMessageParser(reader, interpreters, targetType);
        }

        @Override
        void onReadLine(List<String> line) {
            delegate.onReadLine(line);
        }

        @Override
        void onTargetTypeFound(List<String> line) {
            delegate.onTargetTypeFound(line);
        }

        @Override
        List<FixedLengthFile> getResult() {
            return delegate.getDelegate().getResult();
        }
    }

    /**
     * リソース内のマーカー行を走査してブロックヘッダを収集する。ブロック本体は解析しない。
     */
    private static final class HeaderCollector extends TestDataParsingTemplate<List<BlockHeader>> {

        /** 収集したヘッダ（記述順） */
        private final List<BlockHeader> headers = new ArrayList<>();

        /** グループ ID に {@code =} を含む最初のマーカー行の先頭セル（無ければ {@code null}） */
        private String groupIdWithEquals;

        /**
         * コンストラクタ。
         *
         * @param reader テストデータリーダ
         */
        HeaderCollector(TestDataReader reader) {
            super(reader, EMPTY_INTERPRETERS, DataType.DEFAULT);
        }

        @Override
        void parse(String id) {
            List<String> line;
            while ((line = readLine()) != null) {
                // 本体は引用符で囲んだマーカー行（セル全体を囲んだもの）も、囲みを外してマーカーとして読む。
                String first = interpret(line.get(0));
                DataType type = getDataType(first);
                if (type == DataType.DEFAULT) {
                    continue;
                }
                String groupId = markerGroupId(type, first);
                if (groupId == null) {
                    // マーカー行でない
                    continue;
                }
                if (groupIdWithEquals == null && groupIdContainsEquals(type, first)) {
                    groupIdWithEquals = first;
                }
                // 識別子も、解釈後の先頭セルから取り出す。
                String identifier = getTypeValue(Collections.singletonList(first));
                headers.add(new BlockHeader(type, groupId, identifier));
            }
        }

        // parse を上書きしているため、以下の抽象メソッドは使わない。
        @Override
        void onReadLine(List<String> line) {
            // ブロック本体は解析しない
        }

        @Override
        void onTargetTypeFound(List<String> line) {
            // 特定タイプを対象にしない
        }

        @Override
        boolean isTargetType(List<String> line, String id) {
            return false;
        }

        @Override
        boolean shouldStopOnNextOne() {
            return false;
        }

        @Override
        List<BlockHeader> getResult() {
            return headers;
        }
    }

    /**
     * 指定した 1 ブロックの生のボディ行を収集する。
     * <p>
     * {@link DataType#LIST_MAP} は本体 {@link ListMapParser} に合わせ、グループ ID を見ずに識別子だけで照合し、
     * 最初に見つけた 1 ブロックだけを読む。
     * </p>
     */
    private static final class BodyLineCollector extends TestDataParsingTemplate<List<List<String>>> {

        /** 対象データタイプ */
        private final DataType targetType;

        /** 対象グループ ID（{@code [ ]} を付けない値。無指定は空文字） */
        private final String targetGroupId;

        /** 対象識別子 */
        private final String targetIdentifier;

        /** 収集した生のボディ行（記述順） */
        private final List<List<String>> bodyLines = new ArrayList<>();

        /** 対象ブロックを読み終えたか（{@link DataType#LIST_MAP} は最初の 1 ブロックだけを読む） */
        private boolean finished = false;

        /** 対象ブロックを検出して収集中か */
        private boolean collecting = false;

        /** 行末の空セルを取り除くか */
        private final boolean trimTail;

        /** 先頭セルを解釈してからマーカー行かを判定するか（行をすでに解釈して読む場合は偽） */
        private final boolean interpretFirstCell;

        /**
         * コンストラクタ。
         *
         * @param reader           テストデータリーダ
         * @param interpreters     行のセルへ掛ける解釈クラス（原文で取り出すなら空）
         * @param targetType       対象データタイプ
         * @param targetGroupId    対象グループ ID（無指定は空文字）
         * @param targetIdentifier 対象識別子
         * @param trimTail         行末の空セルを取り除くなら真
         */
        BodyLineCollector(TestDataReader reader, List<TestDataInterpreter> interpreters, DataType targetType,
                          String targetGroupId, String targetIdentifier, boolean trimTail) {
            super(reader, interpreters, DataType.DEFAULT);
            this.targetType = targetType;
            this.targetGroupId = targetGroupId;
            this.targetIdentifier = normalizeIdentifier(targetType, targetIdentifier);
            this.trimTail = trimTail;
            this.interpretFirstCell = interpreters.isEmpty();
        }

        @Override
        void parse(String id) {
            List<String> line;
            while ((line = readLine()) != null) {
                // 行を解釈せずに読む（インタープリタが空の）ときだけ、先頭セルを解釈する。
                String first = interpretFirstCell ? interpret(line.get(0)) : line.get(0);
                DataType type = getDataType(first);
                if (type != DataType.DEFAULT) {
                    String groupId = markerGroupId(type, first);
                    if (groupId != null) {
                        // 新しいブロックの開始
                        if (collecting && targetType == DataType.LIST_MAP) {
                            finished = true;
                        }
                        // 識別子も、解釈後の先頭セルから取り出す。
                        String identifier = normalizeIdentifier(targetType, getTypeValue(Collections.singletonList(first)));
                        collecting = !finished
                                && type == targetType
                                && (targetType == DataType.LIST_MAP || groupId.equals(targetGroupId))
                                && identifier.equals(targetIdentifier);
                        continue; // マーカー行自体はボディに含めない
                    }
                }
                if (collecting) {
                    bodyLines.add(trimTail ? NablarchTestUtils.trimTailCopy(line) : new ArrayList<>(line));
                }
            }
        }

        // parse を上書きしているため、以下の抽象メソッドは使わない。
        @Override
        void onReadLine(List<String> line) {
            // parse を上書きしているため未使用
        }

        @Override
        void onTargetTypeFound(List<String> line) {
            // 特定タイプを対象にしない
        }

        @Override
        boolean isTargetType(List<String> line, String id) {
            return false;
        }

        @Override
        boolean shouldStopOnNextOne() {
            return false;
        }

        @Override
        List<List<String>> getResult() {
            return bodyLines;
        }
    }
}
