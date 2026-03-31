package com.tianji.promotion.service.impl;

import cn.hutool.core.bean.copier.CopyOptions;
import com.baomidou.mybatisplus.core.metadata.OrderItem;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.tianji.common.autoconfigure.mq.RabbitMqHelper;
import com.tianji.common.autoconfigure.redisson.annotations.Lock;
import com.tianji.common.constants.MqConstants;
import com.tianji.common.domain.dto.PageDTO;
import com.tianji.common.exceptions.BadRequestException;
import com.tianji.common.exceptions.BizIllegalException;
import com.tianji.common.utils.BeanUtils;
import com.tianji.common.utils.CollUtils;
import com.tianji.common.utils.UserContext;
import com.tianji.promotion.config.RabbitMqConfig;
import com.tianji.promotion.constants.PromotionConstants;
import com.tianji.promotion.domain.dto.MessageDTO;
import com.tianji.promotion.domain.dto.UserCouponDTO;
import com.tianji.promotion.domain.po.Coupon;
import com.tianji.promotion.domain.po.ExchangeCode;
import com.tianji.promotion.domain.po.UserCoupon;
import com.tianji.promotion.domain.query.UserCouponQuery;
import com.tianji.promotion.domain.vo.CouponVO;
import com.tianji.promotion.enums.ExchangeCodeStatus;
import com.tianji.promotion.enums.UserCouponStatus;
import com.tianji.promotion.mapper.CouponMapper;
import com.tianji.promotion.mapper.UserCouponMapper;
import com.tianji.promotion.service.IExchangeCodeService;
import com.tianji.promotion.service.IUserCouponService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.tianji.promotion.strategy.discount.DiscountStrategy;
import com.tianji.promotion.utils.CodeUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * <p>
 * 用户领取优惠券的记录，是真正使用的优惠券信息 服务实现类
 * </p>
 *
 * @author 陈墨
 * @since 2026-03-25
 */
@Service
@RequiredArgsConstructor
public class UserCouponServiceImpl extends ServiceImpl<UserCouponMapper, UserCoupon> implements IUserCouponService {

    private final CouponMapper  couponMapper;

    private final IExchangeCodeService codeService;

    private final StringRedisTemplate redisTemplate;

    private final RabbitMqHelper mqHelper;

    @Override
    @Lock(name="lock:coupon:#{couponId}")//保证了多人抢一张券的线程安全问题
    //先加锁，再开启事务，确保事务提交在释放锁之前
    public void receiveCoupon(Long couponId) {
        //1.查询优惠券信息
        Coupon coupon=queryCouponCache(couponId);
        if(coupon==null){
            throw new BizIllegalException("优惠券信息不存在");
        }
        // 2.校验发放时间
        LocalDateTime now = LocalDateTime.now();
        if (now.isBefore(coupon.getIssueBeginTime()) || now.isAfter(coupon.getIssueEndTime())) {
            throw new BadRequestException("优惠券发放已经结束或尚未开始");
        }
        //3.校验库存
        if(coupon.getTotalNum()<=0){
            throw new BadRequestException("优惠券库存不足");
        }
        // 4.校验每人限领数量
        // 4.1.查询领取数量
        String key= PromotionConstants.USER_COUPON_CACHE_KEY_PREFIX+couponId;
        Long count = redisTemplate.opsForHash().increment(key, UserContext.getUser().toString(), 1);//更新后的数据
        if(count>coupon.getUserLimit()){
            redisTemplate.opsForHash().increment(key, UserContext.getUser().toString(), -1);
            throw new BadRequestException("超出领取数量");
        }
        //5.校验并异步生成数据
        Long userId = UserContext.getUser();
        mqHelper.send(MqConstants.Exchange.PROMOTION_EXCHANGE,MqConstants.Key.COUPON_RECEIVE,new UserCouponDTO(userId,couponId,null));

    }

    private Coupon queryCouponCache(Long couponId) {
        //1.拼接key
        String key=PromotionConstants.COUPON_CACHE_KEY_PREFIX+couponId;
        //2.查询
        Map<Object, Object> entries = redisTemplate.opsForHash().entries(key);
        if (entries.isEmpty()) {
            return null;
        }
        // 3.数据反序列化
        return BeanUtils.mapToBean(entries, Coupon.class, false, CopyOptions.create());
    }

