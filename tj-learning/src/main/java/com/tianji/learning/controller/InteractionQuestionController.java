package com.tianji.learning.controller;


import com.tianji.common.domain.dto.PageDTO;
import com.tianji.learning.domain.dto.QuestionFormDTO;
import com.tianji.learning.domain.query.QuestionPageQuery;
import com.tianji.learning.domain.vo.QuestionVO;
import com.tianji.learning.service.IInteractionQuestionService;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import io.swagger.annotations.ApiParam;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import javax.validation.Valid;

/**
 * <p>
 * 互动提问的问题表 前端控制器
 * </p>
 *
 * @author 陈墨
 * @since 2025-12-13
 */
@RestController
@RequestMapping("questions")
@RequiredArgsConstructor
@Api(tags = "用户端互动问题相关的接口")
public class InteractionQuestionController {

    private final IInteractionQuestionService questionService;

    @PostMapping
    @ApiOperation("新增问题")
    public void addquestion(@Valid @RequestBody QuestionFormDTO form){
        questionService.addquestion(form);
    }

    @PutMapping("{id}")
    @ApiOperation("编辑问题")
    public void editquestion( @ApiParam("要修改的问题的id") @PathVariable("id") Long id,
                              @RequestBody QuestionFormDTO form){
        questionService.editquestion(id,form);
    }

    @GetMapping("page")
    @ApiOperation("分页查询问题")
    public PageDTO<QuestionVO> pagequery(QuestionPageQuery query){
        return questionService.pagequery(query);
    }

    @GetMapping("{id}")
    @ApiOperation("根据id查询问题详情")
    public QuestionVO getdetailById(@PathVariable("id") Long id){
        return questionService.getdetailById(id);
    }

    @ApiOperation("根据id删除当前用户问题")
    @DeleteMapping("/{id}")
    public void deleteQuestion(
            @ApiParam(value = "问题id", example = "1") @PathVariable("id") Long id
    ){
        questionService.deleteById(id);
    }
}
