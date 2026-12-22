package com.rawchen.blog.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.rawchen.blog.dto.FriendLinkDTO;
import com.rawchen.blog.dto.RssFeedDTO;
import com.rawchen.blog.entity.FriendLink;
import com.rawchen.blog.exception.BusinessException;
import com.rawchen.blog.mapper.FriendLinkMapper;
import com.rawchen.blog.service.ConfigService;
import com.rawchen.blog.service.FriendLinkService;
import com.rawchen.blog.service.MailService;
import com.rawchen.blog.service.RssFeedService;
import com.rawchen.blog.vo.FriendLinkVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.stream.Collectors;

/**
 * 友链服务实现
 *
 * @author RawChen
 */
@Slf4j
@Service
public class FriendLinkServiceImpl extends ServiceImpl<FriendLinkMapper, FriendLink> implements FriendLinkService {

    @Autowired
    private FriendLinkMapper friendLinkMapper;

    @Autowired
    private MailService mailService;

    @Autowired
    private ConfigService configService;

    @Autowired
    private RssFeedService rssFeedService;

    @Override
    public List<FriendLinkVO> getFriendLinkList() {
        List<FriendLink> list = friendLinkMapper.selectList(new LambdaQueryWrapper<FriendLink>()
                .eq(FriendLink::getStatus, 1)
                .or()
                .eq(FriendLink::getStatus, 2)
                .orderByAsc(FriendLink::getSortOrder)
                .orderByAsc(FriendLink::getCreateTime));

        return list.stream().map(this::convertToVO).collect(Collectors.toList());
    }

    @Override
    public Page<FriendLinkVO> getFriendLinkPage(int page, int size, String keyword) {
        Page<FriendLink> pageParam = new Page<>(page, size);
        LambdaQueryWrapper<FriendLink> wrapper = new LambdaQueryWrapper<FriendLink>()
                .orderByAsc(FriendLink::getStatus)
                .orderByDesc(FriendLink::getCreateTime);

        if (keyword != null && !keyword.trim().isEmpty()) {
            wrapper.and(w -> w
                    .like(FriendLink::getSiteName, keyword)
                    .or().like(FriendLink::getSiteUrl, keyword)
                    .or().like(FriendLink::getDescription, keyword));
        }

        Page<FriendLink> result = friendLinkMapper.selectPage(pageParam, wrapper);

        Page<FriendLinkVO> voPage = new Page<>(result.getCurrent(), result.getSize(), result.getTotal());
        voPage.setRecords(result.getRecords().stream().map(this::convertToVO).collect(Collectors.toList()));
        return voPage;
    }

    @Override
    public FriendLink getFriendLinkById(Long id) {
        FriendLink friendLink = friendLinkMapper.selectById(id);
        if (friendLink == null) {
            throw new BusinessException("友链不存在");
        }
        return friendLink;
    }

    @Override
    public Long addFriendLink(FriendLinkDTO dto) {
        FriendLink friendLink = new FriendLink();
        BeanUtils.copyProperties(dto, friendLink);

        if (friendLink.getStatus() == null) {
            friendLink.setStatus(1); // 默认正常
        }
        if (friendLink.getSortOrder() == null) {
            friendLink.setSortOrder(0);
        }

        friendLinkMapper.insert(friendLink);
        log.info("添加友链成功: {}", friendLink.getSiteName());

        // 状态为正常时，若填写了Feed订阅源则直接接入RSS
        if (friendLink.getStatus() != null && friendLink.getStatus() == 1) {
            subscribeRssFeed(friendLink);
        }

        return friendLink.getId();
    }

    @Override
    public Long applyFriendLink(FriendLinkDTO dto) {
        FriendLink friendLink = new FriendLink();
        BeanUtils.copyProperties(dto, friendLink);

        friendLink.setStatus(0); // 待审核
        friendLink.setSortOrder(0);

        friendLinkMapper.insert(friendLink);
        log.info("申请友链成功: {}", friendLink.getSiteName());

        // 通知网站作者有人提交了友链申请
        try {
            String mailEnabled = configService.getConfigByKey("mail_enabled", "false");
            if ("true".equalsIgnoreCase(mailEnabled) || "1".equals(mailEnabled)) {
                String adminEmail = configService.getConfigByKey("email", "");
                if (adminEmail != null && !adminEmail.trim().isEmpty()) {
                    String blogUrl = configService.getConfigByKey("site_url", "https://example.com");
                    String blogName = configService.getConfigByKey("site_name", "Blog");
                    mailService.sendFriendPendingMail(friendLink, adminEmail, blogUrl, blogName);
                }
            }
        } catch (Exception e) {
            log.error("发送友链申请待审核通知邮件失败", e);
        }

        return friendLink.getId();
    }