    @Override
    @Lock(name="lock:code:#{code}")
    public void exchangeCoupon(String code) {
        //1.检验并解析兑换码
        long serialNum = CodeUtil.parseCode(code);
        //2.更改兑换码状态为已兑换，返回的是更改前的状态
        boolean exchanged = codeService.updateExchangeMark(serialNum, true);
        if (exchanged) {
            throw new BizIllegalException("不允许重复兑换");
        }
        try {
            //3.判断是否存在(由查数据库改为查redis)
            Long couponId = codeService.getTargetId(serialNum);
            if (couponId == null) {
                throw new BadRequestException("兑换码不存在");
            }
            Coupon coupon = queryCouponCache(couponId);
            //4.判断是否过期
            LocalDateTime now = LocalDateTime.now();
            if (now.isAfter(coupon.getIssueEndTime()) || now.isBefore(coupon.getIssueBeginTime())) {
                throw new BadRequestException("优惠券活动已经结束或者未开始");
            }
            //5.判断是否超出可领取数量
            //5.1准备参数
            String key = PromotionConstants.USER_COUPON_CACHE_KEY_PREFIX + couponId;
            Long userId = UserContext.getUser();
            //5.2判断是否超出可领取数量
            Long count = redisTemplate.opsForHash().increment(key, userId.toString(), 1);
            if (count > coupon.getUserLimit()) {
                redisTemplate.opsForHash().increment(key, userId.toString(), -1);
                throw new BadRequestException("超出领取数量");
            }
            //6.校验并异步更新数据
            //只有通过代理对象调用 @Transactional 方法时，才会开启事务
            //现在是 this 直接调用（同一个类内部方法调用），绕开了代理
            mqHelper.send(
                    MqConstants.Exchange.PROMOTION_EXCHANGE,
                    MqConstants.Key.CODE_EXCHANGE,
                    new UserCouponDTO(userId, couponId, (int) serialNum));
        } catch (Exception e) {
            // 重置兑换的标记 0
            codeService.updateExchangeMark(serialNum, false);
            throw e;
        }
    }

    @Override
    public PageDTO<CouponVO> queryMyCoupons(UserCouponQuery query) {
        //1.分页查询
        //1.1获取当前用户
        Long userId = UserContext.getUser();
        //1.2获取优惠券状态
        Integer status = query.getStatus();
        //1.3封装分页参数
        Page<UserCoupon> page = lambdaQuery()
                .eq(UserCoupon::getUserId, userId)
                .eq(status != null, UserCoupon::getStatus, status)
                .page(query.toMpPage(new OrderItem("term_end_time",true)));
        //1.4获取结果
        List<UserCoupon> records = page.getRecords();
        if(CollUtils.isEmpty(records)){
            return PageDTO.empty(page);
        }
        //2.根据Id查询优惠券详细信息
        //2.1收集优惠券ID
        List<Long> cIds = records.stream()
                .map(UserCoupon::getCouponId)
                .collect(Collectors.toList());
        //2.2根据ID查询优惠券详细信息
        List<Coupon> couponList = couponMapper.selectBatchIds(cIds);
        if(couponList.isEmpty()){
            return PageDTO.empty(page);
        }
        //3.封装数据返回
        List<CouponVO> voList = BeanUtils.copyList(couponList, CouponVO.class);
        return PageDTO.of(page, voList);
    }

    @Transactional
    @Override
    public void checkAndCreateUserCoupon(UserCouponDTO dto) {
        //1.判断是否已经超出可领取数量
        //1.1查缓存
        Long couponId = dto.getCouponId();
        Long userId = dto.getUserId();
        Coupon coupon = couponMapper.selectById(couponId);
        if(coupon==null){
            throw new BadRequestException("优惠券信息不存在");
        }
        //2.更新数据
        //2.1优惠券发放数量+1
        int result = couponMapper.incrNum(coupon.getId());
        if (result == 0) {
            throw new BadRequestException("优惠券库存不足");
        }
        //2.2生成用户券
        saveUserCoupon(coupon, userId);
        //2.3更新兑换码状态
        if (dto.getSerialNum()!= null) {
            codeService.lambdaUpdate()
                    .eq(ExchangeCode::getId, dto.getSerialNum())
                    .set(ExchangeCode::getUserId, userId)
                    .set(ExchangeCode::getStatus, ExchangeCodeStatus.USED)
                    .update();
        }
        //3.设置延迟消息队列，在优惠券快过期前发送短信提醒
        //3.1计算延迟时间，提前一小时提醒
        long entime = coupon.getTermEndTime().toEpochSecond(ZoneOffset.ofHours(8));
        long now = LocalDateTime.now().toEpochSecond(ZoneOffset.ofHours(8));
        long remain=60*60;
        long delay=entime-now-remain;
        if(delay>0){
            // 3.2发送延迟消息
            mqHelper.sendDelayMessage
                    (RabbitMqConfig.DELAY_EXCHANGE,RabbitMqConfig.DELAY_ROUTE_KEY,new MessageDTO(userId,couponId), Duration.ofSeconds(delay));
        }

    }

