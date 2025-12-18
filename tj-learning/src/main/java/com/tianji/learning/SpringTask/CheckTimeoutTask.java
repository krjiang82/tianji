package com.tianji.learning.SpringTask;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.tianji.common.exceptions.DbException;
import com.tianji.common.utils.CollUtils;
import com.tianji.common.utils.UserContext;
import com.tianji.learning.domain.po.LearningLesson;
import com.tianji.learning.enums.LessonStatus;
import com.tianji.learning.service.ILearningLessonService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

@Component
@Slf4j
@RequiredArgsConstructor
public class CheckTimeoutTask {

    private final ILearningLessonService learningLessonService;

    @Scheduled(initialDelay = 5000, fixedRate = 60000)
    public void checkTimeout() {
        LocalDateTime now = LocalDateTime.now();
        log.info("定时检查课表中的课程是否过期：{}", now);
        //查询所有状态为未过期的课程
        List<LearningLesson> lists = learningLessonService.list
                (new QueryWrapper<LearningLesson>().ne("status", LessonStatus.EXPIRED));
        for (LearningLesson lesson : lists) {
            if(lesson.getExpireTime().isBefore(now)) {
                lesson.setStatus(LessonStatus.EXPIRED);
            }
        }
        learningLessonService.updateBatchById(lists);
    }
}
