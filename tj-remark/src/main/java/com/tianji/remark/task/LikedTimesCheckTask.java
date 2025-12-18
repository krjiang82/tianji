package com.tianji.remark.task;

import com.tianji.common.utils.StringUtils;
import com.tianji.remark.constants.RedisConstants;
import com.tianji.remark.service.ILikedRecordService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@Slf4j
@RequiredArgsConstructor
public class LikedTimesCheckTask {

    private final ILikedRecordService likedService;
    private final int MAX_BIZ_SIZE=30;
    private static final List<String> BIZ_TYPES=List.of("QA","NOTE");

    @Scheduled(fixedRate = 20000)
    public void checkLikedTimes(){
        log.info("remark中的定时任务触发");
        for (String bizType : BIZ_TYPES) {
            likedService.ReadlikedtimesAndSendmessages(bizType,MAX_BIZ_SIZE);
        }
    }
}
