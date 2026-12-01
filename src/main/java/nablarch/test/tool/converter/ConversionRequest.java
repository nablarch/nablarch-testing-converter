package nablarch.test.tool.converter;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import nablarch.test.tool.converter.xls.ExcelFormatConfig;

/**
 * 1 回の変換の意図を表す不変リクエスト。変換ツールの内部で使う（利用者に Java API として提供するものではない）。
 *
 * <p>
 * Maven プラグイン（{@link ConverterMojo}）が、パラメータから {@link Builder} でこのリクエストを組み立て、
 * {@link TestDataConverter#convert(ConversionRequest)} に渡す。
 * 同一形式（{@code XLS→XLS}／{@code YAML→YAML}）も許容する（往復検証に用いるため）。
 * </p>
 *
 * @author kiyobot
 */
public final class ConversionRequest {

    /** 変換元形式 */
    private final DataFormat sourceFormat;

    /** 変換先形式 */
    private final DataFormat targetFormat;

    /** 入力ディレクトリ */
    private final Path inputPath;

    /** 出力ディレクトリ */
    private final Path outputPath;

    /** 出力先が既存の場合に上書きするか */
    private final boolean overwrite;

    /** 取り込み対象を絞る glob パターン（空なら全件） */
    private final List<String> includes;

    /** 除外する glob パターン（空なら除外なし） */
    private final List<String> excludes;

    /** 変換対象から除外するシート名（異常系データ等・中間モデル化できないもの）。 */
    private final List<String> excludeSheets;

    /** Excel 出力整形設定（非 null、既定値は {@link ExcelFormatConfig#defaults()}）。 */
    private final ExcelFormatConfig excelFormatConfig;

    /** FW 制御ヘッダの項目名（空なら、システムリポジトリの値で読む。無ければ本体の既定の項目名）。 */
    private final List<String> fwHeaderFields;

    /**
     * 送信同期メッセージのパーサ（{@code messagingTestDataParser}）が {@code \r} を CR に戻すか。
     * {@code null} は指定なし。
     */
    private final Boolean sendSyncInterpretsLineSeparator;

    /**
     * {@link Builder} から生成する。
     *
     * @param builder 設定済みビルダ
     */
    private ConversionRequest(Builder builder) {
        this.sourceFormat = builder.sourceFormat;
        this.targetFormat = builder.targetFormat;
        this.inputPath = builder.inputPath;
        this.outputPath = builder.outputPath;
        this.overwrite = builder.overwrite;
        this.includes = Collections.unmodifiableList(new ArrayList<>(builder.includes));
        this.excludes = Collections.unmodifiableList(new ArrayList<>(builder.excludes));
        this.excludeSheets = Collections.unmodifiableList(new ArrayList<>(builder.excludeSheets));
        this.excelFormatConfig = builder.excelFormatConfig != null ? builder.excelFormatConfig : ExcelFormatConfig.defaults();
        this.fwHeaderFields = Collections.unmodifiableList(new ArrayList<>(builder.fwHeaderFields));
        this.sendSyncInterpretsLineSeparator = builder.sendSyncInterpretsLineSeparator;
    }

    /** @return 変換元形式 */
    public DataFormat getSourceFormat() {
        return sourceFormat;
    }

    /** @return 変換先形式 */
    public DataFormat getTargetFormat() {
        return targetFormat;
    }

    /** @return 入力ディレクトリ */
    public Path getInputPath() {
        return inputPath;
    }

    /** @return 出力ディレクトリ */
    public Path getOutputPath() {
        return outputPath;
    }

    /** @return 出力先が既存の場合に上書きするか */
    public boolean isOverwrite() {
        return overwrite;
    }

    /** @return 取り込み対象を絞る glob パターン（変更不可・空なら全件） */
    public List<String> getIncludes() {
        return includes;
    }

    /** @return 除外する glob パターン（変更不可・空なら除外なし） */
    public List<String> getExcludes() {
        return excludes;
    }

    /** @return 除外するシート名のリスト（変更不可・空なら除外なし） */
    public List<String> getExcludeSheets() {
        return excludeSheets;
    }

    /** @return Excel 出力整形設定 */
    public ExcelFormatConfig getExcelFormatConfig() {
        return excelFormatConfig;
    }

    /** @return FW 制御ヘッダの項目名（変更不可・空ならシステムリポジトリの値で読む。無ければ本体の既定の項目名） */
    public List<String> getFwHeaderFields() {
        return fwHeaderFields;
    }

