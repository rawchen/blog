package com.rawchen.blog.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.rawchen.blog.common.PageResult;
import com.rawchen.blog.dto.MomentDTO;
import com.rawchen.blog.entity.Moment;
import com.rawchen.blog.exception.BusinessException;
import com.rawchen.blog.mapper.MomentMapper;
import com.rawchen.blog.service.MomentService;
import com.rawchen.blog.vo.MomentVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

/**
 * 朋友圈服务实现
 *
 * @author RawChen
 */
@Slf4j
@Service
public class MomentServiceImpl extends ServiceImpl<MomentMapper, Moment> implements MomentService {

    @Autowired
    private MomentMapper momentMapper;

    @Override
    public PageResult<MomentVO> getMomentList(Long current, Long size) {
        Page<Moment> page = new Page<>(current, size);

        LambdaQueryWrapper<Moment> wrapper = new LambdaQueryWrapper<>();
        wrapper.orderByDesc(Moment::getPublishTime);

        Page<Moment> momentPage = momentMapper.selectPage(page, wrapper);

        List<MomentVO> voList = momentPage.getRecords().stream()
                .map(this::convertToVO)
                .collect(Collectors.toList());

        return PageResult.of(new Page<MomentVO>()
                .setRecords(voList)
                .setCurrent(momentPage.getCurrent())
                .setSize(momentPage.getSize())
                .setTotal(momentPage.getTotal())
                .setPages(momentPage.getPages()));
    }

    @Override
    public Moment getMomentById(Long id) {
        Moment moment = momentMapper.selectById(id);
        if (moment == null) {
            throw new BusinessException("动态不存在");
        }
        return moment;
    }

    @Override
    public Long addMoment(MomentDTO dto) {
        Moment moment = new Moment();
        BeanUtils.copyProperties(dto, moment);

        momentMapper.insert(moment);
        log.info("添加动态成功: {}", moment.getTitle());

        return moment.getId();
    }

    @Override
    public void fetchFromRss(String rssUrl) {
        // RSS订阅拉取功能，可以后续实现
        // 这里需要引入RSS解析库
        log.info("从RSS订阅拉取: {}", rssUrl);
        throw new BusinessException("RSS订阅功能暂未实现");
    }

    @Override
    public void deleteMoment(Long id) {
        momentMapper.deleteById(id);
        log.info("删除动态成功: {}", id);
    }

    /**
     * 全量替换动态数据
     * <p>
     * 清空与插入在同一事务内完成：插入阶段出现任何异常都会整体回滚，
     * 不会出现「表被清空但数据没插进去」的中间状态
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void replaceAll(List<Moment> moments) {
        momentMapper.delete(new LambdaQueryWrapper<>());
        log.info("已清空原有动态数据");

        if (moments == null || moments.isEmpty()) {
            log.info("本次无动态数据待写入");
            return;
        }

        // 分批插入，避免单批次 SQL 过大占用过多内存
        int batchSize = 200;
        for (int i = 0; i < moments.size(); i += batchSize) {
            List<Moment> batch = moments.subList(i, Math.min(i + batchSize, moments.size()));
            this.saveBatch(batch, batchSize);
        }
        log.info("动态数据写入完成, 共{}条", moments.size());
    }

    private MomentVO convertToVO(Moment moment) {
        MomentVO vo = new MomentVO();
        BeanUtils.copyProperties(moment, vo);
        return vo;
    }
}