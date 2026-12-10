package nablarch.test.tool.converter.xls;

import static nablarch.test.tool.converter.xls.XlsFixture.blank;
import static nablarch.test.tool.converter.xls.XlsFixture.text;
import static org.hamcrest.CoreMatchers.containsString;
import static org.hamcrest.CoreMatchers.hasItem;
import static org.hamcrest.CoreMatchers.instanceOf;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.CoreMatchers.notNullValue;
import static org.hamcrest.CoreMatchers.nullValue;
import static org.hamcrest.CoreMatchers.sameInstance;
import static org.junit.Assert.assertThat;
import static org.junit.Assert.fail;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import nablarch.core.repository.SystemRepository;
import nablarch.test.core.reader.DataType;
import nablarch.test.core.reader.XlsParserAccessor;
import nablarch.test.tool.converter.DefaultDirectivesFixture;
import nablarch.test.tool.converter.model.FieldDef;
import nablarch.test.tool.converter.model.FileDataBlock;
import nablarch.test.tool.converter.model.ListMapBlock;
import nablarch.test.tool.converter.model.MessageDataBlock;
import nablarch.test.tool.converter.model.RecordLayout;
import nablarch.test.tool.converter.model.TableDataBlock;
import nablarch.test.tool.converter.model.TestDataBlock;
import nablarch.test.tool.converter.model.TestDataContainer;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/**
 * Excel→中間モデルの読み取りについて、データタイプ（{@link DataType} 14 種）・ブロックの種類
 * （{@code TestDataBlock} の具象 4 種）・中間モデルのフィールドと、件数のうち
 * ブロック内行数 0 件／ファイル内レコードレイアウト数 0 件・複数件を、
 * <b>実 {@code .xlsx} を入力に</b>固定するテスト。
 *
 * <p>
 * {@code XlsFormatReaderTest} は内部 Fake リーダに {@code List<List<String>>} の canned 行を
 * 与えるため、実セル → 文字列行の区間を通らない。本クラスは {@link XlsFixture} が POI で組み立てた
 * 実 {@code .xlsx} を本番配線の {@link XlsFormatReader}（{@code PoiXlsReader}）へ食わせる。
 * Excel 上の記法と入力値は {@code XlsFormatReaderTest}（および {@code RoundTripTest}）と揃えてあり、
 * 混在シート・送信同期の入力はほぼ同じである。違うのは<b>入力経路</b>（実 {@code .xlsx} → 本番配線）と
 * アサーション対象であって、記法そのものではない。
 * </p>
 *
 * <p>
 * 各テストの Javadoc には、そのテストが担保する観点（データタイプ・ブロックの具象クラス・
 * 中間モデルのフィールド・件数）を記す。
 * </p>
 *
 * <p>
 * <b>本クラスのアサーションは、記法どおりの Excel 形式のテストデータを中間モデルへ写す規則である。</b>
 * 値と構造は本体のパーサが読んだ結果をそのまま使うため、本体と同じ読み方になる。レコード種別を省略したセルは、
 * 中間モデル {@code RecordLayout} が定める省略時の表現 {@code null} になる。
 * </p>
 *
 * <p>
 * <b>本クラスが扱わない観点と理由:</b>
 * </p>
 * <table border="1">
 *   <caption>実 {@code .xlsx} 経路で到達不能な観点</caption>
 *   <tr><th>観点</th><th>扱い</th><th>理由</th></tr>
 *   <tr>
 *     <td>データタイプ {@code DEFAULT}</td><td>到達不能</td>
 *     <td>{@link XlsParserAccessor} の {@code HeaderCollector} が {@code DEFAULT} と判定した行を
 *         {@code continue} でスキップするため、ヘッダ一覧に {@code DEFAULT} のブロックが載らない。
 *         {@link XlsFormatReader#read} はヘッダ一覧の各要素しか見ないため、リーダ経路では
 *         {@code DEFAULT} のブロックが生成されない。</td>
 *   </tr>
 *   <tr>
 *     <td>{@code TestDataContainer.sections} の「空」「複数」</td><td>到達不能</td>
 *     <td>{@link XlsFormatReader#read} は必ず {@code Collections.singletonList(section)} を返すため
 *         常に 1 件。</td>
 *   </tr>
 *   <tr>
 *     <td>{@code FileDataBlock.directives} 空 ／ {@code MessageDataBlock.directives} 空</td>
 *     <td>到達不能</td>
 *     <td>本体 {@code DataFile} のコンストラクタが必ず {@code setDirective("file-type", getFileType())}
 *         を実行するため、Excel にディレクティブ行が 1 行も無くても空 Map にならない（値は器の既定値そのものであり、
 *         テスト実行時の解釈は変わらない）。根拠は {@link #readsExpectedFixedFileBlockWithOnlyInjectedDirectiveFromRealBook}
 *         （{@code FileDataBlock}）と {@link #readsAllFourSendSyncMessageTypesFromRealBook}（{@code MessageDataBlock}）
 *         がテストで示す。</td>
 *   </tr>
 *   <tr>
 *     <td>{@code RecordLayout.recordType} 省略（{@code null}）</td><td>到達可能</td>
 *     <td>空セルは {@code PoiXlsReader} が {@code ""} を返すが、{@link XlsFormatReader} が
 *         {@code null} へ直して中間モデルへ入れる。根拠は
 *         {@link #readsOmittedRecordTypeAsNullFromRealBook} がテストで示す。</td>
 *   </tr>
 *   <tr>
 *     <td>{@code RecordLayout.fields} 空</td><td>到達不能</td>
 *     <td>フィールドを 0 件にするには名前行を 1 列（レコード種別セルのみ）にするしかないが、本体
 *         {@code DataFileParser} が「{@code directive or data names row must have two columns at least.}」で
 *         弾く。根拠は
 *         {@code XlsFormatReaderInvalidInputTest#failsWhenFixedFileNameRowHasOnlyRecordTypeCellInRealBook}
 *         と {@code #failsWhenMessageNameRowHasOnlyRecordTypeCellInRealBook} がテストで示す
 *         （固定長とメッセージは経路が別のため 2 メソッドに分かれている）。</td>
 *   </tr>
 *   <tr>
 *     <td>{@code FieldDef.type} 省略（{@code null}）</td><td>到達不能</td>
 *     <td>型行が名前行より短いと {@code DataFileFragment#assertSameSizeAsNames} が、型セルが中間位置で
 *         空だと {@code BasicDataTypeMapping#convertToFrameworkExpression} が、それぞれ
 *         {@code IllegalArgumentException} を投げる。根拠は
 *         {@code XlsFormatReaderInvalidInputTest#failsWhenTypeRowIsShorterThanNameRowInRealBook} と
 *         {@code #failsWhenTypeCellIsBlankInMiddleOfTypeRowInRealBook} がテストで示す。</td>
 *   </tr>
 *   <tr>
 *     <td>コンテナ内セクション数「複数」</td><td>到達不能</td>
 *     <td>{@link XlsFormatReader#read} は {@code "ブック名/シート名"} の 1 シート単位 API であり、
 *         必ず 1 セクションだけを返す（{@code TestDataContainer.sections} と同じ根拠）。</td>
 *   </tr>
 * </table>
 *
 * <p>
 * なお {@code ColumnRowDataBlock.columnNames} 空は<b>本クラスで担保する</b>
 * （{@link #keepsMarkerOnlyColumnAndValuesInRealBook} ほか）。マーカー列だけのテーブルで到達でき、
 * 件数の観点（セクション内ブロック数／ブロック内行数／ファイル内レコードレイアウト数／
 * コンテナ内セクション数）のどれにも当たらないためである。
 * </p>
 *
 * <p>
 * <b>異常系は本クラスでは扱わない。</b>{@code XlsFormatReaderInvalidInputTest} が、
 * 壊れた入力・欠けた入力に対する例外と継続時の結果を固定する。
 * </p>
 *
 * @author kiyobot
 */
public class XlsFormatReaderRealFileTest {

    /** フィクスチャの既定ブック名。 */
    private static final String BOOK = "realBook";

    /** フィクスチャの既定シート名。 */
    private static final String SHEET = "sheet1";

    /**
     * フィクスチャ {@code .xlsx} の出力先。
     *
     * <p>
     * {@link TemporaryFolder} はテストメソッドごとに別ディレクトリを与えるため、全メソッドが同じ
     * ブック名を使ってもファイルパスは衝突しない。
     * </p>
     */
    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    // ------------------------------------------------------------------ helpers

    /**
     * 既定のブック名・シート名でフィクスチャの組み立てを開始する。
     *
     * @return フィクスチャビルダ
     */
    private static XlsFixture book() {
        return XlsFixture.book(BOOK).sheet(SHEET);
    }

    /**
     * フィクスチャ {@code .xlsx} の出力先ディレクトリ。読み書きとも本メソッドだけを使う。
     *
     * @return ディレクトリ
     */
    private Path dir() {
        return folder.getRoot().toPath();
    }

