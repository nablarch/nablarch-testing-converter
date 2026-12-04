package nablarch.test.tool.converter.reader;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;

/**
 * カラム名のリストから重複を除く処理。
 *
 * <p>
 * 本体は、テーブルのカラム名を大文字にして扱い、同じカラム名が複数あれば、後ろの値だけを使う。
 * Excel 形式のヘッダ行で同じカラム名を書いた場合や、YAML 形式の 1 つの行で大文字・小文字だけが違うキー
 * （{@code id} と {@code ID}）を書いた場合に、同じカラム名が複数になる。そのまま出力すると、
 * 同じキーが複数ある読めない YAML や、同じカラム名の列が複数ある Excel になる。そのため、本体と同じく後ろのカラムを採用し、
 * 前のカラムを除く。残ったカラムの順序は、元の順序を保つ。
 * </p>
 */
public final class DuplicateColumnNames {

    /** インスタンス化させない。 */
    private DuplicateColumnNames() {
    }

    /**
     * 重複したカラム名を除く（後ろのカラムを採用する）。
     *
     * @param columnNames 元のカラム名（重複を含む可能性がある）
     * @param onDuplicate 重複を見つけたときの処理。重複したカラム名ごとに 1 回、カラム名と、採用するカラムの位置（1 始まり）を渡して呼ぶ
     * @return 重複を除いたカラム名（新しいリスト。元の順序を保つ）
     */
    public static List<String> remove(List<String> columnNames, BiConsumer<String, Integer> onDuplicate) {
        Map<String, Integer> lastIndex = new HashMap<>();
        for (int i = 0; i < columnNames.size(); i++) {
            lastIndex.put(columnNames.get(i), i);
        }
        Set<String> reported = new HashSet<>();
        List<String> result = new ArrayList<>(lastIndex.size());
        for (int i = 0; i < columnNames.size(); i++) {
            String name = columnNames.get(i);
            if (lastIndex.get(name) != i) {
                if (reported.add(name)) {
                    onDuplicate.accept(name, lastIndex.get(name) + 1);
                }
            } else {
                result.add(name);
            }
        }
        return result;
    }
}
