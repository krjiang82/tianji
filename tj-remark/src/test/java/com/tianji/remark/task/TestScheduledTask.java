package com.tianji.remark.task;

import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public class TestScheduledTask {

//    @Test
    // 每5秒执行一次，无任何业务依赖
    @Scheduled(fixedRate = 5000)
    public void test() {
        log.info("【测试定时任务】触发成功！当前时间：{}", System.currentTimeMillis());
    }
}