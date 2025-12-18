package com.tianji.learning.controller;


import com.tianji.api.dto.leanring.LearningLessonDTO;
import com.tianji.learning.domain.dto.LearningRecordFormDTO;
import com.tianji.learning.service.ILearningRecordService;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import io.swagger.annotations.ApiParam;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/**
 * <p>
 * 学习记录表 前端控制器
 * </p>
 *
 * @author 陈墨
 * @since 2025-11-26
 */
@RestController
@RequestMapping("learning-records")
@Api(tags="学习记录相关接口")
@RequiredArgsConstructor
public class LearningRecordController {

    private final ILearningRecordService learningRecordService;

    @ApiOperation("根据课程Id查询学习记录")
    @RequestMapping("course/{courseId}")
    public LearningLessonDTO queryLearningRecordByCourse(@ApiParam(value="课程Id",example="1")
                                                             @PathVariable("courseId") Long courseId){
        return learningRecordService.queryLearningRecordByCourse(courseId);
    }

    @ApiOperation("提交学习记录")
    @PostMapping
    public void commit(@RequestBody LearningRecordFormDTO learningRecordFormDTO){
       learningRecordService.commit(learningRecordFormDTO);
    }

}
