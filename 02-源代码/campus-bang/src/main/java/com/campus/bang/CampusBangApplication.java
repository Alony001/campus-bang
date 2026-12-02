package com.campus.bang;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
@MapperScan("com.campus.bang.**.mapper")
public class CampusBangApplication {

    public static void main(String[] args) {
        SpringApplication.run(CampusBangApplication.class, args);
        System.out.println("""

                ==========================================
                  校园帮 启动成功
                  http://localhost:8080
                ==========================================
                """);
    }
}
