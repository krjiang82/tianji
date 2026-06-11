package com.tianji.learning.service.impl;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.OrderItem;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.tianji.api.client.remark.RemarkClient;
import com.tianji.api.client.user.UserClient;
import com.tianji.api.dto.user.UserDTO;
import com.tianji.common.autoconfigure.mq.RabbitMqHelper;
import com.tianji.common.constants.MqConstants;
import com.tianji.common.domain.dto.PageDTO;
import com.tianji.common.exceptions.BadRequestException;
import com.tianji.common.utils.BeanUtils;
import com.tianji.common.utils.CollUtils;
import com.tianji.common.utils.UserContext;
import com.tianji.learning.domain.dto.ReplyDTO;
import com.tianji.learning.domain.po.InteractionQuestion;
import com.tianji.learning.domain.po.InteractionReply;
import com.tianji.learning.domain.query.ReplyPageQuery;
import com.tianji.learning.domain.vo.ReplyVO;
import com.tianji.learning.enums.QuestionStatus;
import com.tianji.learning.mapper.InteractionQuestionMapper;
import com.tianji.learning.mapper.InteractionReplyMapper;
import com.tianji.learning.mq.message.SignInMessage;
import com.tianji.learning.service.IInteractionReplyService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.checkerframework.checker.index.qual.SameLen;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

import static com.tianji.common.constants.Constant.DATA_FIELD_NAME_CREATE_TIME;
import static com.tianji.common.constants.Constant.DATA_FIELD_NAME_LIKED_TIME;

