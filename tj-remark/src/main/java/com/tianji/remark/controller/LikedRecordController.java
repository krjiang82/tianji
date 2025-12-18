package com.tianji.remark.controller;


import com.tianji.remark.domain.dto.LikeRecordFormDTO;
import com.tianji.remark.service.ILikedRecordService;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import io.swagger.annotations.ApiParam;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import javax.validation.Valid;
import java.util.List;
import java.util.Set;

/**
 * <p>
 * 点赞记录表 前端控制器
 * </p>
 *
 * @author 陈墨
 * @since 2025-12-15
 */
@RestController
@RequiredArgsConstructor
@Api(tags = "点赞相关的接口")
@RequestMapping("/likes")
public class LikedRecordController {

    private final ILikedRecordService likeService;

    @PostMapping
    @ApiOperation("点赞或者取消点赞")
    public void LikeorUnLike(@Valid @RequestBody LikeRecordFormDTO likedto){
        likeService.LikeorUnLike(likedto);
    }

    @GetMapping("list")
    @ApiOperation("根据id集合查询点赞状态")
    public Set<Long> isBizLiked(@RequestParam("bizIds") List<Long> bizIds){
        return likeService.isBizLiked(bizIds);
    }
}
