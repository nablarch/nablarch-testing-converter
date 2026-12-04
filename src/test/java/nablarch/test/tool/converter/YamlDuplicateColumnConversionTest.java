package nablarch.test.tool.converter;

import static org.hamcrest.CoreMatchers.containsString;
import static org.hamcrest.CoreMatchers.is;
import static org.junit.Assert.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/**
 * 大文字・小文字だけが違うカラム名（{@code id} と {@code ID}）を 1 つの行に書いた YAML を、変換した結果のテストクラス。
 *
 * <p>
 * 本体はカラム名を大文字にするため、2 つのキーは同じカラムになる。重複したまま出力すると、
 * 同じキーが 2 回並ぶ読めない YAML や、同じカラム名の列が 2 つある Excel になる。
 * 変換は、重複を除いて（後ろに書いたキーの値を採用して）出力する。
 * </p>
 */
public class YamlDuplicateColumnConversionTest {

    /** 一時ディレクトリ */
    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    /** 入力ルート */
    private Path in;

    /** 出力ルート */
    private Path out;

    /**
     * 入力に、{@code id} と {@code ID} を書いたテーブルの YAML を作る。
     *
     * @throws IOException 入出力エラー
     */
    @Before
    public void setUp() throws IOException {
        in = folder.newFolder("in").toPath();
        out = folder.newFolder("out").toPath();
        Path dir = Files.createDirectories(in.resolve("FooTest"));
        String yaml = "setup_tables:\n"
                + "  - table: \"users\"\n"
                + "    rows:\n"
                + "      - {id: \"a\", ID: \"b\"}\n";
        Files.write(dir.resolve("case1.yaml"), yaml.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Given: 1 つの行に {@code id: "a"} と {@code ID: "b"} を書いた YAML。
     * When : YAML→YAML に変換する。
     * Then : {@code "ID": "b"} が 1 つだけ出力され、その YAML を YAML→Excel に変換できる
     *        （{@code "ID"} が 2 回出力されていると、変換は {@code Failed to parse YAML file} で失敗する）。
     */
    @Test
    public void yamlToYaml_outputsSingleIdColumnThatCanBeConvertedToExcel() throws Exception {
        // When
        TestDataConverter.convert(DataFormat.YAML, DataFormat.YAML, in, out);

        // Then
        String yaml = new String(Files.readAllBytes(out.resolve("FooTest/case1.yaml")), StandardCharsets.UTF_8);
        assertThat(count(yaml, "\"ID\""), is(1));
        assertThat(yaml, containsString("\"ID\": \"b\""));
        Path back = folder.newFolder("back").toPath();
        assertThat(TestDataConverter.convert(DataFormat.YAML, DataFormat.XLS, out, back), is(1));
    }

    /**
     * Given: setUp で作った YAML（{@code id: "a"} と {@code ID: "b"}）。
     * When : YAML→Excel に変換する。
     * Then : ヘッダ行の {@code ID} のカラムは 1 つで、値は {@code b} になる。
     */
    @Test
    public void yamlToExcel_writesSingleIdColumnWithLastValue() throws Exception {
        // When
        TestDataConverter.convert(DataFormat.YAML, DataFormat.XLS, in, out);

        // Then
        List<String> header = new ArrayList<>();
        List<String> values = new ArrayList<>();
        try (InputStream stream = Files.newInputStream(out.resolve("FooTest.xlsx"))) {
            Sheet sheet = new XSSFWorkbook(stream).getSheetAt(0);
            for (Cell cell : sheet.getRow(1)) {
                header.add(cell.getStringCellValue());
            }
            for (Cell cell : sheet.getRow(2)) {
                values.add(cell.getStringCellValue());
            }
        }
        assertThat(header, is(Collections.singletonList("ID")));
        assertThat(values, is(Collections.singletonList("b")));
    }

    /**
     * Given: キーを逆の順（{@code ID: "b"}、{@code id: "a"}）に書いた YAML と、別名の重複を 2 組書いた YAML。
     * When : YAML→YAML に変換する。
     * Then : どちらも、後ろに書いたキーの値が残る（大文字のキーが残るのではない）。
     *        別名の重複が 2 組あっても、どちらも 1 つのカラムになる。
     */
    @Test
    public void yamlToYaml_keepsLastKeyRegardlessOfCase() throws Exception {
        // Given
        Path dir = Files.createDirectories(in.resolve("FooTest"));
        String yaml = "setup_tables:\n"
                + "  - table: \"users\"\n"
                + "    rows:\n"
                + "      - {ID: \"b\", id: \"a\", Name: \"x\", NAME: \"y\"}\n";
        Files.write(dir.resolve("case1.yaml"), yaml.getBytes(StandardCharsets.UTF_8));

        // When
        TestDataConverter.convert(DataFormat.YAML, DataFormat.YAML, in, out);

        // Then
        String result = new String(Files.readAllBytes(out.resolve("FooTest/case1.yaml")), StandardCharsets.UTF_8);
        assertThat(count(result, "\"ID\""), is(1));
        assertThat(count(result, "\"NAME\""), is(1));
        assertThat(result, containsString("\"ID\": \"a\""));
        assertThat(result, containsString("\"NAME\": \"y\""));
    }

    /**
     * 文字列に、部分文字列が何回現れるかを数える。
     *
     * @param text 対象の文字列
     * @param part 数える部分文字列
     * @return 現れる回数
     */
    private static int count(String text, String part) {
        int count = 0;
        for (int i = text.indexOf(part); i >= 0; i = text.indexOf(part, i + part.length())) {
            count++;
        }
        return count;
    }
}
