package com.tianji.promotion.service.impl;

import com.tianji.common.domain.dto.CouponDiscountDTO;
import com.tianji.common.domain.dto.OrderCouponDTO;
import com.tianji.common.domain.dto.OrderCourseDTO;
import com.tianji.common.utils.CollUtils;
import com.tianji.common.utils.UserContext;
import com.tianji.promotion.domain.po.Coupon;
import com.tianji.promotion.domain.po.CouponScope;
import com.tianji.promotion.enums.UserCouponStatus;
import com.tianji.promotion.mapper.CouponMapper;
import com.tianji.promotion.mapper.UserCouponMapper;
import com.tianji.promotion.service.ICouponScopeService;
import com.tianji.promotion.service.IDiscountService;
import com.tianji.promotion.strategy.discount.Discount;
import com.tianji.promotion.strategy.discount.DiscountStrategy;
import com.tianji.promotion.utils.PermuteUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class DiscountServiceImpl implements IDiscountService {

    private final ICouponScopeService scopeService;

    private final Executor discountSolutionExecutor;

    private final UserCouponMapper  userCouponMapper;

    private final CouponMapper couponMapper;

    @Override
    public List<CouponDiscountDTO> findDiscountSolution(List<OrderCourseDTO> courses) {
        //1.查询我的可用的优惠券
        Long userId = UserContext.getUser();
        List<Coupon>coupons=userCouponMapper.queryMyAvailableCoupons(userId);
        //2.初步筛选
        //2.1计算课程总价
        int totalprice = courses.stream().mapToInt(OrderCourseDTO::getPrice).sum();
        //2.2判断优惠券是否可用
        List<Coupon> availableCoupons = coupons
                .stream()
                .filter(coupon -> DiscountStrategy.getDiscount(coupon.getDiscountType()).canUse(totalprice, coupon))
                .collect(Collectors.toList());
        if(CollUtils.isEmpty(availableCoupons)){
            return Collections.emptyList();
        }
        // 3.排列组合出所有方案
        // 3.1.细筛（找出每一个优惠券的可用的课程，判断课程总价是否达到优惠券的使用需求）
        Map<Coupon, List<OrderCourseDTO>> availableCouponMap = findAvailableCoupon(availableCoupons,courses);
        if (CollUtils.isEmpty(availableCouponMap)) {
            return CollUtils.emptyList();
        }
        // 3.2.排列组合
        availableCoupons =new ArrayList<>(availableCouponMap.keySet());
        List<List<Coupon>> solutions = PermuteUtil.permute(availableCoupons);
        // 3.3.添加单券的方案
        for (Coupon c : availableCoupons) {
            solutions.add(List.of(c));
        }
        // 4.计算方案的优惠明细
        //悲观锁，保证线程安全，主要是list的add方法
        List<CouponDiscountDTO> list = Collections.synchronizedList(new ArrayList<>(solutions.size()));
        // 4.1.定义闭锁
        CountDownLatch latch = new CountDownLatch(solutions.size());
        for (List<Coupon> solution : solutions) {
            // 4.2.异步计算
            CompletableFuture
                    .supplyAsync(
                            () -> calculateSolutionDiscount(availableCouponMap, courses, solution),
                            discountSolutionExecutor
                    ).thenAccept(dto -> {
                        // 4.3.提交任务结果
                        list.add(dto);
                        latch.countDown();
                    });
        }
        // 4.4.等待运算结束
        try {
            latch.await(1, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            log.error("优惠方案计算被中断，{}", e.getMessage());
        }
        // 5.筛选最优解
        //先筛选出券金额最大的，同等金额的前提下，筛选出用券数量最少的
        return findbestSolutions(list);
    }

    @Override
    public CouponDiscountDTO queryDiscountDetailByOrder(OrderCouponDTO orderCouponDTO) {
        // 1.查询用户优惠券
        List<Long> userCouponIds = orderCouponDTO.getUserCouponIds();
        List<Coupon> coupons = userCouponMapper.queryCouponByUserCouponIds(userCouponIds, UserCouponStatus.UNUSED);
        if (CollUtils.isEmpty(coupons)) {
            return null;
        }
        // 2.查询优惠券对应课程
        Map<Coupon, List<OrderCourseDTO>> availableCouponMap = findAvailableCoupon(coupons, orderCouponDTO.getCourseList());
        if (CollUtils.isEmpty(availableCouponMap)) {
            return null;
        }
        // 3.查询优惠券规则
        return calculateSolutionDiscount(availableCouponMap, orderCouponDTO.getCourseList(), coupons);
    }

    private static List<CouponDiscountDTO> findbestSolutions(List<CouponDiscountDTO> list) {
        // 1. 排序：金额大 → 同金额 券数量少
        List<CouponDiscountDTO> sortedList = list.stream()
                .sorted(Comparator.comparing(CouponDiscountDTO::getDiscountAmount, Comparator.reverseOrder())
                        .thenComparingInt(dto -> dto.getIds().size()))
                .collect(Collectors.toList());
        // 2. 相同金额 只保留数量最少
        Map<Integer, CouponDiscountDTO> resultMap = sortedList.stream()
                .collect(Collectors.toMap(
                        CouponDiscountDTO::getDiscountAmount,
                        dto -> dto,
                        (old, now) -> old // 重复金额 → 保留最优
                ));
        // 3. 所有单券方案
        list.stream()
                .filter(dto -> dto.getIds().size() == 1)
                .forEach(single -> {
                    // 如果这个金额还没有 → 放进结果
                    resultMap.putIfAbsent(single.getDiscountAmount(), single);
                });
        // 4. 转成列表
        List<CouponDiscountDTO> result = new ArrayList<>(resultMap.values());
        result.sort(Comparator.comparing(CouponDiscountDTO::getDiscountAmount, Comparator.reverseOrder()));
        return result;
    }

    private CouponDiscountDTO calculateSolutionDiscount(
            Map<Coupon, List<OrderCourseDTO>> availableCouponMap,
            List<OrderCourseDTO> courses,
            List<Coupon> solution) {
        //初始化dto
        CouponDiscountDTO dto=new CouponDiscountDTO();
        //使用一个Map存储<课程Id，优惠金额>
        Map<Long,Integer> discountMap=courses.stream()
                .collect(Collectors.toMap(OrderCourseDTO::getId, c->0));
        for (Coupon c : solution) {
            //1.获取券可用的课程
            List<OrderCourseDTO> availableCourses = availableCouponMap.get(c);
            //2.计算课程总价
            int totalAmount=availableCourses.stream()
                    .mapToInt(course->course.getPrice()-discountMap.get(course.getId()))
                    .sum();
            //3.判断是否可用
            Discount d = DiscountStrategy.getDiscount(c.getDiscountType());
            if(!d.canUse(totalAmount,c)){
                //不可用，跳过
                continue;
            }
            //4.计算优惠金额明细
            //4.1获取优惠总金额
            int totaldiscount = d.calculateDiscount(totalAmount, c);
            //4.2计算每个课程优惠明细
            calculateCourseDiscountDetail(availableCourses,discountMap, totaldiscount,totalAmount);
            //5.更新dto
            dto.getIds().add(c.getCreater());
            dto.setDiscountAmount(d.calculateDiscount(totalAmount, c)+dto.getDiscountAmount());
            dto.getRules().add(d.getRule(c));
        }
        dto.setDiscountDetail(discountMap);
        return dto;
    }

    private void calculateCourseDiscountDetail(List<OrderCourseDTO> availableCourses,
                                               Map<Long, Integer> discountMap,
                                               int totaldiscount, int totalAmount) {
        //优惠金额=实际金额/总金额*总折扣
        int remaindiscount=totaldiscount;
        int times=0;
        for (OrderCourseDTO c : availableCourses) {
            int realdiscount;
            times++;
            //最后一个通过减法得到，确保数据的一致性
            if(times==availableCourses.size()){
                realdiscount=remaindiscount;
            }else{
                realdiscount=(c.getPrice()-discountMap.get(c.getId()))/totalAmount*totaldiscount;
                remaindiscount-=realdiscount;
            }
            //存入Map
            discountMap.put(c.getId(), realdiscount+discountMap.get(c.getId()));
        }
    }

    private Map<Coupon, List<OrderCourseDTO>> findAvailableCoupon(
            List<Coupon> coupons, List<OrderCourseDTO> courses) {
        Map<Coupon, List<OrderCourseDTO>> map = new HashMap<>(coupons.size());
        for (Coupon coupon : coupons) {
            // 1.找出优惠券的可用的课程
            List<OrderCourseDTO> availableCourses = courses;
            if (coupon.getSpecific()) {
                // 1.1.获取券的可用范围对应的分类id
                Set<Long> scopeIds = scopeService.lambdaQuery()
                        .eq(CouponScope::getCouponId, coupon.getId())
                        .list()
                        .stream()
                        .map(CouponScope::getBizId)
                        .collect(Collectors.toSet());
                // 1.2.筛选课程
                availableCourses = courses.stream()
                        .filter(c -> scopeIds.contains(c.getCateId())).collect(Collectors.toList());
            }
            if (CollUtils.isEmpty(availableCourses)) {
                // 没有任何可用课程，抛弃
                continue;
            }
            // 2.计算课程总价
            int totalAmount = availableCourses.stream().mapToInt(OrderCourseDTO::getPrice).sum();
            // 3.判断是否可用
            Discount discount = DiscountStrategy.getDiscount(coupon.getDiscountType());
            if (discount.canUse(totalAmount, coupon)) {
                map.put(coupon, availableCourses);
            }
        }
        return map;
    }
}
