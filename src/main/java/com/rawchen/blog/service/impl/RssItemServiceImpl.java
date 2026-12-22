package com.rawchen.blog.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.rawchen.blog.entity.RssItem;
import com.rawchen.blog.mapper.RssItemMapper;
import com.rawchen.blog.service.RssItemService;
import org.springframework.stereotype.Service;

/**
 * RSS条目服务实现
 *
 * @author RawChen
 */
@Service
public class RssItemServiceImpl extends ServiceImpl<RssItemMapper, RssItem> implements RssItemService {
}
