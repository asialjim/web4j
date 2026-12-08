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
package com.asialjim.web4j.security;

import com.asialjim.web4j.session.SessionToken;
import com.asialjim.web4j.session.Web4jSession;
import lombok.Getter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.*;
import java.util.stream.Stream;

/**
 * 承载 {@link Web4jSession} 的 Spring Security 认证对象。
 *
 * <p>两种状态：未认证时 principal 为空、credentials 是待校验的 {@link SessionToken}；
 * 认证通过后 principal 是 {@link Web4jSession}、credentials 被清空。
 *
 * <p><b>角色加 {@code ROLE_} 前缀、权限不加</b>。这是 Spring Security 的约定：
 * {@code hasRole("ADMIN")} 内部查的是 {@code ROLE_ADMIN}，而 {@code hasAuthority("order:read")}
 * 按原样匹配。不加前缀会让 {@code hasRole} 全部失效，加了又会让 {@code hasAuthority}
 * 对不上——按它约定的规则分开处理是唯一正确的做法。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
@Getter
public class Web4jAuthenticationToken extends AbstractAuthenticationToken {

    /**
     * 角色前缀。
     */
    private static final String ROLE_PREFIX = "ROLE_";

    /**
     * 认证通过后的会话；未认证时为 {@code null}。
     */
    private final Web4jSession session;

    /**
     * 待校验的凭证；已认证时为 {@code null}。
     */
    private final SessionToken credentials;

    private Web4jAuthenticationToken(Web4jSession session,
                                     SessionToken credentials,
                                     Collection<? extends GrantedAuthority> authorities) {
        super(authorities);
        this.session = session;
        this.credentials = credentials;
    }

    /**
     * 构造未认证的令牌。
     *
     * @param credentials 待校验的凭证
     * @return 未认证令牌
     */
    public static Web4jAuthenticationToken unauthenticated(SessionToken credentials) {
        Objects.requireNonNull(credentials, "credentials 不能为空");
        return new Web4jAuthenticationToken(null, credentials, null);
    }

    /**
     * 构造已认证的令牌。
     *
     * @param session 已认证的会话
     * @return 已认证令牌
     */
    public static Web4jAuthenticationToken authenticated(Web4jSession session) {
        Objects.requireNonNull(session, "session 不能为空");
        Web4jAuthenticationToken token =
                new Web4jAuthenticationToken(session, null, authoritiesOf(session));
        token.setAuthenticated(true);
        return token;
    }

    /**
     * 把会话里的角色与权限展开成 {@link GrantedAuthority}。
     *
     * <p>用 {@link LinkedHashSet} 去重：同一个字符串可能既出现在角色里又出现在权限里
     * （虽然不该，但配错了不该导致 Spring Security 里出现重复的 authority）。
     *
     * @param session 会话
     * @return 权限集合
     */
    private static Collection<GrantedAuthority> authoritiesOf(Web4jSession session) {
        Stream<String> roles = Optional.ofNullable(session.getRoles())
                .orElseGet(Set::of)
                .stream()
                .filter(Objects::nonNull)
                .map(role -> ROLE_PREFIX + role);

        Stream<String> permissions = Optional.ofNullable(session.getPermissions())
                .orElseGet(Set::of)
                .stream()
                .filter(Objects::nonNull);

        Set<GrantedAuthority> authorities = new LinkedHashSet<>();
        Stream.concat(roles, permissions)
                .map(SimpleGrantedAuthority::new)
                .forEach(authorities::add);
        return authorities;
    }

    @Override
    public Object getPrincipal() {
        return this.session;
    }

    @Override
    public Object getCredentials() {
        return this.credentials;
    }
}
