package com.tianji.learning.utils;

import lombok.Data;

import java.time.Duration;
import java.util.concurrent.Delayed;
import java.util.concurrent.TimeUnit;

@Data
public class DelayTask<D> implements Delayed {

    private D data;
    private long DeadlineNanos;

    public DelayTask(D data,Duration duration) {
        this.data = data;
        this.DeadlineNanos =System.nanoTime()+duration.toNanos();
    }

    //通过给定的延时时间计算出剩余等待时间
    @Override
    public long getDelay(TimeUnit unit) {
        return unit.convert(Math.max(0,DeadlineNanos-System.nanoTime()), TimeUnit.NANOSECONDS);
    }

    //延时队列的排序
    @Override
    public int compareTo(Delayed o) {
        long l=getDelay(TimeUnit.NANOSECONDS)-o.getDelay(TimeUnit.NANOSECONDS);
        if(l<0){
            return -1;
        }else if(l>0){
            return 1;
        }else{
            return 0;
        }
    }
}
