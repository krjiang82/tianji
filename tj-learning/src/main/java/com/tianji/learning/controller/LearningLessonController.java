package com.tianji.learning.controller;

import com.tianji.common.domain.dto.PageDTO;
import com.tianji.common.domain.query.PageQuery;
import com.tianji.learning.domain.vo.LearningLessonVO;
import com.tianji.learning.service.LearningLessonService;
import io.swagger.annotations.*;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/lessons")
@Api(tags = "我的课表相关接口")
@RequiredArgsConstructor
public class LearningLessonController {

    private final LearningLessonService learningLessonService;

    @GetMapping("/page")
    @ApiOperation("分页查询我的课表")
    public PageDTO<LearningLessonVO> querytMylessons(PageQuery pageQuery) {
        return learningLessonService.querytMylessons(pageQuery);
    }

    @DeleteMapping("/{courseId}")
    @ApiOperation("删除指定课程")
    public void deleteCoursefromLesson( @ApiParam(value = "课程id" ,example = "1")
                                            @PathVariable("courseId") Long courseId) {
        learningLessonService.deleteCoursefromLesson(null,courseId);
    }

    @GetMapping("/{courseId}/valid")
    @ApiOperation("检查当前课程是否已经报名")
    public Long checkIsValid(@ApiParam(value = "课程id" ,example = "1")
                                 @PathVariable("courseId")long courseId){
        return learningLessonService.checkIsValid(courseId);
    }

    @GetMapping("/{courseId}")
    @ApiOperation("查询课程信息")
    public LearningLessonVO queryLessonByCourseId(@ApiParam(value = "课程id" ,example = "1")
                                                      @PathVariable("courseId") Long courseId){
        return learningLessonService.queryLessonByCourseId(courseId);
    }

    @GetMapping("/lessons/{courseId}/count")
    @ApiOperation("统计学习该课程的人数")
    Integer countLearningLessonByCourse(@ApiParam(value = "课程id" ,example = "1")
                                        @PathVariable("courseId") Long courseId){
        return learningLessonService.countLearningLessonByCourse(courseId);
    }
}
