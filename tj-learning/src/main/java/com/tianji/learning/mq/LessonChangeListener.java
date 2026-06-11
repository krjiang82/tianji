package com.tianji.learning.mq;

import com.tianji.api.client.course.CourseClient;
import com.tianji.api.dto.trade.OrderBasicDTO;
import com.tianji.common.constants.MqConstants;
import com.tianji.common.utils.CollUtils;
import com.tianji.common.utils.UserContext;
import com.tianji.learning.service.LearningLessonService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.ExchangeTypes;
import org.springframework.amqp.rabbit.annotation.Exchange;
import org.springframework.amqp.rabbit.annotation.Queue;
import org.springframework.amqp.rabbit.annotation.QueueBinding;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class LessonChangeListener {

    private final CourseClient courseClient;

    private final LearningLessonService lessonservice;

    /**
     * 订单支付成功将课程添加到我的课表当中来
     * @param orderBasicDTO
     */
    @RabbitListener(bindings=@QueueBinding(
            value=@Queue(value="leaning.lesson.pay.queue"),
            exchange=@Exchange(name=MqConstants.Exchange.ORDER_EXCHANGE,type= ExchangeTypes.TOPIC),
            key= MqConstants.Key.ORDER_PAY_KEY
    ))
    public void LessonPayListener(OrderBasicDTO  orderBasicDTO) {
        //健壮性处理
        if(orderBasicDTO.getOrderId()==null|| CollUtils.isEmpty(orderBasicDTO.getCourseIds())||orderBasicDTO.getOrderId()==null){
            log.error("接收到的MQ信息有误，数据为空");
           return ;
        }
        //添加到我的课表当中去
        lessonservice.addUserLessons(orderBasicDTO.getUserId(),orderBasicDTO.getCourseIds());
    }

    @RabbitListener(bindings=@QueueBinding(
            value=@Queue(value="learning.lesson.refund.queue"),
            exchange=@Exchange(name=MqConstants.Exchange.ORDER_EXCHANGE,type=ExchangeTypes.TOPIC),
            key=MqConstants.Key.ORDER_REFUND_KEY
    ))
    public void LessonRefundListener(OrderBasicDTO orderBasicDTO) {
        if(orderBasicDTO==null||orderBasicDTO.getOrderId()==null||orderBasicDTO.getCourseIds()==null){
            log.error("接收到用户{}要删除的课程信息为空", UserContext.getUser());
            return ;
        }
        log.debug("监听到用户{}的订单{}要退款，需要删除课程{}",orderBasicDTO.getUserId(),orderBasicDTO.getOrderId(),orderBasicDTO.getCourseIds());
        lessonservice.deleteCoursefromLesson(orderBasicDTO.getUserId(),orderBasicDTO.getCourseIds().get(0));
    }
}
