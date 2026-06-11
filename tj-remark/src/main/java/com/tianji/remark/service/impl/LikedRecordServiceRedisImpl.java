package com.tianji.remark.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.tianji.common.autoconfigure.mq.RabbitMqHelper;
import com.tianji.common.constants.MqConstants;
import com.tianji.common.utils.CollUtils;
import com.tianji.common.utils.StringUtils;
import com.tianji.common.utils.UserContext;
import com.tianji.remark.constants.RedisConstants;
import com.tianji.remark.domain.dto.LikeRecordFormDTO;
import com.tianji.api.dto.remark.LikeTimesDTO;
import com.tianji.remark.domain.po.LikedRecord;
import com.tianji.remark.mapper.LikedRecordMapper;
import com.tianji.remark.service.ILikedRecordService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.connection.StringRedisConnection;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * <p>
 * 点赞记录表 服务实现类
 * </p>
 *
 * @author 陈墨
 * @since 2025-12-15
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class LikedRecordServiceRedisImpl extends ServiceImpl<LikedRecordMapper, LikedRecord> implements ILikedRecordService {

    private final RabbitMqHelper mqHelper;

    private final StringRedisTemplate redisTemplate;

    @Override
    public void LikeorUnLike(LikeRecordFormDTO likedto) {
        //1.基于前端的参数，判断是点赞还是取消点赞
        log.info("前端传递的参数为：{}",likedto.toString());
       boolean success=likedto.getLiked()==true?like(likedto):unlike(likedto);
        //2.判断是否执行成功，如果失败(表明没有记录改变)，则直接返回
        if(!success){
            return ;
        }
        //3.如果成功，则统计点赞次数
        String key = RedisConstants.LIKES_BIZ_KEY_PREFIX + likedto.getBizId();
        Long likedTimes = redisTemplate.opsForSet().size(key);
        log.info("查询到key为{}的点赞次数为{}",key,likedTimes==null? null :likedTimes.toString());
        if(likedTimes==null){
            return;
        }
        //4.缓存点赞数量
        String typekey = RedisConstants.LIKES_TIMES_KEY_PREFIX + likedto.getBizType();
        redisTemplate.opsForZSet().add(typekey,likedto.getBizId().toString(),likedTimes);
    }

    @Override
    public Set<Long> isBizLiked(List<Long> bizIds) {
        // 1.获取登录用户id
        Long userId = UserContext.getUser();
        // 2.查询点赞状态
        List<Object> objects = redisTemplate.executePipelined((RedisCallback<Object>) connection -> {
            StringRedisConnection src = (StringRedisConnection) connection;
            for (Long bizId : bizIds) {
                String key = RedisConstants.LIKES_BIZ_KEY_PREFIX + bizId;
                src.sIsMember(key, userId.toString());
            }
            return null;
        });
        // 3.返回结果
        return IntStream.range(0, objects.size())
                .filter(i -> (boolean) objects.get(i))
                .mapToObj(bizIds::get)
                .collect(Collectors.toSet());
    }

    @Override
    public void ReadlikedtimesAndSendmessages(String bizType, int maxBizSize) {
        //1.读取并移除redis中的点赞总数
        Set<ZSetOperations.TypedTuple<String>> tuples = redisTemplate.opsForZSet().popMin(RedisConstants.LIKES_TIMES_KEY_PREFIX + bizType, maxBizSize);
        if(CollUtils.isEmpty(tuples)){
            return;
        }
        //2.数据转换
        List<LikeTimesDTO> list=new ArrayList<>(tuples.size());
        for (ZSetOperations.TypedTuple<String> tuple : tuples) {
            String bizId = tuple.getValue();
            Double likedTimes = tuple.getScore();
            if(likedTimes==null||bizId==null){
                continue;
            }
            LikeTimesDTO dto = LikeTimesDTO.of(Long.valueOf(bizId) , likedTimes.intValue());
            list.add(dto);
        }
        //3.发送MQ消息
        mqHelper.send(MqConstants.Exchange.LIKE_RECORD_EXCHANGE,
                StringUtils.format(MqConstants.Key.LIKED_TIMES_KEY_TEMPLATE,bizType),
                list);
    }

    private boolean unlike(LikeRecordFormDTO likedto) {
        //1.获取当前用户
        Long userId=UserContext.getUser();
        //2.拼接key
        String key = RedisConstants.LIKES_BIZ_KEY_PREFIX + likedto.getBizId();
        //3.删除缓存
        Long count = redisTemplate.opsForSet().remove(key,userId.toString());
        return count!=null&&count>0;
    }

    private boolean like(LikeRecordFormDTO likedto) {
        //1.获取当前用户
        Long userId=UserContext.getUser();
        //2.拼接key
        String key = RedisConstants.LIKES_BIZ_KEY_PREFIX + likedto.getBizId();
        log.info("待插入的key为{}",key);
        //3.添加缓存
        Long count = redisTemplate.opsForSet().add(key, userId.toString());
        return count!=null&&count>0;
    }
}
