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
import org.apache.shiro.authc.AuthenticationToken;

import java.util.Objects;

/**
 * 承载 web4j 凭证的 Shiro 认证令牌。
 *
 * <p>Shiro 的 {@link AuthenticationToken} 只有两个访问器：主体（谁是声称的身份）
 * 和凭证（用什么证明）。这里主体填访问令牌原文，凭证填整个 {@link SessionToken}
 * ——CSRF 校验需要那一对，不能只给一半。
 *
 * @param sessionToken -- GETTER --
 * @param verifyCsrf   -- GETTER --
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public record Web4jShiroToken(SessionToken sessionToken, boolean verifyCsrf) implements AuthenticationToken {

    /**
     * @param sessionToken 一对凭证
     * @param verifyCsrf   是否校验 CSRF
     */
    public Web4jShiroToken(SessionToken sessionToken, boolean verifyCsrf) {
        this.sessionToken = Objects.requireNonNull(sessionToken, "sessionToken 不能为空");
        this.verifyCsrf = verifyCsrf;
    }

    @Override
    public Object getPrincipal() {
        return this.sessionToken.token();
    }

    @Override
    public Object getCredentials() {
        return this.sessionToken;
    }
}
