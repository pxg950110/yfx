package com.yfx.clinical;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 临床专病核心服务主启动类。
 */
@EnableScheduling
@SpringBootApplication
public class ClinicalApplication {

    /**
     * 默认构造方法。
     */
    public ClinicalApplication() {
    }

    /**
     * 服务主入口函数。
     *
     * @param args 命令行启动参数
     */
    public static void main(String[] args) {
        SpringApplication.run(ClinicalApplication.class, args);
    }
}
