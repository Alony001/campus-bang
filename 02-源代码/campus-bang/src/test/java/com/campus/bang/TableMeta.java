package com.campus.bang;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;

/**
 * 单元测试里用 LambdaUpdateWrapper 前必须先注册实体的表元数据，
 * 否则 MyBatis-Plus 取不到列名缓存，会抛「can not find lambda cache」。
 * 正常运行时由 MapperScan 完成，测试里没有容器，只能手动来一次。
 */
public final class TableMeta {

    private TableMeta() {
    }

    public static void init(Class<?>... entities) {
        MapperBuilderAssistant assistant =
                new MapperBuilderAssistant(new MybatisConfiguration(), "");
        for (Class<?> entity : entities) {
            TableInfoHelper.initTableInfo(assistant, entity);
        }
    }
}
