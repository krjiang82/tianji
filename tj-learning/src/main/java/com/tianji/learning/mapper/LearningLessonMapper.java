package com.tianji.learning.mapper;

import com.tianji.learning.domain.po.LearningLesson;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;

/**
* @author 21233
* @description 针对表【learning_lesson(学生课程表)】的数据库操作Mapper
* @createDate 2025-11-21 15:29:23
* @Entity com.tianji.learning.domain.po.LearningLesson
*/
public interface LearningLessonMapper extends BaseMapper<LearningLesson> {

    Integer queryTotalPlan(Long userId);
}




