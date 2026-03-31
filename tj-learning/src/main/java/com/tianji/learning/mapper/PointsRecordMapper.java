package com.tianji.learning.mapper;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Constants;
import com.tianji.learning.domain.po.PointsRecord;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;

/**
 * <p>
 * 学习积分记录，每个月底清零 Mapper 接口
 * </p>
 *
 * @author 陈墨
 * @since 2026-03-09
 */
public interface PointsRecordMapper extends BaseMapper<PointsRecord> {

    @Select("select type,SUM(points) as points from points_record  ${ew.customSqlSegment} GROUP BY type")
    List<PointsRecord> queryTotalPointsByDateandType(@Param(Constants.WRAPPER) LambdaQueryWrapper<PointsRecord> wrapper);

    @Select("select SUM(points) from points_record  ${ew.customSqlSegment}")
    Integer queryUserPointsByTypeAndDate(@Param(Constants.WRAPPER)LambdaQueryWrapper<PointsRecord> wrapper);
}
