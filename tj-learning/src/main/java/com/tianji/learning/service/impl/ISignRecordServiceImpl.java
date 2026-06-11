package com.tianji.learning.service.impl;

import com.tianji.common.autoconfigure.mq.RabbitMqHelper;
import com.tianji.common.constants.MqConstants;
import com.tianji.common.exceptions.BadRequestException;
import com.tianji.common.utils.BooleanUtils;
import com.tianji.common.utils.CollUtils;
import com.tianji.common.utils.DateUtils;
import com.tianji.common.utils.UserContext;
import com.tianji.learning.constants.RedisConstants;
import com.tianji.learning.domain.vo.SignResultVO;
import com.tianji.learning.mq.message.SignInMessage;
import com.tianji.learning.service.ISignRecordService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.connection.BitFieldSubCommands;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ISignRecordServiceImpl implements ISignRecordService {
    private final StringRedisTemplate redisTemplate;

    private final RabbitMqHelper rabbitMqHelper;

    @Override
    public SignResultVO addSignRecords() {
        //1.签到
        //1.1 获取当前用户ID
        Long userId = UserContext.getUser();
        //1.2 获取日期
        LocalDate now = LocalDate.now();
        //1.3 拼接Key
        String key= RedisConstants.SIGN_RECORD_KEY_PREFIX
                +userId
                +now.format(DateUtils.SIGN_DATE_SUFFIX_FORMATTER);
        //1.4 计算偏移量
        int offset = now.getDayOfMonth()-1;
        //1.5 保存签到信息(返回的是保存签到信息之前的值，应该是0)
        Boolean exist = redisTemplate.opsForValue().setBit(key, offset, true);
        if(BooleanUtils.isTrue(exist)) {
            throw new BadRequestException("不允许重复签到");
        }
        //2.统计连续签到天数
        int signDays=CountSignDays(key,now.getDayOfMonth());
        //3.计算积分
        int rewardscores=0;
        switch(signDays){
            case 7:
                rewardscores=10;
                break;
            case 14:
                rewardscores=20;
                break;
            case 28:
                rewardscores=40;
                break;
        }
        // 4.保存积分明细记录
        rabbitMqHelper.send(MqConstants.Exchange.LEARNING_EXCHANGE,
                MqConstants.Key.SIGN_IN,
                SignInMessage.of(userId,rewardscores+1)
        );
        //5.封装数据
        SignResultVO vo=new SignResultVO();
        vo.setRewardPoints(rewardscores);
        vo.setSignDays(signDays);
        return vo;
    }

    @Override
    public Byte[] querySignRecords() {
        //1.获取当前用户
        Long userId = UserContext.getUser();
        //2.获取日期
        LocalDate now = LocalDate.now();
        //3.拼接Key
        String key= RedisConstants.SIGN_RECORD_KEY_PREFIX
                +userId
                +now.format(DateUtils.SIGN_DATE_SUFFIX_FORMATTER);
        //4.查询
        int day=now.getDayOfMonth();
        List<Long> result= redisTemplate.opsForValue().bitField(key,
                BitFieldSubCommands.create()
                        //指定读取次数
                        .get(BitFieldSubCommands.BitFieldType.unsigned(day))
                        .valueAt(0));
        if(CollUtils.isEmpty(result)) {
            return new Byte[0];
        }
        //5.封装数据返回
        Long num=result.get(0);
        Byte[] arr=new Byte[day];
        //数组下标
        int position=day-1;
        while(position>=0){
            arr[position--]=(byte)(num&1);
            num>>>=1;
        }
        return arr;
    }

    private int CountSignDays(String key, int len) {
        // 获取本月从第一天开始，到今天为止的所有签到记录
        List<Long> result= redisTemplate.opsForValue().bitField(key,
                BitFieldSubCommands.create()
                        .get(BitFieldSubCommands.BitFieldType.unsigned(len))
                        .valueAt(0));
        if(CollUtils.isEmpty(result)){
            return 0;
        }
        //计算连续签到天数（从最后一次签到往前计算）
        Long num=result.get(0);
        int count=0;
        while(((num&1)!=0)){
            count++;
            num>>>=1;
        }
        return count;
    }
}
