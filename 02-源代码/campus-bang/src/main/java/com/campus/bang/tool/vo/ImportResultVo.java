package com.campus.bang.tool.vo;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/** CSV 导入结果。逐行报错而不是整批失败 —— 一行写错不该让另外 20 行白导。 */
@Data
public class ImportResultVo {

    private int inserted;
    private int skipped;
    private int removed;
    private int failed;

    /** 形如「第 3 行：星期只能是 1—7」 */
    private List<String> errors = new ArrayList<>();

    public void addError(int lineNo, String message) {
        failed++;
        if (errors.size() < 20) {
            errors.add("第 " + lineNo + " 行：" + message);
        }
    }
}
