package com.rawchen.blog.service.impl;

import com.aliyuncs.DefaultAcsClient;
import com.aliyuncs.auth.sts.AssumeRoleRequest;
import com.aliyuncs.auth.sts.AssumeRoleResponse;
import com.aliyuncs.http.MethodType;
import com.aliyuncs.profile.DefaultProfile;
import com.rawchen.blog.config.OssConfig;
import com.rawchen.blog.service.OssStsService;
import com.rawchen.blog.vo.StsTokenVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Instant;

/**
 * 阿里云OSS STS服务实现
 *
 * @author RawChen
 * @date 2025-03-17
 */
@Slf4j
@Service
public class OssStsServiceImpl implements OssStsService {

    /**
     * 凭证提前刷新阈值（秒）：剩余有效期不足该值时重新申请
     */
    private static final long REFRESH_THRESHOLD_SECONDS = 300L;

    @Autowired
    private OssConfig ossConfig;

    /**
     * 缓存的临时凭证，避免前端上传、后端转存时每次都调用 AssumeRole
     */
    private volatile StsTokenVO cachedToken;

    private final Object tokenLock = new Object();

    @Override
    public StsTokenVO getStsToken() {
        StsTokenVO cached = this.cachedToken;
        if (cached != null && !isExpiring(cached)) {
            return cached;
        }
        synchronized (tokenLock) {
            cached = this.cachedToken;
            if (cached == null || isExpiring(cached)) {
                this.cachedToken = requestStsToken();
            }
            return this.cachedToken;
        }
    }

    /**
     * 判断凭证是否即将过期（剩余有效期不足刷新阈值时需要重新申请）
     */
    private boolean isExpiring(StsTokenVO token) {
        if (token == null || token.getExpiration() == null) {
            return true;
        }
        try {
            Instant expiration = Instant.parse(token.getExpiration());
            return Instant.now().plusSeconds(REFRESH_THRESHOLD_SECONDS).isAfter(expiration);
        } catch (Exception e) {
            log.warn("解析STS凭证过期时间失败, expiration: {}, 按已过期处理", token.getExpiration());
            return true;
        }
    }

    /**
     * 向STS申请临时凭证
     */
    private StsTokenVO requestStsToken() {
        try {
            // STS服务接入点，根据主账号地域选择
            String endpoint = "sts.cn-hangzhou.aliyuncs.com";

            // 发起STS请求所在的地域，建议保留默认值
            String regionId = "";

            // 添加endpoint
            DefaultProfile.addEndpoint(regionId, "Sts", endpoint);

            // 构造default profile
            DefaultProfile profile = DefaultProfile.getProfile(
                    regionId,
                    ossConfig.getAccessKeyId(),
                    ossConfig.getAccessKeySecret()
            );

            // 构造client
            DefaultAcsClient client = new DefaultAcsClient(profile);

            // 创建AssumeRole请求
            final AssumeRoleRequest request = new AssumeRoleRequest();
            request.setSysMethod(MethodType.POST);
            request.setRoleArn(ossConfig.getRoleArn());
            request.setRoleSessionName("oss-upload-session");
            request.setPolicy(buildPolicy());
            request.setDurationSeconds(ossConfig.getStsExpiration());

            // 获取临时凭证
            final AssumeRoleResponse response = client.getAcsResponse(request);

            log.info("获取STS临时凭证成功, Expiration: {}", response.getCredentials().getExpiration());

            // 从endpoint解析region，格式：oss-cn-hangzhou.aliyuncs.com
            // 返回完整格式的region: oss-cn-hangzhou
            String region = ossConfig.getEndpoint();
            if (region.contains(".aliyuncs.com")) {
                region = region.substring(0, region.indexOf(".aliyuncs.com"));
            }

            return StsTokenVO.builder()
                    .accessKeyId(response.getCredentials().getAccessKeyId())
                    .accessKeySecret(response.getCredentials().getAccessKeySecret())
                    .securityToken(response.getCredentials().getSecurityToken())
                    .expiration(response.getCredentials().getExpiration())
                    .endpoint(ossConfig.getEndpoint())
                    .bucketName(ossConfig.getBucketName())
                    .customDomain(ossConfig.getCustomDomain())
                    .uploadFolder(ossConfig.getUploadFolder())
                    .region(region)
                    .build();

        } catch (Exception e) {
            log.error("获取STS临时凭证失败: {}", e.getMessage(), e);
            throw new RuntimeException("获取STS临时凭证失败: " + e.getMessage());
        }
    }

    /**
     * 构建权限策略
     * 限制临时凭证只能上传指定Bucket
     */
    private String buildPolicy() {
        return String.format(
                "{" +
                        "  \"Version\": \"1\"," +
                        "  \"Statement\": [" +
                        "    {" +
                        "      \"Effect\": \"Allow\"," +
                        "      \"Action\": [" +
                        "        \"oss:PutObject\"," +
                        "        \"oss:GetObject\"," +
                        "        \"oss:DeleteObject\"," +
                        "        \"oss:AbortMultipartUpload\"," +
                        "        \"oss:ListParts\"," +
                        "        \"oss:InitiateMultipartUpload\"," +
                        "        \"oss:UploadPart\"," +
                        "        \"oss:CompleteMultipartUpload\"" +
                        "      ]," +
                        "      \"Resource\": [" +
                        "        \"acs:oss:*:*:%s\"," +
                        "        \"acs:oss:*:*:%s/*\"" +
                        "      ]" +
                        "    }" +
                        "  ]" +
                        "}",
                ossConfig.getBucketName(),
                ossConfig.getBucketName()
        );
    }
}