    /**
     * 送信同期メッセージのパーサ（{@code messagingTestDataParser}）が、セルの {@code \r}（バックスラッシュと
     * {@code r} の 2 文字）を CR に戻すかの指定を返す。
     *
     * <p>
     * {@code true}＝戻す、{@code false}＝戻さない（{@code LineSeparatorInterpreter} を設定していない）、
     * {@code null}＝指定なし。指定なしは {@code true} と同じに変換するが、値に {@code \r}（Excel→YAML）や CR（YAML→Excel）があれば
     * 値が変わりうることを警告する。
     * </p>
     *
     * @return 指定（{@code null} は指定なし）
     */
    public Boolean getSendSyncInterpretsLineSeparator() {
        return sendSyncInterpretsLineSeparator;
    }

    /**
     * {@link ConversionRequest} のビルダ。
     *
     * <p>{@code sourceFormat}／{@code targetFormat}／{@code inputPath}／{@code outputPath} は必須。</p>
     */
    public static final class Builder {

        /** 変換元形式 */
        private DataFormat sourceFormat;

        /** 変換先形式 */
        private DataFormat targetFormat;

        /** 入力ディレクトリ */
        private Path inputPath;

        /** 出力ディレクトリ */
        private Path outputPath;

        /** 出力先が既存の場合に上書きするか */
        private boolean overwrite;

        /** 取り込み対象を絞る glob パターン */
        private final List<String> includes = new ArrayList<>();

        /** 除外する glob パターン */
        private final List<String> excludes = new ArrayList<>();

        /** 変換対象から除外するシート名 */
        private final List<String> excludeSheets = new ArrayList<>();

        /** Excel 出力整形設定（未設定なら {@code null}） */
        private ExcelFormatConfig excelFormatConfig;

        /** FW 制御ヘッダの項目名 */
        private final List<String> fwHeaderFields = new ArrayList<>();

        /** 送信同期メッセージのパーサが {@code \r} を CR に戻すか（未設定なら {@code null}） */
        private Boolean sendSyncInterpretsLineSeparator;

        /**
         * 送信同期メッセージのパーサが {@code \r} を CR に戻すかを設定する。
         *
         * <p>
         * プロジェクトの {@code messagingTestDataParser} に {@code LineSeparatorInterpreter} を設定しているなら
         * {@code true}、設定していない（解説書の設定例）なら {@code false} を指定する。{@code false} のとき、
         * 送信同期メッセージの {@code \r}（2 文字）は CR に直さず、CR は {@code \r} に直さずに変換する
         * （どちらの変換方向でも、Excel 形式のテストと YAML 形式のテストが同じ値を読む）。
         * 変換ツールはプロジェクトの設定を読まないため、利用者がこの指定を設定に合わせる。
         * {@code null}（未指定）は {@code true} と同じに変換し、値に {@code \r}（Excel→YAML）や CR（YAML→Excel）があれば警告する。
         * </p>
         *
         * @param value 指定（{@code null} 可）
         * @return 自身
         */
        public Builder sendSyncInterpretsLineSeparator(Boolean value) {
            this.sendSyncInterpretsLineSeparator = value;
            return this;
        }

        /**
         * 変換元形式を設定する。
         *
         * @param sourceFormat 変換元形式
         * @return 自身
         */
        public Builder sourceFormat(DataFormat sourceFormat) {
            this.sourceFormat = sourceFormat;
            return this;
        }

        /**
         * 変換先形式を設定する。
         *
         * @param targetFormat 変換先形式
         * @return 自身
         */
        public Builder targetFormat(DataFormat targetFormat) {
            this.targetFormat = targetFormat;
            return this;
        }

        /**
         * 入力ディレクトリを設定する。
         *
         * @param inputPath 入力ディレクトリ
         * @return 自身
         */
        public Builder inputPath(Path inputPath) {
            this.inputPath = inputPath;
            return this;
        }

        /**
         * 出力ディレクトリを設定する。
         *
         * @param outputPath 出力ディレクトリ
         * @return 自身
         */
        public Builder outputPath(Path outputPath) {
            this.outputPath = outputPath;
            return this;
        }

        /**
         * 上書き可否を設定する。
         *
         * @param overwrite 出力先が既存の場合に上書きするなら {@code true}
         * @return 自身
         */
        public Builder overwrite(boolean overwrite) {
            this.overwrite = overwrite;
            return this;
        }

        /**
         * 取り込み対象を絞る glob パターンを追加する。
         *
         * @param pattern glob パターン（入力ディレクトリからの相対パスに対して評価）
         * @return 自身
         */
        public Builder include(String pattern) {
            this.includes.add(pattern);
            return this;
        }

        /**
         * 変換対象から除外するシート名を追加する。
         *
         * @param sheetName 除外するシート名（異常系データ等・中間モデル化できないもの）
         * @return 自身
         */
        public Builder excludeSheet(String sheetName) {
            this.excludeSheets.add(sheetName);
            return this;
        }

