package nablarch.test.tool.converter;

import java.nio.charset.Charset;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.logging.Logger;

import nablarch.core.repository.SystemRepository;
import nablarch.test.core.file.BasicDataTypeMapping;
import nablarch.test.core.file.DataTypeMapping;

/**
 * 本体の Excel 形式のパーサや、{@code nablarch-testing-yaml} の YAML 形式のビルダで読むあいだだけ、
 * システムリポジトリの {@code dataTypeMapping}（データ型の変換表）を、変換できない表記もそのまま返す変換表に置き換える。
 *
 * <p>
 * 本体は、固定長ファイル・可変長ファイルのフィールドのデータ型の表記（{@code 半角英字} など）を読むとき、
 * システムリポジトリの {@code dataTypeMapping_<文字コード>}、無ければ {@code dataTypeMapping}、それも無ければ
 * 組み込みの変換表で、フレームワークのデータ型シンボルへ変換する。変換表に無い表記は、例外になる。
 * プロジェクトが変換表を独自の表記に差し替えているとき、その表記は、組み込みの変換表では読めない。
 * </p>
 *
 * <p>
 * 変換ツールは、変換表の変換先（フレームワークのデータ型シンボル）を使わず、データ型を元の表記のまま出力する。
 * 変換表は、未知の表記を例外で止める検査にしか働かない。止めるのは {@link IllegalArgumentException} だけで、
 * 元の変換表が別の例外を投げる場合は、そのまま伝わる。そのため、読むあいだは、元の変換表（無ければ組み込みの
 * 変換表）で変換できない表記を、例外にせず、そのまま返す変換表に置き換える。システムリポジトリに変換表が無い場合
 * （Maven プラグインとして動くとき）も、組み込みの変換表で止まらないよう、置き換える。
 * </p>
 *
 * <p>
 * 変換できない表記は、1 件の読み込み（変換元のブック・ディレクトリ 1 件）につき、表記ごとに 1 回、警告を出す。独自の表記だけでなく、電文の FW 制御ヘッダの項目名の指定漏れなどで、
 * データ型でない値が読まれている場合にも、気付けるようにするためである。
 * 警告には、変換元（ブックのファイル、または YAML のディレクトリ）のパスを入れる。変換したデータを使うテストが失敗したとき、
 * 変換のログから、どの変換元の警告かを探せるようにするためである。
 * </p>
 *
 * <p>
 * 文字コード別の変換表（{@code dataTypeMapping_<文字コード>}）は、システムリポジトリにあるものだけを置き換える。
 * 本体は、文字コード別の変換表を先に探すため、置き換えないと、そちらで止まる。
 * 読む前の値は、読み終わったあと（例外のときも）元に戻す。
 * </p>
 *
 * <p>
 * システムリポジトリは JVM 全体で 1 つのため、置き換えから元に戻すまでを、{@link ProvisionalTextEncoding} と
 * 同じ 1 つのロックで囲む。直列にするのは、このクラスを通した読み込み同士だけである。
 * </p>
 */
final class DataTypeMappingSetting {

    /** 本体が変換表を取り出すときの、システムリポジトリの登録名。文字コード別は、これに {@code _<文字コード>} を付ける。 */
    static final String DATA_TYPE_MAPPING_KEY = "dataTypeMapping";

    /** ログ出力用のロガー。 */
    private static final Logger LOGGER = Logger.getLogger(DataTypeMappingSetting.class.getName());

    /** インスタンス化させない。 */
    private DataTypeMappingSetting() {
    }

    /**
     * 変換できない表記もそのまま返す変換表に置き換えて {@code reading} を実行し、元に戻す。
     *
     * @param <T>     読み込み結果の型
     * @param source  変換元（Excel 形式ではブックのファイル、YAML 形式ではディレクトリ）。警告に入れる
     * @param reading 本体や {@code nablarch-testing-yaml} で読む処理
     * @return {@code reading} の結果
     */
    static <T> T whileReading(Path source, Supplier<T> reading) {
        synchronized (ProvisionalTextEncoding.LOCK) {
            final Set<String> warned = new HashSet<>();
            final Map<String, Object> previous = new HashMap<>();
            final Map<String, Object> replacing = new HashMap<>();
            Object common = SystemRepository.getObject(DATA_TYPE_MAPPING_KEY);
            previous.put(DATA_TYPE_MAPPING_KEY, common);
            replacing.put(DATA_TYPE_MAPPING_KEY, new LenientMapping(
                    common instanceof DataTypeMapping ? (DataTypeMapping) common : new BasicDataTypeMapping(),
                    warned, source));
            for (String charsetName : Charset.availableCharsets().keySet()) {
                String key = DATA_TYPE_MAPPING_KEY + "_" + charsetName;
                Object existing = SystemRepository.getObject(key);
                if (existing instanceof DataTypeMapping) {
                    previous.put(key, existing);
                    replacing.put(key, new LenientMapping((DataTypeMapping) existing, warned, source));
                }
            }
            SystemRepository.load(() -> replacing);
            try {
                return reading.get();
            } finally {
                SystemRepository.load(() -> previous);
            }
        }
    }

    /**
     * 元の変換表で変換できない表記を、例外にせず、警告を出してそのまま返す変換表。
     */
    private static final class LenientMapping implements DataTypeMapping {

        /** 元の変換表。 */
        private final DataTypeMapping delegate;

        /** 警告を出した表記（同じ表記で、警告を繰り返さないため）。 */
        private final Set<String> warned;

        /** 変換元（警告に入れる）。 */
        private final Path source;

        /**
         * 変換表を作る。
         *
         * @param delegate 元の変換表
         * @param warned   警告を出した表記を覚える集合
         * @param source   変換元
         */
        LenientMapping(DataTypeMapping delegate, Set<String> warned, Path source) {
            this.delegate = delegate;
            this.warned = warned;
            this.source = source;
        }

        @Override
        public String convertToFrameworkExpression(String dataTypeInDesign) {
            try {
                return delegate.convertToFrameworkExpression(dataTypeInDesign);
            } catch (IllegalArgumentException e) {
                if (warned.add(dataTypeInDesign)) {
                    LOGGER.warning("the data type [" + dataTypeInDesign + "] is not in the data type mapping"
                            + " (dataTypeMapping). It is converted as is, because the converter keeps the notation."
                            + " If it is not a data type notation of your project, the test data may be read in a wrong"
                            + " structure; for example, check the FW header field names (fwHeaderFields)."
                            + " source=[" + source + "]");
                }
                return dataTypeInDesign;
            }
        }
    }
}
