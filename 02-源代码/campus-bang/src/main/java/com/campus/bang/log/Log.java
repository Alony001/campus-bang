package com.campus.bang.log;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 标在需要留痕的方法上。注意：私信接口不要加，产品承诺不记私信正文。
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface Log {

    /** 模块名，如「帖子」「登录」 */
    String title() default "";

    /** 0 其它 1 新增 2 修改 3 删除 4 登录 */
    int businessType() default 0;
}
