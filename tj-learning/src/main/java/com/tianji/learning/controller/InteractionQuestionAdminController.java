package com.tianji.learning.controller;

import com.tianji.common.domain.dto.PageDTO;
import com.tianji.learning.domain.query.QuestionAdminPageQuery;
import com.tianji.learning.domain.vo.QuestionAdminVO;
import com.tianji.learning.service.IInteractionQuestionService;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import io.swagger.annotations.ApiParam;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/admin/questions")
@Api(tags = "管理端互动问答的相关接口")
@RequiredArgsConstructor
public class InteractionQuestionAdminController {

    private final IInteractionQuestionService questionService;

    @GetMapping("page")
    @ApiOperation("管理端分页查询")
    public PageDTO<QuestionAdminVO> pagequeryAdmin(QuestionAdminPageQuery query) {
        return questionService.pagequeryAdmin(query);
    }

    @GetMapping("{id}")
    @ApiOperation("管理员端根据id查询问题详情")
    public QuestionAdminVO getdetailByIdAdmin(@PathVariable String id) {
        return questionService.getdetailByIdAdmin(id);
    }

    @ApiOperation("隐藏或显示问题")
    @PutMapping("/{id}/hidden/{hidden}")
    public void hiddenQuestion
            (@ApiParam(value = "问题id", example = "1") @PathVariable("id") Long id,
            @ApiParam(value = "是否隐藏，true/false", example = "true") @PathVariable("hidden") Boolean hidden)
    {
        questionService.hiddenQuestionAdmin(id, hidden);
    }
}
