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
package com.asialjim.web4j.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 内部调用识别的常量与默认实现。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
class InternalCallTest {

    @Test
    @DisplayName("NEVER 永远判为非内部调用")
    void neverDetectorAlwaysFalse() {
        assertThat(InternalCallDetector.NEVER.internal(new InternalCallContext("GET", "/x", "k", "s")))
                .isFalse();

        assertThat(InternalCallDetector.NEVER.internal(null)).isFalse();
    }

    @Test
    @DisplayName("请求头常量不与业务头冲突")
    void headerNamesArePrefixed() {
        assertThat(InternalCallHeaders.KEY).startsWith("x-");
        assertThat(InternalCallHeaders.SIGNATURE).startsWith("x-");

        assertThat(InternalCallHeaders.RES_STATUS).startsWith("x-res-");
        assertThat(InternalCallHeaders.RES_CODE).startsWith("x-res-");
        assertThat(InternalCallHeaders.RES_MSG).startsWith("x-res-");
        assertThat(InternalCallHeaders.RES_PAGE).startsWith("x-res-");
        assertThat(InternalCallHeaders.RES_SIZE).startsWith("x-res-");
        assertThat(InternalCallHeaders.RES_PAGES).startsWith("x-res-");
        assertThat(InternalCallHeaders.RES_TOTAL).startsWith("x-res-");
    }

    @Test
    @DisplayName("请求头常量两两不同")
    void headerNamesAreDistinct() {
        assertThat(java.util.Set.of(
                InternalCallHeaders.KEY, InternalCallHeaders.SIGNATURE,
                InternalCallHeaders.RES_STATUS, InternalCallHeaders.RES_CODE,
                InternalCallHeaders.RES_MSG, InternalCallHeaders.RES_PAGE,
                InternalCallHeaders.RES_SIZE, InternalCallHeaders.RES_PAGES,
                InternalCallHeaders.RES_TOTAL)).hasSize(9);
    }

    @Test
    @DisplayName("上下文是 record，按值比较")
    void contextIsValueObject() {
        InternalCallContext a = new InternalCallContext("POST", "/api/x", "key-1", "sig-1");
        InternalCallContext b = new InternalCallContext("POST", "/api/x", "key-1", "sig-1");

        assertThat(a).isEqualTo(b).hasSameHashCodeAs(b);
    }
}
