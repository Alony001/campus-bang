package com.campus.bang.tool;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * CSV 解析是 D4 的核心：教务导出格式五花八门，解析器必须宽容，
 * 但宽容不等于瞎猜 —— 猜不出来就报错，不能默默写成一条错课。
 */
class CsvTimetableParserTest {

    @Test
    void parsesStandardSevenColumnRows() {
        String csv = """
                课程名,星期,开始节,结束节,周次,老师,地点
                数据结构,1,1,2,1-16,王建国,教三201
                计算机网络,2,3,4,1-16,张丽,教三305
                """;
        List<CsvTimetableParser.ParsedRow> rows = CsvTimetableParser.parse(csv);
        assertEquals(2, rows.size());
        assertTrue(rows.get(0).ok());

        var bo = rows.get(0).bo();
        assertEquals("数据结构", bo.getCourseName());
        assertEquals((short) 1, bo.getWeekday());
        assertEquals((short) 1, bo.getStartSection());
        assertEquals((short) 2, bo.getEndSection());
        assertEquals((short) 1, bo.getWeekStart());
        assertEquals((short) 16, bo.getWeekEnd());
        assertEquals((short) 0, bo.getWeekType());
        assertEquals("王建国", bo.getTeacher());
        assertEquals("教三201", bo.getLocation());
    }

    @Test
    void skipsHeaderRowAndBlankLines() {
        String csv = "\uFEFF课程名,星期,开始节,结束节\r\n\r\n数据结构,1,1,2,1-16\r\n";
        List<CsvTimetableParser.ParsedRow> rows = CsvTimetableParser.parse(csv);
        assertEquals(1, rows.size());
        assertEquals("数据结构", rows.get(0).bo().getCourseName());
    }

    @ParameterizedTest
    @CsvSource({"周一,1", "星期二,2", "礼拜三,3", "4,4", "周五,5", "六,6", "周日,7", "天,7"})
    void acceptsEveryCommonWeekdaySpelling(String raw, int expected) {
        assertEquals((short) expected, CsvTimetableParser.parseWeekday(raw));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "星期八", "abc", "0", "8"})
    void rejectsUnknownWeekday(String raw) {
        assertNull(CsvTimetableParser.parseWeekday(raw));
    }

    @Test
    void parsesWeekSpecWithParity() {
        assertArrayEquals(new Short[]{1, 16, 0}, CsvTimetableParser.parseWeeks("1-16"));
        assertArrayEquals(new Short[]{1, 16, 1}, CsvTimetableParser.parseWeeks("1-16单"));
        assertArrayEquals(new Short[]{2, 16, 2}, CsvTimetableParser.parseWeeks("2-16双"));
        // 单个数字等于「只有这一周」
        assertArrayEquals(new Short[]{5, 5, 0}, CsvTimetableParser.parseWeeks("5"));
        // 中文破折号也认
        assertArrayEquals(new Short[]{1, 8, 0}, CsvTimetableParser.parseWeeks("1—8"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0-16", "1-31", "16-1", "abc", ""})
    void rejectsImpossibleWeekSpec(String raw) {
        assertNull(CsvTimetableParser.parseWeeks(raw));
    }

    @Test
    void rejectsReversedOrOutOfRangeSections() {
        assertNull(CsvTimetableParser.parseSections("5", "3"));
        assertNull(CsvTimetableParser.parseSections("0", "2"));
        assertNull(CsvTimetableParser.parseSections("11", "13"));
        assertArrayEquals(new Short[]{3, 4}, CsvTimetableParser.parseSections("3", "4"));
    }

    @Test
    void acceptsTabAndFullWidthCommaAndQuotedCell() {
        List<CsvTimetableParser.ParsedRow> tab = CsvTimetableParser.parse("数据结构\t1\t1\t2\t1-16\t王建国\t教三201");
        assertEquals(1, tab.size());
        assertEquals("数据结构", tab.get(0).bo().getCourseName());

        List<CsvTimetableParser.ParsedRow> fullWidth =
                CsvTimetableParser.parse("数据结构，1，1，2，1-16，王建国，教三201");
        assertEquals(1, fullWidth.size());
        assertEquals("教三201", fullWidth.get(0).bo().getLocation());

        List<CsvTimetableParser.ParsedRow> quoted =
                CsvTimetableParser.parse("\"数据结构, 第三版\",1,1,2,1-16,王建国,教三201");
        assertEquals("数据结构, 第三版", quoted.get(0).bo().getCourseName());
    }

    @Test
    void defaultsWeekRangeWhenWeekCellMissing() {
        List<CsvTimetableParser.ParsedRow> rows = CsvTimetableParser.parse("数据结构,1,1,2");
        assertEquals(1, rows.size());
        assertEquals((short) 1, rows.get(0).bo().getWeekStart());
        assertEquals((short) 16, rows.get(0).bo().getWeekEnd());
        assertNull(rows.get(0).bo().getTeacher());
    }

    @Test
    void oneBadLineDoesNotKillTheOthers() {
        String csv = """
                数据结构,1,1,2,1-16
                坏行,星期八,1,2
                ,3,5,6
                计算机网络,2,3,4,1-16
                """;
        List<CsvTimetableParser.ParsedRow> rows = CsvTimetableParser.parse(csv);
        assertEquals(4, rows.size());
        assertTrue(rows.get(0).ok());
        assertFalse(rows.get(1).ok());
        assertTrue(rows.get(1).error().contains("星期"));
        assertFalse(rows.get(2).ok());
        assertTrue(rows.get(3).ok());
        // 文本块开头那行换行不算内容，所以「坏行」是第 2 行
        assertEquals(2, rows.get(1).lineNo());
    }

    @Test
    void emptyInputProducesNoRows() {
        assertTrue(CsvTimetableParser.parse("").isEmpty());
        assertTrue(CsvTimetableParser.parse(null).isEmpty());
        assertTrue(CsvTimetableParser.parse("   \n  \n").isEmpty());
    }

    @Test
    void templateIsItselfParseable() {
        List<CsvTimetableParser.ParsedRow> rows = CsvTimetableParser.parse(CsvTimetableParser.TEMPLATE);
        assertEquals(4, rows.size());
        rows.forEach(r -> assertTrue(r.ok(), "模板里的行必须能解析：" + r.error()));
    }
}
