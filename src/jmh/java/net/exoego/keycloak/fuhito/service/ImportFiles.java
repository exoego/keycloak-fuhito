package net.exoego.keycloak.fuhito.service;

/**
 * CSV files like the ones a realm loads from its HR system, with Japanese headers as a spreadsheet saves them.
 */
final class ImportFiles {

    // Each unit above the last level has this many children, so the tree is a few levels deep.
    private static final int CHILDREN = 8;

    private ImportFiles() {
    }

    /**
     * A tree of org units. The first unit is the root, and each other unit comes after its parent.
     *
     * @param count the number of units
     * @param label a word in each name, so that two files with other labels rename every unit
     * @return the text of the file
     */
    static String orgUnitFile(int count, String label) {
        StringBuilder csv = new StringBuilder("\uFEFF外部ID,主言語,名称,略称,よみがな,名称:en,親の外部ID,表示順\n");
        for (int i = 0; i < count; i++) {
            String parent = i == 0 ? "" : "U" + (i - 1) / CHILDREN;
            csv.append("U").append(i).append(",ja,")
                    .append("\"第").append(i).append("営業部, ").append(label).append("\",")
                    .append("営").append(i).append(',')
                    .append("だい").append(i).append("えいぎょうぶ,")
                    .append("\"Sales Division ").append(i).append(", ").append(label).append("\",")
                    .append(parent).append(',')
                    .append(i % CHILDREN).append('\n');
        }
        return csv.toString();
    }

    /**
     * People without a Keycloak user.
     *
     * @param count the number of people
     * @return the text of the file
     */
    static String peopleFile(int count) {
        StringBuilder csv = new StringBuilder("\uFEFF外部ID,主言語,名称,よみがな,名称:en,よみがな:en\n");
        for (int i = 0; i < count; i++) {
            csv.append("P").append(i).append(",ja,")
                    .append("山田 太郎").append(i).append(',')
                    .append("やまだ たろう").append(i).append(',')
                    .append("Taro Yamada ").append(i).append(',')
                    .append("yamada taro ").append(i).append('\n');
        }
        return csv.toString();
    }
}
