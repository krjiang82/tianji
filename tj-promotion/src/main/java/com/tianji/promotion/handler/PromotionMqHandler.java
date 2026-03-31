package com.tianji.promotion.handler;

import com.tianji.common.constants.MqConstants;
import com.tianji.promotion.domain.dto.UserCouponDTO;
import com.tianji.promotion.domain.po.Coupon;
import com.tianji.promotion.service.ICouponService;
import com.tianji.promotion.service.IUserCouponService;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.core.ExchangeTypes;
import org.springframework.amqp.rabbit.annotation.Exchange;
import org.springframework.amqp.rabbit.annotation.Queue;
import org.springframework.amqp.rabbit.annotation.QueueBinding;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class PromotionMqHandler {

    private final IUserCouponService userCouponService;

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
}
