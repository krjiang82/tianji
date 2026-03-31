package com.tianji.promotion.handler;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.tianji.common.utils.CollUtils;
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
public class CouponEndTaskHandler {

    private final ICouponService couponService;

    @XxlJob("CouponEndTaskHandler")
    public void handleCouponEndTask(){
        //1.分页查询结束时间到了的优惠券
        //1.1构造分页参数
        int pageNum=XxlJobHelper.getShardIndex()+1;
        int pageSize = Integer.parseInt(XxlJobHelper.getJobParam());
        //1.2分页查询
        Page<Coupon> page = couponService.lambdaQuery()
                .lt(Coupon::getIssueEndTime, LocalDateTime.now())
                .ne(Coupon::getStatus, CouponStatus.FINISHED)
                .page(new Page<>(pageNum, pageSize));
        List<Coupon> records = page.getRecords();
        if(CollUtils.isEmpty(records)){
            return ;
        }
        //2.更新数据
        couponService.endCouponBatch(records);
    }
}
