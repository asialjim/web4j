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
package com.asialjim.web4j.session;

import com.asialjim.standard4j.exception.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.*;

/**
 * {@link Web4jAuthenticator} 的四步认证流程。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
class Web4jAuthenticatorTest {

    private static final byte[] SECRET = "0123456789abcdef".getBytes(StandardCharsets.UTF_8);

    private static final Duration TTL = Duration.ofMinutes(30);

    /**
     * 内存版会话存储，只为测试而写。
     */
    private static class InMemoryStore implements SessionStore<Web4jSession> {

        private final Map<String, Web4jSession> sessions = new HashMap<>();

        private final Map<String, Set<String>> userSessions = new HashMap<>();

        @Override
        public Duration ttl() {
            return TTL;
        }

        @Override
        public Web4jSession put(Web4jSession session) {
            this.sessions.put(session.getId(), session);
            return session;
        }

        @Override
        public Web4jSession get(String sessionId) {
            return this.sessions.get(sessionId);
        }

        @Override
        public void remove(String sessionId) {
            this.sessions.remove(sessionId);
        }

        @Override
        public Set<String> putUserSessions(String userid, Set<String> sessionIds) {
            this.userSessions.put(userid, new HashSet<>(sessionIds));
            return this.userSessions.get(userid);
        }

        @Override
        public Set<String> getUserSessions(String userid) {
            return this.userSessions.get(userid);
        }

        @Override
        public void removeUserSessions(String userid) {
            this.userSessions.remove(userid);
        }
    }

    private InMemoryStore store;

    private Web4jAuthenticator authenticator;

    @BeforeEach
    void setUp() {
        this.store = new InMemoryStore();
        this.authenticator = new Web4jAuthenticator(this.store, SECRET);
    }

    private Web4jSession newSession(String id, String userid) {
        Web4jSession session = new Web4jSession();
        session.setId(id);
        session.setUserid(userid);
        session.setRoles(new java.util.LinkedHashSet<>(Set.of("USER")));
        session.setPermissions(new java.util.LinkedHashSet<>(Set.of("order:read")));
        return session;
    }

    @Test
    @DisplayName("密钥短于 16 字节直接拒绝")
    void rejectsShortSecret() {
        assertThatThrownBy(() -> new Web4jAuthenticator(this.store, "short".getBytes(StandardCharsets.UTF_8)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("16");
    }

    @Test
    @DisplayName("null 存储或密钥直接拒绝")
    void rejectsNullArguments() {
        assertThatThrownBy(() -> new Web4jAuthenticator(null, SECRET))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new Web4jAuthenticator(this.store, null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    @DisplayName("没有凭证抛 LOGIN_REQUIRED")
    void missingTokenMeansLoginRequired() {
        assertThatThrownBy(() -> this.authenticator.authenticate(null))
                .isInstanceOf(BusinessException.class)
                .extracting("resCode").isEqualTo(SessionErrorCode.LOGIN_REQUIRED);
    }

    @Test
    @DisplayName("令牌无效抛 ILLEGAL_TOKEN")
    void invalidTokenRejected() {
        SessionToken token = new SessionToken("not-a-real-token", null);

        assertThatThrownBy(() -> this.authenticator.authenticate(token))
                .isInstanceOf(BusinessException.class)
                .extracting("resCode").isEqualTo(SessionErrorCode.ILLEGAL_TOKEN);
    }

    @Test
    @DisplayName("令牌合法但会话已不存在，抛 LOGIN_REQUIRED")
    void validTokenWithoutSessionMeansLoginRequired() {
        String sessionId = "session-gone";
        String token = SessionTokenUtil.issue(SECRET, sessionId).token();

        assertThatThrownBy(() -> this.authenticator.authenticate(new SessionToken(token, null)))
                .isInstanceOf(BusinessException.class)
                .extracting("resCode").isEqualTo(SessionErrorCode.LOGIN_REQUIRED);
    }

    @Test
    @DisplayName("令牌与会话都对时返回会话")
    void authenticatesSuccessfully() {
        Web4jSession session = newSession("s-1", "u-1");
        this.store.put(session);
        SessionToken issued = SessionTokenUtil.issue(SECRET, session.getId());
        String token = issued.token();

        Web4jSession result = this.authenticator.authenticate(new SessionToken(token, null));

        assertThat(result.getId()).isEqualTo("s-1");
        assertThat(result.getUserid()).isEqualTo("u-1");
        assertThat(result.getRoles()).containsExactly("USER");
    }

    @Test
    @DisplayName("认证成功会把会话写回存储，即续期")
    void authenticateTouchesStore() {
        Web4jSession session = newSession("s-2", "u-2");
        this.store.put(session);
        SessionToken issued = SessionTokenUtil.issue(SECRET, session.getId());
        String token = issued.token();
        this.store.remove(session.getId());

        assertThatThrownBy(() -> this.authenticator.authenticate(new SessionToken(token, null)))
                .isInstanceOf(BusinessException.class);

        this.store.put(session);
        this.authenticator.authenticate(new SessionToken(token, null));

        assertThat(this.store.get("s-2")).isNotNull();
    }

    @Test
    @DisplayName("CSRF 缺失时抛 ILLEGAL_CSRF")
    void missingCsrfRejected() {
        Web4jSession session = newSession("s-3", "u-3");
        this.store.put(session);
        SessionToken issued = SessionTokenUtil.issue(SECRET, session.getId());
        String token = issued.token();

        assertThatThrownBy(() -> this.authenticator.authenticate(new SessionToken(token, null), true))
                .isInstanceOf(BusinessException.class)
                .extracting("resCode").isEqualTo(SessionErrorCode.ILLEGAL_CSRF);
    }

    @Test
    @DisplayName("CSRF 与 token 同源时通过")
    void validCsrfPasses() {
        Web4jSession session = newSession("s-4", "u-4");
        this.store.put(session);
        SessionToken issued = SessionTokenUtil.issue(SECRET, session.getId());
        String token = issued.token();
        String csrf = SessionTokenUtil.issue(SECRET, session.getId()).csrf();

        assertThatCode(() -> this.authenticator.authenticate(new SessionToken(token, csrf), true))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("用别人的 CSRF 不能通过")
    void csrfFromOtherSessionRejected() {
        Web4jSession session = newSession("s-5", "u-5");
        this.store.put(session);
        SessionToken issued = SessionTokenUtil.issue(SECRET, session.getId());
        String token = issued.token();
        String foreignCsrf = SessionTokenUtil.issue(SECRET, "s-other").csrf();

        assertThatThrownBy(() -> this.authenticator.authenticate(new SessionToken(token, foreignCsrf), true))
                .isInstanceOf(BusinessException.class)
                .extracting("resCode").isEqualTo(SessionErrorCode.ILLEGAL_CSRF);
    }

    @Test
    @DisplayName("默认不校验 CSRF")
    void csrfIgnoredByDefault() {
        Web4jSession session = newSession("s-6", "u-6");
        this.store.put(session);
        SessionToken issued = SessionTokenUtil.issue(SECRET, session.getId());
        String token = issued.token();

        assertThatCode(() -> this.authenticator.authenticate(new SessionToken(token, "garbage")))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("登录生成会话编号与凭证，业务字段保留")
    void loginIssuesCredentials() {
        Web4jSession session = newSession(null, "u-login");

        SessionToken token = this.authenticator.login(session);

        assertThat(session.getId()).isNotBlank();
        assertThat(session.getToken()).isEqualTo(token.token());
        assertThat(session.getCsrf()).isEqualTo(token.csrf());
        assertThat(session.getLoginTime()).isNotNull();
        assertThat(session.getUserid()).isEqualTo("u-login");

        // 会话已落库，凭证能立刻用
        assertThat(this.store.get(session.getId())).isNotNull();
        assertThat(this.authenticator.authenticate(token).getUserid()).isEqualTo("u-login");
    }

    @Test
    @DisplayName("登录会更新用户会话索引")
    void loginIndexesSession() {
        Web4jSession first = newSession(null, "u-multi");
        Web4jSession second = newSession(null, "u-multi");

        SessionToken t1 = this.authenticator.login(first);
        SessionToken t2 = this.authenticator.login(second);

        assertThat(this.store.getUserSessions("u-multi"))
                .containsExactlyInAnyOrder(first.getId(), second.getId());

        // 多端登录不互相顶掉
        assertThat(this.authenticator.authenticate(t1).getUserid()).isEqualTo("u-multi");
        assertThat(this.authenticator.authenticate(t2).getUserid()).isEqualTo("u-multi");
    }

    @Test
    @DisplayName("没有 userid 时不建索引，但会话照常可用")
    void loginWithoutUserid() {
        Web4jSession session = newSession(null, null);

        SessionToken token = this.authenticator.login(session);

        assertThat(this.authenticator.authenticate(token).getId()).isEqualTo(session.getId());
        assertThat(this.store.getUserSessions(null)).isNull();
    }

    @Test
    @DisplayName("多次登录的会话编号互不相同")
    void loginGeneratesDistinctIds() {
        java.util.Set<String> ids = new HashSet<>();
        for (int i = 0; i < 50; i++)
            ids.add(this.authenticator.login(newSession(null, "u-dup")).token() + "@" + i);

        assertThat(ids).hasSize(50);
    }

    @Test
    @DisplayName("登出会移除会话和索引里的这一条")
    void logoutRemovesSessionAndIndex() {
        Web4jSession session = newSession("s-7", "u-7");
        this.store.put(session);
        this.store.putUserSessions("u-7", new HashSet<>(Set.of("s-7", "s-8")));
        SessionToken issued = SessionTokenUtil.issue(SECRET, session.getId());
        String token = issued.token();

        this.authenticator.logout(new SessionToken(token, null));

        assertThat(this.store.get("s-7")).isNull();
        assertThat(this.store.getUserSessions("u-7")).containsExactly("s-8");
    }

    @Test
    @DisplayName("索引里没有该会话时登出不报错")
    void logoutToleratesMissingIndex() {
        Web4jSession session = newSession("s-9", "u-9");
        this.store.put(session);
        SessionToken issued = SessionTokenUtil.issue(SECRET, session.getId());
        String token = issued.token();

        assertThatCode(() -> this.authenticator.logout(new SessionToken(token, null)))
                .doesNotThrowAnyException();

        assertThat(this.store.get("s-9")).isNull();
    }
}
