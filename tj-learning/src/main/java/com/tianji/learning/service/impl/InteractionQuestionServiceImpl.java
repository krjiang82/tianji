package com.tianji.learning.service.impl;

import com.alibaba.nacos.common.utils.Objects;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.tianji.api.cache.CategoryCache;
import com.tianji.api.client.course.CatalogueClient;
import com.tianji.api.client.course.CourseClient;
import com.tianji.api.client.search.SearchClient;
import com.tianji.api.client.user.UserClient;
import com.tianji.api.dto.course.CataSimpleInfoDTO;
import com.tianji.api.dto.course.CourseFullInfoDTO;
import com.tianji.api.dto.course.CourseSimpleInfoDTO;
import com.tianji.api.dto.user.UserDTO;
import com.tianji.common.domain.dto.PageDTO;
import com.tianji.common.exceptions.BadRequestException;
import com.tianji.common.utils.BeanUtils;
import com.tianji.common.utils.CollUtils;
import com.tianji.common.utils.StringUtils;
import com.tianji.common.utils.UserContext;
import com.tianji.learning.domain.dto.QuestionFormDTO;
import com.tianji.learning.domain.po.InteractionQuestion;
import com.tianji.learning.domain.po.InteractionReply;
import com.tianji.learning.domain.query.QuestionAdminPageQuery;
import com.tianji.learning.domain.query.QuestionPageQuery;
import com.tianji.learning.domain.vo.QuestionAdminVO;
import com.tianji.learning.domain.vo.QuestionVO;
import com.tianji.learning.mapper.InteractionQuestionMapper;
import com.tianji.learning.service.IInteractionQuestionService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.tianji.learning.service.IInteractionReplyService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * <p>
 * 互动提问的问题表 服务实现类
 * </p>
 *
 * @author 陈墨
 * @since 2025-12-13
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InteractionQuestionServiceImpl extends ServiceImpl<InteractionQuestionMapper, InteractionQuestion> implements IInteractionQuestionService {

    private final UserClient userClient;

    private final IInteractionReplyService replyService;

    private final SearchClient  searchClient;

    private final CatalogueClient catalogueClient;

    private final CategoryCache categoryCache;

    private final CourseClient courseClient;

    @Override
    public void addquestion(QuestionFormDTO form) {
        // 1.获取当前登录用户
        Long userId= UserContext.getUser();
        //2.封装数据
        InteractionQuestion q = BeanUtils.copyBean(form, InteractionQuestion.class);
        q.setUserId(userId);
        //3.写入数据库
        save(q);
    }

    @Override
    public void editquestion(Long id, QuestionFormDTO form) {
        // 1.获取当前登录用户
        Long userId = UserContext.getUser();
        // 2.查询当前问题
        InteractionQuestion q = getById(id);
        if (q == null) {
            throw new BadRequestException("问题不存在");
        }
        // 3.判断是否是当前用户的问题
        if (!q.getUserId().equals(userId)) {
            // 不是，抛出异常
            throw new BadRequestException("无权修改他人的问题");
        }
        // 4.修改问题
        InteractionQuestion question = BeanUtils.toBean(form, InteractionQuestion.class);
        question.setId(id);
        updateById(question);
    }

    @Override
    public PageDTO<QuestionVO> pagequery(QuestionPageQuery query) {
        //1.条件判断，课程与小节Id不能同时为空
        Long userId= UserContext.getUser();
        Long sectionId=query.getSectionId();
        Long courseId=query.getCourseId();
        if(sectionId==null&&courseId==null){
            throw new BadRequestException("课程Id与小节Id不能同时为空");
        }
        //2.封装分页参数，执行分页查询
        Page<InteractionQuestion> page = lambdaQuery()
                .select(InteractionQuestion.class,info->!info.getProperty().equals("description"))
                .eq(sectionId != null, InteractionQuestion::getSectionId, sectionId)
                .eq(courseId != null, InteractionQuestion::getCourseId, courseId)
                .eq(query.getOnlyMine(), InteractionQuestion::getUserId, userId)
                .eq(InteractionQuestion::getHidden,false)
                .page(query.toMpPageDefaultSortByCreateTimeDesc());
        List<InteractionQuestion> qlist = page.getRecords();
        if(CollUtils.isEmpty(qlist)) {
            return PageDTO.empty(page);
        }
        // 3.根据id查询提问者和最近一次回答的信息
        Set<Long> uIds=new HashSet<>();
        Set<Long> aIds=new HashSet<>();
        // 3.1.得到问题当中的提问者id和最近一次回答的id
        for (InteractionQuestion q : qlist) {
            if(!q.getAnonymity()){
                uIds.add(q.getUserId());
            }
            aIds.add(q.getLatestAnswerId());
        }
        // 3.2.根据id查询最近一次回答
        aIds.remove(null);
        Map<Long,InteractionReply> replyMap=new HashMap<>(aIds.size());
        if(CollUtils.isNotEmpty(aIds)) {
            List<InteractionReply> replies = replyService.lambdaQuery()
                    .in(InteractionReply::getUserId, aIds)
                    .eq(InteractionReply::getHidden,false)
                    .list();
            for (InteractionReply reply : replies) {
                replyMap.put(reply.getId(), reply);
                if(!reply.getAnonymity()){
                    uIds.add(reply.getUserId());
                }
            }
        }
        // 3.3.根据id查询用户信息（提问者）
        uIds.remove(null);
        Map<Long, UserDTO> userMap=new HashMap<>(uIds.size());
        if(CollUtils.isNotEmpty(uIds)) {
            List<UserDTO> uInfos = userClient.queryUserByIds(uIds);
             userMap = uInfos.stream().collect(Collectors.toMap(UserDTO::getId, u -> u));
        }

        // 4.封装VO
        List<QuestionVO> voList=new ArrayList<>();
        // 4.1.将PO转为VO
        for (InteractionQuestion q : qlist) {
            QuestionVO vo = BeanUtils.copyBean(q, QuestionVO.class);
            // 4.2.封装提问者信息
            if(!q.getAnonymity()){
                UserDTO uInfo = userMap.get(q.getUserId());
                if(uInfo!=null){
                    vo.setUserName(uInfo.getUsername());
                    vo.setUserIcon(uInfo.getIcon());
                }
            }
            // 4.3.封装最近一次回答的信息
            InteractionReply reply = replyMap.get(q.getLatestAnswerId());
            if(reply!=null){
                vo.setLatestReplyContent(reply.getContent());
                if(!reply.getAnonymity()){
                    UserDTO replyuInfo = userMap.get(reply.getUserId());
                    vo.setLatestReplyUser(replyuInfo.getUsername());
                }
            }
            voList.add(vo);
        }
        return PageDTO.of(page,voList);
    }

    @Override
    public QuestionVO getdetailById(Long id) {
        //1.根据id查询数据
        InteractionQuestion q = getById(id);
        //2.数据校验
        if(q==null||q.getHidden()){
            return null;
        }
        //3.数据封装
        QuestionVO vo = BeanUtils.copyBean(q, QuestionVO.class);
        //3.1非匿名时，根据用户id查询用户信息，封装提问者的信息
        if(!q.getAnonymity()){
            UserDTO uInfo = userClient.queryUserById(q.getUserId());
            if(uInfo!=null){
                vo.setUserName(uInfo.getUsername());
                vo.setUserIcon(uInfo.getIcon());
            }
        }
        //3.2 根据id查询最近一次回答，并封装数据
        if(q.getLatestAnswerId()!=null){
            InteractionReply reply = replyService.getById(q.getLatestAnswerId());
            if(reply!=null&&!reply.getHidden()){
                vo.setLatestReplyContent(reply.getContent());
                if(!reply.getAnonymity()){
                    UserDTO uIn = userClient.queryUserById(reply.getUserId());
                    if(uIn!=null){
                        vo.setLatestReplyUser(uIn.getUsername());
                    }
                }
            }
        }
        return vo;
    }

    @Override
    public void deleteById(Long id) {
        Long  userId = UserContext.getUser();
        //1.根据id查询数据
        InteractionQuestion q = getById(id);
        //2.数据校验
        if(q==null){
            throw new BadRequestException("问题不存在，无法删除");
        }
        if(!q.getUserId().equals(userId)){
            throw new BadRequestException("无权删除他人的问题");
        }
        // 4.删除问题
        removeById(id);
        // 5.删除答案
       replyService.remove(new QueryWrapper<InteractionReply>().lambda().eq(InteractionReply::getQuestionId,q.getId()));
    }

    @Override
    public PageDTO<QuestionAdminVO> pagequeryAdmin(QuestionAdminPageQuery query) {
        //1.根据关键字查找课程Id
        List<Long> courseIds=new ArrayList<>();
        if(StringUtils.isNotBlank(query.getCourseName())){
            courseIds=searchClient.queryCoursesIdByName(query.getCourseName());
            if(CollUtils.isEmpty(courseIds)){
                return PageDTO.empty(0L,0L);
            }
        }
        //2.分页查询
        Integer status = query.getStatus();
        LocalDateTime begin = query.getBeginTime();
        LocalDateTime end = query.getEndTime();
        Page<InteractionQuestion> page = lambdaQuery()
                .in(CollUtils.isNotEmpty(courseIds),InteractionQuestion::getCourseId, courseIds)
                .eq(status!= null, InteractionQuestion::getStatus,status)
                .gt(begin!=null,InteractionQuestion::getCreateTime, begin)
                .lt(end!=null,InteractionQuestion::getCreateTime, end)
                .page(query.toMpPageDefaultSortByCreateTimeDesc());
        List<InteractionQuestion> qlist = page.getRecords();
        if(CollUtils.isEmpty(qlist)){
            return PageDTO.empty(page);
        }
        // 3.准备VO需要的数据：用户数据、课程数据、章节数据
        Set<Long> uIds = new HashSet<>();
        Set<Long> cIds = new HashSet<>();
        Set<Long> cataIds = new HashSet<>();
        // 3.1.获取各种数据的id集合
        for (InteractionQuestion q : qlist) {
            uIds.add(q.getUserId());
            cIds.add(q.getCourseId());
            cataIds.add(q.getChapterId());
            cataIds.add(q.getSectionId());
        }
        //3.2根据id查询用户信息
        List<UserDTO> uInfos = userClient.queryUserByIds(uIds);
        Map<Long, UserDTO> userMap=new HashMap<>(uInfos.size());
        if(CollUtils.isNotEmpty(uInfos)){
             userMap = uInfos.stream()
                     .collect(Collectors.toMap(UserDTO::getId, u -> u));
        }
        //3.3根据课程id查询章节名称
        List<CataSimpleInfoDTO> cataInfos = catalogueClient.batchQueryCatalogue(cataIds);
        Map<Long, String> cataMap=new HashMap<>(cataInfos.size());
        if(CollUtils.isNotEmpty(cataInfos)){
            cataMap = cataInfos.stream()
                    .collect(Collectors.toMap(CataSimpleInfoDTO::getId, CataSimpleInfoDTO::getName));
        }
        //3.4根据课程id获取课程名称
        List<CourseSimpleInfoDTO> cInfos =courseClient.getSimpleInfoList(cIds);
        Map<Long, CourseSimpleInfoDTO> cMap=new HashMap<>(cInfos.size());
        if(CollUtils.isNotEmpty(cInfos)){
             cMap = cInfos.stream()
                     .collect(Collectors.toMap(CourseSimpleInfoDTO::getId, c -> c));
        }
        //4.封装数据
        List<QuestionAdminVO> voList = new ArrayList<>();
        for (InteractionQuestion q : qlist) {
            QuestionAdminVO vo = BeanUtils.copyBean(q, QuestionAdminVO.class);
            //4.1封装提问者信息
            UserDTO uInfo=userMap.get(q.getUserId());
            if(uInfo!=null){
                vo.setUserName(uInfo.getName());
                vo.setUserIcon(uInfo.getIcon());
            }
            //4.2封装课程信息以及分类信息
            CourseSimpleInfoDTO cInfo=cMap.get(q.getCourseId());
            if(cInfo!=null){
                vo.setCourseName(cInfo.getName());
                String categoryName = categoryCache.getCategoryNames(cInfo.getCategoryIds());
                vo.setCategoryName(categoryName);
            }
            //4.3封装章节信息
            vo.setChapterName(cataMap.getOrDefault(q.getChapterId(),""));
            vo.setSectionName(cataMap.getOrDefault(q.getSectionId(),""));

            voList.add(vo);
        }
        return PageDTO.of(page,voList);
    }

    @Override
    public QuestionAdminVO getdetailByIdAdmin(String id) {
        //1.根据id查询
        InteractionQuestion q = getById(id);
        if(q==null){
            return null;
        }
        //2.根据id查询信息并封装数据
        QuestionAdminVO vo = BeanUtils.copyBean(q, QuestionAdminVO.class);

        UserDTO uInfo = userClient.queryUserById(q.getUserId());
        if(uInfo!=null){
            vo.setUserName(uInfo.getName());
            vo.setUserIcon(uInfo.getIcon());
        }

        CourseFullInfoDTO cInfo = courseClient.getCourseInfoById(q.getCourseId(), false, true);
        if(cInfo!=null){
            vo.setCourseName(cInfo.getName());
            vo.setCategoryName(categoryCache.getCategoryNames(cInfo.getCategoryIds()));
        }

        List<Long>cataId=new ArrayList<>();
        cataId.add(q.getChapterId());
        List<CataSimpleInfoDTO> cataInfo = catalogueClient.batchQueryCatalogue(cataId);
        if(CollUtils.isNotEmpty(cataInfo)){
            vo.setChapterName(cataInfo.get(0).getName());
        }

        cataId.clear();
        cataId.add(q.getSectionId());
        cataInfo=catalogueClient.batchQueryCatalogue(cataId);
        if(CollUtils.isNotEmpty(cataInfo)){
            vo.setSectionName(cataInfo.get(0).getName());
        }
        return vo;

    }

    @Override
    public void hiddenQuestionAdmin(Long id, Boolean hidden) {
        InteractionQuestion q = getById(id);
        if(q==null){
            throw new BadRequestException("问题不存在，无法进行隐藏/显示操作");
        }
        q.setHidden(hidden);
        updateById(q);
    }

}
