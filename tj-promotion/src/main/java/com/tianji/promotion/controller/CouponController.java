package com.tianji.promotion.controller;


import com.tianji.common.domain.dto.PageDTO;
import com.tianji.promotion.domain.dto.CouponFormDTO;
import com.tianji.promotion.domain.dto.CouponIssueFormDTO;
import com.tianji.promotion.domain.po.Coupon;
import com.tianji.promotion.domain.query.CouponQuery;
import com.tianji.promotion.domain.vo.CouponDetailVO;
import com.tianji.promotion.domain.vo.CouponPageVO;
import com.tianji.promotion.domain.vo.CouponVO;
import com.tianji.promotion.service.ICouponService;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiOperation;
import io.swagger.annotations.ApiParam;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import javax.validation.Valid;
import java.util.List;

/**
 * <p>
 * 优惠券的规则信息 前端控制器
 * </p>
 *
 * @author 陈墨
 * @since 2026-03-24
 */
@RestController
@RequestMapping("/coupons")
@Api(tags = "优惠券相关接口")
@RequiredArgsConstructor
public class CouponController {

    private final ICouponService couponService;

    @PostMapping
    @ApiOperation("新增优惠券")
    public void addCoupon(@RequestBody @Valid CouponFormDTO formDTO) {
        couponService.addCoupon(formDTO);
    }

    @ApiOperation("分页查询优惠券接口")
    @GetMapping("/page")
    public PageDTO<CouponPageVO> queryCouponByPage(CouponQuery query){
        return couponService.queryCouponByPage(query);
    }

    @ApiOperation("发放优惠券")
    @PutMapping("{id}/issue")
    public void issueCoupon(@RequestBody CouponIssueFormDTO dto){
        couponService.issueCoupon(dto);
    }

    @ApiOperation("修改优惠券")
    @PutMapping("{id}")
    public void updateCoupon(@RequestBody @Valid CouponFormDTO dto){
        couponService.updateCoupon(dto);
    }

    @ApiOperation("根据ID查询优惠券信息")
    @GetMapping("{id}")
    public CouponDetailVO getCouponById(@ApiParam("优惠券id") @PathVariable("id") Long id){
        return couponService.getCouponById(id);
    }

    @ApiOperation("删除优惠券")
    @DeleteMapping("{id}")
    public void deleteCouponById(@ApiParam("优惠券id") @PathVariable("id") Long id){
        couponService.deleteCouponById(id);
    }

    @ApiOperation("暂停发放")
    @PutMapping("{id}/pause")
    public void pauseIssue(@ApiParam("优惠券id") @PathVariable("id") Long id){
        couponService.pauseIssue(id);
    }

    @ApiOperation("查询发放中的优惠券列表")
    @GetMapping("/list")
    public List<CouponVO> queryIssuingCoupons(){
        return couponService.queryIssuingCoupons();
    }
}
