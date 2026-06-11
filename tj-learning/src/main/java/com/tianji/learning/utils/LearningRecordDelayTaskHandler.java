package com.tianji.learning.utils;

import com.tianji.common.utils.JsonUtils;
import com.tianji.common.utils.StringUtils;
import com.tianji.learning.domain.po.LearningLesson;
import com.tianji.learning.domain.po.LearningRecord;
import com.tianji.learning.enums.LessonStatus;
import com.tianji.learning.mapper.LearningRecordMapper;
import com.tianji.learning.service.ILearningLessonService;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;
import javax.annotation.PreDestroy;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.DelayQueue;

@Slf4j
@Data
@RequiredArgsConstructor
@Component
public class LearningRecordDelayTaskHandler {

    private final StringRedisTemplate redisTemplate;

    private final String RERECORD_KEY_TEMPLATE="learning:record:{}";

    private final DelayQueue<DelayTask<RecordTaskData>> queue=new DelayQueue<>();

    private final ILearningLessonService lessonService;

    private final LearningRecordMapper recordMapper;

    public static volatile boolean begin=true;

    @PostConstruct
    public void init(){
        CompletableFuture.runAsync(this::handleDelayTask);
    }

    @PreDestroy
    public void destroy(){
        begin = false;
        log.debug("延迟任务停止执行！");
    }

    public void handleDelayTask(){
        while(begin){
            try {
                //1.获取到期的延时任务
                DelayTask<RecordTaskData> task = queue.take();
                RecordTaskData taskData = task.getData();
                //2.读取redis缓存
                LearningRecord record =ReadRecordCache(taskData.getLessonId(),taskData.getSectionId());
                if(record==null){
                    continue;
                }
                //3.1比较本地与redis内数据，moment值
                if(!Objects.equals(taskData.getMoment(),record.getMoment())) {
                    //3.2若不一致，说明视频依旧在播放，redis内数据无效
                    continue;
                }
                //3.3若一致，说明用户可能已经停止播放，存入本地
                //4.1更新课表里的记录
                record.setFinished(null);
                recordMapper.updateById(record);
                //4.2更新课表信息
                LearningLesson lesson=new LearningLesson();
                lesson.setLatestSectionId(taskData.getSectionId());
                lesson.setLatestLearnTime(LocalDateTime.now().minusSeconds(20));
                lesson.setId(taskData.getLessonId());
                lessonService.updateById(lesson);
            } catch (Exception e) {
                log.error("处理延迟任务发生异常", e);
            }
        }
    }

    public void addLearningRecordTask(LearningRecord record){
        //1.添加数据到redis缓存
        writeRecordCahce(record);
        //2.提交延迟任务到延迟队列 DelayQueue
        queue.add(new DelayTask<>(new RecordTaskData(record),Duration.ofSeconds(20)));
    }

    public void writeRecordCahce(LearningRecord record) {
        log.debug("更新学习记录的缓存数据");
        try {
            //1.数据转换
            String json = JsonUtils.toJsonStr(new RecordCacheData(record));
            //2.写入redis
            String key = StringUtils.format(RERECORD_KEY_TEMPLATE, record.getLessonId());
            redisTemplate.opsForHash().put(key, record.getSectionId().toString(), json);
            //3.添加过期时间
            redisTemplate.expire(key, Duration.ofMinutes(1));
        }catch (Exception e){
            log.error("更新学习记录缓存异常", e);
        }
    }

    public LearningRecord ReadRecordCache(Long lessonId,Long sectionId){
        try {
            //1.读取redis数据
            String key = StringUtils.format(RERECORD_KEY_TEMPLATE, lessonId);
            Object cacheRecord = redisTemplate.opsForHash().get(key, sectionId.toString());
            if (cacheRecord == null) {
                return null;
            }
            //2.数据检查和转换
            return JsonUtils.toBean(cacheRecord.toString(), LearningRecord.class);
        }catch (Exception e) {
            log.error("缓存读取异常", e);
            return null;
        }
    }

    public void CleanRecordCache(Long lessonId,Long sectionId){
        //删除数据
        String key = StringUtils.format(RERECORD_KEY_TEMPLATE, lessonId);
        redisTemplate.opsForHash().delete(key, sectionId.toString());
    }

    /**
     * 延时队列记录的数据
     */
    @Data
    @NoArgsConstructor
    public static class RecordTaskData{

        private Long lessonId;
        private Long sectionId;
        private Integer moment;

        public RecordTaskData(LearningRecord record) {
            this.lessonId = record.getLessonId();
            this.sectionId = record.getSectionId();
            this.moment = record.getMoment();
        }
    }

    /**
     * 写入缓存的record数据,redis中的value值
     */
    @Data
    @NoArgsConstructor
    public static class RecordCacheData{
        private Long id;
        private Integer moment;
        private boolean finished;

        public RecordCacheData(LearningRecord record) {
            this.id = record.getId();
            this.moment = record.getMoment();
            this.finished = record.getFinished();
        }
    }
}
