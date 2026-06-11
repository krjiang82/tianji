package com.tianji.promotion.domain.dto;

import com.tianji.promotion.domain.po.Coupon;
import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class MessageDTO {
    /*
    用户Id
     */
    private Long userId;
    /*
    优惠券Id
     */
    private Long couponId;
}
