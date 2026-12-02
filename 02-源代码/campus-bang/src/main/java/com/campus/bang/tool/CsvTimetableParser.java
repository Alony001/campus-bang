package com.campus.bang.tool;

import com.campus.bang.tool.dto.TimetableBo;

import java.util.ArrayList;
import java.util.List;

/**
 * 课表 CSV 解析。
 *
 * 为什么是 CSV 而不是「导入教务」：多数教务系统支持导出 Excel／ICS，
 * 用户自己导出再粘贴进来，我们全程不接触任何账号，也不访问学校系统。
 *
 * 列顺序（表头可省）：
 *   课程名,星期,开始节,结束节,周次,老师,地点
 *
 * 宽容处理：逗号/制表符/中文逗号都认；「周三」「星期三」「3」都认；
 * 「3-4」「3」都认；「1-16」「1-16单」「1-16双」「5」都认。
 * 一行写错只让这一行失败，不连累其它行 —— 见 ImportResultVo。
 */
public final class CsvTimetableParser {

    private CsvTimetableParser() {
    }

    public static final String TEMPLATE = """
            课程名,星期,开始节,结束节,周次,老师,地点
            数据结构,1,1,2,1-16,王建国,教三201
            计算机网络,周二,3,4,1-16,张丽,教三305
            操作系统,3,5,6,1-8单,李强,教二108
            体育（羽毛球）,5,7,8,2-16双,陈刚,体育馆
            """;

    /** 一行解析结果。error 非空时 bo 为 null。 */
    public static final class ParsedRow {
        private final int lineNo;
        private final TimetableBo bo;
        private final String error;

        ParsedRow(int lineNo, TimetableBo bo, String error) {
            this.lineNo = lineNo;
            this.bo = bo;
            this.error = error;
        }

        public int lineNo() {
            return lineNo;
        }

        public TimetableBo bo() {
            return bo;
        }

        public String error() {
            return error;
        }

        public boolean ok() {
            return error == null;
        }
    }

    public static List<ParsedRow> parse(String csv) {
        List<ParsedRow> out = new ArrayList<>();
        if (csv == null || csv.isBlank()) {
            return out;
        }
        String text = csv.replace("\uFEFF", "").replace("\r\n", "\n").replace('\r', '\n');
        String[] lines = text.split("\n");
        for (int i = 0; i < lines.length; i++) {
            String raw = lines[i];
            int lineNo = i + 1;
            if (raw == null || raw.isBlank()) {
                continue;
            }
            List<String> cells = split(raw);
            // 表头：第一格含「课程」或「科目」就跳过
            if (isHeader(cells)) {
                continue;
            }
            out.add(parseLine(lineNo, cells));
        }
        return out;
    }

    private static boolean isHeader(List<String> cells) {
        if (cells.isEmpty()) {
            return false;
        }
        String first = cells.get(0).trim();
        return first.contains("课程") || first.contains("科目") || first.contains("名称");
    }

