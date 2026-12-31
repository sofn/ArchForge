package com.lesofn.archforge.meta.table.internal.util;

import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/** Reversible CSV escaping for spreadsheet formula prefixes and literal apostrophes. */
public final class MetaTableCsvCells {

    private MetaTableCsvCells() {
    }

    public static @Nullable String encode(@Nullable String value) {
        if (value != null && !value.isEmpty() && value.charAt(0) == '\'') {
            return "'" + value;
        }
        return sanitizeSpreadsheet(value);
    }

    public static String decode(String value) {
        if (value.length() > 1 && value.charAt(0) == '\'' &&
                (value.charAt(1) == '\'' || isFormulaPrefix(value.charAt(1)))) {
            return value.substring(1);
        }
        return value;
    }

    public static @Nullable String sanitizeSpreadsheet(@Nullable String value) {
        if (value == null || value.isEmpty() || isNumericText(value)) {
            return value;
        }
        return isFormulaPrefix(value.charAt(0)) ? "'" + value : value;
    }

    private static boolean isFormulaPrefix(char first) {
        return first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r';
    }

    private static boolean isNumericText(String value) {
        if (value.length() > 64) {
            return false;
        }
        try {
            new BigDecimal(value);
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }
}
