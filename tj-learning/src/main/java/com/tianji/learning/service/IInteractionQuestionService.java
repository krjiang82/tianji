package com.tianji.learning.service;

import com.tianji.common.domain.dto.PageDTO;
import com.tianji.learning.domain.dto.QuestionFormDTO;
import com.tianji.learning.domain.po.InteractionQuestion;
import com.baomidou.mybatisplus.extension.service.IService;
import com.tianji.learning.domain.query.QuestionAdminPageQuery;
import com.tianji.learning.domain.query.QuestionPageQuery;
import com.tianji.learning.domain.vo.QuestionAdminVO;
import com.tianji.learning.domain.vo.QuestionVO;

/**
 * <p>
 * 互动提问的问题表 服务类
 * </p>
 *
 * @author 陈墨
 * @since 2025-12-13
 */
public interface IInteractionQuestionService extends IService<InteractionQuestion> {

    void addquestion(QuestionFormDTO form);

    void editquestion(Long id, QuestionFormDTO form);

    PageDTO<QuestionVO> pagequery(QuestionPageQuery query);

    QuestionVO getdetailById(Long id);

    void deleteById(Long id);

    PageDTO<QuestionAdminVO> pagequeryAdmin(QuestionAdminPageQuery query);

    QuestionAdminVO getdetailByIdAdmin(String id);

    void hiddenQuestionAdmin(Long id, Boolean hidden);
}
