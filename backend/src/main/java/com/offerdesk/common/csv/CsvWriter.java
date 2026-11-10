package com.offerdesk.common.csv;

import java.util.List;

/**
 * RFC 4180 CSV 转义，并统一处理 Excel 公式注入。
 *
 * <p>以 {@code = + - @}、制表符或回车开头的单元格前补单引号，
 * 避免用户可控内容（公司名、岗位标题、JD 等）在 Excel 中被当作公式执行。
 */
public final class CsvWriter {

    private CsvWriter() {
    }

    public static String cell(String value) {
        String text = value == null ? "" : value;
        if (!text.isEmpty() && "=+-@\t\r".indexOf(text.charAt(0)) >= 0) {
            text = "'" + text;
        }
        if (text.contains(",") || text.contains("\"") || text.contains("\n") || text.contains("\r")) {
            return "\"" + text.replace("\"", "\"\"") + "\"";
        }
        return text;
    }

    public static String row(List<String> values) {
        StringBuilder line = new StringBuilder();
        for (int index = 0; index < values.size(); index++) {
            if (index > 0) {
                line.append(',');
            }
            line.append(cell(values.get(index)));
        }
        return line.toString();
    }
}
