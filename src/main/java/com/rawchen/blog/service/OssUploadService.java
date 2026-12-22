package com.rawchen.blog.service;

import java.io.InputStream;

/**
 * OSS直接上传服务接口
 *
 * @author RawChen
 */
public interface OssUploadService {

    /**
     * 直接上传流到OSS
     *
     * @param inputStream 输入流
     * @param objectKey 对象键
     * @return 访问URL
     */
    String uploadStream(InputStream inputStream, String objectKey);

    /**
     * 直接上传流到OSS（带Content-Type）
     *
     * @param inputStream 输入流
     * @param objectKey 对象键
     * @param contentType 内容类型，如 image/jpeg
     * @return 访问URL
     */
    default String uploadStream(InputStream inputStream, String objectKey, String contentType) {
        return uploadStream(inputStream, objectKey);
    }
}
