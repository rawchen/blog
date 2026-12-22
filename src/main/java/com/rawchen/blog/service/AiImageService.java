package com.rawchen.blog.service;

/**
 * AI 图片生成服务接口
 *
 * @author RawChen
 */
public interface AiImageService {

    /**
     * 根据文章内容生成封面图，并上传到OSS
     *
     * @param title     文章标题
     * @param content   文章正文内容
     * @param prompt    用户自定义画面描述（为空时根据正文自动生成）
     * @param withTitle 是否在图片中渲染标题文本
     * @return 封面图访问URL
     */
    String generateCover(String title, String content, String prompt, boolean withTitle);
}
