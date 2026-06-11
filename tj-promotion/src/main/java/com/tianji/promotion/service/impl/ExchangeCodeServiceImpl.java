package com.tianji.promotion.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.tianji.common.domain.dto.PageDTO;
import com.tianji.common.utils.CollUtils;
import com.tianji.promotion.constants.PromotionConstants;
import com.tianji.promotion.domain.po.Coupon;
import com.tianji.promotion.domain.po.ExchangeCode;
import com.tianji.promotion.domain.query.CodeQuery;
import com.tianji.promotion.domain.vo.ExchangeCodeVO;
import com.tianji.promotion.mapper.ExchangeCodeMapper;
import com.tianji.promotion.service.IExchangeCodeService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.tianji.promotion.utils.CodeUtil;
import org.springframework.data.redis.core.BoundValueOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static com.tianji.promotion.constants.PromotionConstants.*;

/**
 * <p>
 * 兑换码 服务实现类
 * </p>
 *
 * @author 陈墨
 * @since 2026-03-24
 */
@Service
public class ExchangeCodeServiceImpl extends ServiceImpl<ExchangeCodeMapper, ExchangeCode> implements IExchangeCodeService {

    private final StringRedisTemplate redisTemplate;
    private final BoundValueOperations<String, String> serialOps;

    public ExchangeCodeServiceImpl(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
        this.serialOps = redisTemplate.boundValueOps(COUPON_CODE_SERIAL_KEY);
    }

    @Async("generateExchangeCodeExecutor")
    @Transactional
    @Override
    public void asyncGenerateCode(Coupon coupon) {
        //1.获取优惠券数量
        Integer maxnum = coupon.getTotalNum();
        Long r = serialOps.increment(maxnum);
        if(r==null){
            return;
        }
        int result = r.intValue();
        //2.生成兑换码
        List<ExchangeCode> codeList=new ArrayList<>(maxnum);
        for(int serialnum = result-maxnum+1; serialnum <=result; serialnum++){
            String s = CodeUtil.generateCode(serialnum, coupon.getId());
            ExchangeCode code = new ExchangeCode();
            code.setId(serialnum);
            code.setCode(s);
            code.setExchangeTargetId(coupon.getId());
            code.setExpiredTime(coupon.getIssueEndTime());
            codeList.add(code);
        }
        //3.保存到数据库
        saveBatch(codeList);
        // 4.写入Redis缓存，member：couponId，score：兑换码的最大序列号
        redisTemplate.opsForZSet().add(COUPON_RANGE_KEY, coupon.getId().toString(), maxnum);
    }

    @Override
    public PageDTO<ExchangeCodeVO> queryCodePage(CodeQuery query) {
        //1.封装分页查询参数
        Long cId = query.getCouponId();
        Integer status = query.getStatus();
        Page<ExchangeCode> page = lambdaQuery()
                .eq(cId != null, ExchangeCode::getExchangeTargetId, cId)
                .eq(status != null, ExchangeCode::getStatus, status)
                .page(query.toMpPage());
        //2.封装结果
        List<ExchangeCode> records = page.getRecords();
        List<ExchangeCodeVO> volist = records.stream().map(code -> {
            ExchangeCodeVO vo = new ExchangeCodeVO();
            vo.setId(code.getId());
            vo.setCode(code.getCode());
            return vo;
        }).collect(Collectors.toList());
        //3.返回结果
        return PageDTO.of(page, volist);
    }

    @Override
    public boolean updateExchangeMark(long serialNum, boolean b) {
        Boolean isSucceed = redisTemplate.opsForValue().setBit(COUPON_CODE_MAP_KEY, serialNum,b);
        return isSucceed!=null && isSucceed;
    }

    @Override
    public Long getTargetId(long serialNum) {
        // 1. 查找所有 score >= num 的 member（按score从小到大）
        Set<String> members = redisTemplate.opsForZSet().rangeByScore(COUPON_RANGE_KEY, serialNum, serialNum + 5000);
        if(CollUtils.isEmpty(members)){
            return null;
        }
        // 2. 第一个就是最接近的 → 对应优惠券
        String next = members.iterator().next();
        return Long.parseLong(next);
    }
}
