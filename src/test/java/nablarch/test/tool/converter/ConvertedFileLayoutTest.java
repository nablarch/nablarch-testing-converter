package nablarch.test.tool.converter;

import static org.hamcrest.CoreMatchers.is;
import static org.junit.Assert.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Stream;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/**
 * 変換結果のファイル配置（ディレクトリ構造）を検証するテストクラス。
 *
 * <p>
 * Excel→YAML は、ブック {@code X.xlsx} を、ディレクトリ {@code X/} 配下の、シートごとの {@code <シート名>.yaml} に出力する。
 * YAML→Excel は、その逆で、ディレクトリ {@code X/} 配下の YAML を、ブック {@code X.xlsx} にまとめる。
 * この規則は、次のテストデータの置き方に当てはまる。ブックの中身は、配置の確認には関係しないため、
 * どのテストも、1 つのテーブルだけを持つ単純なシートを使う。
 * </p>
 * <ul>
 *   <li>送信同期メッセージの電文（取引単体テスト、{@code sendSyncTestData}）: Excel 形式は、リクエスト ID と同じ名前の
 *       ブック（シートは {@code message}）、YAML 形式は、リクエスト ID と同じ名前のディレクトリ配下の
 *       {@code message.yaml}。ブックとディレクトリが、そのまま対応する</li>
 *   <li>マスタデータ（{@code masterdata.dir}）: Excel 形式は {@code MASTER_DATA.xlsx}。変換すると
 *       {@code MASTER_DATA/<シート名>.yaml} になる。YAML 形式は、{@code masterdata.dir} の直下に
 *       {@code MASTER_DATA*.yaml} を並べるため、変換結果は置き方が異なる。変換結果のファイルを直下に移し、
 *       {@code MASTER_DATA*.yaml} に合う名前に変えて使う（変換ツールは、マスタデータを特別扱いしない）</li>
 * </ul>
 *
 * @author kiyobot
 */
public class ConvertedFileLayoutTest {

    /** 一時ディレクトリ */
    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    /**
     * Given: シート 2 枚（{@code Sheet1}・{@code Sheet2}）のマスタデータ用のブック {@code MASTER_DATA.xlsx}。
     * When : Excel→YAML に変換する。
     * Then : {@code MASTER_DATA/Sheet1.yaml} と {@code MASTER_DATA/Sheet2.yaml} になり、出力ルートの直下にファイルは無い。
     */
    @Test
    public void masterData_excelToYaml_isOneDirectoryOfSheetYaml() throws Exception {
        Path in = folder.newFolder().toPath();
        Path out = folder.newFolder().toPath();
        writeBook(in.resolve("MASTER_DATA.xlsx"), "Sheet1", "Sheet2");

        convert(DataFormat.XLS, DataFormat.YAML, in, out);

        assertThat(listRelative(out), is(Arrays.asList("MASTER_DATA/Sheet1.yaml", "MASTER_DATA/Sheet2.yaml")));
    }

    /**
     * Given: {@code MASTER_DATA/Sheet1.yaml} と {@code MASTER_DATA/Sheet2.yaml}（上のテストの出力）。
     * When : YAML→Excel に変換する。
     * Then : シート 2 枚の {@code MASTER_DATA.xlsx} に戻る。
     */
    @Test
    public void masterData_yamlToExcel_isOneBook() throws Exception {
        Path in = folder.newFolder().toPath();
        Path mid = folder.newFolder().toPath();
        Path out = folder.newFolder().toPath();
        writeBook(in.resolve("MASTER_DATA.xlsx"), "Sheet1", "Sheet2");
        convert(DataFormat.XLS, DataFormat.YAML, in, mid);

        convert(DataFormat.YAML, DataFormat.XLS, mid, out);

        assertThat(listRelative(out), is(Collections.singletonList("MASTER_DATA.xlsx")));
        assertThat(sheetNames(out.resolve("MASTER_DATA.xlsx")), is(Arrays.asList("Sheet1", "Sheet2")));
    }

