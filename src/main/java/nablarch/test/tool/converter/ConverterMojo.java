package nablarch.test.tool.converter;

import java.io.File;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.logging.Logger;

import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;

/**
 * Maven plugin {@code convert} ゴール。テストデータを指定形式（XLS／YAML）間で変換する。
 *
 * <p>変換は {@link TestDataConverter#convert(ConversionRequest)} へ委譲する。</p>
 *
 * <p>変換ツールの警告（{@code java.util.logging}）は、{@link #execute()} の間だけ、Maven のログへ渡す
 * （{@link MavenLogHandler}）。Maven の {@code [WARNING]} として出る。</p>
 *
 * @author kiyobot
 */
@Mojo(name = "convert", requiresProject = false)
public class ConverterMojo extends AbstractMojo {

    /** 変換を並行して実行しないための排他（ロガーとシステムリポジトリは、JVM 全体で共有されるため） */
    private static final Object LOCK = new Object();

    /** 変換元形式識別子（{@code "xls"} または {@code "yaml"}） */
    @Parameter(property = "nablarch-testing-converter.from", required = true)
    private String from;

    /** 変換先形式識別子（{@code "xls"} または {@code "yaml"}） */
    @Parameter(property = "nablarch-testing-converter.to", required = true)
    private String to;

    /** 入力ディレクトリ */
    @Parameter(property = "nablarch-testing-converter.input", required = true)
    private File input;

    /** 出力ディレクトリ */
    @Parameter(property = "nablarch-testing-converter.output", required = true)
    private File output;

    /** 出力先が既存の場合に上書きするか（省略時は {@code false}） */
    @Parameter(property = "nablarch-testing-converter.overwrite", defaultValue = "false")
    private boolean overwrite;

    /** 変換対象を絞る glob パターンのリスト（省略時は全件） */
    @Parameter
    private List<String> includes;

    /** 変換対象から除外する glob パターンのリスト（省略時は除外なし） */
    @Parameter
    private List<String> excludes;

    /** 変換対象から除外するシート名のリスト（省略時は除外なし） */
    @Parameter
    private List<String> excludeSheets;

    /** Excel 出力整形設定（省略時は既定値） */
    @Parameter
    private XlsOutputConfig xlsOutput;

    /**
     * FW 制御ヘッダの項目名のリスト（1 要素に 1 項目名。省略時は、nablarch-testing の既定の
     * {@code requestId}・{@code userId}・{@code resendFlag}・{@code resultCode}）。
     * 環境設定ファイルの {@code reader.fwHeaderfields} と同じく、指定すると既定の項目名を置き換える。
     * 項目名にカンマや前後の空白は書けない。
     */
    @Parameter
    private List<String> fwHeaderFields;

    /**
     * 送信同期メッセージを読むパーサ（{@code messagingTestDataParser}）に {@code LineSeparatorInterpreter} を
     * 設定しているか。設定していない（解説書の設定例）なら {@code false} を指定する。
     * {@code false} のとき、送信同期メッセージの {@code \r}（バックスラッシュと {@code r} の 2 文字）は CR に直さず、
     * CR は {@code \r} に直さずに変換する。省略時は {@code true} と同じに変換し、値に {@code \r}（Excel→YAML）や CR（YAML→Excel）があれば
     * 警告する。プロジェクトの設定を読まないため、設定に合わせて指定する。
     */
    @Parameter
    private Boolean sendSyncInterpretsLineSeparator;

    /**
     * 変換を実行する。変換の間、変換ツールの警告を Maven のログへ渡し、終わったら（失敗した場合も）元に戻す。
     *
     * @throws MojoExecutionException 形式識別子が未知の場合、{@code <xlsOutput>}・{@code <fwHeaderFields>} の設定が不正な場合、
     *                                または変換中に実行時例外が発生した場合
     */
    @Override
    public void execute() throws MojoExecutionException {
        DataFormat sourceFormat;
        DataFormat targetFormat;
        try {
            sourceFormat = DataFormat.fromArgument(from);
            targetFormat = DataFormat.fromArgument(to);
        } catch (IllegalArgumentException e) {
            throw new MojoExecutionException(e.getMessage(), e);
        }

        ConversionRequest.Builder builder = new ConversionRequest.Builder()
                .sourceFormat(sourceFormat)
                .targetFormat(targetFormat)
                .inputPath(input.toPath())
                .outputPath(output.toPath())
                .overwrite(overwrite);

        builder.includes(includes)
               .excludes(excludes)
               .excludeSheets(excludeSheets);

        builder.sendSyncInterpretsLineSeparator(sendSyncInterpretsLineSeparator);

        try {
            builder.fwHeaderFields(fwHeaderFields);
        } catch (IllegalArgumentException e) {
            throw new MojoExecutionException("Invalid <fwHeaderFields> configuration: " + e.getMessage(), e);
        }
        if (xlsOutput != null) {
            try {
                builder.excelFormatConfig(xlsOutput.toExcelFormatConfig());
            } catch (IllegalArgumentException e) {
                throw new MojoExecutionException("Invalid <xlsOutput> configuration: " + e.getMessage(), e);
            }
        }

        // ロガーは JVM 全体で共有され、変換中はシステムリポジトリも差し替えるため、並行して実行しない（mvn -T など）。
        synchronized (LOCK) {
            convertWithMavenLog(builder.build());
        }
    }

    /**
     * 変換を実行する。変換ツールの警告（java.util.logging）は、実行している間だけ、Maven のログ（[WARNING] など）へ渡す。
     * 親のハンドラへも渡すと、同じ警告が 2 回出るため、その間は渡さない。終わったら（失敗した場合も）元に戻す。
     *
     * @param request 変換要求
     * @throws MojoExecutionException 変換中に例外が発生した場合
     */
    private void convertWithMavenLog(ConversionRequest request) throws MojoExecutionException {
        Logger logger = Logger.getLogger(ConverterMojo.class.getPackage().getName());
        boolean useParentHandlers = logger.getUseParentHandlers();
        MavenLogHandler bridge = new MavenLogHandler(getLog());
        logger.addHandler(bridge);
        logger.setUseParentHandlers(false);
        try {
            int count = TestDataConverter.convert(request);
            getLog().info("Converted " + count + " file(s).");
        } catch (ConverterException | UncheckedIOException e) {
            throw new MojoExecutionException(e.getMessage(), e);
        } catch (RuntimeException e) {
            // 入力の誤りで中間モデルや書き出しが投げる例外（IllegalArgumentException など）も、
            // スタックトレースではなくビルドのエラーとして知らせる。
            throw new MojoExecutionException("Failed to convert test data under " + input + ": "
                    + e.getClass().getSimpleName() + ": " + e.getMessage(), e);
        } finally {
            logger.removeHandler(bridge);
            logger.setUseParentHandlers(useParentHandlers);
        }
    }
}
