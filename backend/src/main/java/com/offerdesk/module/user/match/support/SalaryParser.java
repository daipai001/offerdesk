package com.offerdesk.module.user.match.support;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 薪资文本解析：统一折算成「月薪 K」后比较，避免年包、月薪、日薪混用。
 *
 * <p>支持：{@code 20-35K}、{@code 20-30万}、{@code 20-30万/年}、
 * {@code 年薪30万}、{@code 15K·14薪}、{@code 120-150元/天}。
 * 解析失败或「面议」返回 {@code null}，调用方按未知处理，不参与硬比较。
 */
public final class SalaryParser {

    private static final Pattern RANGE = Pattern.compile(
            "(\\d+(?:\\.\\d+)?)\\s*([kK千万元]?)\\s*[-~—至]\\s*(\\d+(?:\\.\\d+)?)\\s*([kK千万元]?)");
    private static final Pattern SINGLE = Pattern.compile(
            "(\\d+(?:\\.\\d+)?)\\s*([kK千万])");
    private static final Pattern MONTHS = Pattern.compile("(\\d{1,2})\\s*薪");
    private static final double WORK_DAYS_PER_MONTH = 21.75;

    private SalaryParser() {
    }

    public static Range parse(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String normalized = text.trim()
                .replace(" ", "")
                .replace("，", ",")
                .replace("－", "-")
                .toLowerCase(Locale.ROOT);
        if (normalized.contains("面议") || normalized.contains("negotiable")) {
            return null;
        }

        Matcher range = RANGE.matcher(normalized);
        if (range.find()) {
            String firstUnit = range.group(2);
            String secondUnit = range.group(4);
            if ((firstUnit == null || firstUnit.isBlank()) && secondUnit != null) {
                firstUnit = secondUnit;
            }
            if ((secondUnit == null || secondUnit.isBlank()) && firstUnit != null) {
                secondUnit = firstUnit;
            }
            double first = toMonthlyK(Double.parseDouble(range.group(1)), firstUnit, normalized);
            double second = toMonthlyK(Double.parseDouble(range.group(3)), secondUnit, normalized);
            return new Range(Math.min(first, second), Math.max(first, second), text);
        }

        Matcher single = SINGLE.matcher(normalized);
        if (single.find()) {
            double value = toMonthlyK(Double.parseDouble(single.group(1)), single.group(2), normalized);
            return new Range(value * 0.9, value * 1.1, text);
        }
        return null;
    }

    private static double toMonthlyK(double value, String unit, String text) {
        String normalizedUnit = unit == null ? "" : unit;
        boolean daily = text.contains("/天") || text.contains("/日") || text.contains("日薪")
                || text.contains("元/天") || text.contains("元/日");
        boolean annual = text.contains("年薪") || text.contains("/年") || text.contains("年包")
                || (normalizedUnit.equals("万") && !text.contains("/月") && !text.contains("月薪"));
        boolean monthly = text.contains("/月") || text.contains("月薪");

        double monthlyK;
        if (normalizedUnit.equals("万")) {
            monthlyK = monthly ? value * 10 : value * 10 / 12;
        } else if (normalizedUnit.equals("元")) {
            if (daily) {
                monthlyK = value * WORK_DAYS_PER_MONTH / 1000;
            } else if (annual) {
                monthlyK = value / 12 / 1000;
            } else {
                monthlyK = value / 1000;
            }
        } else if (normalizedUnit.equals("k") || normalizedUnit.equals("千")) {
            monthlyK = annual && !monthly ? value / 12 : value;
        } else if (value >= 1000) {
            // 没有单位但数值明显是「元」：按元处理；带 /天、/年时再按周期折算
            if (daily) {
                monthlyK = value * WORK_DAYS_PER_MONTH / 1000;
            } else if (annual) {
                monthlyK = value / 12 / 1000;
            } else {
                monthlyK = value / 1000;
            }
        } else {
            // 没有单位的 20-35 按行业惯例视为 K
            monthlyK = annual && !monthly ? value / 12 : value;
        }

        Matcher months = MONTHS.matcher(text);
        if (months.find()) {
            int count = Integer.parseInt(months.group(1));
            if (count >= 12 && count <= 24) {
                monthlyK = monthlyK * count / 12.0;
            }
        }
        return monthlyK;
    }

    public record Range(double min, double max, String text) {
    }
}
