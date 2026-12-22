package com.rawchen.blog.vo;

import lombok.Data;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * RSS订阅源OPML导入结果
 *
 * @author RawChen
 */
@Data
public class RssImportResultVO implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 解析到的订阅源总数
     */
    private Integer total = 0;

    /**
     * 新增数量
     */
    private Integer added = 0;

    /**
     * 已存在跳过数量
     */
    private Integer skipped = 0;

    /**
     * 失败数量
     */
    private Integer failed = 0;

    /**
     * 结果描述
     */
    private String message;

    /**
     * 失败明细
     */
    private List<String> details = new ArrayList<>();
}
