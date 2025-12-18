package com.tianji.remark.service;

import com.tianji.remark.domain.dto.LikeRecordFormDTO;
import com.tianji.remark.domain.po.LikedRecord;
import com.baomidou.mybatisplus.extension.service.IService;

import javax.validation.Valid;
import java.util.List;
import java.util.Set;

/**
 * <p>
 * 点赞记录表 服务类
 * </p>
 *
 * @author 陈墨
 * @since 2025-12-15
 */
public interface ILikedRecordService extends IService<LikedRecord> {

    void LikeorUnLike(@Valid LikeRecordFormDTO likedto);

    Set<Long> isBizLiked(List<Long> Ids);

    void ReadlikedtimesAndSendmessages(String bizType, int maxBizSize);
}
