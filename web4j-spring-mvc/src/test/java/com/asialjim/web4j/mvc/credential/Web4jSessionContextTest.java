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
package com.asialjim.web4j.mvc.credential;

import com.asialjim.standard4j.exception.BusinessException;
import com.asialjim.web4j.session.SessionErrorCode;
import com.asialjim.web4j.session.Web4jSession;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.*;

/**
 * 请求作用域里的会话存取。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
class Web4jSessionContextTest {

    private static Web4jSession session(String id, String userid) {
        Web4jSession session = new Web4jSession();
        session.setId(id);
        session.setUserid(userid);
        return session;
    }

    @Test
    @DisplayName("写入后能读出来")
    void setThenGet() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        Web4jSession session = session("s-1", "u-1");

        Web4jSessionContext.set(request, session);

        assertThat(Web4jSessionContext.get(request)).isSameAs(session);
    }

    @Test
    @DisplayName("没写过时 get 返回 null")
    void getWithoutSet() {
        assertThat(Web4jSessionContext.get(new MockHttpServletRequest())).isNull();
    }

    @Test
    @DisplayName("require 在没会话时抛 LOGIN_REQUIRED")
    void requireThrowsWhenAbsent() {
        assertThatThrownBy(() -> Web4jSessionContext.require(new MockHttpServletRequest()))
                .isInstanceOf(BusinessException.class)
                .extracting("resCode").isEqualTo(SessionErrorCode.LOGIN_REQUIRED);
    }

    @Test
    @DisplayName("require 在有会话时直接返回")
    void requireReturnsSession() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        Web4jSession session = session("s-2", "u-2");
        Web4jSessionContext.set(request, session);

        assertThat(Web4jSessionContext.require(request)).isSameAs(session);
    }

    @Test
    @DisplayName("clear 之后读不到")
    void clearRemovesSession() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        Web4jSessionContext.set(request, session("s-3", "u-3"));

        Web4jSessionContext.clear(request);

        assertThat(Web4jSessionContext.get(request)).isNull();
    }

    @Test
    @DisplayName("写入 null 等于清空")
    void setNullClears() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        Web4jSessionContext.set(request, session("s-4", "u-4"));

        Web4jSessionContext.set(request, null);

        assertThat(Web4jSessionContext.get(request)).isNull();
    }

    @Test
    @DisplayName("request 为 null 时读写都不炸")
    void tolerantToNullRequest() {
        assertThat(Web4jSessionContext.get(null)).isNull();
        assertThatCode(() -> Web4jSessionContext.set(null, session("s-5", "u-5")))
                .doesNotThrowAnyException();
        assertThatCode(() -> Web4jSessionContext.clear(null))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("属性名带包前缀，不与业务属性撞车")
    void attributeNameIsNamespaced() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        Web4jSessionContext.set(request, session("s-6", "u-6"));

        assertThat(request.getAttributeNames().hasMoreElements()).isTrue();
        String name = request.getAttributeNames().nextElement();
        assertThat(name).startsWith("com.asialjim.web4j.");
    }
}
