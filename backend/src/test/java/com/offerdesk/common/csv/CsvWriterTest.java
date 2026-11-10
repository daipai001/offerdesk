package com.offerdesk.common.csv;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class CsvWriterTest {

    @Test
    void prefixesFormulaCharacters() {
        assertEquals("'=1+1", CsvWriter.cell("=1+1"));
        assertEquals("'+cmd", CsvWriter.cell("+cmd"));
        assertEquals("'-2+3", CsvWriter.cell("-2+3"));
        assertEquals("'@SUM(A1)", CsvWriter.cell("@SUM(A1)"));
        assertEquals("'\tvalue", CsvWriter.cell("\tvalue"));
    }

    @Test
    void quotesCommasQuotesAndNewlines() {
        assertEquals("\"a,b\"", CsvWriter.cell("a,b"));
        assertEquals("\"a\"\"b\"", CsvWriter.cell("a\"b"));
        assertEquals("\"a\nb\"", CsvWriter.cell("a\nb"));
    }

    @Test
    void joinsRow() {
        assertEquals("a,'=1,c", CsvWriter.row(java.util.List.of("a", "=1", "c")));
    }
}
