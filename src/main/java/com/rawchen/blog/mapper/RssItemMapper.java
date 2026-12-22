package com.rawchen.blog.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.rawchen.blog.entity.RssItem;
import com.rawchen.blog.vo.RssFeedCountVO;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * RSS条目Mapper
 * <p>
 * 说明：blog_rss_item 使用逻辑删除，但 guid_hash 上存在唯一索引，
 * 逻辑删除的旧行会占用唯一键导致后续插入冲突，因此清理历史条目使用自定义物理删除SQL。
 *
 * @author RawChen
 */
@Mapper
public interface RssItemMapper extends BaseMapper<RssItem> {

    /**
     * 查询用于重建朋友圈的最近条目（显式裁剪字段，不查询 content 正文列）
     *
     * @param limit 保留条数
     * @return 条目列表
     */
    @Select("SELECT id, feed_id, title, link, author, site_name, summary, img, published_time, create_time "
            + "FROM blog_rss_item WHERE is_deleted = 0 "
            + "ORDER BY IFNULL(published_time, create_time) DESC, id DESC LIMIT #{limit}")
    List<RssItem> selectRecentForMoments(@Param("limit") int limit);

    /**
     * 物理删除订阅源的历史条目，仅保留最近 keep 条
     *
     * @param feedId 订阅源ID
     * @param keep   保留条数
     * @return 删除条数
     */
    @Delete("DELETE FROM blog_rss_item WHERE feed_id = #{feedId} AND id NOT IN ("
            + "SELECT id FROM (SELECT id FROM blog_rss_item WHERE feed_id = #{feedId} "
            + "ORDER BY IFNULL(published_time, create_time) DESC, id DESC LIMIT #{keep}) AS keep_tmp)")
    int deleteOldItems(@Param("feedId") Long feedId, @Param("keep") int keep);

    /**
     * 物理删除订阅源的全部条目
     * <p>
     * 使用物理删除：逻辑删除的行仍占用 guid_hash 唯一索引，会导致重新抓取时插入失败
     *
     * @param feedId 订阅源ID
     * @return 删除条数
     */
    @Delete("DELETE FROM blog_rss_item WHERE feed_id = #{feedId}")
    int physicalDeleteByFeedId(@Param("feedId") Long feedId);

    /**
     * 物理删除单个条目
     *
     * @param id 条目ID
     * @return 删除条数
     */
    @Delete("DELETE FROM blog_rss_item WHERE id = #{id}")
    int physicalDeleteById(@Param("id") Long id);

    /**
     * 统计各订阅源的条目数
     *
     * @return 统计列表
     */
    @Select("SELECT feed_id AS feedId, COUNT(*) AS cnt FROM blog_rss_item "
            + "WHERE is_deleted = 0 GROUP BY feed_id")
    List<RssFeedCountVO> countGroupByFeed();
}