    /**
     * 既定のブック／シートを実 {@link XlsFormatReader} で読む。
     *
     * @return 中間モデル
     */
    private TestDataContainer read() {
        return read(BOOK, SHEET);
    }

    /**
     * 指定のブック／シートを実 {@link XlsFormatReader} で読む。
     *
     * @param bookName  ブック名
     * @param sheetName シート名
     * @return 中間モデル
     */
    private TestDataContainer read(String bookName, String sheetName) {
        return new XlsFormatReader().read(dir().toString(), bookName + "/" + sheetName);
    }

    /**
     * 既定のブック／シートを読み、唯一のセクションのブロック一覧を返す。
     *
     * @return ブロック一覧
     */
    private List<TestDataBlock> blocks() {
        TestDataContainer container = read();
        assertThat("セクション数", container.getSections().size(), is(1));
        return container.getSections().get(0).getBlocks();
    }

    /**
     * 既定のブック／シートを読み、唯一のブロックが期待する実装クラスであることを確かめて返す。
     *
     * <p>
     * 素キャスト（失敗時に {@code ClassCastException} しか出ない）を避け、どのクラスが来たかが
     * 失敗メッセージに出るようにするためのヘルパ。
     * </p>
     *
     * @param <T>      期待する実装クラス
     * @param expected 期待する実装クラス
     * @return 唯一のブロック
     */
    private <T extends TestDataBlock> T onlyBlock(Class<T> expected) {
        List<TestDataBlock> blocks = blocks();
        assertThat("ブロック数", blocks.size(), is(1));
        TestDataBlock block = blocks.get(0);
        assertThat("唯一のブロックの実装クラス", block, is(instanceOf(expected)));
        return expected.cast(block);
    }

    /**
     * レコードレイアウトのフィールド名を並び順に取り出す。
     *
     * @param record レコードレイアウト
     * @return フィールド名一覧
     */
    private static List<String> fieldNames(RecordLayout record) {
        List<String> names = new ArrayList<>();
        for (FieldDef field : record.getFields()) {
            names.add(field.getName());
        }
        return names;
    }

    // ------------------------------------------------------------------ データタイプ テーブル系・LIST_MAP

    /**
     * Given: グループ ID を持たない {@code SETUP_TABLE} ブロック 1 件を含む実 {@code .xlsx}。
     * When : 実 {@code .xlsx} を {@code read}。
     * Then : {@link TableDataBlock} が生成され、データタイプ・識別子・列名・行が入る。
     *        グループ ID は省略時の表現である空文字になる。
     *
     * <p>担保する観点: {@code SETUP_TABLE}／{@code TableDataBlock}／{@code TestDataBlock.dataType}／
     * {@code TestDataBlock.groupId}（省略）／{@code TestDataBlock.identifier}／
     * {@code ColumnRowDataBlock.columnNames}（非空）／{@code ColumnRowDataBlock.rows}（非空）。</p>
     */
    @Test
    public void readsSetupTableBlockFromRealBook() {
        // Given
        book().row(text("SETUP_TABLE=USERS"))
                .row(text("USER_ID"), text("AGE"))
                .row(text("U1"), text("20"))
                .row(text("U2"), text("30"))
                .writeTo(dir());

        // When
        TableDataBlock table = onlyBlock(TableDataBlock.class);

        // Then
        assertThat(table.getDataType(), is(DataType.SETUP_TABLE_DATA));
        assertThat(table.getGroupId(), is(""));
        assertThat(table.getIdentifier(), is("USERS"));
        assertThat(table.getColumnNames(), is(Arrays.asList("USER_ID", "AGE")));
        assertThat(table.getRows(), is(Arrays.asList(
                Arrays.asList("U1", "20"),
                Arrays.asList("U2", "30"))));
    }

    /**
     * Given: 版面のグループ ID {@code [g1]} を持つ {@code EXPECTED_TABLE} ブロックを含む実 {@code .xlsx}。
     * When : 実 {@code .xlsx} を {@code read}。
     * Then : データタイプが {@code EXPECTED_TABLE_DATA}、グループ ID が<b>生値</b>（角括弧を外した {@code g1}）で入る。
     *
     * <p>担保する観点: {@code EXPECTED_TABLE}／{@code TestDataBlock.groupId}（値あり）。</p>
     */
    @Test
    public void readsExpectedTableBlockWithGroupIdFromRealBook() {
        // Given
        book().row(text("EXPECTED_TABLE[g1]=ROLES"))
                .row(text("ROLE_NAME"))
                .row(text("admin"))
                .writeTo(dir());

        // When
        TableDataBlock table = onlyBlock(TableDataBlock.class);

        // Then
        assertThat(table.getDataType(), is(DataType.EXPECTED_TABLE_DATA));
        assertThat(table.getGroupId(), is("g1"));
        assertThat(table.getIdentifier(), is("ROLES"));
        assertThat(table.getRows(), is(Arrays.asList(Arrays.asList("admin"))));
    }

    /**
     * Given: {@code EXPECTED_COMPLETE_TABLE} マーカー（{@code DataType#EXPECTED_COMPLETED} の記法名）を
     *        持つ実 {@code .xlsx}。
     * When : 実 {@code .xlsx} を {@code read}。
     * Then : データタイプ {@code EXPECTED_COMPLETED} の {@link TableDataBlock} が生成される。
     *
     * <p>担保する観点: {@code EXPECTED_COMPLETE_TABLE}。</p>
     */
    @Test
    public void readsExpectedCompletedTableBlockFromRealBook() {
        // Given
        book().row(text("EXPECTED_COMPLETE_TABLE=DEPTS"))
                .row(text("DEPT_ID"))
                .row(text("D1"))
                .writeTo(dir());

        // When
        TableDataBlock table = onlyBlock(TableDataBlock.class);

        // Then
        assertThat(table.getDataType(), is(DataType.EXPECTED_COMPLETED));
        assertThat(table.getIdentifier(), is("DEPTS"));
        assertThat(table.getRows(), is(Arrays.asList(Arrays.asList("D1"))));
    }

    /**
     * Given: {@code LIST_MAP} ブロック 1 件を含む実 {@code .xlsx}。
     * When : 実 {@code .xlsx} を {@code read}。
     * Then : {@link ListMapBlock} が生成され、列名が Excel の記述順（アルファベット順ではない）で入る。
     *
     * <p>担保する観点: {@code LIST_MAP}／{@code ListMapBlock}／{@code TestDataBlock.dataType}／
     * {@code TestDataBlock.identifier}／{@code ColumnRowDataBlock.columnNames}（非空）／
     * {@code ColumnRowDataBlock.rows}（非空）。</p>
     */
    @Test
    public void readsListMapBlockFromRealBook() {
        // Given: 列順は Z, A, M（アルファベット順なら A, M, Z になるはず）
        book().row(text("LIST_MAP=testShots"))
                .row(text("Z"), text("A"), text("M"))
                .row(text("z1"), text("a1"), text("m1"))
                .writeTo(dir());

        // When
        ListMapBlock listMap = onlyBlock(ListMapBlock.class);

        // Then
        assertThat(listMap.getDataType(), is(DataType.LIST_MAP));
        assertThat(listMap.getGroupId(), is(""));
        assertThat(listMap.getIdentifier(), is("testShots"));
        assertThat(listMap.getColumnNames(), is(Arrays.asList("Z", "A", "M")));
        assertThat(listMap.getRows(), is(Arrays.asList(Arrays.asList("z1", "a1", "m1"))));
    }

    // ------------------------------------------------------------------ 中間モデルのフィールド マーカーカラムだけのブロック

    /**
     * Given: マーカー列 {@code [no]} だけを持つ（データ列が 1 つも無い）{@code SETUP_TABLE} の実 {@code .xlsx}。
     * When : 実 {@code .xlsx} を {@code read}。
     * Then : マーカー列の名前と各行の値が保たれる。
     *
     * <p>
     * 担保する観点: {@code ColumnRowDataBlock.columnNames}（空）。件数の観点（セクション内ブロック数／
     * ブロック内行数／ファイル内レコードレイアウト数／コンテナ内セクション数）に「列名 0 件」に対応する
     * ものは無いため、本クラスで担保する。
     * </p>
     *
     * <p>
     * <b>カラム名の行がマーカーカラムだけのブロックは、マーカーカラムとその値を保つ</b>。
     * 各エントリはフィールドを持たないが、テストショット一覧と行の順序で対応付ける用途では
     * エントリの数と並びが意味を持つためである。
     * </p>
     *
     * <p>
     * 本体の読みを正解にした担保は {@code XlsMarkerOnlyBlockTest} にある。本テストは
     * 実 {@code .xlsx} 起点で、中間モデルのフィールドへの入り方として版面の見え方を固定する。
     * </p>
     */
    @Test
    public void keepsMarkerOnlyColumnAndValuesInRealBook() {
        // Given
        book().row(text("SETUP_TABLE=T"))
                .row(text("[no]"))
                .row(text("1"))
                .row(text("2"))
                .writeTo(dir());

        // When
        TableDataBlock table = onlyBlock(TableDataBlock.class);

        // Then
        assertThat("マーカー列だけのブロックはマーカー列を保つ",
                table.getColumnNames(), is(Arrays.asList("[no]")));
        assertThat("各行の値も保つ", table.getRows(),
                is(Arrays.asList(Arrays.asList("1"), Arrays.asList("2"))));
    }

