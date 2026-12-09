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
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 角色加 {@code ROLE_} 前缀、权限不加。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
class Web4jAuthenticationTokenTest {

    private static Web4jSession session(Set<String> roles, Set<String> permissions) {
        Web4jSession session = new Web4jSession();
        session.setId("s-1");
        session.setUserid("u-1");
        session.setRoles(roles == null ? null : new LinkedHashSet<>(roles));
        session.setPermissions(permissions == null ? null : new LinkedHashSet<>(permissions));
        return session;
    }

    private static List<String> authorityNames(Web4jAuthenticationToken token) {
        return token.getAuthorities().stream().map(GrantedAuthority::getAuthority).toList();
    }

    @Test
    @DisplayName("角色加 ROLE_ 前缀")
    void rolesGetPrefix() {
        Web4jAuthenticationToken token =
                Web4jAuthenticationToken.authenticated(session(Set.of("ADMIN"), Set.of()));

        assertThat(authorityNames(token)).containsExactly("ROLE_ADMIN");
    }

    @Test
    @DisplayName("权限不加前缀")
    void permissionsKeepName() {
        Web4jAuthenticationToken token =
                Web4jAuthenticationToken.authenticated(session(Set.of(), Set.of("order:read")));

        assertThat(authorityNames(token)).containsExactly("order:read");
    }

    @Test
    @DisplayName("角色与权限共存")
    void rolesAndPermissionsCoexist() {
        Web4jAuthenticationToken token = Web4jAuthenticationToken.authenticated(
                session(Set.of("ADMIN", "USER"), Set.of("order:read", "order:write")));

        assertThat(authorityNames(token))
                .containsExactlyInAnyOrder("ROLE_ADMIN", "ROLE_USER", "order:read", "order:write");
    }

    @Test
    @DisplayName("roles / permissions 为 null 时不炸")
    void toleratesNullCollections() {
        Web4jAuthenticationToken token =
                Web4jAuthenticationToken.authenticated(session(null, null));

        assertThat(token.getAuthorities()).isEmpty();
        assertThat(token.isAuthenticated()).isTrue();
    }

    @Test
    @DisplayName("集合里的 null 元素被跳过")
    void skipsNullElements() {
        Web4jAuthenticationToken token = Web4jAuthenticationToken.authenticated(
                session(new LinkedHashSet<>(java.util.Arrays.asList("ADMIN", null)),
                        new LinkedHashSet<>(java.util.Arrays.asList(null, "order:read"))));

        assertThat(authorityNames(token)).containsExactlyInAnyOrder("ROLE_ADMIN", "order:read");
    }

    @Test
    @DisplayName("authenticated 产出已认证令牌并带上会话")
    void authenticatedCarriesSession() {
        Web4jSession session = session(Set.of("ADMIN"), Set.of());

        Web4jAuthenticationToken token = Web4jAuthenticationToken.authenticated(session);

        assertThat(token.isAuthenticated()).isTrue();
        assertThat(token.getSession()).isSameAs(session);
        assertThat(token.getCredentials()).isNull();
    }

    @Test
    @DisplayName("unauthenticated 产出未认证令牌，只有凭证")
    void unauthenticatedCarriesOnlyCredentials() {
        SessionToken credentials = new SessionToken("t", "c");

        Web4jAuthenticationToken token = Web4jAuthenticationToken.unauthenticated(credentials);

        assertThat(token.isAuthenticated()).isFalse();
        assertThat(token.getCredentials()).isSameAs(credentials);
        assertThat(token.getSession()).isNull();
        assertThat(token.getAuthorities()).isEmpty();
    }

    @Test
    @DisplayName("工厂方法拒绝 null")
    void factoriesRejectNull() {
        assertThatThrownBy(() -> Web4jAuthenticationToken.unauthenticated(null))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> Web4jAuthenticationToken.authenticated(null))
                .isInstanceOf(NullPointerException.class);
    }
}
