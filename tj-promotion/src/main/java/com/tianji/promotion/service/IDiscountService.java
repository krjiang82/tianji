package com.tianji.promotion.service;

import com.tianji.common.domain.dto.CouponDiscountDTO;
import com.tianji.common.domain.dto.OrderCouponDTO;
import com.tianji.common.domain.dto.OrderCourseDTO;

import java.util.List;

public interface IDiscountService {
    List<CouponDiscountDTO> findDiscountSolution(List<OrderCourseDTO> orderCourses);

    CouponDiscountDTO queryDiscountDetailByOrder(OrderCouponDTO orderCouponDTO);
}