    /**
     * Given: マーカー列 {@code [no]} だけを持つ {@code LIST_MAP} の実 {@code .xlsx}。
     * When : 実 {@code .xlsx} を {@code read}。
     * Then : テーブル系と同じくマーカー列の名前と値が保たれる（経路が別なので個別に固定する）。
     *
     * <p>担保する観点: {@code ColumnRowDataBlock.columnNames}（空。{@link ListMapBlock} 側の経路）。</p>
     */
    @Test
    public void keepsMarkerOnlyColumnAndValuesInListMapInRealBook() {
        // Given
        book().row(text("LIST_MAP=lm"))
                .row(text("[no]"))
                .row(text("1"))
                .writeTo(dir());

        // When
        ListMapBlock listMap = onlyBlock(ListMapBlock.class);

        // Then
        assertThat("マーカー列だけのブロックはマーカー列を保つ",
                listMap.getColumnNames(), is(Arrays.asList("[no]")));
        assertThat("各行の値も保つ", listMap.getRows(), is(Arrays.asList(Arrays.asList("1"))));
    }

    // ------------------------------------------------------------------ データタイプ ファイル系

    /**
     * Given: ディレクティブ行・レコード種別・型行・長さ行を持つ {@code SETUP_FIXED} ブロックの
     *        実 {@code .xlsx}。
     * When : 実 {@code .xlsx} を {@code read}。
     * Then : {@link FileDataBlock}（{@code FIXED}）が生成され、ディレクティブ・レコードレイアウト・
     *        フィールド定義・値行が入る。ディレクティブには Excel に書いた {@code text-encoding} に加え、
     *        本体器が既定で注入する {@code file-type} が現れる。
     *
     * <p>
     * 担保する観点: {@code SETUP_FIXED}／{@code FileDataBlock}／ファイル種別（FIXED）／{@code FileDataBlock.directives}（非空）／
     * {@code FileDataBlock.records}（非空）／{@code RecordLayout.recordType}（値あり）／
     * {@code RecordLayout.fields}（非空）／{@code RecordLayout.rows}（非空）／{@code FieldDef.name}／
     * {@code FieldDef.type}（値あり）／{@code FieldDef.length}（値あり）。
     * </p>
     */
    @Test
    public void readsSetupFixedFileBlockFromRealBook() {
        // Given
        book().row(text("SETUP_FIXED=test.dat"))
                .row(text("text-encoding"), text("UTF-8"))
                .row(text("data"), text("field1"), text("field2"))
                .row(blank(), text("半角英字"), text("半角英字"))
                .row(blank(), text("10"), text("5"))
                .row(blank(), text("abc"), text("de"))
                .writeTo(dir());

        // When
        FileDataBlock file = onlyBlock(FileDataBlock.class);

        // Then
        assertThat(file.getDataType(), is(DataType.SETUP_FIXED));
        assertThat(file.getIdentifier(), is("test.dat"));
        assertThat(file.getFileType(), is(FileDataBlock.FileType.FIXED));
        assertThat(file.getDirectives().get("text-encoding"), is("UTF-8"));
        // Excel に書いていない file-type が器の既定値として現れる（値は既定値そのものなので実行時の解釈は変わらない）。
        assertThat(file.getDirectives().get("file-type"), is("Fixed"));
        assertDirectiveCount(file.getDirectives(), 2);

        assertThat("レコードレイアウト数", file.getRecords().size(), is(1));
        RecordLayout record = file.getRecords().get(0);
        assertThat(record.getRecordType(), is("data"));
        assertThat(fieldNames(record), is(Arrays.asList("field1", "field2")));
        // 型・長さは生行の原文（器が正規化した FW シンボル・実バイト長ではない）
        assertThat(record.getFields().get(0).getType(), is("半角英字"));
        assertThat(record.getFields().get(0).getLength(), is("10"));
        assertThat(record.getFields().get(1).getLength(), is("5"));
        assertThat(record.getRows(), is(Arrays.asList(Arrays.asList("abc", "de"))));
    }

    /**
     * Given: 長さ行に省略記法 {@code -} を含む {@code SETUP_FIXED} ブロックの実 {@code .xlsx}。
     * When : 実 {@code .xlsx} を {@code read}。
     * Then : 器は {@code -} を実バイト長（この入力なら {@code 4}）へ正規化するが、中間モデルには
     *        <b>生行の原文 {@code "-"}</b> が入る。
     *
     * <p>
     * 担保する観点: {@code FieldDef.length}（値あり・省略記法 {@code -}）。原文復元ロジック
     * （{@link XlsFormatReader} が生行から型・長さ・レコード種別を取り直す経路）は
     * {@code -} のケースこそが要であり、それを実 {@code .xlsx} 入力で通す唯一のテストである
     * （Fake リーダ経路の {@code XlsFormatReaderTest#readRestoresOriginalRecordTypeTypeAndOmittedLengthFromRawLines}
     * と同じ入力を実ファイル経路で通し直したもの）。
     * </p>
     */
    @Test
    public void readsOmittedFieldLengthNotationFromRealBook() {
        // Given: f1 の長さは省略記法 "-"（値 "abcd" から器が 4 を導出する）
        book().row(text("SETUP_FIXED=om.dat"))
                .row(text("text-encoding"), text("UTF-8"))
                .row(text("rt"), text("f1"), text("f2"))
                .row(blank(), text("半角英字"), text("半角英字"))
                .row(blank(), text("-"), text("5"))
                .row(blank(), text("abcd"), text("xy"))
                .writeTo(dir());

        // When
        FileDataBlock file = onlyBlock(FileDataBlock.class);

        // Then
        RecordLayout record = file.getRecords().get(0);
        assertThat(record.getRecordType(), is("rt"));
        assertThat(fieldNames(record), is(Arrays.asList("f1", "f2")));
        assertThat("長さ省略記法は原文のまま（器が上書きする実バイト長 \"4\" ではない）",
                record.getFields().get(0).getLength(), is("-"));
        assertThat(record.getFields().get(1).getLength(), is("5"));
        assertThat(record.getFields().get(0).getType(), is("半角英字"));
        assertThat(record.getRows(), is(Arrays.asList(Arrays.asList("abcd", "xy"))));
    }

    /**
     * Given: 文字コードの行を書かず、長さを {@code -} と書いた {@code SETUP_FIXED} と {@code MESSAGE} の
     *        実 {@code .xlsx}。システムリポジトリの {@code defaultDirectives} は、文字コードを含まない
     *        （{@code record-separator} だけ）。
     * When : 実 {@code .xlsx} を {@code read}。
     * Then : 読み込みが例外にならず、長さは原文の {@code -} のまま、値も書いたとおりに入る。
     *        ディレクティブは {@code file-type} だけで、読むときに置いた仮の文字コードは出ない。
     *        読み終わると、システムリポジトリの既定のディレクティブは読む前の値に戻る。
     *
     * <p>
     * 担保する観点: 文字コードをプロジェクトの既定のディレクティブに任せたブロックでも、長さが {@code -} の
     * フィールドを読めること（本体は、このフィールドのバイト長をブロックの文字コードで求めるため、文字コードが
     * 無いと止まる）。
     * </p>
     */
    @Test
    public void readsOmittedFieldLengthWithoutTextEncodingFromRealBook() {
        // Given
        book().row(text("SETUP_FIXED=om.dat"))
                .row(text("rt"), text("f1"))
                .row(blank(), text("半角英字"))
                .row(blank(), text("-"))
                .row(blank(), text("abcd"))
                .row(text("MESSAGE=msg"))
                .row(text("requestId"), text("RM01"))
                .row(text("no"), text("body"))
                .row(blank(), text("半角"))
                .row(blank(), text("-"))
                .row(text("1"), text("<a>1</a>"))
                .writeTo(dir());

        Map<String, String> placed = Collections.singletonMap("record-separator", "CRLF");
        Object previous = DefaultDirectivesFixture.putDefaultDirectives(placed);
        try {
            // When
            List<TestDataBlock> blocks = blocks();

            // Then
            assertThat("ブロック数", blocks.size(), is(2));
            FileDataBlock file = (FileDataBlock) blocks.get(0);
            assertThat(file.getRecords().get(0).getFields().get(0).getLength(), is("-"));
            assertThat(file.getRecords().get(0).getRows(), is(Arrays.asList(Arrays.asList("abcd"))));
            assertThat(file.getDirectives().get("file-type"), is("Fixed"));
            assertDirectiveCount(file.getDirectives(), 1);
            MessageDataBlock message = (MessageDataBlock) blocks.get(1);
            assertThat(message.getRecords().get(0).getFields().get(0).getLength(), is("-"));
            assertThat(message.getRecords().get(0).getRows(), is(Arrays.asList(Arrays.asList("<a>1</a>"))));
            assertThat(message.getDirectives().get("file-type"), is("Fixed"));
            assertDirectiveCount(message.getDirectives(), 1);
            assertThat("既定のディレクティブは読む前の値に戻る",
                    SystemRepository.getObject("defaultDirectives"), is(sameInstance((Object) placed)));
        } finally {
            DefaultDirectivesFixture.restoreDefaultDirectives(previous);
        }
    }

