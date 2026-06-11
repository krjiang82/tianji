package com.tianji.promotion.handler;

import com.tianji.common.constants.MqConstants;
import com.tianji.promotion.config.RabbitMqConfig;
import com.tianji.promotion.domain.dto.MessageDTO;
import com.tianji.promotion.domain.dto.UserCouponDTO;
import com.tianji.promotion.domain.po.Coupon;
import com.tianji.promotion.domain.po.UserCoupon;
import com.tianji.promotion.enums.UserCouponStatus;
import com.tianji.promotion.service.ICouponService;
import com.tianji.promotion.service.IUserCouponService;
import com.tianji.promotion.strategy.discount.DiscountStrategy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.ExchangeTypes;
import org.springframework.amqp.rabbit.annotation.Exchange;
import org.springframework.amqp.rabbit.annotation.Queue;
import org.springframework.amqp.rabbit.annotation.QueueBinding;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Component
@Slf4j
@RequiredArgsConstructor
public class PromotionMqHandler {

    private final IUserCouponService userCouponService;

    private final ICouponService couponService;

    @RabbitListener(bindings = @QueueBinding(
            value = @Queue(name = "promotion.receive.queue",durable = "true"),
            key = MqConstants.Key.COUPON_RECEIVE,
            exchange = @Exchange(name = MqConstants.Exchange.PROMOTION_EXCHANGE,type = ExchangeTypes.TOPIC)
    ))
    public void AyscReceiveCoupon(UserCouponDTO dto){
        userCouponService.checkAndCreateUserCoupon(dto);
    }

    @RabbitListener(bindings = @QueueBinding(
            value = @Queue(name="promotion:exchange:queue",durable="true"),
            key=MqConstants.Key.CODE_EXCHANGE,
            exchange=@Exchange(name=MqConstants.Exchange.PROMOTION_EXCHANGE,type=ExchangeTypes.TOPIC)
    ))
    public void AyscExchangeCode(UserCouponDTO dto){
        userCouponService.checkAndCreateUserCoupon(dto);
    }

    @RabbitListener(queues = RabbitMqConfig.DELAY_QUEUE)
    public void sendRemindInfo(MessageDTO dto){
        Long couponId = dto.getCouponId();
        Long userId = dto.getUserId();
        //1.检验优惠券状态
        UserCoupon uc = userCouponService.lambdaQuery()
                .eq(UserCoupon::getCouponId, couponId)
                .eq(UserCoupon::getUserId, userId).one();
        Coupon coupon = couponService.getById(couponId);
        if(uc==null||uc.getStatus()!= UserCouponStatus.UNUSED||coupon==null){
            return;
        }
        //2.获取优惠券描述
        String rule = DiscountStrategy.getDiscount(coupon.getDiscountType()).getRule(coupon);
        log.info("用户{}你好，你有一张{}的优惠券未使用",userId,rule);
    }
}
