package com.tianji.promotion.utils;

import lombok.RequiredArgsConstructor;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

@Component
public class MyLockFactory {

    private final Map<MyLockType, Function<String,RLock>> lockMap ;

    MyLockFactory(RedissonClient redissonClient) {
        lockMap = new EnumMap<>(MyLockType.class);
        this.lockMap.put(MyLockType.RE_ENTRANT_LOCK,redissonClient::getLock);
        this.lockMap.put(MyLockType.FAIR_LOCK,redissonClient::getFairLock);
        this.lockMap.put(MyLockType.READ_LOCK, name -> redissonClient.getReadWriteLock(name).readLock());
        this.lockMap.put(MyLockType.WRITE_LOCK, name -> redissonClient.getReadWriteLock(name).writeLock());
    }
    public RLock getLock(MyLockType myLockType,String name) {
        Function<String, RLock> function = lockMap.get(myLockType);
        return function.apply(name);
    }
}
