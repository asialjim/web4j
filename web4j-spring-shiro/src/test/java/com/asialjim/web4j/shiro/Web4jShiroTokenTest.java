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
package com.asialjim.web4j.shiro;

import com.asialjim.web4j.session.SessionToken;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Shiro 令牌的字段映射。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
class Web4jShiroTokenTest {

    @Test
    @DisplayName("principal 是访问令牌原文")
    void principalIsRawToken() {
        Web4jShiroToken token = new Web4jShiroToken(new SessionToken("raw-token", "csrf"), false);

        assertThat(token.getPrincipal()).isEqualTo("raw-token");
    }

    @Test
    @DisplayName("credentials 是完整的一对凭证")
    void credentialsIsSessionToken() {
        SessionToken sessionToken = new SessionToken("raw-token", "csrf");
        Web4jShiroToken token = new Web4jShiroToken(sessionToken, false);

        assertThat(token.getCredentials()).isSameAs(sessionToken);
    }

    @Test
    @DisplayName("verifyCsrf 标记原样保留")
    void keepsVerifyCsrfFlag() {
        assertThat(new Web4jShiroToken(new SessionToken("t", "c"), true).verifyCsrf()).isTrue();
        assertThat(new Web4jShiroToken(new SessionToken("t", "c"), false).verifyCsrf()).isFalse();
    }

    @Test
    @DisplayName("null 凭证直接拒绝")
    void rejectsNullSessionToken() {
        assertThatThrownBy(() -> new Web4jShiroToken(null, false))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("sessionToken");
    }

    @Test
    @DisplayName("按值比较")
    void valueEquality() {
        Web4jShiroToken a = new Web4jShiroToken(new SessionToken("t", "c"), true);
        Web4jShiroToken b = new Web4jShiroToken(new SessionToken("t", "c"), true);

        assertThat(a).isEqualTo(b).hasSameHashCodeAs(b);
    }
}
