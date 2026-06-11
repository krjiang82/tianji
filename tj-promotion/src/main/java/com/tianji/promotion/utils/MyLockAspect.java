package com.tianji.promotion.utils;

import com.tianji.common.exceptions.BadRequestException;
import lombok.RequiredArgsConstructor;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;

@Component
@Aspect
@RequiredArgsConstructor
public class MyLockAspect implements Ordered {

    private final MyLockFactory lockFactory;

    @Around("@annotation(myLock)")
    public Object tryLock(ProceedingJoinPoint joinPoint,MyLock myLock) throws Throwable {
        //1.创建锁对象
        RLock lock = lockFactory.getLock(myLock.lockType(), myLock.name());
        //2.尝试获取锁
        boolean b = lock.tryLock(myLock.waitTime(),myLock.leaseTime(),  myLock.timeUnit());
        if(!b){
            //3.1失败，快速结束
            throw new BadRequestException("请求过于频繁");
        }
        try{
            //3.2成功，执行业务
            return joinPoint.proceed();
        }finally {
            //4.释放锁
            lock.unlock();
        }
    }

    @Override
    //锁要优先事务执行
    public int getOrder() {
        return Integer.MIN_VALUE;
    }
}