    @Override
    public void updateFriendLink(FriendLinkDTO dto) {
        FriendLink friendLink = friendLinkMapper.selectById(dto.getId());
        if (friendLink == null) {
            throw new BusinessException("友链不存在");
        }

        String oldRssUrl = friendLink.getRssUrl();

        BeanUtils.copyProperties(dto, friendLink);
        friendLinkMapper.updateById(friendLink);
        log.info("更新友链成功: {}", friendLink.getSiteName());

        // Feed订阅源地址变更或尚未接入时，自动接入RSS
        String newRssUrl = friendLink.getRssUrl();
        boolean rssChanged = newRssUrl != null && !newRssUrl.trim().isEmpty()
                && !newRssUrl.trim().equalsIgnoreCase(oldRssUrl == null ? "" : oldRssUrl.trim());
        if (rssChanged || (newRssUrl != null && !newRssUrl.trim().isEmpty() && friendLink.getRssFeedId() == null)) {
            subscribeRssFeed(friendLink);
        }
    }

    @Override
    public void deleteFriendLink(Long id) {
        friendLinkMapper.deleteById(id);
        log.info("删除友链成功: {}", id);
    }

    @Override
    public void checkFriendLinkStatus(Long id) {
        FriendLink friendLink = friendLinkMapper.selectById(id);
        if (friendLink == null) {
            throw new BusinessException("友链不存在");
        }

        // 简单实现：这里可以添加实际的HTTP请求检测
        // 这里只做演示，实际需要发送HTTP请求检测网站是否可访问
        log.info("检测友链状态: {}", friendLink.getSiteUrl());
    }

    @Override
    public void auditFriendLink(Long id, Integer status) {
        FriendLink friendLink = friendLinkMapper.selectById(id);
        if (friendLink == null) {
            throw new BusinessException("友链不存在");
        }

        if (status != null && (status == 1 || status == 2)) {
            friendLink.setStatus(status);
            friendLinkMapper.updateById(friendLink);
            log.info("审核友链成功: id={}, status={}", id, status);

            // 审核通过时，若开启邮件通知且申请者填写了邮箱，则发送通知邮件
            if (status == 1) {
                // 审核通过后，若填写了Feed订阅源地址，则自动接入RSS订阅源
                subscribeRssFeed(friendLink);

                try {
                    String mailEnabled = configService.getConfigByKey("mail_enabled", "false");
                    if (("true".equalsIgnoreCase(mailEnabled) || "1".equals(mailEnabled))
                            && friendLink.getOwnerEmail() != null && !friendLink.getOwnerEmail().trim().isEmpty()) {
                        String blogUrl = configService.getConfigByKey("site_url", "https://example.com");
                        String blogName = configService.getConfigByKey("site_name", "Blog");
                        mailService.sendFriendApprovedMail(friendLink, blogUrl, blogName);
                    }
                } catch (Exception e) {
                    log.error("发送友链审核通过通知邮件失败", e);
                }
            }
        } else {
            throw new BusinessException("审核状态无效");
        }
    }

    private FriendLinkVO convertToVO(FriendLink friendLink) {
        FriendLinkVO vo = new FriendLinkVO();
        BeanUtils.copyProperties(friendLink, vo);
        return vo;
    }

    /**
     * 将友链申请的Feed订阅源地址接入RSS订阅源（幂等，重复调用不会重复创建）
     *
     * @param friendLink 友链信息
     */
    private void subscribeRssFeed(FriendLink friendLink) {
        String rssUrl = friendLink.getRssUrl();
        if (rssUrl == null || rssUrl.trim().isEmpty()) {
            return;
        }

        try {
            RssFeedDTO dto = new RssFeedDTO();
            dto.setUrl(rssUrl.trim());
            dto.setTitle(friendLink.getSiteName());
            dto.setSiteUrl(friendLink.getSiteUrl());
            dto.setIcon(friendLink.getLogo());
            dto.setDescription(friendLink.getDescription());
            dto.setCategory("友链");
            dto.setStatus(1);
            dto.setFetchInterval(30);

            Long feedId = rssFeedService.createFeedIfAbsent(dto);
            friendLink.setRssFeedId(feedId);
            friendLinkMapper.updateById(friendLink);
            log.info("友链[{}]已接入RSS订阅源, feedId={}", friendLink.getId(), feedId);
        } catch (Exception e) {
            // RSS 接入失败不影响友链本身的审核结果
            log.error("友链[{}]接入RSS订阅源失败: {}", friendLink.getId(), e.getMessage());
        }
    }
}