    /** 逗号、中文逗号、制表符、分号都当分隔符；双引号包裹的单元格支持内部逗号 */
    static List<String> split(String line) {
        List<String> cells = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') {
                quoted = !quoted;
                continue;
            }
            if (!quoted && (c == ',' || c == '\t' || c == ';' || c == '，')) {
                cells.add(cur.toString());
                cur.setLength(0);
                continue;
            }
            cur.append(c);
        }
        cells.add(cur.toString());
        return cells;
    }

    private static ParsedRow parseLine(int lineNo, List<String> cells) {
        if (cells.size() < 4) {
            return new ParsedRow(lineNo, null,
                    "至少要 4 列：课程名,星期,开始节,结束节");
        }
        String name = at(cells, 0);
        if (name.isBlank()) {
            return new ParsedRow(lineNo, null, "课程名是空的");
        }
        if (name.length() > 64) {
            return new ParsedRow(lineNo, null, "课程名最多 64 字");
        }

        Short weekday = parseWeekday(at(cells, 1));
        if (weekday == null) {
            return new ParsedRow(lineNo, null, "星期看不懂，写 1—7 或 周一—周日");
        }

        Short[] sections = parseSections(at(cells, 2), at(cells, 3));
        if (sections == null) {
            return new ParsedRow(lineNo, null, "节次看不懂，写 3-4 或单个 3，范围 1—12");
        }

        TimetableBo bo = new TimetableBo();
        bo.setCourseName(name.trim());
        bo.setWeekday(weekday);
        bo.setStartSection(sections[0]);
        bo.setEndSection(sections[1]);

        // 周次列：缺省按 1—16 全周
        String weekCell = at(cells, 4);
        if (weekCell.isBlank()) {
            bo.setWeekStart((short) 1);
            bo.setWeekEnd((short) 16);
            bo.setWeekType((short) 0);
        } else {
            Short[] weeks = parseWeeks(weekCell);
            if (weeks == null) {
                return new ParsedRow(lineNo, null, "周次看不懂，写 1-16、1-16单、1-16双 或单个 5");
            }
            bo.setWeekStart(weeks[0]);
            bo.setWeekEnd(weeks[1]);
            bo.setWeekType(weeks[2]);
        }

        String teacher = at(cells, 5);
        if (teacher.length() > 32) {
            return new ParsedRow(lineNo, null, "老师名最多 32 字");
        }
        bo.setTeacher(teacher.isBlank() ? null : teacher.trim());

        String location = at(cells, 6);
        if (location.length() > 64) {
            return new ParsedRow(lineNo, null, "地点最多 64 字");
        }
        bo.setLocation(location.isBlank() ? null : location.trim());

        return new ParsedRow(lineNo, bo, null);
    }

    private static String at(List<String> cells, int i) {
        return i < cells.size() ? cells.get(i).trim() : "";
    }

    /** 「周一」「星期一」「礼拜一」「1」「日」「天」都认 */
    public static Short parseWeekday(String raw) {
        if (raw == null) {
            return null;
        }
        String v = raw.trim()
                .replace("星期", "")
                .replace("礼拜", "")
                .replace("周", "");
        if (v.isEmpty()) {
            return null;
        }
        switch (v) {
            case "一", "1" -> {
                return 1;
            }
            case "二", "2" -> {
                return 2;
            }
            case "三", "3" -> {
                return 3;
            }
            case "四", "4" -> {
                return 4;
            }
            case "五", "5" -> {
                return 5;
            }
            case "六", "6" -> {
                return 6;
            }
            case "日", "天", "七", "7" -> {
                return 7;
            }
            default -> {
                return null;
            }
        }
    }

    /**
     * 节次：可以给「3-4」，也可以给「3」「4」两列。
     * 返回 {start, end}，越界或倒序返回 null。
     */
    public static Short[] parseSections(String a, String b) {
        Integer start = parseInt(a);
        Integer end = parseInt(b);
        if (start == null || end == null) {
            return null;
        }
        if (start < 1 || end > 12 || end < start) {
            return null;
        }
        return new Short[]{start.shortValue(), end.shortValue()};
    }

    /** 周次：{weekStart, weekEnd, weekType}，解析不了返回 null */
    public static Short[] parseWeeks(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String v = raw.trim().replace(" ", "");
        short type = 0;
        if (v.contains("单")) {
            type = 1;
        } else if (v.contains("双")) {
            type = 2;
        }
        v = v.replace("单", "").replace("双", "").replace("周", "");
        if (v.isEmpty()) {
            return null;
        }
        String[] parts = v.split("[-–—~至]");
        Integer start = parseInt(parts[0]);
        Integer end = parts.length > 1 ? parseInt(parts[1]) : start;
        if (start == null || end == null) {
            return null;
        }
        if (start < 1 || end > 30 || end < start) {
            return null;
        }
        return new Short[]{start.shortValue(), end.shortValue(), type};
    }

    private static Integer parseInt(String s) {
        if (s == null) {
            return null;
        }
        String v = s.trim();
        if (v.isEmpty() || v.length() > 2) {
            return null;
        }
        try {
            return Integer.parseInt(v);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