        /**
         * 除外する glob パターンを追加する。
         *
         * @param pattern glob パターン（入力ディレクトリからの相対パスに対して評価）
         * @return 自身
         */
        public Builder exclude(String pattern) {
            this.excludes.add(pattern);
            return this;
        }

        /**
         * 取り込み対象を絞る glob パターンをリストでまとめて追加する。
         *
         * <p>{@code null} を渡した場合は何もしない。</p>
         *
         * @param patterns glob パターンのリスト
         * @return 自身
         */
        public Builder includes(List<String> patterns) {
            if (patterns != null) {
                patterns.forEach(this::include);
            }
            return this;
        }

        /**
         * 除外する glob パターンをリストでまとめて追加する。
         *
         * <p>{@code null} を渡した場合は何もしない。</p>
         *
         * @param patterns glob パターンのリスト
         * @return 自身
         */
        public Builder excludes(List<String> patterns) {
            if (patterns != null) {
                patterns.forEach(this::exclude);
            }
            return this;
        }

        /**
         * 除外するシート名をリストでまとめて追加する。
         *
         * <p>{@code null} を渡した場合は何もしない。</p>
         *
         * @param sheetNames 除外するシート名のリスト
         * @return 自身
         */
        public Builder excludeSheets(List<String> sheetNames) {
            if (sheetNames != null) {
                sheetNames.forEach(this::excludeSheet);
            }
            return this;
        }

        /**
         * Excel 出力整形設定を設定する。
         *
         * @param config Excel 出力整形設定（{@code null} なら {@link ExcelFormatConfig#defaults()} を使う）
         * @return 自身
         */
        public Builder excelFormatConfig(ExcelFormatConfig config) {
            this.excelFormatConfig = config;
            return this;
        }

        /**
         * FW 制御ヘッダの項目名をリストで設定する。前回の呼び出しで設定した項目名は、置き換える。
         *
         * <p>
         * 電文のテストデータで、FW 制御ヘッダの項目名を既定から変えているプロジェクトが、
         * 環境設定ファイルの {@code reader.fwHeaderfields} にカンマ区切りで書く項目名を、1 項目ずつ指定する。
         * 指定した項目名は、既定の項目名（{@code requestId}・{@code userId}・{@code resendFlag}・
         * {@code resultCode}）に足さずに置き換える。{@code null} または空のリストを渡した場合は、
         * 項目名の指定をなくす（システムリポジトリの値で読み、無ければ既定の項目名で読む）。
         * </p>
         *
         * @param names FW 制御ヘッダの項目名のリスト（{@code null} 可）
         * @return 自身
         * @throws IllegalArgumentException {@code null} の項目名、空の項目名、カンマを含む項目名、
         *                                  または前後に空白がある項目名が含まれる場合
         */
        public Builder fwHeaderFields(List<String> names) {
            List<String> validated = new ArrayList<>();
            if (names != null) {
                for (String name : names) {
                    validated.add(requireValidFwHeaderField(name));
                }
            }
            fwHeaderFields.clear();
            fwHeaderFields.addAll(validated);
            return this;
        }

        /**
         * FW 制御ヘッダの項目名として使えることを検証する。
         *
         * @param name 項目名
         * @return {@code name}
         * @throws IllegalArgumentException 項目名が {@code null}・空・カンマを含む・前後に空白がある場合
         */
        private static String requireValidFwHeaderField(String name) {
            if (name == null) {
                throw new IllegalArgumentException("fwHeaderFields must not contain a null element");
            }
            if (name.isEmpty()) {
                throw new IllegalArgumentException("fwHeaderFields must not contain an empty name");
            }
            if (name.contains(",")) {
                throw new IllegalArgumentException("a name in fwHeaderFields must not contain ','"
                        + " (reader.fwHeaderfields is split by commas). name=[" + name + "]");
            }
            if (!name.equals(name.trim())) {
                throw new IllegalArgumentException("a name in fwHeaderFields must not have leading or trailing"
                        + " whitespace. name=[" + name + "]");
            }
            return name;
        }

        /**
         * リクエストを生成する。
         *
         * @return 不変リクエスト
         * @throws IllegalArgumentException 必須項目が未設定の場合
         */
        public ConversionRequest build() {
            require(sourceFormat, "sourceFormat");
            require(targetFormat, "targetFormat");
            require(inputPath, "inputPath");
            require(outputPath, "outputPath");
            return new ConversionRequest(this);
        }

        /**
         * 必須項目が設定済みかを検証する。
         *
         * @param value 値
         * @param name  項目名
         * @throws IllegalArgumentException {@code value} が {@code null} の場合
         */
        private static void require(Object value, String name) {
            if (value == null) {
                throw new IllegalArgumentException(name + " is required");
            }
        }
    }
}
