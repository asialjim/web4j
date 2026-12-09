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

import com.asialjim.web4j.session.SessionToken;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 三种凭证来源的解析。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
class Web4jCredentialExtractorTest {

    @Test
    @DisplayName("cookie 模式从 Cookie 取 token 与 csrf")
    void cookiesMode() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setCookies(
                new Cookie("x-web4j-token", "token-value"),
                new Cookie("x-web4j-csrf", "csrf-value"));

        SessionToken token = Web4jCredentialExtractor.cookies().extract(request);

        assertThat(token).isNotNull();
        assertThat(token.token()).isEqualTo("token-value");
        assertThat(token.csrf()).isEqualTo("csrf-value");
    }

    @Test
    @DisplayName("cookie 模式可自定义 Cookie 名")
    void cookiesModeCustomNames() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setCookies(
                new Cookie("my-token", "t1"),
                new Cookie("my-csrf", "c1"));

        SessionToken token = Web4jCredentialExtractor.cookies("my-token", "my-csrf").extract(request);

        assertThat(token.token()).isEqualTo("t1");
        assertThat(token.csrf()).isEqualTo("c1");
    }

    @Test
    @DisplayName("cookie 模式没有令牌时 token 为 null，对象本身不为 null")
    void cookiesModeWithoutToken() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setCookies(new Cookie("x-web4j-csrf", "csrf-only"));

        SessionToken token = Web4jCredentialExtractor.cookies().extract(request);

        // 契约是"把能拿到的都拿出来"，不保证非空也不保证字段完整
        assertThat(token).isNotNull();
        assertThat(token.token()).isNull();
        assertThat(token.csrf()).isEqualTo("csrf-only");
    }

    @Test
    @DisplayName("header 模式从请求头取")
    void headerMode() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("x-web4j-token", "h-token");
        request.addHeader("x-web4j-csrf", "h-csrf");

        SessionToken token = Web4jCredentialExtractor.header("x-web4j-token", "x-web4j-csrf").extract(request);

        assertThat(token.token()).isEqualTo("h-token");
        assertThat(token.csrf()).isEqualTo("h-csrf");
    }

    @Test
    @DisplayName("header 模式没有令牌时 token 为 null")
    void headerModeWithoutToken() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("x-web4j-csrf", "h-csrf");

        SessionToken token = Web4jCredentialExtractor.header("x-web4j-token", "x-web4j-csrf").extract(request);

        assertThat(token.token()).isNull();
        assertThat(token.csrf()).isEqualTo("h-csrf");
    }

    @Test
    @DisplayName("bearer 模式剥掉前缀，且 csrf 走请求头")
    void bearerMode() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer abc.def.ghi");
        request.addHeader("x-web4j-csrf", "b-csrf");

        SessionToken token = Web4jCredentialExtractor.bearer().extract(request);

        assertThat(token.token()).isEqualTo("abc.def.ghi");
        assertThat(token.csrf()).isEqualTo("b-csrf");
    }

    @Test
    @DisplayName("bearer 模式大小写不敏感")
    void bearerModeCaseInsensitive() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "bearer lower-case-token");

        SessionToken token = Web4jCredentialExtractor.bearer().extract(request);

        assertThat(token.token()).isEqualTo("lower-case-token");
    }

    @Test
    @DisplayName("bearer 模式没有 Authorization 头时 token 为空串")
    void bearerModeWithoutHeader() {
        SessionToken token = Web4jCredentialExtractor.bearer().extract(new MockHttpServletRequest());

        assertThat(token.token()).isEmpty();
        assertThat(token.csrf()).isNull();
    }

    @Test
    @DisplayName("bearer 模式前缀不符时拿到的是原始头值")
    void bearerModeWrongScheme() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Basic dXNlcjpwYXNz");

        // removeStart 只在前缀匹配时剥离，不匹配就原样返回，
        // 交给下游的令牌校验去拒绝
        assertThat(Web4jCredentialExtractor.bearer().extract(request).token())
                .isEqualTo("Basic dXNlcjpwYXNz");
    }

    @Test
    @DisplayName("bearer 模式大小写不敏感")
    void bearerModeStripPrefix() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer   spaced-token");

        assertThat(Web4jCredentialExtractor.bearer().extract(request).token()).isEqualTo("  spaced-token");
    }
}