    @Override
    @Transactional
    public void writeOffCoupon(List<Long> ucIds) {
        // 1.查询优惠券
        List<UserCoupon> userCoupons = listByIds(ucIds);
        if (CollUtils.isEmpty(userCoupons)) {
            return;
        }
        //2.判断是否有不可核销的优惠券
        List<UserCoupon> unavailable = userCoupons.stream().filter(uc -> {
            if (uc.getStatus() != UserCouponStatus.UNUSED) {
                return true;
            }
            LocalDateTime now = LocalDateTime.now();
            return uc.getTermEndTime().isBefore(now) || uc.getTermBeginTime().isAfter(now);
        }).collect(Collectors.toList());
        if (!unavailable.isEmpty()) {
            throw new BadRequestException("优惠券状态错误");
        }
        //3.更新用户券
        List<UserCoupon> newList = userCoupons.stream()
                .map(uc -> new UserCoupon().setId(uc.getId()).setStatus(UserCouponStatus.USED))
                .collect(Collectors.toList());
        updateBatchById(newList);
        //4.更新优惠券使用数量
        List<Long> couponIds = userCoupons.stream().map(UserCoupon::getCouponId).collect(Collectors.toList());
        int c=couponMapper.incrUsedBatch(couponIds,1);
        if(c<1){
            throw  new BadRequestException("更新优惠券使用数量失败");
        }
    }

    @Override
    @Transactional
    public void refundCoupon(List<Long> userCouponIds) {
        // 1.查询优惠券
        List<UserCoupon> userCoupons = listByIds(userCouponIds);
        if (CollUtils.isEmpty(userCoupons)) {
            return;
        }
        // 2.处理优惠券数据
        List<UserCoupon> list = userCoupons.stream()
        // 过滤无效券
                .filter(c->c!=null&&c.getStatus()==UserCouponStatus.USED)
                //更新优惠券信息
                .map(c->{
                    UserCoupon uc = new UserCoupon();
                    uc.setId(c.getId());
                    if(uc.getTermEndTime().isBefore(LocalDateTime.now())){
                        uc.setStatus(UserCouponStatus.EXPIRED);
                    }
                    uc.setStatus(UserCouponStatus.UNUSED);
                    return uc;
                })
                .collect(Collectors.toList());
        //3.退还优惠券
        updateBatchById(list);
        //4.更新优惠券使用数量
        List<Long> couponIds = userCoupons.stream().map(UserCoupon::getCouponId).collect(Collectors.toList());
        int c=couponMapper.incrUsedBatch(couponIds,-1);
        if(c<1){
            throw  new BadRequestException("更新优惠券使用数量失败");
        }
    }

    @Override
    public List<String> queryDiscountRules(List<Long> ucIds) {
        //1.查询优惠券信息
        List<UserCoupon> userCoupons = getBaseMapper().selectBatchIds(ucIds)
                .stream()
                .filter(uc->uc.getStatus()==UserCouponStatus.USED)
                .collect(Collectors.toList());
        if (CollUtils.isEmpty(userCoupons)) {
            return CollUtils.emptyList();
        }
        List<Long> couponIds = userCoupons.stream()
                .map(UserCoupon::getCouponId)
                .collect(Collectors.toList());
        List<Coupon> couponList = couponMapper.selectBatchIds(couponIds);
        //2.设置规则
        return couponList.stream()
                .map(c -> DiscountStrategy.getDiscount(c.getDiscountType()).getRule(c))
                .collect(Collectors.toList());
    }

    private void saveUserCoupon(Coupon coupon,Long userId) {
        //1.拷贝数据
        UserCoupon userCoupon = new UserCoupon();
        userCoupon.setCouponId(coupon.getId());
        userCoupon.setUserId(userId);
        //如果优惠券没有开始时间，那么也需要手动设置结束时间
        LocalDateTime begin = coupon.getTermBeginTime();
        LocalDateTime end = coupon.getTermEndTime();
        LocalDateTime now = LocalDateTime.now();
        if(begin ==null){
            begin=now;
            end=begin.plusDays(coupon.getTermDays());
        }
        userCoupon.setTermBeginTime(begin);
        userCoupon.setTermEndTime(end);
        //2.保存数据
        save(userCoupon);
    }
}
