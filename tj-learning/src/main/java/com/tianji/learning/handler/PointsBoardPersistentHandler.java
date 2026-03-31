package com.tianji.learning.handler;

import com.tianji.common.utils.CollUtils;
import com.tianji.common.utils.DateUtils;
import com.tianji.learning.constants.LearningConstants;
import com.tianji.learning.constants.RedisConstants;
import com.tianji.learning.domain.po.PointsBoard;
import com.tianji.learning.service.IPointsBoardSeasonService;
import com.tianji.learning.service.IPointsBoardService;
import com.tianji.learning.utils.TableInfoContext;
import com.xxl.job.core.context.XxlJobHelper;
import com.xxl.job.core.handler.annotation.XxlJob;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

@Component
@RequiredArgsConstructor
public class PointsBoardPersistentHandler {

    private final IPointsBoardService pointsBoardService;

    private final IPointsBoardSeasonService  seasonService;

    private final StringRedisTemplate redisTemplate;

    @XxlJob("CreateTableJob")
    public void createPointsBoardSeasonTable() {
        // 1.获取上月时间
        LocalDateTime time = LocalDateTime.now().minusMonths(1);
        // 2.查询赛季id
        Integer season = seasonService.querySeasonByTime(time);
        if (season == null) {
            // 赛季不存在
            return;
        }
        // 3.创建表
        pointsBoardService.createPointsBoardTableBySeason(season);
    }

    @XxlJob("savePointsBoardtoDB")
    public void savePointsBoardtoDB() {
        // 1.获取上月时间
        LocalDateTime time = LocalDateTime.now().minusMonths(1);
        // 2.查询赛季id
        Integer season = seasonService.querySeasonByTime(time);
        if (season == null) {
            // 赛季不存在
            return;
        }
        //3.将表名写入线程参数中
        String tableName= LearningConstants.POINTS_BOARD_TABLE_PREFIX + season;
        TableInfoContext.setInfo(tableName);
        //4.1拼接key
        String key= RedisConstants.POINTS_BOARDS_KEY_PREFIX+time.format(DateUtils.POINTS_BOARDS_SUFFIX_FORMATTER);
        //4.2 设置分页参数
        int shardIndex = XxlJobHelper.getShardIndex();
        int total = XxlJobHelper.getShardTotal();
        int pageNo=shardIndex+1;//分页从0开始
        int pageSize=10;
        while(true){
            //4.3查询redis中的数据，利用分片
            List<PointsBoard> pList = pointsBoardService.queryCurrentBoardList(key, pageNo, pageSize);
            if(CollUtils.isEmpty(pList)){
                break;
            }
            //4.4 封装参数
            pList.forEach(p->{
                p.setId(p.getRank().longValue());
                p.setRank(null);
                p.setSeason(null);
            });
            //4.5持久化到数据库
            pointsBoardService.saveBatch(pList);
            //4.6更新分页参数
            pageNo+=total;
        }
        TableInfoContext.remove();
    }

    @XxlJob("clearPointsBoardFromRedis")
    public void clearPointsBoardFromRedis() {
        // 1.获取上月时间
        LocalDateTime time = LocalDateTime.now().minusMonths(1);
        //2.拼接key
        String key= RedisConstants.POINTS_BOARDS_KEY_PREFIX
                +time.format(DateUtils.POINTS_BOARDS_SUFFIX_FORMATTER);
        //3.删除
        redisTemplate.unlink(key);
    }
}
