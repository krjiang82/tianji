package com.tianji.promotion.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.tianji.api.cache.CategoryCache;
import com.tianji.common.domain.dto.PageDTO;
import com.tianji.common.exceptions.BadRequestException;
import com.tianji.common.utils.*;
import com.tianji.promotion.constants.PromotionConstants;
import com.tianji.promotion.domain.dto.CouponFormDTO;
import com.tianji.promotion.domain.dto.CouponIssueFormDTO;
import com.tianji.promotion.domain.po.Coupon;
import com.tianji.promotion.domain.po.CouponScope;
import com.tianji.promotion.domain.po.UserCoupon;
import com.tianji.promotion.domain.query.CouponQuery;
import com.tianji.promotion.domain.vo.CouponDetailVO;
import com.tianji.promotion.domain.vo.CouponPageVO;
import com.tianji.promotion.domain.vo.CouponScopeVO;
import com.tianji.promotion.domain.vo.CouponVO;
import com.tianji.promotion.enums.CouponStatus;
import com.tianji.promotion.enums.ObtainType;
import com.tianji.promotion.enums.UserCouponStatus;
import com.tianji.promotion.mapper.CouponMapper;
import com.tianji.promotion.service.ICouponScopeService;
import com.tianji.promotion.service.ICouponService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.tianji.promotion.service.IExchangeCodeService;
import com.tianji.promotion.service.IUserCouponService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.connection.StringRedisConnection;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * <p>
 * 优惠券的规则信息 服务实现类
 * </p>
 *
 * @author 陈墨
 * @since 2026-03-24
 */
@Service
@RequiredArgsConstructor
public class CouponServiceImpl extends ServiceImpl<CouponMapper, Coupon> implements ICouponService {

    private final ICouponScopeService scopeService;

    private final IExchangeCodeService codeService;

    private final CategoryCache categoryCache;

    private final IUserCouponService  userCouponService;

    private final StringRedisTemplate redisTemplate;

    @Override
    public void addCoupon(CouponFormDTO formDTO) {
        //1.保存优惠券信息
        //1.1转po
        Coupon coupon = BeanUtils.copyProperties(formDTO, Coupon.class);
        //1.2保存
        save(coupon);
        //1.3判断是否有作用范围限定
        if(!formDTO.getSpecific()){
            return;
        }
        //2.有，则保存作用范围信息
        //2.1获取优惠券ID
        Long couponId = coupon.getId();
        //2.2获取作用范围ID
        List<Long> scopeIds = formDTO.getScopes();
        if(CollUtils.isEmpty(scopeIds)){
            throw new BadRequestException("优惠券使用范围不能为空");
        }
        //2.3保存
        List<CouponScope> scopeList = scopeIds.stream().map(bizId -> {
            CouponScope scope = new CouponScope();
            scope.setCouponId(couponId);
            scope.setBizId(bizId);
            return scope;
        }).collect(Collectors.toList());
        scopeService.saveBatch(scopeList);
    }

    @Override
    public PageDTO<CouponPageVO> queryCouponByPage(CouponQuery query) {
        //1.获取查询参数
        Integer type = query.getType();
        Integer status = query.getStatus();
        String name = query.getName();
        //2.查询
        Page<Coupon> pages = lambdaQuery().
                eq(type != null, Coupon::getType, type)
                .eq(status != null, Coupon::getStatus, status)
                .like(StringUtils.isNotBlank(name), Coupon::getName, name)
                .page(query.toMpPageDefaultSortByCreateTimeDesc());
        //3.封装vo
        List<Coupon> coupons = pages.getRecords();
        if(CollUtils.isEmpty(coupons)){
            return PageDTO.empty(pages);
        }
        List<CouponPageVO> voList = BeanUtils.copyList(coupons, CouponPageVO.class);
        return PageDTO.of(pages, voList);
    }

