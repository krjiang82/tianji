package com.tianji.learning.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.tianji.api.client.course.CatalogueClient;
import com.tianji.api.client.course.CourseClient;
import com.tianji.api.dto.IdAndNumDTO;
import com.tianji.api.dto.course.CataSimpleInfoDTO;
import com.tianji.api.dto.course.CourseFullInfoDTO;
import com.tianji.api.dto.course.CourseSimpleInfoDTO;
import com.tianji.common.autoconfigure.mq.RabbitMqHelper;
import com.tianji.common.constants.MqConstants;
import com.tianji.common.domain.dto.PageDTO;
import com.tianji.common.domain.query.PageQuery;
import com.tianji.common.exceptions.BadRequestException;
import com.tianji.common.exceptions.DbException;
import com.tianji.common.utils.*;
import com.tianji.learning.domain.dto.LearningPlanDTO;
import com.tianji.learning.domain.po.LearningLesson;
import com.tianji.learning.domain.po.LearningRecord;
import com.tianji.learning.domain.vo.LearningLessonVO;
import com.tianji.learning.domain.vo.LearningPlanPageVO;
import com.tianji.learning.domain.vo.LearningPlanVO;
import com.tianji.learning.enums.LessonStatus;
import com.tianji.learning.enums.PlanStatus;
import com.tianji.learning.mapper.LearningLessonMapper;
import com.tianji.learning.mapper.LearningRecordMapper;
import com.tianji.learning.mq.message.SignInMessage;
import com.tianji.learning.service.ILearningLessonService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class ILearningLessonServiceImpl extends ServiceImpl<LearningLessonMapper, LearningLesson> implements ILearningLessonService {

    private final CourseClient courseclient;

    private final LearningLessonMapper learningLessonMapper;

    private final LearningRecordMapper recordMapper;

    private final CatalogueClient catalogueClient;

    private final RabbitMqHelper rabbitMqHelper;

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
        Map<Long, CourseSimpleInfoDTO> map = changetoCourseMap(lesson);
        //3.2封装LearningLessonVO
        List<LearningLessonVO> lessonvoList=new ArrayList<>();
        for(LearningLesson l:lesson){
            LearningLessonVO lessonvo = BeanUtils.copyBean(l, LearningLessonVO.class);
            CourseSimpleInfoDTO cDTO = map.get(l.getCourseId());
            lessonvo.setCourseName(cDTO.getName());
            lessonvo.setCourseCoverUrl(cDTO.getCoverUrl());
            lessonvo.setSections(cDTO.getSectionNum());
            lessonvoList.add(lessonvo);
        }
        return PageDTO.of(page,lessonvoList);
    }

    private Map<Long, CourseSimpleInfoDTO> changetoCourseMap(List<LearningLesson> lesson) {
        Set<Long> cIds = lesson.stream().map(LearningLesson::getCourseId).collect(Collectors.toSet());
        Map<Long,CourseSimpleInfoDTO> map=changetoMap(cIds);
        return map;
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

    @Override
    public LearningLesson queryLessonByUserandCourser(Long id, Long courseId) {
        return getOne(BuliderUserandCourseWrapper(id, courseId));
    }

    @Override
    public void createMyPlans(LearningPlanDTO learningPlanDTO) {
        Long userId=UserContext.getUser();
        //查询课表中指定课程的有关数据
        LearningLesson lesson = queryLessonByUserandCourser(userId,learningPlanDTO.getCourseId());
        AssertUtils.isNotNull(lesson,"课程信息不存在");
        //课表信息存在，更新课表
        boolean success = lambdaUpdate().set(LearningLesson::getWeekFreq, learningPlanDTO.getFreq())
                .set(lesson.getPlanStatus() == PlanStatus.NO_PLAN, LearningLesson::getPlanStatus, PlanStatus.PLAN_RUNNING)
                .eq(LearningLesson::getId, lesson.getId())
                .update();
        if(!success){
            throw new DbException("创建学习计划失败");
        }
    }

    @Override
    public LearningPlanPageVO queryMyWeeklyProcess(PageQuery query) {
        LearningPlanPageVO result = new LearningPlanPageVO();
        //1.获取当前登录用户
        Long userId = UserContext.getUser();
        //2.获取本周起始时间
        LocalDate now=LocalDate.now();
        LocalDateTime begin = DateUtils.getWeekBeginTime(now);
        LocalDateTime end = DateUtils.getWeekEndTime(now);
        //3.查询总的统计数据
        //3.1查询本周完成的计划数量
        LambdaQueryWrapper<LearningRecord> wrapper=new QueryWrapper<LearningRecord>().lambda()
                .eq(LearningRecord::getUserId,userId)
                .eq(LearningRecord::getFinished,true)
                .between(LearningRecord::getFinishTime,begin,end);
        Integer weekFinished = recordMapper.selectCount(wrapper);
        result.setWeekFinished(weekFinished);
        //3.2查询总的计划学习数量
        Integer weekTotalPlan=getBaseMapper().queryTotalPlan(userId);
        result.setWeekTotalPlan(weekTotalPlan);
        //TODO 3.3 本周学习积分
        rabbitMqHelper.send(MqConstants.Exchange.LEARNING_EXCHANGE,
                MqConstants.Key.LEARN_SECTION,
                userId
        );
        //4.查询分页数据
        //4.1分页查询课表信息以及学习计划信息
        Page<LearningLesson> page = lambdaQuery()
                .eq(LearningLesson::getUserId, userId)
                .in(LearningLesson::getStatus, LessonStatus.NOT_BEGIN, LessonStatus.LEARNING)
                .eq(LearningLesson::getPlanStatus, PlanStatus.PLAN_RUNNING)
                .page(query.toMpPage("latest_learn_time", false));
        List<LearningLesson> records = page.getRecords();
        if(CollUtils.isEmpty(records)){
            return result;
        }
        //4.2查询课表对应的课程信息
        Map<Long, CourseSimpleInfoDTO> cMap = changetoCourseMap(records);
        //4.3统计每一个课程本周已学习的小节数量
        List<IdAndNumDTO>idAndnum=recordMapper.getLearnedCount(userId,begin,end);
        Map<Long, Integer> map = IdAndNumDTO.toMap(idAndnum);
        //4.4组装数据vo
        List<LearningPlanVO> voList=new ArrayList<>(records.size());
        for(LearningLesson l:records){
            //4.5拷贝相同属性
            LearningPlanVO planvo = BeanUtils.copyBean(l, LearningPlanVO.class);
            //4.6 set无的属性
            CourseSimpleInfoDTO cInfo = cMap.get(l.getCourseId());
            if(cInfo!=null){
                planvo.setCourseName(cInfo.getName());
                planvo.setSections(cInfo.getSectionNum());
            }
            planvo.setWeekLearnedSections(map.getOrDefault(l.getId(),0));
            voList.add(planvo);
        }
        return result.pageInfo(page.getTotal(),page.getPages(),voList);
    }

    @Override
    public List<LearningLesson> getMyAllLessons(Long user) {
        return lambdaQuery().eq(LearningLesson::getUserId, user).list();
    }

    @Override
    public LearningLessonVO queryMyCurrentLesson() {
        Long userId = UserContext.getUser();
        LearningLesson lesson = lambdaQuery()
                .eq(LearningLesson::getUserId, userId)
                .eq(LearningLesson::getStatus,LessonStatus.LEARNING.getValue())
                .orderByDesc(LearningLesson::getLatestLearnTime)
                .last("limit 1")
                .one();
        if(lesson==null){
            return null;
        }
        //查询课程信息
        CourseFullInfoDTO cInfo = courseclient.getCourseInfoById(lesson.getCourseId(), false, false);
        if(cInfo==null){
            throw new BadRequestException("课程信息不存在");
        }
        //统计总已报名课程数
        Integer courseAmount = lambdaQuery()
                .eq(LearningLesson::getUserId, userId)
                .count();
        //查询章节信息
        List<CataSimpleInfoDTO> cataInfos = catalogueClient
                .batchQueryCatalogue(CollUtils.singletonList(lesson.getLatestSectionId()));
        //封装数据
        LearningLessonVO vo = BeanUtils.copyBean(lesson, LearningLessonVO.class);
        vo.setCourseAmount(courseAmount);
        vo.setSections(cInfo.getSectionNum());
        vo.setCourseName(cInfo.getName());
        vo.setCourseCoverUrl(cInfo.getCoverUrl());
        if(!CollUtils.isEmpty(cataInfos)){
            CataSimpleInfoDTO cataInfo = cataInfos.get(0);
            vo.setLatestSectionIndex(cataInfo.getCIndex());
            vo.setLatestSectionName(cataInfo.getName());
        }
        return vo;
    }

    private Map<Long, CourseSimpleInfoDTO> changetoMap(Set<Long> cIds){
        List<CourseSimpleInfoDTO> course=courseclient.getSimpleInfoList(cIds);
        if(CollUtils.isEmpty(course)){
            throw new BadRequestException("课程信息不存在");
        }
        return course.stream()
                .collect(Collectors.toMap(CourseSimpleInfoDTO::getId, c -> c));

    }
    private QueryWrapper<LearningLesson> BuliderUserandCourseWrapper(Long userId,Long courseId){
        return new QueryWrapper<LearningLesson>()
                .eq("course_id", courseId)
                .eq("user_id", userId);
    }


}
