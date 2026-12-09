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
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link PageQuery} 的边界收敛。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
class PageQueryTest {

    @Test
    @DisplayName("正常值原样保留")
    void keepsValidValues() {
        PageQuery query = new PageQuery(3, 50);

        assertThat(query.page()).isEqualTo(3);
        assertThat(query.size()).isEqualTo(50);
    }

    @Test
    @DisplayName("页码小于 1 收敛到默认")
    void clampsPage() {
        assertThat(new PageQuery(0, 20).page()).isEqualTo(PageQuery.DEFAULT_PAGE);
        assertThat(new PageQuery(-5, 20).page()).isEqualTo(PageQuery.DEFAULT_PAGE);
    }

    @Test
    @DisplayName("每页条数小于 1 收敛到默认")
    void clampsSize() {
        assertThat(new PageQuery(1, 0).size()).isEqualTo(PageQuery.DEFAULT_SIZE);
        assertThat(new PageQuery(1, -1).size()).isEqualTo(PageQuery.DEFAULT_SIZE);
    }

    @Test
    @DisplayName("每页条数超过上限收敛到上限")
    void capsSize() {
        assertThat(new PageQuery(1, 10_000).size()).isEqualTo(PageQuery.MAX_SIZE);
        assertThat(new PageQuery(1, PageQuery.MAX_SIZE).size()).isEqualTo(PageQuery.MAX_SIZE);
    }

    @Test
    @DisplayName("of 对 null 用默认值")
    void ofHandlesNull() {
        PageQuery query = PageQuery.of(null, null);

        assertThat(query.page()).isEqualTo(PageQuery.DEFAULT_PAGE);
        assertThat(query.size()).isEqualTo(PageQuery.DEFAULT_SIZE);
    }

    @Test
    @DisplayName("offset 按页算")
    void computesOffset() {
        assertThat(new PageQuery(1, 20).offset()).isZero();
        assertThat(new PageQuery(2, 20).offset()).isEqualTo(20);
        assertThat(new PageQuery(5, 10).offset()).isEqualTo(40);
    }

    @Test
    @DisplayName("toMeta 用收敛后的 size")
    void convertsToMeta() {
        PageMeta meta = new PageQuery(2, 10).toMeta(25);

        assertThat(meta.currentPage()).isEqualTo(2);
        assertThat(meta.pageSize()).isEqualTo(10);
        assertThat(meta.totalRecords()).isEqualTo(25);
        assertThat(meta.totalPages()).isEqualTo(3);
    }
}
