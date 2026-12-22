package com.rawchen.blog.service;

import com.rawchen.blog.vo.TitleSuggestionVO;

import java.util.List;

/**
 * AI 标题生成服务接口
 *
 * @author RawChen
 */
public interface AiTitleService {

    /**
     * 根据文章标题与正文生成候选标题
     *
     * @param title   文章标题（可为空）
     * @param content 文章正文内容（可为空，但与标题不能同时为空）
     * @return 候选标题列表（含风格与长度类型）
     */
    List<TitleSuggestionVO> generateTitles(String title, String content);
}
