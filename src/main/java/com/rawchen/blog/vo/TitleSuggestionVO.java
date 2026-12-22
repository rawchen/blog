package com.rawchen.blog.vo;

import lombok.Data;

import java.io.Serializable;

/**
 * AI 标题候选VO
 *
 * @author RawChen
 */
@Data
public class TitleSuggestionVO implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 候选标题
     */
    private String title;

    /**
     * 标题风格：clickbait-标题党（藏锋）/ plain-平易近人 / realistic-真实感
     */
    private String style;

    /**
     * 长度类型：short-短标题 / long-长标题
     */
    private String lengthType;
}
