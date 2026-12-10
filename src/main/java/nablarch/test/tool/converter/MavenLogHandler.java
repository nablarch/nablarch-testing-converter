package nablarch.test.tool.converter;

import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;

import org.apache.maven.plugin.logging.Log;

/**
 * 変換ツールの {@code java.util.logging} のログを、Maven の {@link Log} へ渡す {@link Handler}。
 *
 * <p>変換ツールの警告は {@code java.util.logging} で出している。そのままでは、Maven のログの形式
 * （{@code [WARNING]} など）にならず、Maven の警告として探せない。{@link ConverterMojo} が、実行している間だけ、
 * この {@link Handler} を変換ツールのロガーに付ける。</p>
 *
 * <p>ログのレベルは、{@code SEVERE} 以上を error、{@code WARNING} を warn、{@code INFO} を info、
 * それより下を debug に対応させる。</p>
 */
final class MavenLogHandler extends Handler {

    /** ログの出力先 */
    private final Log log;

    /**
     * ハンドラを作る。
     *
     * @param log ログの出力先（Mojo の {@code getLog()}）
     */
    MavenLogHandler(Log log) {
        this.log = log;
    }

    /**
     * ログを Maven の {@link Log} へ渡す。
     *
     * <p>本文は、パラメータ（{@code {0}} など）を展開せずに渡す。変換ツールは、警告を文字列の連結で作るためである。
     * 例外は渡さない。例外に {@code null} を渡すと、Maven 標準の {@code SystemStreamLog} が
     * {@code NullPointerException} になるため、本文だけを渡す。変換ツールは、警告に例外を付けない。</p>
     *
     * @param record ログのレコード
     */
    @Override
    public void publish(LogRecord record) {
        int level = record.getLevel().intValue();
        String message = record.getMessage();
        if (level >= Level.SEVERE.intValue()) {
            log.error(message);
        } else if (level >= Level.WARNING.intValue()) {
            log.warn(message);
        } else if (level >= Level.INFO.intValue()) {
            log.info(message);
        } else {
            log.debug(message);
        }
    }

    /** 何もしない（出力をためないため）。 */
    @Override
    public void flush() {
    }

    /** 何もしない（{@link Log} は、Maven が管理するため）。 */
    @Override
    public void close() {
    }
}
