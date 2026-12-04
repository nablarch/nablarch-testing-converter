package nablarch.test.tool.converter;

import static org.hamcrest.CoreMatchers.containsString;
import static org.hamcrest.CoreMatchers.is;
import static org.junit.Assert.assertThat;
import static org.junit.Assert.fail;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/**
 * {@link NtfTestData#copyBookDirectory} のテスト。
 */
public class NtfTestDataCopyTest {

    /** 一時ディレクトリ */
    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    /**
     * Given: ブックと、参照先のファイルのあるディレクトリ。
     * When : ブック自身を写す場合と、写さない場合で、別のディレクトリに写す。
     * Then : 写さない場合は、ブック自身だけが写らない（拡張子だけが違う同じ名前の、ブックでないファイルは写る）。
     *
     * @throws Exception 予期しない例外
     */
    @Test
    public void copiesSiblingsWithOrWithoutBook() throws Exception {
        // Given
        Path from = folder.newFolder("from").toPath();
        Path book = Files.createFile(from.resolve("Foo.xls"));
        Files.createFile(from.resolve("ref.txt"));
        Files.createFile(from.resolve("Bar.xls"));
        // 拡張子だけが違う同じ名前でも、ブックでないファイルは、同じ名前のブックとはみなさない。
        Files.createFile(from.resolve("Foo.txt"));
        Path with = folder.newFolder("with").toPath();
        Path without = folder.newFolder("without").toPath();

        // When
        NtfTestData.copyBookDirectory(book, with, true);
        NtfTestData.copyBookDirectory(book, without, false);

        // Then
        assertThat(names(with), is(Arrays.asList("Bar.xls", "Foo.txt", "Foo.xls", "ref.txt")));
        assertThat(names(without), is(Arrays.asList("Bar.xls", "Foo.txt", "ref.txt")));
    }

    /**
     * Given: ブック（{@code Foo.xlsx}）と、拡張子だけが違う同じ名前のブック（{@code Foo.xls}）のあるディレクトリ。
     * When : ブック自身を写さずに、別のディレクトリに写す。
     * Then : 例外になる（写す先に別に用意したブックの代わりに、本体が {@code Foo.xls} を読んでしまうため）。
     *
     * @throws Exception 予期しない例外
     */
    @Test
    public void rejectsBookWithSameNameAndOtherExtension() throws Exception {
        // Given
        Path from = folder.newFolder("from").toPath();
        Path book = Files.createFile(from.resolve("Foo.xlsx"));
        Files.createFile(from.resolve("Foo.xls"));
        Path to = folder.newFolder("to").toPath();

        // When / Then
        try {
            NtfTestData.copyBookDirectory(book, to, false);
            fail("例外にならなかった");
        } catch (IllegalStateException e) {
            assertThat(e.getMessage(), containsString("Foo.xls"));
        }
    }

    /**
     * ディレクトリのファイル名を、名前の順に返す。
     *
     * @param dir ディレクトリ
     * @return ファイル名
     * @throws Exception 予期しない例外
     */
    private static List<String> names(Path dir) throws Exception {
        try (Stream<Path> files = Files.list(dir)) {
            return files.map(p -> p.getFileName().toString()).sorted().collect(Collectors.toList());
        }
    }
}
