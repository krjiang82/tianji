package com.tianji.learning.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.tianji.api.client.user.UserClient;
import com.tianji.api.dto.user.UserDTO;
import com.tianji.common.utils.CollUtils;
import com.tianji.common.utils.DateUtils;
import com.tianji.common.utils.UserContext;
import com.tianji.learning.constants.LearningConstants;
import com.tianji.learning.constants.RedisConstants;
import com.tianji.learning.domain.po.PointsBoard;
import com.tianji.learning.domain.query.PointsBoardQuery;
import com.tianji.learning.domain.vo.PointsBoardItemVO;
import com.tianji.learning.domain.vo.PointsBoardVO;
import com.tianji.learning.mapper.PointsBoardMapper;
import com.tianji.learning.service.IPointsBoardService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.tianji.learning.utils.TableInfoContext;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.BoundZSetOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * <p>
 * 学霸天梯榜 服务实现类
 * </p>
 *
 * @author 陈墨
 * @since 2026-03-21
 */
@Service
@RequiredArgsConstructor
public class PointsBoardServiceImpl extends ServiceImpl<PointsBoardMapper, PointsBoard> implements IPointsBoardService {

    private final StringRedisTemplate redisTemplate;

    private final UserClient userClient;

    @Override
    public PointsBoardVO queryPointsBoardBySeason(PointsBoardQuery query) {
        //1.1判断查询的是否为当前赛季
        //当前赛季查询Redis
        //历史赛季查询MySQL
        Long season = query.getSeason();
        boolean isCurrent= season == null|| season ==0;
        //1.2 拼接key
        LocalDateTime now = LocalDateTime.now();
        String key= RedisConstants.POINTS_BOARDS_KEY_PREFIX+now.format(DateUtils.POINTS_BOARDS_SUFFIX_FORMATTER);
        //2.查询我的积分和排名
        PointsBoard myboard= isCurrent?queryMyCurrentBoard(key):queryMyHistoryBoard(season);
        //3.查询排行榜
        List<PointsBoard>list= isCurrent?
                queryCurrentBoardList(key,query.getPageNo(),query.getPageSize())
                :queryHistoryBoardList(query);
        PointsBoardVO vo=new PointsBoardVO();
        //4.处理我的积分和排名
        if(myboard!=null){
            vo.setPoints(myboard.getPoints());
            vo.setRank(myboard.getRank());
        }
        //5.由用户ID获取用户姓名
        if(CollUtils.isEmpty(list)){
            return vo;
        }
        Set<Long> uIds = list.stream().map(PointsBoard::getUserId).collect(Collectors.toSet());
        List<UserDTO> uDtos = userClient.queryUserByIds(uIds);
        Map<Long, String> uMap=new HashMap<>(uDtos.size());
        if(CollUtils.isNotEmpty(uDtos)){
            uMap = uDtos.stream().collect(Collectors.toMap(UserDTO::getId, UserDTO::getName));
        }
        //6.封装排行榜信息
        List<PointsBoardItemVO> volist=new ArrayList<>(list.size());
        for (PointsBoard p : list) {
            PointsBoardItemVO item=new PointsBoardItemVO();
            item.setPoints(p.getPoints());
            item.setRank(p.getRank());
            item.setName(uMap.get(p.getUserId()));
            volist.add(item);
        }
        vo.setBoardList(volist);
        return vo;
    }

    @Override
    public void createPointsBoardTableBySeason(Integer season) {
        String tableName= LearningConstants.POINTS_BOARD_TABLE_PREFIX +season;
        getBaseMapper().createPointsBoardTable(tableName);
    }

    private List<PointsBoard> queryHistoryBoardList(PointsBoardQuery query) {
        try {
            //1.拼接表名
            TableInfoContext.setInfo(LearningConstants.POINTS_BOARD_TABLE_PREFIX + query.getSeason());
            // 2.查询数据
            Page<PointsBoard> page = page(query.toMpPage());
            //3.数据处理(表做了处理，rank就是ID)
            List<PointsBoard> list = page.getRecords();
            if (CollUtils.isEmpty(list)) {
                return Collections.emptyList();
            }
            list.forEach(item -> {
                item.setRank(item.getId().intValue());
            });
            return list;
        }finally {
            TableInfoContext.remove();
        }
    }

    @Override
    public List<PointsBoard> queryCurrentBoardList(String key, Integer pageNo, Integer pageSize) {
        //1.解析分页查询参数
        int from=(pageNo-1)*pageSize;
        int to=from+pageSize-1;
        //2.查询
        Set<ZSetOperations.TypedTuple<String>> tuples = redisTemplate.opsForZSet().reverseRangeWithScores(key, from, to);
        if(CollUtils.isEmpty(tuples)){
            return CollUtils.emptyList();
        }
        List<PointsBoard> pList=new ArrayList<>(tuples.size());
        //排名
        int rank=from+1;
        //3.封装参数
        for (ZSetOperations.TypedTuple<String> tuple : tuples) {
            Double points = tuple.getScore();
            String userId = tuple.getValue();
            if (userId == null || points == null) {
                continue;
            }
            PointsBoard p=new PointsBoard();
            p.setRank(rank++);
            p.setUserId(Long.valueOf(userId));
            p.setPoints(points.intValue());
            pList.add(p);
        }
        return pList;
    }

    private PointsBoard queryMyHistoryBoard(Long season) {
       try{
           //1.拼接表名
           TableInfoContext.setInfo(LearningConstants.POINTS_BOARD_TABLE_PREFIX + season);
           //2.获取当前用户
           Long userId = UserContext.getUser();
           // 2.查询数据
           PointsBoard p = lambdaQuery().eq(PointsBoard::getUserId, userId)
                   .one();
           if(p==null){
               return null;
           }
           //3.封装数据
           p.setRank(p.getId().intValue());
           p.setSeason(season.intValue());
           return p;
       }finally {
           TableInfoContext.remove();
       }
    }

    private PointsBoard queryMyCurrentBoard(String key) {
        // 1.绑定key
        BoundZSetOperations<String, String> ops = redisTemplate.boundZSetOps(key);
        //2.获取当前用户ID
        String userId = UserContext.getUser().toString();
        //3.获取积分
        Double points = ops.score(userId);
        //4.获取排名
        Long rank = ops.reverseRank(userId);
        //5.封装返回
        PointsBoard p=new PointsBoard();
        p.setPoints(points==null?0:points.intValue());
        p.setRank(rank==null?0:rank.intValue()+1);
        return p;
    }
}
