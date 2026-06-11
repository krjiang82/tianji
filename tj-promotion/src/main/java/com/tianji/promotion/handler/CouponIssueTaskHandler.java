package com.tianji.promotion.handler;

import com.alibaba.nacos.client.naming.utils.CollectionUtils;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.tianji.promotion.domain.po.Coupon;
import com.tianji.promotion.enums.CouponStatus;
import com.tianji.promotion.service.ICouponService;
import com.xxl.job.core.context.XxlJobHelper;
import com.xxl.job.core.handler.annotation.XxlJob;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

@Component
@RequiredArgsConstructor
public class CouponIssueTaskHandler {

    private final ICouponService  couponService;

    @XxlJob("couponIssueJobHandler")
    public void handleCouponIssueJob(){
        //1.获取分页参数
        int pageNo = XxlJobHelper.getShardIndex()+1;
        int pageSize = Integer.parseInt(XxlJobHelper.getJobParam());
        //2.查询是否有处于待发放/未开始状态的优惠券
        Page<Coupon> page = couponService.lambdaQuery()
                .le(Coupon::getIssueBeginTime, LocalDateTime.now())
                .eq(Coupon::getStatus, CouponStatus.UN_ISSUE)
                .page(new Page<>(pageNo, pageSize));
        List<Coupon> records = page.getRecords();
        if(CollectionUtils.isEmpty(records)){
            return ;
        }
        //3.发放优惠券
        couponService.issueCouponBatch(records);
    }
}