    /**
     * Given: ディレクティブ行を 1 行も持たない {@code EXPECTED_FIXED} ブロックの実 {@code .xlsx}。
     * When : 実 {@code .xlsx} を {@code read}。
     * Then : データタイプ {@code EXPECTED_FIXED} の {@link FileDataBlock} が生成される。
     *        ディレクティブ行が無くてもディレクティブは空にならず、器が注入する {@code file-type} だけを持つ。
     *
     * <p>
     * 担保する観点: {@code EXPECTED_FIXED}／{@code FileDataBlock.directives}（非空。「空 Map」が到達不能で
     * あることの根拠でもある。
     * 本体 {@code DataFile} のコンストラクタが必ず {@code setDirective("file-type", getFileType())} を
     * 実行するため、Excel 由来のディレクティブ行が 0 行でも空 Map にならない）。
     * </p>
     */
    @Test
    public void readsExpectedFixedFileBlockWithOnlyInjectedDirectiveFromRealBook() {
        // Given: 名前行は「レコード種別 rec ＋ フィールド名 f1」（[g1] 等のグループ ID とは無関係）
        book().row(text("EXPECTED_FIXED=expected.dat"))
                .row(text("rec"), text("f1"))
                .row(blank(), text("半角英字"))
                .row(blank(), text("3"))
                .row(blank(), text("xyz"))
                .writeTo(dir());

        // When
        FileDataBlock file = onlyBlock(FileDataBlock.class);

        // Then
        assertThat(file.getDataType(), is(DataType.EXPECTED_FIXED));
        assertThat(file.getIdentifier(), is("expected.dat"));
        assertThat(file.getFileType(), is(FileDataBlock.FileType.FIXED));
        assertThat(file.getDirectives().get("file-type"), is("Fixed"));
        assertDirectiveCount(file.getDirectives(), 1);
        assertThat(file.getRecords().get(0).getRecordType(), is("rec"));
        assertThat(fieldNames(file.getRecords().get(0)), is(Arrays.asList("f1")));
        assertThat(file.getRecords().get(0).getRows(), is(Arrays.asList(Arrays.asList("xyz"))));
    }

    /**
     * Given: 長さ行を持たない {@code SETUP_VARIABLE} ブロックの実 {@code .xlsx}。
     * When : 実 {@code .xlsx} を {@code read}。
     * Then : {@link FileDataBlock}（{@code VARIABLE}）が生成され、長さは省略時の表現である
     *        {@code null} になる。
     *
     * <p>担保する観点: {@code SETUP_VARIABLE}／ファイル種別（VARIABLE）／{@code FieldDef.length}（省略＝{@code null}）。</p>
     */
    @Test
    public void readsSetupVariableFileBlockWithoutFieldLengthFromRealBook() {
        // Given
        book().row(text("SETUP_VARIABLE=in.csv"))
                .row(text("data"), text("f1"))
                .row(blank(), text("半角英字"))
                .row(blank(), text("val"))
                .writeTo(dir());

        // When
        FileDataBlock file = onlyBlock(FileDataBlock.class);

        // Then
        assertThat(file.getDataType(), is(DataType.SETUP_VARIABLE));
        assertThat(file.getFileType(), is(FileDataBlock.FileType.VARIABLE));
        RecordLayout record = file.getRecords().get(0);
        assertThat(record.getFields().get(0).getName(), is("f1"));
        assertThat(record.getFields().get(0).getType(), is("半角英字"));
        assertThat(record.getFields().get(0).getLength(), is(nullValue()));
        assertThat(record.getRows(), is(Arrays.asList(Arrays.asList("val"))));
    }

    /**
     * Given: グループ ID {@code [g2]} と {@code record-separator} ディレクティブを持つ
     *        {@code EXPECTED_VARIABLE} ブロックの実 {@code .xlsx}。
     * When : 実 {@code .xlsx} を {@code read}。
     * Then : データタイプ {@code EXPECTED_VARIABLE} の {@link FileDataBlock}（{@code VARIABLE}）が生成され、
     *        {@code record-separator} はシンボル {@code CRLF} へ逆正規化された値で入る。
     *        器が既定値として注入する {@code field-separator} は、Excel に書いていないため現れない。
     *
     * <p>担保する観点: {@code EXPECTED_VARIABLE}／{@code TestDataBlock.groupId}（値あり）／
     * {@code FileDataBlock.directives}（非空）。</p>
     */
    @Test
    public void readsExpectedVariableFileBlockWithGroupIdFromRealBook() {
        // Given
        book().row(text("EXPECTED_VARIABLE[g2]=out.csv"))
                .row(text("record-separator"), text("CRLF"))
                .row(text("data"), text("f1"))
                .row(blank(), text("半角英字"))
                .row(blank(), text("val"))
                .writeTo(dir());

        // When
        FileDataBlock file = onlyBlock(FileDataBlock.class);

        // Then
        assertThat(file.getDataType(), is(DataType.EXPECTED_VARIABLE));
        assertThat(file.getGroupId(), is("g2"));
        assertThat(file.getIdentifier(), is("out.csv"));
        assertThat(file.getFileType(), is(FileDataBlock.FileType.VARIABLE));
        assertThat(file.getDirectives().get("record-separator"), is("CRLF"));
        // file-type は書いていなくても現れる（器がファイルの種類から必ず設定し、変換ツールも残すため）。
        // field-separator は書いていないため現れない（出力すると、実行時にプロジェクトの既定値を上書きしてしまう）。
        assertThat(file.getDirectives().get("file-type"), is("Variable"));
        assertThat(file.getDirectives().containsKey("field-separator"), is(false));
        assertDirectiveCount(file.getDirectives(), 2);
    }

    /**
     * Given: システムリポジトリに既定のディレクティブ（{@code defaultDirectives}・{@code fixedLengthDirectives}・
     *        {@code variableLengthDirectives}）を置く。実 {@code .xlsx} には、{@code text-encoding} だけを書いた
     *        {@code SETUP_FIXED}、{@code field-separator} だけを書いた {@code SETUP_VARIABLE}、
     *        ディレクティブを書かない {@code MESSAGE} と {@code RESPONSE_BODY_MESSAGES} を並べる。
     * When : 実 {@code .xlsx} を {@code read}。
     * Then : どのブロックのディレクティブも、書いたものと {@code file-type} だけになる。
     *        既定のディレクティブと同じ名前を書いた場合も、値は既定値ではなく、書いた値になる。
     *
     * <p>
     * 担保する観点: 本体が取り込む既定のディレクティブを、ブロックに書かれた値として出力しないこと（出力すると、
     * テストの実行時にプロジェクトの既定値に従うはずだったブロックが、変換したときの値で読まれてしまう）。
     * ファイル系・{@code MESSAGE}・送信同期の 3 つの経路を通す。
     * </p>
     *
     * <p>
     * {@code defaultDirectives} は、読むあいだ仮の文字コードだけに置き換わる（{@code ProvisionalTextEncoding}）。
     * そのため、このテストで置く {@code defaultDirectives}（{@code Windows-31J}）は本体に届かない。
     * {@code text-encoding} を書いていないブロックで出力に出ないことを確かめているのは、既定値
     * （{@code Windows-31J}）ではなく仮の文字コード（{@code UTF-8}）である。
     * 書く {@code text-encoding} は、仮の文字コードとも既定値とも違う {@code EUC-JP} にして、書いた値が優先される
     * ことを確かめる。
     * </p>
     */
    @Test
    public void readsOnlyWrittenDirectivesEvenWhenRepositoryHasDefaultDirectives() {
        // Given
        Map<String, Object> previous = DefaultDirectivesFixture.put();
        try {
            book().row(text("SETUP_FIXED=f.dat"))
                    .row(text("text-encoding"), text("EUC-JP"))
                    .row(text("data"), text("f1"))
                    .row(blank(), text("半角英字"))
                    .row(blank(), text("3"))
                    .row(blank(), text("abc"))
                    .row(text("SETUP_VARIABLE=v.csv"))
                    .row(text("field-separator"), text(";"))
                    .row(text("data"), text("f1"))
                    .row(blank(), text("半角英字"))
                    .row(blank(), text("abc"))
                    .row(text("MESSAGE=msg"))
                    .row(text("requestId"), text("RM01"))
                    .row(text("no"), text("f1"))
                    .row(blank(), text("半角英字"))
                    .row(blank(), text("3"))
                    .row(text("1"), text("abc"))
                    .row(text("RESPONSE_BODY_MESSAGES[g]=RM02"))
                    .row(text("no"), text("f1"))
                    .row(blank(), text("半角英字"))
                    .row(blank(), text("3"))
                    .row(text("1"), text("abc"))
                    .writeTo(dir());

            // When
            List<TestDataBlock> blocks = blocks();

            // Then
            assertThat("ブロック数", blocks.size(), is(4));
            Map<String, String> fixed = ((FileDataBlock) blocks.get(0)).getDirectives();
            assertThat(fixed.get("text-encoding"), is("EUC-JP"));
            assertThat(fixed.get("file-type"), is("Fixed"));
            assertDirectiveCount(fixed, 2);
            Map<String, String> variableDirectives = ((FileDataBlock) blocks.get(1)).getDirectives();
            assertThat(variableDirectives.get("field-separator"), is(";"));
            assertThat(variableDirectives.get("file-type"), is("Variable"));
            assertDirectiveCount(variableDirectives, 2);
            MessageDataBlock message = (MessageDataBlock) blocks.get(2);
            assertThat(message.getDirectives().get("file-type"), is("Fixed"));
            assertDirectiveCount(message.getDirectives(), 1);
            assertThat(message.getFwHeaderFields().get("requestId"), is("RM01"));
            MessageDataBlock sendSync = (MessageDataBlock) blocks.get(3);
            assertThat(sendSync.getDataType(), is(DataType.RESPONSE_BODY_MESSAGES));
            assertThat(sendSync.getDirectives().get("file-type"), is("Fixed"));
            assertDirectiveCount(sendSync.getDirectives(), 1);
        } finally {
            DefaultDirectivesFixture.restore(previous);
        }
    }

