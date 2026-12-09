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
package com.asialjim.web4j.mvc.support;

import jakarta.servlet.RequestDispatcher;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * 原始路径与方法的还原。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
class RequestPathsTest {

    @Test
    @DisplayName("没转发过时用当前 URI")
    void pathWithoutForward() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/stock");

        assertThat(RequestPaths.pathOf(request)).isEqualTo("/api/stock");
    }

    @Test
    @DisplayName("forward 后仍能拿到原始 URI")
    void pathAfterForward() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/web4j/internal/filter-failure");
        request.setAttribute(RequestDispatcher.FORWARD_REQUEST_URI, "/api/stock");

        assertThat(RequestPaths.pathOf(request)).isEqualTo("/api/stock");
    }

    @Test
    @DisplayName("remember 记下当时的路径与方法")
    void rememberCaptures() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/order");

        RequestPaths.remember(request);

        assertThat(request.getAttribute(RequestPaths.ATTRIBUTE_ORIGINAL_PATH)).isEqualTo("/api/order");
        assertThat(request.getAttribute(RequestPaths.ATTRIBUTE_ORIGINAL_METHOD)).isEqualTo("POST");
    }

    @Test
    @DisplayName("remember 不覆盖已有值")
    void rememberIsIdempotent() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/first");
        RequestPaths.remember(request);

        request.setRequestURI("/second");
        RequestPaths.remember(request);

        assertThat(RequestPaths.pathOf(request)).isEqualTo("/first");
        assertThat(RequestPaths.methodOf(request)).isEqualTo("POST");
    }

    @Test
    @DisplayName("自己记的优先于 Servlet 的 forward 属性")
    void ownAttributeWins() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/now");
        request.setAttribute(RequestPaths.ATTRIBUTE_ORIGINAL_PATH, "/remembered");
        request.setAttribute(RequestDispatcher.FORWARD_REQUEST_URI, "/forwarded");

        assertThat(RequestPaths.pathOf(request)).isEqualTo("/remembered");
    }

    @Test
    @DisplayName("request 为 null 时返回空串且不抛异常")
    void tolerantToNullRequest() {
        assertThat(RequestPaths.pathOf(null)).isEmpty();
        assertThat(RequestPaths.methodOf(null)).isEmpty();
        assertThatCode(() -> RequestPaths.remember(null)).doesNotThrowAnyException();
    }
}