    /**
     * Given: 入力ルートの直下に、{@code MASTER_DATA_users.yaml} のように並べた YAML（YAML 形式の {@code masterdata.dir}
     *        の置き方）。
     * When : YAML→Excel に変換する。
     * Then : ブックの名前は、入力ルートのディレクトリ名になり、{@code MASTER_DATA.xlsx} にならない。
     *
     * <p>
     * 現在の動作を記録するテストである。変換ツールは、直下に並べた {@code MASTER_DATA*.yaml} を、マスタデータとして
     * 特別扱いしない。この扱いを変えるときは、このテストも変える。
     * </p>
     */
    @Test
    public void masterData_yamlPlacedFlatInInputRoot_isNamedAfterInputRoot() throws Exception {
        Path in = folder.newFolder("masterdata-dir").toPath();
        Path out = folder.newFolder().toPath();
        Files.write(in.resolve("MASTER_DATA_users.yaml"),
                ("setup_tables:\n  - table: \"USERS\"\n    rows:\n      - {\"KEY\": \"1\"}\n")
                        .getBytes(StandardCharsets.UTF_8));

        convert(DataFormat.YAML, DataFormat.XLS, in, out);

        assertThat(listRelative(out), is(Collections.singletonList("masterdata-dir.xlsx")));
    }

    /**
     * Given: リクエスト ID と同じ名前のブック {@code RM11AC0001.xlsx}・{@code RM11AC0002.xlsx}（シートは {@code message}）。
     * When : Excel→YAML に変換する。
     * Then : リクエスト ID と同じ名前のディレクトリ {@code RM11AC0001/}・{@code RM11AC0002/} 配下に、{@code message.yaml}
     *        ができる。
     */
    @Test
    public void sendSync_excelToYaml_isOneDirectoryPerRequestId() throws Exception {
        Path in = folder.newFolder().toPath();
        Path out = folder.newFolder().toPath();
        writeBook(in.resolve("RM11AC0001.xlsx"), "message");
        writeBook(in.resolve("RM11AC0002.xlsx"), "message");

        convert(DataFormat.XLS, DataFormat.YAML, in, out);

        assertThat(listRelative(out), is(Arrays.asList("RM11AC0001/message.yaml", "RM11AC0002/message.yaml")));
    }

    /**
     * Given: リクエスト ID と同じ名前のディレクトリ {@code RM11AC0001/}・{@code RM11AC0002/} 配下の {@code message.yaml}。
     * When : YAML→Excel に変換する。
     * Then : リクエスト ID と同じ名前のブックになり、シートは {@code message} になる。
     */
    @Test
    public void sendSync_yamlToExcel_isOneBookPerRequestId() throws Exception {
        Path in = folder.newFolder().toPath();
        Path mid = folder.newFolder().toPath();
        Path out = folder.newFolder().toPath();
        writeBook(in.resolve("RM11AC0001.xlsx"), "message");
        writeBook(in.resolve("RM11AC0002.xlsx"), "message");
        convert(DataFormat.XLS, DataFormat.YAML, in, mid);

        convert(DataFormat.YAML, DataFormat.XLS, mid, out);

        assertThat(listRelative(out), is(Arrays.asList("RM11AC0001.xlsx", "RM11AC0002.xlsx")));
        assertThat(sheetNames(out.resolve("RM11AC0002.xlsx")), is(Collections.singletonList("message")));
    }

    /**
     * Given: 入力ルートのサブディレクトリ配下のブック {@code sub/RM11AC0001.xlsx}。
     * When : Excel→YAML に変換し、その結果を YAML→Excel に変換する。
     * Then : サブディレクトリの構造が保たれ、{@code sub/RM11AC0001/message.yaml}、{@code sub/RM11AC0001.xlsx} になる。
     */
    @Test
    public void subDirectory_isKeptInBothDirections() throws Exception {
        Path in = folder.newFolder().toPath();
        Path mid = folder.newFolder().toPath();
        Path out = folder.newFolder().toPath();
        Files.createDirectories(in.resolve("sub"));
        writeBook(in.resolve("sub").resolve("RM11AC0001.xlsx"), "message");

        convert(DataFormat.XLS, DataFormat.YAML, in, mid);
        assertThat(listRelative(mid), is(Collections.singletonList("sub/RM11AC0001/message.yaml")));

        convert(DataFormat.YAML, DataFormat.XLS, mid, out);
        assertThat(listRelative(out), is(Collections.singletonList("sub/RM11AC0001.xlsx")));
    }

