package com.tianji.learning.mq;

import com.tianji.common.constants.MqConstants;
import com.tianji.learning.domain.po.LearningLesson;
import com.tianji.learning.enums.PointsRecordType;
import com.tianji.learning.mq.message.SignInMessage;
import com.tianji.learning.service.IPointsRecordService;
import io.lettuce.core.dynamic.annotation.Key;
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
public class LearningPointsListener {

    private final IPointsRecordService PointsRecordService;

    @RabbitListener(bindings = @QueueBinding(
            value=@Queue(name = "sign.points.queue", durable = "true"),
            exchange = @Exchange(name= MqConstants.Exchange.LEARNING_EXCHANGE,type= ExchangeTypes.TOPIC),
            key=MqConstants.Key.SIGN_IN
    ))
    public void ListenSignInMessage(SignInMessage signInMessage) {
        PointsRecordService.addPointsRecord(signInMessage.getUserId(),signInMessage.getPoints(), PointsRecordType.SIGN);
    }

    @RabbitListener(bindings = @QueueBinding(
            value = @Queue(name="lesson.points.queue",durable="true"),
            exchange=@Exchange(name=MqConstants.Exchange.LEARNING_EXCHANGE,type = ExchangeTypes.TOPIC),
            key=MqConstants.Key.LEARN_SECTION
    ))
    public void ListenLearningLesson(Long UserId) {
        PointsRecordService.addPointsRecord(UserId,10, PointsRecordType.LEARNING);
    }

    @RabbitListener(bindings = @QueueBinding(
            value = @Queue(name="reply.points.queue",durable="true"),
            exchange=@Exchange(name=MqConstants.Exchange.LEARNING_EXCHANGE,type = ExchangeTypes.TOPIC),
            key=MqConstants.Key.WRITE_REPLY
    ))
    public void ListenReply(Long UserId) {
        PointsRecordService.addPointsRecord(UserId,5, PointsRecordType.QA);
    }
}
