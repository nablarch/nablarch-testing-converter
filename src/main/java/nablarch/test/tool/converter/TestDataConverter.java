package nablarch.test.tool.converter;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;

import nablarch.test.tool.converter.model.TestDataContainer;

/**
 * テストデータの変換を実行する、変換ツールの内部の呼び出し口。
 *
 * <p>
 * Maven プラグイン（{@link ConverterMojo}）が、変換リクエスト（{@link ConversionRequest}）を組み立てて
 * {@link #convert(ConversionRequest)} を呼ぶ。利用者に Java API として提供するものではない
 * （利用者には Maven プラグインだけを提供する）。
 * </p>
 *
 * <p>
 * 入力ディレクトリ配下の変換元（Excel 形式ではブック、YAML 形式ではディレクトリ）を 1 つずつ読み、中間モデル
 * （{@link TestDataContainer}）を経由して、変換先の形式で出力ディレクトリ配下へ書き出す。形式ごとの処理は
 * {@link FormatHandler} に任せる。
 * </p>
 *
 * @author kiyobot
 */
public final class TestDataConverter {

    /** ロガー。 */
    private static final Logger LOGGER = Logger.getLogger(TestDataConverter.class.getName());

    /** ユーティリティクラスにつきインスタンス化不可。 */
    private TestDataConverter() {
    }

    /**
     * 変換元・変換先の形式と入出力ディレクトリだけを指定して変換する、簡易な入口。
     *
     * <p>
     * ほかの項目は既定値になる（上書きを禁止する〔出力先にファイルがあれば例外〕、全件を対象にする、ファイルも
     * シートも除外しない、Excel 出力整形設定は {@code ExcelFormatConfig#defaults()}）。
     * </p>
     *
     * @param from   変換元形式
     * @param to     変換先形式
     * @param input  入力ディレクトリ
     * @param output 出力ディレクトリ
     * @return 変換したコンテナ（テストクラス相当）の件数
     * @throws IllegalArgumentException 引数のどれかが {@code null} の場合
     * @throws ConverterException       {@link #convert(ConversionRequest)} が投げる場合と同じ条件の場合
     * @throws UncheckedIOException     {@link #convert(ConversionRequest)} が投げる場合と同じ条件の場合
     */
    public static int convert(DataFormat from, DataFormat to, Path input, Path output) {
        return convert(new ConversionRequest.Builder()
                .sourceFormat(from)
                .targetFormat(to)
                .inputPath(input)
                .outputPath(output)
                .build());
    }

    /**
     * 変換リクエストに従って変換する。Maven プラグインが呼ぶ入口である。
     *
     * <p>
     * 変換元（Excel 形式ではブック、YAML 形式ではディレクトリ）ごとに、読み込み、出力先を検証し、書き出す。
     * これを繰り返す。途中で例外になった場合、それまでに書き出したファイルは残る（例外になった変換元の、
     * 書きかけのファイルが残ることもある）。テストデータの中身が不正で読めない・書けない場合は、中間モデルや
     * 形式ごとの処理が投げる実行時例外（{@link IllegalArgumentException} など）をそのまま投げる。
     * </p>
     *
     * @param request 変換リクエスト（{@code null} 不可）
     * @return 変換したコンテナ（テストクラス相当）の件数
     * @throws ConverterException   入力ディレクトリが存在しない／入力に同じ名前の Excel 形式のブック
     *                              （{@code .xls} と {@code .xlsx}）が並んでいる／Excel 形式のブックを開けない／
     *                              出力が入力のファイル自身になる／出力先に同名の {@code .xls} がある／
     *                              上書き禁止下で出力が衝突した場合
     * @throws UncheckedIOException ファイルを一覧・比較・読み書きできない場合
     */
    public static int convert(ConversionRequest request) {
        FormatHandler source = request.getSourceFormat().handler();
        FormatHandler target = request.getTargetFormat().handler();
        TestDataFormatWriter writer = target.createWriter(request);

        int converted = 0;
        for (Path src : source.findSources(request)) {
            TestDataContainer container = DataTypeMappingSetting.whileReading(src,
                    () -> FwHeaderFieldsSetting.whileReading(request.getFwHeaderFields(),
                            () -> source.read(src, request)));
            Path outputBase = target.resolveOutputBase(request, src);
            List<Path> outputs = target.outputPaths(container, outputBase);
            checkNotInput(source.inputPaths(src), outputs);
            checkNotShadowed(target.shadowingPaths(container, outputBase));
            checkOverwrite(request, outputs);
            writer.write(container, outputBase.toString());
            warnStrayOutputs(container, target.strayPaths(container, outputBase), outputBase);
            converted++;
        }
        return converted;
    }

