package com.rawchen.blog.service.impl;

import com.aliyun.oss.OSS;
import com.aliyun.oss.OSSClientBuilder;
import com.aliyun.oss.model.ObjectMetadata;
import com.rawchen.blog.config.OssConfig;
import com.rawchen.blog.service.OssStsService;
import com.rawchen.blog.service.OssUploadService;
import com.rawchen.blog.vo.StsTokenVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.InputStream;

/**
 * OSS上传服务实现
 * <p>
 * 使用STS临时凭证上传，不再使用长期AccessKey直连，
 * 写权限完全由RAM角色策略控制，服务器上也不需要持有可写Bucket的长期密钥
 *
 * @author RawChen
 */
@Slf4j
@Service
public class OssUploadServiceImpl implements OssUploadService {

    @Autowired
    private OssConfig ossConfig;

    @Autowired
    private OssStsService ossStsService;

    @Override
    public String uploadStream(InputStream inputStream, String objectKey) {
        return uploadStream(inputStream, objectKey, null);
    }

    @Override
    public String uploadStream(InputStream inputStream, String objectKey, String contentType) {
        // 获取STS临时凭证（内部带缓存，避免每次上传都请求STS）
        StsTokenVO stsToken = ossStsService.getStsToken();

        OSS ossClient = new OSSClientBuilder().build(
                stsToken.getEndpoint(),
                stsToken.getAccessKeyId(),
                stsToken.getAccessKeySecret(),
                stsToken.getSecurityToken());
        try {
            if (contentType != null && !contentType.isEmpty()) {
                ObjectMetadata metadata = new ObjectMetadata();
                metadata.setContentType(contentType);
                ossClient.putObject(stsToken.getBucketName(), objectKey, inputStream, metadata);
            } else {
                ossClient.putObject(stsToken.getBucketName(), objectKey, inputStream);
            }

            // 返回文件URL
            if (ossConfig.getCustomDomain() != null && !ossConfig.getCustomDomain().isEmpty()) {
                return "https://" + ossConfig.getCustomDomain() + "/" + objectKey;
            } else {
                return "https://" + stsToken.getBucketName() + "." + ossConfig.getEndpoint() + "/" + objectKey;
            }
        } catch (Exception e) {
            log.error("上传文件到OSS失败: {}", e.getMessage(), e);
            throw new RuntimeException("上传文件失败: " + e.getMessage());
        } finally {
            ossClient.shutdown();
        }
    }
}