    /**
     * Given: システムリポジトリに既定のディレクティブを置く。実 {@code .xlsx} には、ディレクティブ名を
     *        引用符で囲んで書いた {@code SETUP_FIXED}（{@code "text-encoding"}）を置く。
     * When : 実 {@code .xlsx} を {@code read}。
     * Then : 本体と同じく引用符を外した名前で読み、書いたディレクティブとして出力される。
     *
     * <p>
     * 担保する観点: 書かれたディレクティブの名前を、本体と同じく解釈したセルで判定すること。
     * 生のセルで判定すると、引用符で囲んだ名前が書かれていないとみなされ、書いた値が出力から消える。
     * </p>
     */
    @Test
    public void readsQuotedDirectiveNameAsWritten() {
        // Given
        Map<String, Object> previous = DefaultDirectivesFixture.put();
        try {
            book().row(text("SETUP_FIXED=f.dat"))
                    .row(text("\"text-encoding\""), text("UTF-8"))
                    .row(text("data"), text("f1"))
                    .row(blank(), text("半角英字"))
                    .row(blank(), text("3"))
                    .row(blank(), text("abc"))
                    .writeTo(dir());

            // When
            FileDataBlock file = onlyBlock(FileDataBlock.class);

            // Then
            assertThat(file.getDirectives().get("text-encoding"), is("UTF-8"));
            assertThat(file.getDirectives().get("file-type"), is("Fixed"));
            assertDirectiveCount(file.getDirectives(), 2);
        } finally {
            DefaultDirectivesFixture.restore(previous);
        }
    }

    /**
     * Given: 引用符で囲んだディレクティブ行（{@code "text-encoding"} と {@code UTF-8}）の値が、単一フィールドの
     *        フィールド名（{@code UTF-8}）と同じ {@code SETUP_FIXED} の実 {@code .xlsx}。
     * When : 実 {@code .xlsx} を {@code read}。
     * Then : ディレクティブ行を名前行と取り違えず、レコード種別・型・長さ・値は名前行から後を読み、
     *        {@code text-encoding} は書いたディレクティブとして出力される。
     *
     * <p>
     * 担保する観点: 名前行の判定でも、本体と同じく先頭セルを解釈してから設定行の名前と比べること。
     * 生のセルで比べると、引用符で囲んだディレクティブ行の値がフィールド名と同じとき、その行を名前行とみなしてしまう。
     * </p>
     */
    @Test
    public void doesNotTakeQuotedDirectiveRowForNameRow() {
        // Given
        book().row(text("SETUP_FIXED=f.dat"))
                .row(text("\"text-encoding\""), text("UTF-8"))
                .row(text("data"), text("UTF-8"))
                .row(blank(), text("半角英字"))
                .row(blank(), text("3"))
                .row(blank(), text("abc"))
                .writeTo(dir());

        // When
        FileDataBlock file = onlyBlock(FileDataBlock.class);

        // Then
        RecordLayout record = file.getRecords().get(0);
        assertThat(record.getRecordType(), is("data"));
        assertThat(record.getFields().get(0).getType(), is("半角英字"));
        assertThat(record.getFields().get(0).getLength(), is("3"));
        assertThat(record.getRows(), is(Arrays.asList(Arrays.asList("abc"))));
        assertThat(file.getDirectives().get("text-encoding"), is("UTF-8"));
        assertDirectiveCount(file.getDirectives(), 2);
    }

    /**
     * Given: システムリポジトリの {@code fixedLengthDirectives} に {@code record-separator} を置く。
     *        実 {@code .xlsx} には、ディレクティブを書かず、2 つ目のレコードの種別名を {@code record-separator}
     *        にした {@code SETUP_FIXED} を置く。
     * When : 実 {@code .xlsx} を {@code read}。
     * Then : ディレクティブは {@code file-type} だけになる。2 つ目のレコードの名前行は、書かれたディレクティブと
     *        みなさない。
     *
     * <p>
     * 担保する観点: 書かれたディレクティブを、最初の名前行より前の行からだけ集めること
     * （本体も、最初の名前行より後の行をディレクティブとして読まない）。
     * </p>
     */
    @Test
    public void readsDirectiveNamesOnlyBeforeFirstNameRow() {
        // Given
        Map<String, Object> previous = DefaultDirectivesFixture.put();
        try {
            book().row(text("SETUP_FIXED=f.dat"))
                    .row(text("header"), text("h1"))
                    .row(blank(), text("半角英字"))
                    .row(blank(), text("1"))
                    .row(blank(), text("a"))
                    .row(text("record-separator"), text("d1"))
                    .row(blank(), text("半角英字"))
                    .row(blank(), text("1"))
                    .row(blank(), text("b"))
                    .writeTo(dir());

            // When
            FileDataBlock file = onlyBlock(FileDataBlock.class);

            // Then
            assertThat("2 つ目のレコードも読まれている", file.getRecords().get(1).getRecordType(),
                    is("record-separator"));
            assertThat(file.getDirectives().get("file-type"), is("Fixed"));
            assertDirectiveCount(file.getDirectives(), 1);
        } finally {
            DefaultDirectivesFixture.restore(previous);
        }
    }

    // ------------------------------------------------------------------ データタイプ メッセージ系

    /**
     * Given: ディレクティブ行・FW 制御ヘッダ行・本文を持つ {@code MESSAGE} ブロックの実 {@code .xlsx}。
     * When : 実 {@code .xlsx} を {@code read}。
     * Then : {@link MessageDataBlock} が生成され、ディレクティブ・FW ヘッダ・本文レコードが入る。
     *        ディレクティブには Excel に書いた {@code text-encoding} に加え、器が注入する
     *        {@code file-type} が現れる（本文は固定長ファイルとして読まれるため）。
     *
     * <p>
     * 担保する観点: {@code MESSAGE}／{@code MessageDataBlock}／{@code MessageDataBlock.directives}（非空）／
     * {@code MessageDataBlock.fwHeaderFields}（非空）／{@code MessageDataBlock.records}（非空）／
     * {@code RecordLayout.recordType}（値あり）／
     * {@code RecordLayout.fields}（非空）／{@code RecordLayout.rows}（非空）／{@code FieldDef.name}／
     * {@code FieldDef.type}（値あり）／{@code FieldDef.length}（値あり）。
     * </p>
     */
    @Test
    public void readsMessageBlockFromRealBook() {
        // Given
        book().row(text("MESSAGE=msg1"))
                .row(text("text-encoding"), text("UTF-8"))
                .row(text("requestId"), text("R1"))
                .row(text("data"), text("body1"), text("body2"))
                .row(blank(), text("半角英字"), text("半角英字"))
                .row(blank(), text("10"), text("5"))
                .row(blank(), text("x"), text("y"))
                .writeTo(dir());

        // When
        MessageDataBlock message = onlyBlock(MessageDataBlock.class);

        // Then
        assertThat(message.getDataType(), is(DataType.MESSAGE));
        assertThat(message.getGroupId(), is(""));
        assertThat(message.getIdentifier(), is("msg1"));
        assertThat(message.getDirectives().get("text-encoding"), is("UTF-8"));
        // Excel に書いていない file-type が器の既定値として現れる（値は既定値そのものなので実行時の解釈は変わらない）。
        assertThat(message.getDirectives().get("file-type"), is("Fixed"));
        assertDirectiveCount(message.getDirectives(), 2);
        assertThat(message.getFwHeaderFields().get("requestId"), is("R1"));
        assertThat("FW 制御ヘッダの件数", message.getFwHeaderFields().size(), is(1));

        assertThat("レコードレイアウト数", message.getRecords().size(), is(1));
        RecordLayout record = message.getRecords().get(0);
        assertThat(record.getRecordType(), is("data"));
        assertThat(fieldNames(record), is(Arrays.asList("body1", "body2")));
        assertThat(record.getFields().get(0).getType(), is("半角英字"));
        assertThat(record.getFields().get(0).getLength(), is("10"));
        assertThat(record.getRows(), is(Arrays.asList(Arrays.asList("x", "y"))));
    }