    @Transactional
    @Override
    public void issueCoupon(CouponIssueFormDTO dto) {
        //1.优惠券ID
        Long couponId = dto.getId();
        //2.查询优惠券信息
        Coupon coupon = getById(couponId);
        if(coupon ==null){
            throw new BadRequestException("优惠券信息不存在");
        }
        if(coupon.getStatus()!= CouponStatus.DRAFT&& coupon.getStatus()!=CouponStatus.PAUSE){
            throw new BadRequestException("优惠券状态错误");
        }
        //3.判断是否是立即发放
        LocalDateTime begin = coupon.getIssueBeginTime();
        LocalDateTime now = LocalDateTime.now();
        boolean isbegin=begin==null||!begin.isAfter(now);
        //4.拷贝信息
        Coupon c = BeanUtils.copyBean(dto, Coupon.class);
        if(isbegin){
            c.setStatus(CouponStatus.ISSUING);
            c.setIssueBeginTime(now);
        }
        else{
            c.setStatus(CouponStatus.UN_ISSUE);
        }
        //5.保存信息
        updateById(c);
        //6.添加缓存，前提是立刻发放的
        if(isbegin){
            coupon.setIssueBeginTime(c.getIssueBeginTime());
            coupon.setIssueEndTime(c.getIssueEndTime());
            cacheInfo(coupon);
        }
        //7.兑换码生成
        //判断状态应该为更新之前的数据
        if(coupon.getObtainWay()== ObtainType.ISSUE&&coupon.getStatus()==CouponStatus.DRAFT){
            coupon.setIssueEndTime(c.getIssueEndTime());
            codeService.asyncGenerateCode(coupon);
        }
    }

    private void cacheInfo(Coupon coupon) {
        // 1.组织数据
        Map<String, String> map = new HashMap<>(4);
        map.put("issueBeginTime", String.valueOf(DateUtils.toEpochMilli(coupon.getIssueBeginTime())));
        map.put("issueEndTime", String.valueOf(DateUtils.toEpochMilli(coupon.getIssueEndTime())));
        map.put("totalNum", String.valueOf(coupon.getTotalNum()));
        map.put("userLimit", String.valueOf(coupon.getUserLimit()));
        // 2.写缓存
        redisTemplate.opsForHash().putAll(PromotionConstants.COUPON_CACHE_KEY_PREFIX + coupon.getId(), map);
    }

    @Override
    public void updateCoupon(CouponFormDTO dto) {
        //1.获取优惠券状态信息
        Long cId = dto.getId();
        Coupon coupon = getById(cId);
        if(coupon ==null){
            throw new BadRequestException("优惠券不存在！");
        }
        if(coupon.getStatus()!= CouponStatus.DRAFT){
            throw  new BadRequestException("当前状态下不可修改优惠券信息！");
        }
        //2.更新优惠券信息
        Coupon c = BeanUtils.copyBean(dto, Coupon.class);
        updateById(c);
        //3.更新优惠券作用范围
        List<Long> bizIds = dto.getScopes();
        if(CollUtils.isEmpty(bizIds)){
            return;
        }
        for(Long bizId : bizIds){
            scopeService.lambdaUpdate()
                    .eq(CouponScope::getCouponId, cId)
                    .set(CouponScope::getBizId,bizId)
                    .update();
        }
    }

    @Override
    public CouponDetailVO getCouponById(Long id) {
        //1.查询数据
        Coupon coupon = getById(id);
        //2.封装优惠券信息并返回
        CouponDetailVO vo = BeanUtils.copyBean(coupon, CouponDetailVO.class);
        if(coupon ==null||coupon.getSpecific()==false){
            return vo;
        }
        //3.查询优惠券作用信息并返回
        List<CouponScope> bizIds = scopeService.lambdaQuery()
                .eq(CouponScope::getCouponId, id)
                .list();
        if(CollUtils.isEmpty(bizIds)){
            return vo;
        }
        List<CouponScopeVO> voList = bizIds.stream().map(CouponScope::getBizId)
                .map(bizId -> {
                    CouponScopeVO csvo = new CouponScopeVO();
                    csvo.setId(bizId);
                    csvo.setName(categoryCache.getNameByLv3Id(bizId));
                    return csvo;
                })
                .collect(Collectors.toList());
        vo.setScopes(voList);
        return vo;
    }

    @Override
    public void deleteCouponById(Long id) {
        //1.查询优惠券信息
        Coupon coupon = getById(id);
        if(coupon ==null){
            throw new BadRequestException("优惠券不存在！");
        }
        //只可以删除待发放的优惠券
        if(coupon.getStatus()!= CouponStatus.DRAFT){
            throw new BadRequestException("优惠券正在使用中");
        }
        //2.删除优惠券
        removeById(id);
        //3.若有范围，删除优惠券作用范围
        if(coupon.getSpecific()){
            scopeService.remove(
                    new LambdaQueryWrapper<CouponScope>()
                            .eq(CouponScope::getCouponId, id));
        }
    }

    @Override
    public void pauseIssue(Long id) {
        //1.查询优惠券信息
        Coupon coupon = getById(id);
        if(coupon ==null){
            throw new BadRequestException("优惠券不存在！");
        }
        //只可以暂停正在发放的优惠券
        if(coupon.getStatus()!= CouponStatus.ISSUING){
            throw new BadRequestException("优惠券并未在使用");
        }
        //2.暂停发放优惠券
        coupon.setStatus(CouponStatus.PAUSE);
        boolean b = updateById(coupon);
        if(!b){
            log.error("重复暂停优惠券！");
        }
        // 3.删除缓存
        redisTemplate.delete(PromotionConstants.COUPON_CACHE_KEY_PREFIX + coupon.getId());
    }

