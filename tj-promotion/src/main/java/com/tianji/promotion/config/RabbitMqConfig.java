package com.tianji.promotion.config;

import org.springframework.amqp.core.*;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.HashMap;
import java.util.Map;

@Configuration
public class RabbitMqConfig {

    //交换机
    public static final String DELAY_EXCHANGE = "coupon.delay.exchange";
    // 延迟队列
    public static final String DELAY_QUEUE = "coupon.expire.queue";
    // 路由key
    public static final String DELAY_ROUTE_KEY = "coupon.expire";

    /**
     * 订单延迟插件消息队列所绑定的交换机
     */
    @Bean
    CustomExchange customExchange() {
        //创建一个自定义交换机，可以发送延迟消息
        Map<String, Object> args = new HashMap<>();
        args.put("x-delayed-type", "direct");
        return new CustomExchange(DELAY_EXCHANGE,
                "x-delayed-message",true, false,args);
    }

    /**
     * 订单延迟插件队列
     */
    @Bean
    public Queue delayQueue() {
        return QueueBuilder
                .durable(DELAY_QUEUE) // 持久化（服务器重启不丢失）
                .build();
    }

    /**
     * 将订单延迟插件队列绑定到交换机
     */
    @Bean
    public Binding delayBinding() {
        return BindingBuilder
                .bind(delayQueue())                  // 绑定队列
                .to(customExchange())                // 到交换机
                .with(DELAY_ROUTE_KEY)               // 使用路由key
                .noargs();
    }
}