    /**
     * Given: 送信同期メッセージ 4 種（要求ヘッダ／要求本文／応答ヘッダ／応答本文）を持つ実 {@code .xlsx}。
     *        識別子は 4 種それぞれ別（{@code RM01}〜{@code RM04}）にしてブロックの取り違えを検出可能にする。
     * When : 実 {@code .xlsx} を {@code read}。
     * Then : 4 種すべてが {@link MessageDataBlock} として生成され、データタイプ・グループ ID・識別子が
     *        1 対 1 で対応する。送信系に FW 制御ヘッダは無く {@code fwHeaderFields} は空 Map になるが、
     *        ディレクティブ行が 1 行も無くても {@code directives} は空にならず {@code {file-type=Fixed}} になる。
     *        要求ヘッダ 1 種については {@link #readsMessageBlockFromRealBook} と同水準まで内容を固定する。
     *
     * <p>担保する観点: {@code EXPECTED_REQUEST_HEADER_MESSAGES}／{@code EXPECTED_REQUEST_BODY_MESSAGES}／
     * {@code RESPONSE_HEADER_MESSAGES}／{@code RESPONSE_BODY_MESSAGES}／{@code TestDataBlock.groupId}（値あり）／
     * {@code TestDataBlock.identifier}／{@code MessageDataBlock.directives}（非空）／
     * {@code MessageDataBlock.fwHeaderFields}（空）／
     * {@code MessageDataBlock.records}（非空）／{@code RecordLayout.recordType}（値あり）／
     * {@code RecordLayout.fields}（非空）／{@code RecordLayout.rows}（非空）／{@code FieldDef.name}／
     * {@code FieldDef.type}（値あり）／{@code FieldDef.length}（値あり）。</p>
     *
     * <p>
     * この経路（{@code XlsFormatReader#readSendSyncBlocks}）は識別子に本体器の {@code DataFile#getPath()}
     * を使う独自経路であり、テーブル系・ファイル系とは別に固定する必要がある。
     * </p>
     *
     * <p>
     * <b>レコード種別が {@code "no"} になる点について。</b>送信同期の名前行の先頭セルはレコード種別では
     * なくメタ列ヘッダ {@code no} だが、原文復元は名前行の先頭セルを一律にレコード種別として採るため
     * {@code "no"} が入る。この値は Excel へ書き戻す際に
     * メタ列ヘッダ {@code no} を再生するのに使われ、実 {@code .xlsx} → 中間モデル → 実 {@code .xlsx} →
     * 中間モデルで安定する（{@code null} だとヘッダが失われて往復が壊れる）。
     * すなわち本経路では load-bearing であり、ほかのテスト
     * {@code XlsFormatReaderTest#readPreservesErrorModeRowInSendSyncMessage} の判定（良性）と一致する。
     * </p>
     */
    @Test
    public void readsAllFourSendSyncMessageTypesFromRealBook() {
        // Given
        book().row(text("EXPECTED_REQUEST_HEADER_MESSAGES[case1]=RM01"))
                .row(text("no"), text("requestId"))
                .row(blank(), text("半角英字"))
                .row(blank(), text("20"))
                .row(text("1"), text("RM01"))
                .row(text("EXPECTED_REQUEST_BODY_MESSAGES[case1]=RM02"))
                .row(text("no"), text("userId"))
                .row(blank(), text("半角英字"))
                .row(blank(), text("10"))
                .row(text("1"), text("user01"))
                .row(text("RESPONSE_HEADER_MESSAGES[res_case1]=RM03"))
                .row(text("no"), text("requestId"))
                .row(blank(), text("半角英字"))
                .row(blank(), text("20"))
                .row(text("1"), text("RM03"))
                .row(text("RESPONSE_BODY_MESSAGES[res_case1]=RM04"))
                .row(text("no"), text("failureCode"))
                .row(blank(), text("半角英字"))
                .row(blank(), text("20"))
                .row(text("1"), text("0"))
                .writeTo(dir());

        // When
        List<TestDataBlock> blocks = blocks();

        // Then
        assertThat("送信同期ブロック数", blocks.size(), is(4));
        Map<DataType, MessageDataBlock> byType = new EnumMap<>(DataType.class);
        for (TestDataBlock block : blocks) {
            assertThat("送信同期ブロックの実装クラス", block, is(instanceOf(MessageDataBlock.class)));
            MessageDataBlock message = (MessageDataBlock) block;
            byType.put(message.getDataType(), message);
            // 送信系に FW 制御ヘッダは無い。これは Excel の入力内容ではなく経路の性質で、
            // XlsFormatReader が送信同期ブロックには常に空 Map を与えるため入力によらず空になる。
            assertThat("送信同期 " + message.getDataType() + " の FW 制御ヘッダ",
                    message.getFwHeaderFields(), is(Collections.<String, String>emptyMap()));
            // ディレクティブ行を 1 行も書いていないが、器が注入する file-type だけは必ず現れる
            // （MessageDataBlock.directives が空にならない＝空 Map が到達不能である根拠）。
            assertThat("送信同期 " + message.getDataType() + " の file-type",
                    message.getDirectives().get("file-type"), is("Fixed"));
            assertDirectiveCount(message.getDirectives(), 1);
        }
        assertThat("4 種すべてが揃うこと", byType.size(), is(4));

        assertGroupIdAndIdentifier(byType.get(DataType.EXPECTED_REQUEST_HEADER_MESSAGES), "case1", "RM01");
        assertGroupIdAndIdentifier(byType.get(DataType.EXPECTED_REQUEST_BODY_MESSAGES), "case1", "RM02");
        assertGroupIdAndIdentifier(byType.get(DataType.RESPONSE_HEADER_MESSAGES), "res_case1", "RM03");
        assertGroupIdAndIdentifier(byType.get(DataType.RESPONSE_BODY_MESSAGES), "res_case1", "RM04");

        // 要求ヘッダ 1 種は MESSAGE と同水準（レコード種別／フィールド／値行）まで固定する。
        MessageDataBlock requestHeader = byType.get(DataType.EXPECTED_REQUEST_HEADER_MESSAGES);
        assertThat("要求ヘッダのレコードレイアウト数", requestHeader.getRecords().size(), is(1));
        RecordLayout record = requestHeader.getRecords().get(0);
        // 名前行の先頭セル（メタ列ヘッダ no）がレコード種別として入る（上記 Javadoc 参照）
        assertThat(record.getRecordType(), is("no"));
        // no 列（メタ情報）はフィールドから脱落する
        assertThat(fieldNames(record), is(Arrays.asList("requestId")));
        assertThat(record.getFields().get(0).getType(), is("半角英字"));
        assertThat(record.getFields().get(0).getLength(), is("20"));
        // 値行も no 列の値（"1"）が脱落する
        assertThat(record.getRows(), is(Arrays.asList(Arrays.asList("RM01"))));
    }

    // ------------------------------------------------------------------ ブロックの種類

