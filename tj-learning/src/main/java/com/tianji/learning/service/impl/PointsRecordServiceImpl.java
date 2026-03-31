package com.tianji.learning.service.impl;


import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.tianji.common.utils.CollUtils;
import com.tianji.common.utils.DateUtils;
import com.tianji.common.utils.StringUtils;
import com.tianji.common.utils.UserContext;
import com.tianji.learning.constants.RedisConstants;
import com.tianji.learning.domain.po.PointsRecord;
import com.tianji.learning.domain.vo.PointsStatisticsVO;
import com.tianji.learning.enums.PointsRecordType;
import com.tianji.learning.mapper.PointsRecordMapper;
import com.tianji.learning.service.IPointsRecordService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * <p>
 * 学习积分记录，每个月底清零 服务实现类
 * </p>
 *
 * @author 陈墨
 * @since 2026-03-09
 */
@Service
@RequiredArgsConstructor
public class PointsRecordServiceImpl extends ServiceImpl<PointsRecordMapper, PointsRecord> implements IPointsRecordService {

    private final StringRedisTemplate redisTemplate;

    @Override
    public void addPointsRecord(Long userId, Integer points, PointsRecordType type) {
        LocalDateTime now = LocalDateTime.now();
        int realpoints=points;
        //1.判断当前积分获取方式有无上限
        int maxPoints = type.getMaxPoints();
        if(maxPoints>0){
            //2.有，判断是否超过积分获取上限
            LocalDateTime begin = DateUtils.getDayStartTime(now);
            LocalDateTime end = DateUtils.getDayEndTime(now);
            int currentpoints=queryUserPointsByTypeAndDate(userId,type,begin,end);
            // 超过上限，结束
            if(currentpoints>maxPoints){
                return ;
            }
            //3. 未超过，计算实际记录积分
            if(points+currentpoints>maxPoints){
                realpoints=maxPoints-currentpoints;
            }
        }
        //4. 新增积分明细
        PointsRecord pointsRecord = new PointsRecord();
        pointsRecord.setUserId(userId);
        pointsRecord.setPoints(realpoints);
        pointsRecord.setType(type);
        save(pointsRecord);
        //5.累加积分到积分排行榜里面的sortedset
        String key= RedisConstants.POINTS_BOARDS_KEY_PREFIX+now.format(DateUtils.POINTS_BOARDS_SUFFIX_FORMATTER);
        redisTemplate.opsForZSet().incrementScore(key,userId.toString(),realpoints);
    }

    @Override
    public List<PointsStatisticsVO> queryMyPointsToday() {
        //1.获取当前用户
        Long userId = UserContext.getUser();
        //2.获取查询日期
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime begin = DateUtils.getDayStartTime(now);
        LocalDateTime end = DateUtils.getDayEndTime(now);
        //3.查询
        LambdaQueryWrapper<PointsRecord> wrapper=new LambdaQueryWrapper<PointsRecord>();
        wrapper.eq(PointsRecord::getUserId,userId)
                .between(PointsRecord::getCreateTime,begin,end);
        List<PointsRecord>results=getBaseMapper().queryTotalPointsByDateandType(wrapper);
        //4.非空判断
        if(CollUtils.isEmpty(results)){
            return CollUtils.emptyList();
        }
        //5.封装数据返回
        List<PointsStatisticsVO> voList = new ArrayList<>();
        for (PointsRecord result : results) {
            PointsStatisticsVO vo = new PointsStatisticsVO();
            vo.setType(result.getType().getDesc());
            vo.setPoints(result.getPoints());
            vo.setMaxPoints(result.getType().getMaxPoints());
            voList.add(vo);
        }
        return voList;
    }

    private int queryUserPointsByTypeAndDate(Long userId, PointsRecordType type, LocalDateTime begin, LocalDateTime end) {
        LambdaQueryWrapper<PointsRecord> wrapper=new LambdaQueryWrapper<>();
        wrapper.eq(PointsRecord::getUserId,userId)
                .between(PointsRecord::getCreateTime,begin,end);
        Integer points = getBaseMapper().queryUserPointsByTypeAndDate(wrapper);
        return points==null?0:points;
    }
}
