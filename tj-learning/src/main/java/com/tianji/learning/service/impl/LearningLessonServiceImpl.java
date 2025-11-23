package com.tianji.learning.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.tianji.api.client.course.CourseClient;
import com.tianji.api.dto.course.CourseSimpleInfoDTO;
import com.tianji.common.domain.dto.PageDTO;
import com.tianji.common.domain.query.PageQuery;
import com.tianji.common.exceptions.BadRequestException;
import com.tianji.common.utils.BeanUtils;
import com.tianji.common.utils.CollUtils;
import com.tianji.common.utils.UserContext;
import com.tianji.learning.domain.po.LearningLesson;
import com.tianji.learning.domain.vo.LearningLessonVO;
import com.tianji.learning.enums.LessonStatus;
import com.tianji.learning.service.LearningLessonService;
import com.tianji.learning.mapper.LearningLessonMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
* @author 21233
* @description 针对表【learning_lesson(学生课程表)】的数据库操作Service实现
* @createDate 2025-11-21 15:29:23
*/
@Service
@RequiredArgsConstructor
public class LearningLessonServiceImpl extends ServiceImpl<LearningLessonMapper, LearningLesson>
    implements LearningLessonService{

    private final CourseClient courseclient;
    private final LearningLessonMapper learningLessonMapper;

    @Transactional
    @Override
    public void addUserLessons(Long userId, List<Long> courseIds) {
        //1.查询课程信息
        List<CourseSimpleInfoDTO> course=courseclient.getSimpleInfoList(courseIds);
        if(course==null||course.size()==0){
            log.error("课程信息不存在，无法添加到课表");
            return;
        }
        //2.循环封装课表信息
        List<LearningLesson> lessonlist=new ArrayList<>(courseIds.size());
        for(CourseSimpleInfoDTO cInfo:course){
            LearningLesson lesson=new LearningLesson();
            Integer validDuration=cInfo.getValidDuration();
            //设置过期时间
            if(validDuration!=null&&validDuration>0){
                lesson.setCreateTime(LocalDateTime.now());
                lesson.setExpireTime(LocalDateTime.now().plusMonths(validDuration));
            }
            lesson.setCourseId(cInfo.getId());
            lesson.setUserId(userId);
            lesson.setCreateTime(LocalDateTime.now());
            lessonlist.add(lesson);
        }
        //3.批量插入
        saveBatch(lessonlist);
    }

    @Override
    public PageDTO<LearningLessonVO> querytMylessons(PageQuery pageQuery) {
        //1.获取当前对象
        Long userId = UserContext.getUser();
        //2.分页查询
        Page<LearningLesson> mpPage = pageQuery.toMpPage("latest_learn_time",false);
        QueryWrapper<LearningLesson> queryWrapper = new QueryWrapper<LearningLesson>()
                .eq("user_id", userId);
        Page<LearningLesson> page = learningLessonMapper.selectPage(mpPage, queryWrapper);
        List<LearningLesson> lesson = page.getRecords();
        if(CollUtils.isEmpty(lesson)){
            return PageDTO.empty(page);
        }
        //3.1收集课程Id
        Set<Long> cIds = lesson.stream().map(LearningLesson::getCourseId).collect(Collectors.toSet());
        //3.2转换成Map，减少时间开销
        Map<Long,CourseSimpleInfoDTO> map=changetoMap(cIds);
        //3.3封装LearningLessonVO
        List<LearningLessonVO> lessonvoList=new ArrayList<>();
        for(LearningLesson l:lesson){
            LearningLessonVO lessonvo=new LearningLessonVO();
            BeanUtils.copyProperties(l,lessonvo);

            CourseSimpleInfoDTO cDTO = map.get(l.getCourseId());
            lessonvo.setCourseName(cDTO.getName());
            lessonvo.setCourseCoverUrl(cDTO.getCoverUrl());
            lessonvo.setSections(cDTO.getSectionNum());
            lessonvoList.add(lessonvo);
        }
        return PageDTO.of(page,lessonvoList);
    }

    @Override
    public void deleteCoursefromLesson(Long userId, Long courseId) {
        if(userId==null){
            userId=UserContext.getUser();
        }
        remove(BuliderUserandCourseWrapper(userId,courseId));
    }

    @Override
    public Long checkIsValid(Long courseId) {
        LearningLesson lesson =getOne(BuliderUserandCourseWrapper(UserContext.getUser(),courseId));
        if(lesson==null){
            return null;
        }else{
            return lesson.getId();
        }
    }

    @Override
    public LearningLessonVO queryLessonByCourseId(Long courseId) {
        LearningLesson lesson = getOne(BuliderUserandCourseWrapper(UserContext.getUser(),courseId));
        if(lesson==null){
            return null;
        }
        return BeanUtils.copyBean(lesson,LearningLessonVO.class);
    }

    @Override
    public Integer countLearningLessonByCourse(Long courseId) {
        return lambdaQuery()
                .eq(LearningLesson::getCourseId, courseId)
                .in(LearningLesson::getStatus,
                        LessonStatus.NOT_BEGIN.getValue(),
                        LessonStatus.LEARNING.getValue(),
                        LessonStatus.FINISHED.getValue())
                .count();
    }

    private Map<Long, CourseSimpleInfoDTO> changetoMap(Set<Long> cIds){
        List<CourseSimpleInfoDTO> course=courseclient.getSimpleInfoList(cIds);
        if(course==null||course.size()==0){
            throw new BadRequestException("课程信息不存在");
        }
        Map<Long, CourseSimpleInfoDTO> map = course.stream()
                .collect(Collectors.toMap(CourseSimpleInfoDTO::getId, c -> c));
        return map;
    }
    private QueryWrapper<LearningLesson> BuliderUserandCourseWrapper(Long userId,Long courseId){
        return new QueryWrapper<LearningLesson>()
                .eq("course_id", courseId)
                .eq("user_id", userId);
    }
}




