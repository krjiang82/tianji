package com.tianji.learning.service.impl;

import com.tianji.api.client.course.CourseClient;
import com.tianji.api.dto.course.CourseFullInfoDTO;
import com.tianji.api.dto.leanring.LearningLessonDTO;
import com.tianji.api.dto.leanring.LearningRecordDTO;
import com.tianji.common.exceptions.BizIllegalException;
import com.tianji.common.exceptions.DbException;
import com.tianji.common.utils.BeanUtils;
import com.tianji.common.utils.UserContext;
import com.tianji.learning.domain.dto.LearningRecordFormDTO;
import com.tianji.learning.domain.po.LearningLesson;
import com.tianji.learning.domain.po.LearningRecord;
import com.tianji.learning.enums.LessonStatus;
import com.tianji.learning.enums.SectionType;
import com.tianji.learning.mapper.LearningRecordMapper;
import com.tianji.learning.service.ILearningLessonService;
import com.tianji.learning.service.ILearningRecordService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.tianji.learning.utils.LearningRecordDelayTaskHandler;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.validation.constraints.NotNull;
import java.util.List;

/**
 * <p>
 * 学习记录表 服务实现类
 * </p>
 *
 * @author 陈墨
 * @since 2025-11-26
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ILearningRecordServiceImpl extends ServiceImpl<LearningRecordMapper, LearningRecord> implements ILearningRecordService {

    private final ILearningLessonService learningLessonService;

    private final CourseClient courseclient;

    private final LearningRecordDelayTaskHandler taskHandler;

    @Override
    public LearningLessonDTO queryLearningRecordByCourse(Long courseId) {
        //获取当前用户id
        Long id= UserContext.getUser();
        //查询课表里面的最近学习的小节
        LearningLesson learningLesson =learningLessonService.queryLessonByUserandCourser(id,courseId);
        Long lessonId=learningLesson.getId();
        //查询学习记录
        List<LearningRecord> recordlist = lambdaQuery()
                .eq(LearningRecord::getUserId, id)
                .eq(LearningRecord::getLessonId, lessonId)
                .list();
        //封装数据
        LearningLessonDTO learningLessonDTO = new LearningLessonDTO();
        learningLessonDTO.setId(lessonId);
        learningLessonDTO.setLatestSectionId(learningLesson.getLatestSectionId());
        learningLessonDTO.setRecords(BeanUtils.copyList(recordlist, LearningRecordDTO.class));

        return learningLessonDTO;

    }

    @Transactional
    @Override
    public void commit(LearningRecordFormDTO form) {
        //1.获取当前用户id
        Long id= UserContext.getUser();
        //2.判断是考试还是视频学习,更新学习记录
        boolean finished=false;
        if(form.getSectionType()== SectionType.VIDEO){
            //2.1处理视频
            finished=handleVideoRecord(id,form);
        }else{
            //2.1处理考试
            finished=handleExamRecord(id,form);
        }
        //没完成交给异步任务完成即可
        if(!finished){
            return ;
        }
            handleLessonRecords(form);
    }

    private void handleLessonRecords(LearningRecordFormDTO form) {
        //先查询课表信息
        LearningLesson lesson = learningLessonService.getById(form.getLessonId());
        if(lesson==null) {
            throw new BizIllegalException("课表信息不存在，无法更新数据！");
        }
        //查询课程的总小节数
        CourseFullInfoDTO cInfo = courseclient.getCourseInfoById(lesson.getCourseId(), false, false);
        if (cInfo == null) {
            throw new BizIllegalException("课程不存在，无法更新数据！");
        }
        //判断课程是否学完
        boolean allLearned=false;
        allLearned=lesson.getLearnedSections()+1>=cInfo.getSectionNum();

        //如果全部课程已经学完，则更新课表状态为已学完
        boolean success = learningLessonService.lambdaUpdate()
                .set(lesson.getLearnedSections()==0,LearningLesson::getStatus,LessonStatus.LEARNING.getValue())
                .set(allLearned, LearningLesson::getStatus, LessonStatus.FINISHED.getValue())
                .setSql("learned_sections = learned_sections + 1")
                .set(LearningLesson::getLatestLearnTime,form.getCommitTime())
                .eq(LearningLesson::getId, lesson.getId())
                .update();
        if (!success) {
            throw new DbException("更新课表信息失败");
        }
    }

    private boolean handleExamRecord(Long id, LearningRecordFormDTO form) {
        //dto转po
        LearningRecord record = BeanUtils.copyBean(form, LearningRecord.class);
        record.setUserId(id);
        record.setFinished(true);
        record.setFinishTime(form.getCommitTime());
        //写入数据库
        boolean success = save(record);
        if(!success){
            throw new  DbException("新增考试记录失败");
        }
        return true;
    }

    private boolean handleVideoRecord(Long id, LearningRecordFormDTO form) {
        //查询是否已有学习记录
        LearningRecord old = queryOldRecords(form.getLessonId(),form.getSectionId());
        //学习记录不存在，是第一次观看视频
        if(old==null){
            // 将dto转换为po
            LearningRecord record = BeanUtils.copyBean(form, LearningRecord.class);
            record.setUserId(id);
            boolean success = save(record);
            if(!success){
                throw new DbException("新增视频学习记录失败");
            }
            return false;
        }
        //存在记录，先判断是不是第一次学完
        boolean finished=!old.getFinished()&&form.getMoment()*2>=form.getDuration();
        //不是第一次学完，添加缓存，提交延迟任务去实现记录更新即可
        if(!finished){
            LearningRecord record=BeanUtils.copyBean(form, LearningRecord.class);
            record.setId(old.getId());
            record.setFinished(old.getFinished());
            taskHandler.addLearningRecordTask(record);
            return false;
        }
        //是第一次学完，更新数据库记录，清理缓存
            boolean success = lambdaUpdate()
                    .set(LearningRecord::getMoment, form.getMoment())
                    .set(LearningRecord::getFinished, true)
                    .set(LearningRecord::getFinishTime, form.getCommitTime())
                    .eq(LearningRecord::getId, old.getId())
                    .update();
            if (!success) {
                throw new DbException("更新视频学习记录失败");
            }
            taskHandler.CleanRecordCache(form.getLessonId(),form.getSectionId());
        return true;
    }

    private LearningRecord queryOldRecords(@NotNull(message = "课表id不能为空") Long lessonId,
                                           @NotNull(message = "节的id不能为空") Long sectionId) {
        //1.查询缓存
        LearningRecord record = taskHandler.ReadRecordCache(lessonId, sectionId);
        //2.命中，直接返回
        if(record!=null){
            return record;
        }
        //3.未命中查询数据库中的记录
        record = lambdaQuery()
                .eq(LearningRecord::getLessonId, lessonId)
                .eq(LearningRecord::getSectionId, sectionId)
                .one();
        //4.添加到缓存
        if(record!=null){
            taskHandler.addLearningRecordTask(record);
        }
        return record;
    }
}