    /**
     * 出力するファイルが、入力のファイル自身でないことを検証する。
     *
     * <p>
     * 変換はコメント等を落とすため、入力をその場で上書きすると元に戻せない。{@code overwrite} によらず止める。
     * </p>
     *
     * @param inputs  入力のファイル
     * @param outputs 出力するファイル
     * @throws ConverterException 出力するファイルが入力のファイル自身である場合
     */
    private static void checkNotInput(List<Path> inputs, List<Path> outputs) {
        for (Path output : outputs) {
            if (!Files.exists(output)) {
                continue;
            }
            for (Path input : inputs) {
                if (isSameFile(output, input)) {
                    throw new ConverterException("output is the input file itself;"
                            + " converting in place would lose comments that the conversion drops."
                            + " Specify an output directory different from the input: " + output);
                }
            }
        }
    }

    /**
     * 出力先に、書き出したファイルの代わりに NTF に読まれてしまうファイルが無いことを検証する。
     *
     * <p>
     * NTF は同名の {@code .xls} を {@code .xlsx} より先に読むため、書き出した {@code .xlsx} が読まれない。
     * {@code overwrite} によらず止める。
     * </p>
     *
     * @param shadowing 出力先にあってはならないファイル
     * @throws ConverterException いずれかのファイルが存在する場合
     */
    private static void checkNotShadowed(List<Path> shadowing) {
        for (Path path : shadowing) {
            if (Files.exists(path)) {
                throw new ConverterException("same-name .xls book exists in the output directory: " + path
                        + " (NTF reads the .xls book before the .xlsx book to be written;"
                        + " remove the .xls book or specify another output directory)");
            }
        }
    }

    /**
     * 出力先に、今回の変換で書き出さなかった同じ形式のファイルがあれば警告する。
     *
     * <p>手で置いたファイルの可能性もあるため、削除はせず警告だけにする。</p>
     *
     * @param container  出力したコンテナ
     * @param stray      書き出さなかったファイル
     * @param outputBase 出力先ディレクトリ
     */
    private static void warnStrayOutputs(TestDataContainer container, List<Path> stray, Path outputBase) {
        if (stray.isEmpty()) {
            return;
        }
        List<String> names = new ArrayList<>();
        for (Path path : stray) {
            names.add(path.getFileName().toString());
        }
        LOGGER.warning("[" + container.getName() + "] output directory " + outputBase
                + " contains files that this conversion did not write."
                + " If they belong to sheets that were removed or renamed in the source, delete them"
                + " (if you leave them, converting back to the Excel format restores them as sheets): " + names);
    }

    /**
     * 2 つのパスが同じファイルを指すかを判定する。
     *
     * @param a パス（存在すること）
     * @param b パス（存在すること）
     * @return 同じファイルなら真
     */
    private static boolean isSameFile(Path a, Path b) {
        try {
            return Files.isSameFile(a, b);
        } catch (IOException e) {
            throw new UncheckedIOException("failed to compare files: " + a + ", " + b, e);
        }
    }

    /**
     * 上書き禁止時に出力衝突がないことを検証する。
     *
     * @param request 変換リクエスト
     * @param outputs 出力するファイル
     * @throws ConverterException 上書き禁止下で出力が衝突した場合
     */
    private static void checkOverwrite(ConversionRequest request, List<Path> outputs) {
        if (request.isOverwrite()) {
            return;
        }
        for (Path output : outputs) {
            if (Files.exists(output)) {
                throw new ConverterException("output already exists (overwrite=false): " + output);
            }
        }
    }

}