    /**
     * Given: テーブル・LIST_MAP・固定長ファイル・MESSAGE が 1 シートに混在する実 {@code .xlsx}。
     * When : 実 {@code .xlsx} を {@code read}。
     * Then : {@code TestDataBlock} の具象 4 種が 1 セクションに揃い、各ブロックが自分の識別子を持つ。
     *
     * <p>担保する観点: {@code TableDataBlock}／{@code ListMapBlock}／{@code FileDataBlock}／
     * {@code MessageDataBlock}（実ファイル経由での生成）／{@code TestDataSection.blocks}（非空）／
     * {@code TestDataBlock.identifier}。</p>
     *
     * <p>
     * {@link XlsFormatReader#read} は (データタイプ, グループ) 単位で本体 API を一括呼び出しし、
     * 同じキーの 2 回目以降を重複排除する非自明な処理をしている。識別子まで突き合わせることで、
     * ブロックの取り違え・取りこぼしを検出できるようにする。
     * </p>
     */
    @Test
    public void readsFourBlockImplementationsFromOneRealSheet() {
        // Given
        book().row(text("SETUP_TABLE=T"))
                .row(text("C"))
                .row(text("v"))
                .row(text("LIST_MAP=lm"))
                .row(text("K"))
                .row(text("1"))
                .row(text("SETUP_FIXED=f.dat"))
                .row(text("data"), text("f1"))
                .row(blank(), text("半角英字"))
                .row(blank(), text("5"))
                .row(blank(), text("x"))
                .row(text("MESSAGE=m"))
                .row(text("requestId"), text("R"))
                .row(text("data"), text("b1"))
                .row(blank(), text("半角英字"))
                .row(blank(), text("3"))
                .row(blank(), text("y"))
                .writeTo(dir());

        // When
        List<TestDataBlock> blocks = blocks();

        // Then
        List<Class<?>> kinds = new ArrayList<>();
        Map<Class<?>, String> identifiers = new HashMap<>();
        for (TestDataBlock block : blocks) {
            kinds.add(block.getClass());
            identifiers.put(block.getClass(), block.getIdentifier());
        }
        assertThat("1 シートから生成されたブロック数", kinds.size(), is(4));
        assertThat(kinds, hasItem((Class<?>) TableDataBlock.class));
        assertThat(kinds, hasItem((Class<?>) ListMapBlock.class));
        assertThat(kinds, hasItem((Class<?>) FileDataBlock.class));
        assertThat(kinds, hasItem((Class<?>) MessageDataBlock.class));
        assertThat("TableDataBlock の識別子", identifiers.get(TableDataBlock.class), is("T"));
        assertThat("ListMapBlock の識別子", identifiers.get(ListMapBlock.class), is("lm"));
        assertThat("FileDataBlock の識別子", identifiers.get(FileDataBlock.class), is("f.dat"));
        assertThat("MessageDataBlock の識別子", identifiers.get(MessageDataBlock.class), is("m"));
    }

    // ------------------------------------------------------------------ 中間モデルのフィールド コンテナ・セクション

    /**
     * Given: ブック名 {@code MyBook}・シート名 {@code MySheet} の実 {@code .xlsx}。
     * When : 実 {@code .xlsx} を {@code read}。
     * Then : コンテナ名がブック名、セクション名がシート名になり、セクションは 1 件になる。
     *
     * <p>担保する観点: {@code TestDataContainer.name}／{@code TestDataContainer.sections}（1 件）／
     * {@code TestDataSection.name}。</p>
     */
    @Test
    public void readsContainerAndSectionNamesFromRealBookAndSheetNames() {
        // Given
        XlsFixture.book("MyBook").sheet("MySheet")
                .row(text("SETUP_TABLE=T"))
                .row(text("C"))
                .row(text("v"))
                .writeTo(dir());

        // When
        TestDataContainer container = read("MyBook", "MySheet");

        // Then
        assertThat(container.getName(), is("MyBook"));
        assertThat("セクション数", container.getSections().size(), is(1));
        assertThat(container.getSections().get(0).getName(), is("MySheet"));
    }

    /**
     * Given: マーカー行を 1 行も持たない実 {@code .xlsx}。
     * When : 実 {@code .xlsx} を {@code read}。
     * Then : ブロックが空のセクションを 1 件持つコンテナになる。
     *
     * <p>担保する観点: {@code TestDataSection.blocks}（空）。</p>
     */
    @Test
    public void readsEmptyBlockListFromRealSheetWithoutMarkers() {
        // Given
        book().row(text("just"), text("data")).writeTo(dir());

        // When
        TestDataContainer container = read();

        // Then
        assertThat("セクション数", container.getSections().size(), is(1));
        assertThat("マーカー行が無いシートのブロック一覧",
                container.getSections().get(0).getBlocks(), is(Collections.<TestDataBlock>emptyList()));
    }

    // ------------------------------------------------------------------ 中間モデルのフィールド レコード種別の省略

    /**
     * Given: 名前行の先頭セル（レコード種別）が空白セルの {@code SETUP_FIXED} ブロックの実 {@code .xlsx}。
     * When : 実 {@code .xlsx} を {@code read}。
     * Then : レコード種別は {@code null} になる。
     *
     * <p>
     * 担保する観点: {@code RecordLayout.recordType}（省略）。中間モデル {@code RecordLayout} の Javadoc
     * 「レコード種別（省略時は {@code null}。FW_HEADER 等もそのまま保持）」が省略時の表現を
     * {@code null} と定めており、YAML 経路も {@code null} を入れる
     * （{@code YamlFormatReaderTest#readFile_recordTypeOmitted_keepsNullRecordType}）。
     * 実 {@code .xlsx} 経路ではセル値が空文字として読まれるので、空文字を {@code null} にそろえる
     * （そろえないと、Excel 由来の省略が YAML に {@code record_type: ""} として現れる）。
     * </p>
     */
    @Test
    public void readsOmittedRecordTypeAsNullFromRealBook() {
        // Given
        book().row(text("SETUP_FIXED=f.dat"))
                .row(blank(), text("f1"))
                .row(blank(), text("半角英字"))
                .row(blank(), text("3"))
                .row(blank(), text("abc"))
                .writeTo(dir());

        // When
        FileDataBlock file = onlyBlock(FileDataBlock.class);

        // Then
        RecordLayout record = file.getRecords().get(0);
        assertThat(record.getRecordType(), is(nullValue()));
        assertThat(record.getRows(), is(Arrays.asList(Arrays.asList("abc"))));
    }

    // ------------------------------------------------------------------ 中間モデルのフィールド 空コレクション／件数 0 件

    /**
     * Given: カラム行だけを持ち、データ行を 1 行も持たない {@code SETUP_TABLE} ブロックの実 {@code .xlsx}。
     * When : 実 {@code .xlsx} を {@code read}。
     * Then : 列名は入るが行は 0 件になる。例外にはならない。
     *
     * <p>担保する観点: {@code ColumnRowDataBlock.rows}（空。テーブル経路）／ブロック内行数 0 件。</p>
     */
    @Test
    public void readsEmptyRowsFromTableWithoutDataRowsInRealBook() {
        // Given
        book().row(text("SETUP_TABLE=T"))
                .row(text("A"), text("B"))
                .writeTo(dir());

        // When
        TableDataBlock table = onlyBlock(TableDataBlock.class);

        // Then
        assertThat(table.getColumnNames(), is(Arrays.asList("A", "B")));
        assertThat("データ行を 1 行も持たないテーブルの行",
                table.getRows(), is(Collections.<List<String>>emptyList()));
    }

    /**
     * Given: カラム行だけを持ち、データ行を 1 行も持たない {@code LIST_MAP} ブロックの実 {@code .xlsx}。
     * When : 実 {@code .xlsx} を {@code read}。
     * Then : テーブル経路と同じく列名は入り行は 0 件になる（経路が別なので個別に固定する）。
     *
     * <p>担保する観点: {@code ColumnRowDataBlock.rows}（空。{@link ListMapBlock} 経路）／ブロック内行数 0 件。</p>
     */
    @Test
    public void readsEmptyRowsFromListMapWithoutDataRowsInRealBook() {
        // Given
        book().row(text("LIST_MAP=lm"))
                .row(text("A"), text("B"))
                .writeTo(dir());

        // When
        ListMapBlock listMap = onlyBlock(ListMapBlock.class);

        // Then
        assertThat(listMap.getColumnNames(), is(Arrays.asList("A", "B")));
        assertThat("データ行を 1 行も持たない LIST_MAP の行",
                listMap.getRows(), is(Collections.<List<String>>emptyList()));
    }

    /**
     * Given: ディレクティブ行だけを持ち、名前行以降（レコードレイアウト）を持たない {@code SETUP_FIXED}
     *        ブロックの実 {@code .xlsx}。
     * When : 実 {@code .xlsx} を {@code read}。
     * Then : ブロックは生成され、ディレクティブは入るがレコードレイアウトは 0 件になる。例外にはならない。
     *
     * <p>担保する観点: {@code FileDataBlock.records}（空）／ファイル内レコードレイアウト数 0 件。</p>
     */
    @Test
    public void readsEmptyRecordsFromFixedFileWithDirectiveOnlyInRealBook() {
        // Given
        book().row(text("SETUP_FIXED=f.dat"))
                .row(text("text-encoding"), text("UTF-8"))
                .writeTo(dir());

        // When
        FileDataBlock file = onlyBlock(FileDataBlock.class);

        // Then
        assertThat(file.getDataType(), is(DataType.SETUP_FIXED));
        assertThat(file.getIdentifier(), is("f.dat"));
        assertThat(file.getDirectives().get("text-encoding"), is("UTF-8"));
        assertThat(file.getDirectives().get("file-type"), is("Fixed"));
        assertDirectiveCount(file.getDirectives(), 2);
        assertThat("レコードレイアウトを 1 件も持たないファイルブロックのレコード",
                file.getRecords(), is(Collections.<RecordLayout>emptyList()));
    }

