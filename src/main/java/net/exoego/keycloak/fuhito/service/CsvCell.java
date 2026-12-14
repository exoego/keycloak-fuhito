package net.exoego.keycloak.fuhito.service;

import java.util.regex.Pattern;

/**
 * The text of a cell that a spreadsheet must not run. A spreadsheet takes a cell that starts with one of a few
 * characters as a formula, and runs it on the machine of the person who opens the file.
 */
final class CsvCell {

    private static final String MARK = "'";

    private static final String STARTS_A_FORMULA = "=+-@\t\r";

    // A spreadsheet reads this as a number, and a text with the mark would not be one.
    private static final Pattern NEGATIVE_NUMBER = Pattern.compile("-\\d+(\\.\\d+)?");

    private CsvCell() {
    }

    /**
     * Puts the mark before a text that would start a formula. So does a text that starts with the mark, and a text
     * that equals {@code #CLEAR}, which {@link #fromCellText} would otherwise change or take as an order.
     *
     * @param text the stored text
     * @return the cell
     */
    static String toCellText(String text) {
        boolean marked = text.startsWith(MARK) || text.equals(CsvImportService.CLEAR)
                || (!text.isEmpty() && STARTS_A_FORMULA.indexOf(text.charAt(0)) >= 0
                        && !NEGATIVE_NUMBER.matcher(text).matches());
        return marked ? MARK + text : text;
    }

    /**
     * Takes the mark away, so a file that {@link #toCellText} made loads the stored text again.
     *
     * @param cell the cell
     * @return the text
     */
    static String fromCellText(String cell) {
        return cell.startsWith(MARK) ? cell.substring(1) : cell;
    }
}
