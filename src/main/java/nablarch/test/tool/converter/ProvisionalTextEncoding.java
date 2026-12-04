package nablarch.test.tool.converter;

import java.util.Collections;
import java.util.Map;
import java.util.function.Supplier;

import nablarch.core.repository.SystemRepository;

/**
 * 本体の Excel 形式のパーサや、{@code nablarch-testing-yaml} の YAML 形式のビルダで読むあいだだけ、
 * システムリポジトリの既定のディレクティブ（{@code defaultDirectives}）を、仮の文字コードだけのものに置き換える。
 *
 * <p>
 * 本体は、長さを {@code -} と書いたフィールドの値を読むときに、その値のバイト長を求めて長さにする。
 * バイト長はブロックの文字コードで求める。変換ツールはプロジェクトの設定（コンポーネント設定ファイル）を
 * 読み込まないため、文字コードを既定のディレクティブに任せたブロックでは文字コードが無く、本体が
 * {@link NullPointerException} で止まる。
 * </p>
 *
 * <p>
 * 変換ツールは求めた長さを使わず、原文の長さ（{@code -}）を出力する。そのため、仮の文字コードで読んでも
 * 出力は変わらない。本体は、型の対応表を文字コードごとに選ぶときにも文字コードを使うが、変換ツールは
 * 原文の型を出力するため、これも出力に影響しない。仮の文字コードは、ブロックに書かれていないため
 * 出力に出ない（{@link DirectiveUtil#writtenDirectives}）。
 * </p>
 *
 * <p>
 * {@code defaultDirectives} を既存の値に足さずに置き換えるのは、変換を動かす環境の {@code defaultDirectives} に
 * よって、変換ツールの読み方が変わらないようにするためである（既定のディレクティブを出力に持ち込まないのと
 * 同じ考え方）。{@code fixedLengthDirectives}・{@code variableLengthDirectives} と、文字コードごとの型の対応表は
 * 置き換えないため、環境にあればそのまま使われる。
 * Maven プラグインとして動くときは、システムリポジトリに既定のディレクティブが無いため、足しても置き換えても
 * 同じになる。
 * </p>
 *
 * <p>
 * 読む前の既定のディレクティブは、読み終わったあと（例外のときも）元に戻す。システムリポジトリは
 * JVM 全体で 1 つのため、置き換えから元に戻すまでを 1 つのロックで囲み、複数のスレッドからの読み込みを直列にする。
 * 直列にするのは、このクラスを通した読み込み同士だけである。ほかのコードが同時にシステムリポジトリを
 * 読み書きする使い方は想定しない。
 * </p>
 */
public final class ProvisionalTextEncoding {

    /** 本体が既定のディレクティブを取り出すときの、システムリポジトリの登録名。 */
    static final String DEFAULT_DIRECTIVES = "defaultDirectives";

    /** 仮の文字コード。どの文字も符号化できるものにする。 */
    static final String ENCODING = "UTF-8";

    /**
     * 置き換えから元に戻すまでを直列にするロック。
     * {@link FwHeaderFieldsSetting} も、システムリポジトリを書き換えるあいだ、このロックを使う。
     */
    static final Object LOCK = new Object();

    /** インスタンス化させない。 */
    private ProvisionalTextEncoding() {
    }

    /**
     * 既定のディレクティブを仮の文字コードだけに置き換えて {@code reading} を実行し、元に戻す。
     *
     * @param <T>     読み込み結果の型
     * @param reading 本体や {@code nablarch-testing-yaml} で読む処理
     * @return {@code reading} の結果
     */
    public static <T> T whileReading(Supplier<T> reading) {
        synchronized (LOCK) {
            Object previous = SystemRepository.getObject(DEFAULT_DIRECTIVES);
            put(Collections.singletonMap("text-encoding", ENCODING));
            try {
                return reading.get();
            } finally {
                put(previous);
            }
        }
    }

    /**
     * システムリポジトリの既定のディレクティブを置き換える。
     *
     * @param directives 既定のディレクティブ（{@code null} なら、無いのと同じになる）
     */
    private static void put(Object directives) {
        final Map<String, Object> objects = Collections.singletonMap(DEFAULT_DIRECTIVES, directives);
        SystemRepository.load(() -> objects);
    }
}
