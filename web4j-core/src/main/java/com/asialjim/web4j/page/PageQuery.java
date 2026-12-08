/*
 * Copyright 2014-2026 <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.asialjim.web4j.page;

import com.asialjim.standard4j.result.PageMeta;

/**
 * 分页查询参数。
 *
 * <p>Web 层的页码习惯从 1 开始，而不少持久层从 0 开始。这个类只做一件事：
 * 把外部传进来的页码/页大小<b>归一</b>成合法值，再交给
 * {@link PageMeta#of(long, int, int)} 算总页数。
 *
 * <p>归一规则是宽容的：非法值一律退到默认值，不抛异常。分页参数是外部输入，
 * 为一个 {@code page=0} 把整个请求打成 500 没有意义 —— 退到第 1 页即可。
 *
 * @param page 页码，从 1 开始
 * @param size 每页条数
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public record PageQuery(int page, int size) {

    /**
     * 默认页码。
     */
    public static final int DEFAULT_PAGE = 1;

    /**
     * 默认每页条数。
     */
    public static final int DEFAULT_SIZE = 20;

    /**
     * 每页条数上限，防止外部传一个极大的值把数据库拖垮。
     */
    public static final int MAX_SIZE = 500;

    /**
     * 归一化构造。
     */
    public PageQuery {
        if (page < 1) page = DEFAULT_PAGE;
        if (size < 1) size = DEFAULT_SIZE;
        if (size > MAX_SIZE) size = MAX_SIZE;
    }

    /**
     * 从可能为空的原始值构造。
     *
     * @param page 页码，可为 {@code null}
     * @param size 每页条数，可为 {@code null}
     * @return 归一后的查询参数
     */
    public static PageQuery of(Integer page, Integer size) {
        return new PageQuery(
                page == null ? DEFAULT_PAGE : page,
                size == null ? DEFAULT_SIZE : size);
    }

    /**
     * 计算分页元信息。
     *
     * @param totalRecords 总记录数
     * @return 分页元信息
     */
    public PageMeta toMeta(long totalRecords) {
        return PageMeta.of(totalRecords, this.size, this.page);
    }

    /**
     * 从当前页换算成持久层常用的 0 基偏移量。
     *
     * @return 偏移量
     */
    public int offset() {
        return (this.page - 1) * this.size;
    }
}