    /**
     * Given: 名前に {@code .} を含むブック {@code A.B.xlsx}。
     * When : Excel→YAML に変換し、その結果を YAML→Excel に変換する。
     * Then : 拡張子だけが取り除かれ（最後の {@code .} 以降）、{@code A.B/message.yaml}、{@code A.B.xlsx} になる。
     */
    @Test
    public void bookNameWithDot_onlyExtensionIsStripped() throws Exception {
        Path in = folder.newFolder().toPath();
        Path mid = folder.newFolder().toPath();
        Path out = folder.newFolder().toPath();
        writeBook(in.resolve("A.B.xlsx"), "message");

        convert(DataFormat.XLS, DataFormat.YAML, in, mid);
        assertThat(listRelative(mid), is(Collections.singletonList("A.B/message.yaml")));

        convert(DataFormat.YAML, DataFormat.XLS, mid, out);
        assertThat(listRelative(out), is(Collections.singletonList("A.B.xlsx")));
    }

    /**
     * 入力ルートを出力ルートへ変換する。
     *
     * @param source 変換元の形式
     * @param target 変換先の形式
     * @param in     入力ルート
     * @param out    出力ルート
     */
    private static void convert(DataFormat source, DataFormat target, Path in, Path out) {
        TestDataConverter.convert(new ConversionRequest.Builder()
                .sourceFormat(source).targetFormat(target).inputPath(in).outputPath(out).build());
    }

    /**
     * 指定したシートを持つブックを書く。各シートに、1 テーブル（データ 1 行）を置く。
     *
     * @param file       ブックのパス
     * @param sheetNames シート名
     * @throws IOException 入出力エラー
     */
    private static void writeBook(Path file, String... sheetNames) throws IOException {
        String[][] rows = {{"SETUP_TABLE=T"}, {"KEY", "V"}, {"1", "a"}};
        Workbook book = new XSSFWorkbook();
        for (String name : sheetNames) {
            Sheet sheet = book.createSheet(name);
            for (int r = 0; r < rows.length; r++) {
                Row row = sheet.createRow(r);
                for (int c = 0; c < rows[r].length; c++) {
                    row.createCell(c).setCellValue(rows[r][c]);
                }
            }
        }
        try (OutputStream stream = Files.newOutputStream(file)) {
            book.write(stream);
        }
    }

    /**
     * ブックのシート名を、並び順に返す。
     *
     * @param file ブックのパス
     * @return シート名
     * @throws IOException 入出力エラー
     */
    private static List<String> sheetNames(Path file) throws IOException {
        List<String> names = new ArrayList<>();
        try (InputStream stream = Files.newInputStream(file)) {
            Workbook book = new XSSFWorkbook(stream);
            for (int i = 0; i < book.getNumberOfSheets(); i++) {
                names.add(book.getSheetName(i));
            }
        }
        return names;
    }

    /**
     * ディレクトリ配下のファイルを、ルートからの相対パス（{@code /} 区切り）の辞書順で返す。
     *
     * @param root ルート
     * @return 相対パスのリスト（ファイルのみ）
     * @throws IOException 入出力エラー
     */
    private static List<String> listRelative(Path root) throws IOException {
        List<String> result = new ArrayList<>();
        try (Stream<Path> files = Files.walk(root)) {
            files.filter(Files::isRegularFile)
                    .forEach(p -> result.add(root.relativize(p).toString().replace('\\', '/')));
        }
        Collections.sort(result);
        return result;
    }
}
