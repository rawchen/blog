package com.rawchen.blog.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.rawchen.blog.entity.RssFeed;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * RSS订阅源Mapper
 * <p>
 * 说明：blog_rss_feed 使用逻辑删除，但 url_hash 上存在唯一索引，
 * 逻辑删除的旧行会占用唯一键导致同一订阅地址无法重新导入，
 * 因此删除订阅源使用自定义物理删除SQL。
 *
 * @author Rawchen
 */
@Mapper
public interface RssFeedMapper extends BaseMapper<RssFeed> {

    /**
     * 物理删除订阅源
     *
     * @param id 订阅源ID
     * @return 删除条数
     */
    @Delete("DELETE FROM blog_rss_feed WHERE id = #{id}")
    int physicalDeleteById(@Param("id") Long id);

    /**
     * 按 url_hash 查询订阅源ID（忽略逻辑删除，用于去重判断）
     *
     * @param urlHash md5(url)
     * @return 订阅源ID，不存在返回 null
     */
    @Select("SELECT id FROM blog_rss_feed WHERE url_hash = #{urlHash} LIMIT 1")
    Long selectIdByUrlHash(@Param("urlHash") String urlHash);
}