/**
 * <p>
 * 互动问题的回答或评论 服务实现类
 * </p>
 *
 * @author 陈墨
 * @since 2025-12-13
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class InteractionReplyServiceImpl extends ServiceImpl<InteractionReplyMapper, InteractionReply> implements IInteractionReplyService {

    private final UserClient userClient;

    private final InteractionQuestionMapper questionMapper;

    private final RemarkClient  remarkClient;

    private final RabbitMqHelper rabbitMqHelper;

    @Override
    public void hiddenReplyAdmin(Long id, Boolean hidden) {
        InteractionReply reply = getById(id);
        if(reply==null){
            return;
        }
        //1.修改数据
        lambdaUpdate()
                .set(InteractionReply::getHidden,hidden)
                .eq(InteractionReply::getId,id)
                .update();
        //2.1隐藏或者显示的是回答
        boolean isAnswer=reply.getAnswerId()==null||reply.getAnswerId()==0;
        if(isAnswer){
            lambdaUpdate()
                    .set(InteractionReply::getHidden,hidden)
                    .eq(InteractionReply::getAnswerId,id)
                    .update();
        }
    }

    @Override
    public void saveReply(ReplyDTO replyDTO) {
        //1，获取当前用户Id
        Long userId= UserContext.getUser();
        //2.封装数据,写入数据库
        InteractionReply reply = BeanUtils.copyBean(replyDTO, InteractionReply.class);
        reply.setUserId(userId);
        save(reply);
        // 3.1如果回复的是评论
        boolean isAnswer=replyDTO.getAnswerId()==null;
        if(!isAnswer){
            lambdaUpdate()
                    .eq(InteractionReply::getId,replyDTO.getAnswerId())
                    .setSql("reply_times=reply_times+1")
                    .update();
        }
        //3.2如果回复的是问题
            LambdaUpdateWrapper<InteractionQuestion> updateWrapper = new LambdaUpdateWrapper<InteractionQuestion>()
                    .eq(InteractionQuestion::getId,replyDTO.getQuestionId())
                    .set(replyDTO.getIsStudent(),InteractionQuestion::getStatus, QuestionStatus.UN_CHECK.getValue())
                    .set(isAnswer,InteractionQuestion::getLatestAnswerId,replyDTO.getAnswerId())
                    .setSql(isAnswer,"answer_times=answer_times+1");
            questionMapper.update(null,updateWrapper);
        //4.TODO 尝试累加积分
        rabbitMqHelper.send(MqConstants.Exchange.LEARNING_EXCHANGE,
                MqConstants.Key.WRITE_REPLY,
                userId
        );

    }

    @Override
    public PageDTO<ReplyVO> queryReplyPage(ReplyPageQuery pageQuery, boolean isAdmin) {
        //1.数据校验，问题Id和回答Id不能同时为空
        Long questionId = pageQuery.getQuestionId();
        Long answerId = pageQuery.getAnswerId();
        if(questionId==null&&answerId==null){
            throw new BadRequestException("问题Id和回答Id不能同时为空");
        }
        //2.分页查询
        Page<InteractionReply> page = lambdaQuery()
                .eq(questionId != null, InteractionReply::getQuestionId, questionId)
                .eq(answerId != null, InteractionReply::getAnswerId, answerId)
                .eq(!isAdmin,InteractionReply::getHidden,false)
                .page(pageQuery.toMpPage(// 先根据点赞数排序，点赞数相同，再按照创建时间排序
                        new OrderItem(DATA_FIELD_NAME_LIKED_TIME,false),
                        new OrderItem(DATA_FIELD_NAME_CREATE_TIME,true)
                ));
        List<InteractionReply> rlist = page.getRecords();
        if(CollUtils.isEmpty(rlist)){
            return PageDTO.empty(page);
        }
        //3.根据回复者id、targetUserId查询用户信息
        Set<Long> uIds = new HashSet<>();
        Set<Long> answerIds = new HashSet<>();
        Set<Long> targetrIds = new HashSet<>();
        // 3.1.获取提问者id 、回复的目标id、当前回答或评论id（统计点赞信息）
        for (InteractionReply r : rlist) {
            if(!r.getAnonymity() || isAdmin) {
                // 如果是非匿名或者是管理员，才添加
                uIds.add(r.getUserId());
            }
            answerIds.add(r.getId());
            targetrIds.add(r.getTargetReplyId());
        }
        // 3.2.查询目标回复，如果目标回复不是匿名，则需要查询出目标回复的用户信息
        targetrIds.remove(0L);
        targetrIds.remove(null);
        if(targetrIds.size() > 0){
            List<InteractionReply> targetReplies = listByIds(targetrIds);
            Set<Long> targetuIds=new HashSet<>();
            for (InteractionReply r : targetReplies) {
                if((!r.getAnonymity()&&!r.getHidden()) || isAdmin) {
                    targetuIds.add(r.getUserId());
                }
            }
            uIds.addAll(targetuIds);
        }
        //3.3查询用户信息
        Map<Long,UserDTO> uMap=new HashMap<>(uIds.size());
        List<UserDTO> uInfos = userClient.queryUserByIds(uIds);
        if(!uInfos.isEmpty()){
            uMap=uInfos.stream().collect(Collectors.toMap(UserDTO::getId,u->u));
        }
        //4.查询点赞状态
        Set<Long> LikedIds = remarkClient.isBizLiked(answerIds);
        //5.封装数据
        List<ReplyVO>volist=new ArrayList<>();
        for (InteractionReply r : rlist) {
            //5.1拷贝数据
            ReplyVO vo = BeanUtils.copyBean(r, ReplyVO.class);
            // 5.2封装回复者数据
                UserDTO uInfo = uMap.get(r.getUserId());
                if (uInfo != null) {
                    vo.setUserType(uInfo.getType());
                    vo.setUserName(uInfo.getName());
                    vo.setUserIcon(uInfo.getIcon());
                }
            //5.3封装目标用户数据
                UserDTO targetuInfo = uMap.get(r.getTargetUserId());
                if (targetuInfo != null) {
                    vo.setTargetUserName(targetuInfo.getName());
                }
            //5.4封装点赞状态
            vo.setLiked(LikedIds.contains(r.getId()));
            volist.add(vo);
        }
        return PageDTO.of(page,volist);
    }

    @Override
    public ReplyVO queryReplyById(Long id) {
        //1.根据id查询数据
        InteractionReply reply = getById(id);
        if(reply==null){
            return null;
        }
        ReplyVO vo = BeanUtils.copyBean(reply, ReplyVO.class);
        //2.1根据回复用户id查询信息
        UserDTO uInfo = userClient.queryUserById(reply.getUserId());
        if(uInfo!=null){
            vo.setUserName(uInfo.getName());
            vo.setUserIcon(uInfo.getIcon());
            vo.setUserType(uInfo.getType());
        }
        //2.2根据目标用户id查询信息
        uInfo=userClient.queryUserById(reply.getTargetUserId());
        if(uInfo!=null){
            vo.setTargetUserName(uInfo.getName());
        }
        // 3.判断点赞状态
        boolean liked =CollUtils.isEmpty(remarkClient.isBizLiked(CollUtils.singletonList(id)));
        vo.setLiked(liked);
        //4.统计评论数量
        Integer count = lambdaQuery()
                .eq(reply.getAnswerId() == null, InteractionReply::getAnswerId, id)
                .eq(reply.getAnswerId() != null, InteractionReply::getTargetReplyId, id)
                .count();
        vo.setReplyTimes(count>0?count:0);
        return vo;
    }
}