    @Transactional
    @Override
    public void issueCouponBatch(List<Coupon> coupons) {
        // 1.更新券状态
        for (Coupon c : coupons) {
            c.setStatus(CouponStatus.ISSUING);
        }
        updateBatchById(coupons);
        //2.添加缓存（大量数据，用管道）
        redisTemplate.executePipelined((RedisCallback<Object>) connection ->{
                StringRedisConnection src = (StringRedisConnection) connection;
                for (Coupon coupon : coupons) {
                    Map<String, String> map = new HashMap<>(4);
                    map.put("issueBeginTime", String.valueOf(DateUtils.toEpochMilli(coupon.getIssueBeginTime())));
                    map.put("issueEndTime", String.valueOf(DateUtils.toEpochMilli(coupon.getIssueEndTime())));
                    map.put("totalNum", String.valueOf(coupon.getTotalNum()));
                    map.put("userLimit", String.valueOf(coupon.getUserLimit()));
                    src.hMSet(PromotionConstants.COUPON_CACHE_KEY_PREFIX + coupon.getId(), map);
                }
                return null;
        });
    }

    @Override
    public List<CouponVO> queryIssuingCoupons() {
        //1.查询正在发放中且是手动领取的优惠券
        List<Coupon> couponList = lambdaQuery()
                .eq(Coupon::getStatus, CouponStatus.ISSUING)
                .eq(Coupon::getObtainWay, ObtainType.PUBLIC)
                .list();
        if(CollUtils.isEmpty(couponList)){
            return CollUtils.emptyList();
        }
        //2.查询当前用户已经领取过的优惠券
        //2.1获取当前用户
        Long userId = UserContext.getUser();
        //2.2收集优惠券ID
        List<Long> cIds = couponList.stream().map(Coupon::getId).collect(Collectors.toList());
        //2.3查询用户已经领取过的优惠券信息
        List<UserCoupon> recived = userCouponService.lambdaQuery()
                .eq(UserCoupon::getUserId, userId)
                .in(UserCoupon::getCouponId, cIds)
                .list();
        //2.4【改造核心】查询用户对这些券的领取次数，封装成 Map<优惠券ID, 已领取次数>
        Map<Long, Long> recivedMap = recived.stream()
                // 分组 + 计数：key=券ID，value=该用户领取的总次数
                .collect(Collectors.groupingBy(
                        UserCoupon::getCouponId,
                        Collectors.counting()
                ));
        // 2.4统计当前用户对优惠券的已经领取并且未使用的数量
        Map<Long, Long> unuseMap = recived.stream()
                .filter(userCoupon -> userCoupon.getStatus()==UserCouponStatus.UNUSED)
                .collect(Collectors.toList())
                //封装成Map<优惠券ID，数量>
                .stream()
                .collect(Collectors.groupingBy(UserCoupon::getCouponId, Collectors.counting()));
        //3.封装参数返回
        List<CouponVO> voList = couponList.stream().map(c -> {
            CouponVO vo = BeanUtils.copyBean(c, CouponVO.class);
            //3.1是否可以领取：已经被领取的数量 < 优惠券总数量 && 当前用户已经领取的数量 < 每人限领数量
            boolean isavailable= c.getIssueNum() < c.getTotalNum()
                    &&recivedMap.getOrDefault(c.getId(),0L)< c.getUserLimit();
            vo.setAvailable(isavailable);
            //3.2 是否可以使用：当前用户已经领取并且未使用的优惠券数量 > 0
            boolean isrecived=unuseMap.getOrDefault(c.getId(),0L)>0;
            vo.setReceived(isrecived);
            return vo;
        }).collect(Collectors.toList());
        return voList;
    }

    @Override
    @Transactional
    public void endCouponBatch(List<Coupon> coupons) {
        // 1.更新券状态
        for (Coupon c : coupons) {
            c.setStatus(CouponStatus.FINISHED);
        }
        updateBatchById(coupons);
        //2.删除缓存（大量数据，用管道）
        redisTemplate.executePipelined((RedisCallback<Object>) connection ->{
            StringRedisConnection src = (StringRedisConnection) connection;
            for (Coupon coupon : coupons) {
                src.del(PromotionConstants.COUPON_CACHE_KEY_PREFIX + coupon.getId());
            }
            return null;
        });
    }
}
