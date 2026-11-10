package com.offerdesk.module.user.match.support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

class SalaryParserTest {

    @Test
    void parsesMonthlyK() {
        SalaryParser.Range range = SalaryParser.parse("20-35K");
        assertEquals(20, range.min(), 0.01);
        assertEquals(35, range.max(), 0.01);
    }

    @Test
    void parsesAnnualTenThousandAsMonthlyK() {
        SalaryParser.Range range = SalaryParser.parse("20-30万");
        assertEquals(20 * 10 / 12.0, range.min(), 0.01);
        assertEquals(30 * 10 / 12.0, range.max(), 0.01);
    }

    @Test
    void parsesExplicitAnnualAndSingleValue() {
        SalaryParser.Range range = SalaryParser.parse("年薪30万");
        assertEquals(22.5, range.min(), 0.01);
        assertEquals(27.5, range.max(), 0.01);
    }

    @Test
    void appliesThirteenthMonthPay() {
        SalaryParser.Range range = SalaryParser.parse("15K·14薪");
        assertEquals(15.75, range.min(), 0.01);
        assertEquals(19.25, range.max(), 0.01);
    }

    @Test
    void parsesDailyYuanAsMonthlyK() {
        SalaryParser.Range range = SalaryParser.parse("120-150元/天");
        assertEquals(120 * 21.75 / 1000, range.min(), 0.01);
        assertEquals(150 * 21.75 / 1000, range.max(), 0.01);
    }

    @Test
    void ignoresNegotiable() {
        assertNull(SalaryParser.parse("面议"));
        assertNull(SalaryParser.parse(""));
    }
}
