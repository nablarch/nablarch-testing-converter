package nablarch.test.tool.converter.yaml;

import java.util.Objects;

/**
 * YAML テストデータ検証エラーを表す不変クラス。
 */
public final class ValidationError {

    /** 検証対象ファイルの絶対パス */
    private final String filePath;

    /**
     * エラーの位置。
     * 構造検証（V-COL など）では {@code setup_files[0].records[1].rows[2]} の形、
     * V-SCH ではスキーマ検証器が返す JSON パス（例: {@code $}）。
     * 読込・解析のエラー（V-IO・V-YAML）と、スキーマ検証そのものが失敗した場合は空文字
     */
    private final String location;

    /** エラーの説明 */
    private final String message;

    /**
     * コンストラクタ。
     *
     * @param filePath 検証対象ファイルの絶対パス
     * @param location エラーの位置。
     *                 構造検証（V-COL など）では {@code setup_files[0].records[1].rows[2]} の形、
     *                 V-SCH ではスキーマ検証器が返す JSON パス（例: {@code $}）。
     *                 読込・解析のエラー（V-IO・V-YAML）と、スキーマ検証そのものが失敗した場合は空文字
     * @param message  エラーの説明
     */
    public ValidationError(String filePath, String location, String message) {
        this.filePath = Objects.requireNonNull(filePath, "filePath");
        this.location = Objects.requireNonNull(location, "location");
        this.message  = Objects.requireNonNull(message,  "message");
    }

    /**
     * 検証対象ファイルの絶対パスを返す。
     *
     * @return 検証対象ファイルの絶対パス
     */
    public String getFilePath() {
        return filePath;
    }

    /**
     * エラーの位置を返す。
     *
     * @return エラーの位置。
     *         構造検証（V-COL など）では {@code setup_files[0].records[1].rows[2]} の形、
     *         V-SCH ではスキーマ検証器が返す JSON パス（例: {@code $}）。
     *         読込・解析のエラー（V-IO・V-YAML）と、スキーマ検証そのものが失敗した場合は空文字
     */
    public String getLocation() {
        return location;
    }

    /**
     * エラーの説明を返す。
     *
     * @return エラーの説明
     */
    public String getMessage() {
        return message;
    }

    @Override
    public String toString() {
        return "[" + filePath + "] " + location + ": " + message;
    }
}
