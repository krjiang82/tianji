package com.tianji.promotion.service;

import com.tianji.common.domain.dto.PageDTO;
import com.tianji.promotion.domain.dto.CouponFormDTO;
import com.tianji.promotion.domain.dto.CouponIssueFormDTO;
import com.tianji.promotion.domain.po.Coupon;
import com.baomidou.mybatisplus.extension.service.IService;
import com.tianji.promotion.domain.query.CouponQuery;
import com.tianji.promotion.domain.vo.CouponDetailVO;
import com.tianji.promotion.domain.vo.CouponPageVO;
import com.tianji.promotion.domain.vo.CouponVO;

import javax.validation.Valid;
import java.util.List;

/**
 * <p>
 * 优惠券的规则信息 服务类
 * </p>
 *
 * @author 陈墨
 * @since 2026-03-24
 */
public interface ICouponService extends IService<Coupon> {

    void addCoupon(CouponFormDTO formDTO);

    PageDTO<CouponPageVO> queryCouponByPage(CouponQuery query);

    void issueCoupon(CouponIssueFormDTO dto);

    void updateCoupon(@Valid CouponFormDTO dto);

    CouponDetailVO getCouponById(Long id);

    void deleteCouponById(Long id);

    void pauseIssue(Long id);

    void issueCouponBatch(List<Coupon> couponList);

    List<CouponVO> queryIssuingCoupons();

    void endCouponBatch(List<Coupon> records);
}
