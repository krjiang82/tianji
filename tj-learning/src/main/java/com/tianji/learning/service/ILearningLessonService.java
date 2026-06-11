package com.tianji.learning.service;

import com.tianji.common.domain.dto.PageDTO;
import com.tianji.common.domain.query.PageQuery;
import com.tianji.learning.domain.dto.LearningPlanDTO;
import com.tianji.learning.domain.po.LearningLesson;
import com.baomidou.mybatisplus.extension.service.IService;
import com.tianji.learning.domain.vo.LearningLessonVO;
import com.tianji.learning.domain.vo.LearningPlanPageVO;

import javax.validation.Valid;
import java.util.List;

/**
* @author 21233
* @description 针对表【learning_lesson(学生课程表)】的数据库操作Service
* @createDate 2025-11-21 15:29:23
*/
public interface ILearningLessonService extends IService<LearningLesson> {

    void addUserLessons(Long userId, List<Long> courseIds);

    PageDTO<LearningLessonVO> querytMylessons(PageQuery pageQuery);

    void deleteCoursefromLesson(Long userId,Long courseId);

    Long checkIsValid(Long courseId);

    LearningLessonVO queryLessonByCourseId(Long courseId);

    Integer countLearningLessonByCourse(Long courseId);

    LearningLesson queryLessonByUserandCourser(Long id, Long courseId);

    void createMyPlans(@Valid LearningPlanDTO learningPlanDTO);

    LearningPlanPageVO queryMyWeeklyProcess(PageQuery pageQuery);

    List<LearningLesson> getMyAllLessons(Long user);

    LearningLessonVO queryMyCurrentLesson();
}
