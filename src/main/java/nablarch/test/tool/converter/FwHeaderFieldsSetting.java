package nablarch.test.tool.converter;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import nablarch.core.repository.SystemRepository;

/**
 * 本体の Excel 形式のパーサや、{@code nablarch-testing-yaml} の YAML 形式のビルダで読むあいだだけ、
 * システムリポジトリの {@code reader.fwHeaderfields}（FW 制御ヘッダの項目名）を、指定された項目名に置き換える。
 *
 * <p>
 * 電文のテストデータで、FW 制御ヘッダの項目名を既定（{@code requestId}・{@code userId}・
 * {@code resendFlag}・{@code resultCode}）から変えているプロジェクトは、環境設定ファイルに
 * {@code reader.fwHeaderfields} を書く。変換ツールは環境設定ファイルを読み込まないため、同じ項目名を
 * Maven プラグインのパラメータ（{@code fwHeaderFields}）で受け取り、読むあいだだけ設定する。
 * 本体と同じく、指定した項目名は既定の項目名に足されず、置き換える。
 * </p>
 *
 * <p>
 * 項目名が 1 つも指定されなければ、システムリポジトリを書き換えない。そのため、システムリポジトリの
 * {@code reader.fwHeaderfields} があればその値で、無ければ既定の項目名で読む（Maven プラグインとして動くときは、
 * システムリポジトリに無いため既定の項目名になる）。
 * 読む前の値は、読み終わったあと（例外のときも）元に戻す。
 * </p>
 *
 * <p>
 * システムリポジトリは JVM 全体で 1 つのため、置き換えから元に戻すまでを、{@link ProvisionalTextEncoding} と
 * 同じ 1 つのロックで囲み、複数のスレッドからの読み込みを直列にする。項目名が指定されない読み込みも、
 * 項目名を指定した別のスレッドの読み込みの途中の値を読まないよう、同じロックを取る。
 * 直列にするのは、このクラスを通した読み込み同士だけである。ほかのコードが同時にシステムリポジトリを
 * 読み書きする使い方は想定しない。
 * </p>
 */
final class FwHeaderFieldsSetting {

    /** 本体が FW 制御ヘッダの項目名を取り出すときの、システムリポジトリの登録名。 */
    static final String FW_HEADER_KEY = "reader.fwHeaderfields";

    /** インスタンス化させない。 */
    private FwHeaderFieldsSetting() {
    }

    /**
     * FW 制御ヘッダの項目名を設定して {@code reading} を実行し、元に戻す。
     *
     * @param <T>     読み込み結果の型
     * @param names   FW 制御ヘッダの項目名（空なら、システムリポジトリを書き換えずに {@code reading} を実行する）
     * @param reading 本体や {@code nablarch-testing-yaml} で読む処理
     * @return {@code reading} の結果
     */
    static <T> T whileReading(List<String> names, Supplier<T> reading) {
        synchronized (ProvisionalTextEncoding.LOCK) {
            if (names.isEmpty()) {
                return reading.get();
            }
            Object previous = SystemRepository.getObject(FW_HEADER_KEY);
            put(String.join(",", names));
            try {
                return reading.get();
            } finally {
                put(previous);
            }
        }
    }

    /**
     * システムリポジトリの FW 制御ヘッダの項目名を置き換える。
     *
     * @param value 項目名（カンマ区切り。{@code null} なら、無いのと同じになる）
     */
    private static void put(Object value) {
        final Map<String, Object> objects = Collections.singletonMap(FW_HEADER_KEY, value);
        SystemRepository.load(() -> objects);
    }
}