    /**
     * Given: FW 制御ヘッダ行だけを持ち、本文（名前行以降）を持たない {@code MESSAGE} ブロックの
     *        実 {@code .xlsx}。
     * When : 実 {@code .xlsx} を {@code read}。
     * Then : IllegalArgumentException（本文レコード 0 件の電文は記法に存在しない形であり、
     *        {@link MessageDataBlock} が生成時点で拒否する）。
     *
     * <p>
     * <b>本入力は記法どおりではない。</b>
     * 記法は「フレームワーク制御ヘッダ以降のメッセージボディは、フィールド名称・データ型・フィールド長・
     * データという、前述のファイルデータと同じ構成を持つ」とメッセージボディの存在を前提に書いており、
     * 本文レコード 0 件の電文を表す書き方は記法に無い。電文が存在しない場合は、記法の「応答不要メッセージ受信では
     * {@code expectedMessages} のデータブロックを記述する必要はない」のとおり<b>データブロックごと省略する</b>。
     * {@code nablarch-testing-yaml} のスキーマの電文系 3 定義も {@code records} を必須かつ
     * {@code minItems} ＝ 1 とする。
     * </p>
     *
     * <p>
     * {@link MessageDataBlock} が生成時に拒否するため、読み込みの時点で失敗する。レコード 0 件の
     * {@link FileDataBlock} は記法上も合法で、{@link #readsEmptyRecordsFromFixedFileWithDirectiveOnlyInRealBook()} が担保する。
     * </p>
     */
    @Test
    public void rejectsMessageWithFwHeaderOnlyInRealBook() {
        // Given
        book().row(text("MESSAGE=m"))
                .row(text("requestId"), text("R1"))
                .writeTo(dir());

        // When / Then
        try {
            read();
            fail("IllegalArgumentException が送出されるべき");
        } catch (IllegalArgumentException e) {
            assertThat(e.getMessage(),
                    containsString("A message block without body records cannot be created"));
        }
    }

    /**
     * Given: 名前行・型行・長さ行を持つが値行を 1 行も持たない {@code SETUP_FIXED} ブロックの
     *        実 {@code .xlsx}。
     * When : 実 {@code .xlsx} を {@code read}。
     * Then : レコードレイアウトは 1 件生成され、フィールド定義は入るが値行は 0 件になる。
     *
     * <p>担保する観点: {@code RecordLayout.rows}（空）。</p>
     */
    @Test
    public void readsEmptyRowsFromRecordLayoutWithoutValueRowsInRealBook() {
        // Given
        book().row(text("SETUP_FIXED=f.dat"))
                .row(text("data"), text("f1"))
                .row(blank(), text("半角英字"))
                .row(blank(), text("3"))
                .writeTo(dir());

        // When
        FileDataBlock file = onlyBlock(FileDataBlock.class);

        // Then
        assertThat("レコードレイアウト数", file.getRecords().size(), is(1));
        RecordLayout record = file.getRecords().get(0);
        assertThat(record.getRecordType(), is("data"));
        assertThat(fieldNames(record), is(Arrays.asList("f1")));
        assertThat(record.getFields().get(0).getType(), is("半角英字"));
        assertThat(record.getFields().get(0).getLength(), is("3"));
        assertThat("値行を 1 行も持たない断片の行",
                record.getRows(), is(Collections.<List<String>>emptyList()));
    }

    // ------------------------------------------------------------------ 件数 複数（1 ファイルに複数レコードレイアウト）

    /**
     * Given: 断片（レコードレイアウト）を 2 つ持つ {@code SETUP_FIXED} ブロックの実 {@code .xlsx}。
     *        1 つ目は値行 1 行、2 つ目は値行 2 行とし、2 つ目の長さ行には省略記法 {@code -} を含める。
     * When : 実 {@code .xlsx} を {@code read}。
     * Then : レコードレイアウトが 2 件に分かれ、レコード種別・フィールド定義・値行が断片ごとに独立して入る。
     *
     * <p>
     * 担保する観点: ファイル内レコードレイアウト数 複数／{@code FileDataBlock.records}（非空・2 件）／{@code RecordLayout.rows}（非空・断片ごとに別）／
     * {@code FieldDef.length}（値あり。2 断片目の省略記法 {@code -} も原文のまま）。
     * </p>
     *
     * <p>
     * {@link XlsFormatReader#toRecordLayouts} は器の断片を権威に生行を走査してインデックスを進めるため、
     * <b>断片が複数あるときだけ通る経路</b>（断片ループと {@code verifyNameRow} による位置合わせ）を持つ。
     * この経路を実 {@code .xlsx} で通すのは本テストだけである（Fake リーダ経路には
     * {@code XlsFormatReaderTest#readRestoresMultipleRecordLayoutsInFixedFile} がある。
     * <b>入力の論理内容は同テストを参考にしたが、期待値は流用せず実行して観測した結果を固定した</b>）。
     * </p>
     *
     * <p>
     * なお {@code MESSAGE} 本文では断片を 2 つ以上作れない（2 つ目の名前行が値行として吸収される）。
     * 本体 {@code MessageParser} の固定長パーサは、送信同期の {@code no} 列（先頭セルが非空のデータ行）と
     * 両立させるため空行以外を常に値行として扱う。記法も 1 つのメッセージブロックに 2 つ目のフィールド名称行を
     * 置けるとは定めていないため、本ツールでは直さない。挙動は
     * {@code XlsFormatReaderInvalidInputTest#absorbsSecondNameRowAsDataRowInMessageBodyInRealBook} が固定する。
     * </p>
     */
    @Test
    public void readsMultipleRecordLayoutsFromOneFixedFileInRealBook() {
        // Given: 断片1（header, 値行 1 行）＋ 断片2（data, 値行 2 行。長さは省略記法 "-" を含む）
        book().row(text("SETUP_FIXED=multi.dat"))
                .row(text("text-encoding"), text("UTF-8"))
                .row(text("header"), text("h1"), text("h2"))
                .row(blank(), text("半角英字"), text("半角英字"))
                .row(blank(), text("5"), text("3"))
                .row(blank(), text("AAAAA"), text("BBB"))
                .row(text("data"), text("d1"), text("d2"))
                .row(blank(), text("半角英字"), text("半角"))
                .row(blank(), text("-"), text("2"))
                .row(blank(), text("1"), text("xy"))
                .row(blank(), text("2"), text("zw"))
                .writeTo(dir());

        // When
        FileDataBlock file = onlyBlock(FileDataBlock.class);

        // Then
        assertThat("レコードレイアウト数", file.getRecords().size(), is(2));

        RecordLayout header = file.getRecords().get(0);
        assertThat(header.getRecordType(), is("header"));
        assertThat(fieldNames(header), is(Arrays.asList("h1", "h2")));
        assertThat(header.getFields().get(0).getType(), is("半角英字"));
        assertThat(header.getFields().get(0).getLength(), is("5"));
        assertThat(header.getFields().get(1).getLength(), is("3"));
        assertThat(header.getRows(), is(Arrays.asList(Arrays.asList("AAAAA", "BBB"))));

        RecordLayout data = file.getRecords().get(1);
        assertThat(data.getRecordType(), is("data"));
        assertThat(fieldNames(data), is(Arrays.asList("d1", "d2")));
        assertThat("2 断片目の型も独立に原文復元される", data.getFields().get(1).getType(), is("半角"));
        assertThat("2 断片目の長さ省略記法も原文のまま", data.getFields().get(0).getLength(), is("-"));
        assertThat(data.getFields().get(1).getLength(), is("2"));
        assertThat(data.getRows(), is(Arrays.asList(
                Arrays.asList("1", "xy"),
                Arrays.asList("2", "zw"))));
    }

    // ------------------------------------------------------------------ assertion helpers

    /**
     * ディレクティブの件数を完全一致でアサートする（余計なディレクティブが混入しないことの担保）。
     *
     * <p>
     * 本体 {@code DataFile} は {@code SystemRepository} の既定のディレクティブも取り込むが、
     * {@link XlsFormatReader} は Excel に書いたものと {@code file-type} だけを出すため、件数は既定のディレクティブの有無によらない
     * （{@link #readsOnlyWrittenDirectivesEvenWhenRepositoryHasDefaultDirectives}）。
     * </p>
     *
     * @param directives 実際のディレクティブ
     * @param expected   期待件数
     */
    private static void assertDirectiveCount(Map<String, String> directives, int expected) {
        assertThat("ディレクティブの件数（実際の内容: " + directives + "）", directives.size(), is(expected));
    }

    /**
     * ブロックのグループ ID と識別子をアサートする。
     *
     * @param block      対象ブロック（{@code null} なら該当データタイプのブロックが無い）
     * @param groupId    期待するグループ ID
     * @param identifier 期待する識別子
     */
    private static void assertGroupIdAndIdentifier(MessageDataBlock block, String groupId, String identifier) {
        assertThat("識別子 " + identifier + " のブロックが生成されていること", block, is(notNullValue()));
        assertThat("グループ ID", block.getGroupId(), is(groupId));
        assertThat("識別子", block.getIdentifier(), is(identifier));
    }
}
