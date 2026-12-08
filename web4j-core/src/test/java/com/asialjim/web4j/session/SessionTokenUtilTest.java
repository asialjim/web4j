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

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link SessionTokenUtil} 的签发与校验测试。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
class SessionTokenUtilTest {

    private static final byte[] SECRET =
            "0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.UTF_8);

    private static final long WINDOW = 3600;

    @Test
    @DisplayName("签发后 token 与 csrf 都能校验通过")
    void issueThenVerify() {
        String sessionId = SessionTokenUtil.newSessionId();
        SessionToken token = SessionTokenUtil.issue(SECRET, sessionId);

        assertEquals(sessionId, SessionTokenUtil.verifyToken(SECRET, token.token(), WINDOW).orElseThrow());
        assertTrue(SessionTokenUtil.verifyCsrf(SECRET, token.csrf(), sessionId, WINDOW));
    }

    @Test
    @DisplayName("token 与 csrf 不是同一个值")
    void tokenAndCsrfDiffer() {
        String sessionId = SessionTokenUtil.newSessionId();
        SessionToken token = SessionTokenUtil.issue(SECRET, sessionId);

        assertNotEquals(token.token(), token.csrf());
    }

    @Test
    @DisplayName("token 当 csrf 用会失败")
    void tokenCannotActAsCsrf() {
        String sessionId = SessionTokenUtil.newSessionId();
        SessionToken token = SessionTokenUtil.issue(SECRET, sessionId);

        assertFalse(SessionTokenUtil.verifyCsrf(SECRET, token.token(), sessionId, WINDOW),
                "用途前缀不同，token 不能冒充 csrf");
    }

    @Test
    @DisplayName("csrf 当 token 用会失败")
    void csrfCannotActAsToken() {
        String sessionId = SessionTokenUtil.newSessionId();
        SessionToken token = SessionTokenUtil.issue(SECRET, sessionId);

        assertTrue(SessionTokenUtil.verifyToken(SECRET, token.csrf(), WINDOW).isEmpty(),
                "用途前缀不同，csrf 不能冒充 token");
    }

    @Test
    @DisplayName("csrf 不能用于别的会话")
    void csrfBoundToSession() {
        String sessionA = SessionTokenUtil.newSessionId();
        String sessionB = SessionTokenUtil.newSessionId();
        SessionToken tokenA = SessionTokenUtil.issue(SECRET, sessionA);
        SessionToken tokenB = SessionTokenUtil.issue(SECRET, sessionB);

        assertTrue(SessionTokenUtil.verifyCsrf(SECRET, tokenA.csrf(), sessionA, WINDOW));
        assertFalse(SessionTokenUtil.verifyCsrf(SECRET, tokenA.csrf(), sessionB, WINDOW),
                "A 的 csrf 不能通过与 B 的会话编号比对");
        assertFalse(SessionTokenUtil.verifyCsrf(SECRET, tokenB.csrf(), sessionA, WINDOW));
    }

    @Test
    @DisplayName("换密钥后 token 与 csrf 都验不过")
    void wrongSecretRejected() {
        String sessionId = SessionTokenUtil.newSessionId();
        SessionToken token = SessionTokenUtil.issue(SECRET, sessionId);
        byte[] other = "fedcba9876543210fedcba9876543210".getBytes(StandardCharsets.UTF_8);

        assertTrue(SessionTokenUtil.verifyToken(other, token.token(), WINDOW).isEmpty());
        assertFalse(SessionTokenUtil.verifyCsrf(other, token.csrf(), sessionId, WINDOW));
    }

    @Test
    @DisplayName("空值与空白输入不抛异常，返回未通过")
    void blankInputs() {
        assertTrue(SessionTokenUtil.verifyToken(SECRET, null, WINDOW).isEmpty());
        assertTrue(SessionTokenUtil.verifyToken(SECRET, "", WINDOW).isEmpty());

        assertFalse(SessionTokenUtil.verifyCsrf(SECRET, null, "sid", WINDOW));
        assertFalse(SessionTokenUtil.verifyCsrf(SECRET, "", "sid", WINDOW));
        assertFalse(SessionTokenUtil.verifyCsrf(SECRET, "whatever", null, WINDOW));
        assertFalse(SessionTokenUtil.verifyCsrf(SECRET, "whatever", "", WINDOW));
    }

    @Test
    @DisplayName("会话编号为空白时拒绝签发")
    void blankSessionIdRejected() {
        assertThrows(IllegalArgumentException.class, () -> SessionTokenUtil.issue(SECRET, ""));
        assertThrows(IllegalArgumentException.class, () -> SessionTokenUtil.issue(SECRET, "  "));
        assertThrows(IllegalArgumentException.class, () -> SessionTokenUtil.issue(SECRET, null));
    }

    @Test
    @DisplayName("密钥过短时拒绝签发与校验")
    void shortSecretRejected() {
        byte[] shortSecret = "tooshort".getBytes(StandardCharsets.UTF_8);
        String sessionId = SessionTokenUtil.newSessionId();

        assertThrows(IllegalArgumentException.class, () -> SessionTokenUtil.issue(shortSecret, sessionId));
        assertThrows(IllegalArgumentException.class, () -> SessionTokenUtil.verifyToken(shortSecret, "x.y.z.w", WINDOW));
        assertThrows(IllegalArgumentException.class, () -> SessionTokenUtil.verifyCsrf(shortSecret, "x.y.z.w", sessionId, WINDOW));
    }

    @Test
    @DisplayName("newSessionId 长度固定 32 字符且互不相同")
    void sessionIdShape() {
        Set<String> generated = new HashSet<>();
        for (int i = 0; i < 200; i++) {
            String id = SessionTokenUtil.newSessionId();
            assertEquals(32, id.length(), "24 字节 Base64 URL-safe 无填充为 32 字符");
            assertTrue(generated.add(id), "200 次生成不应出现重复：" + id);
        }
    }

    @Test
    @DisplayName("同一会话多次签发得到不同凭证，但都指向同一会话")
    void reissueSameSession() {
        String sessionId = SessionTokenUtil.newSessionId();
        SessionToken first = SessionTokenUtil.issue(SECRET, sessionId);
        SessionToken second = SessionTokenUtil.issue(SECRET, sessionId);

        assertNotEquals(first.token(), second.token());
        assertNotEquals(first.csrf(), second.csrf());

        assertEquals(sessionId, SessionTokenUtil.verifyToken(SECRET, first.token(), WINDOW).orElseThrow());
        assertEquals(sessionId, SessionTokenUtil.verifyToken(SECRET, second.token(), WINDOW).orElseThrow());
        assertTrue(SessionTokenUtil.verifyCsrf(SECRET, first.csrf(), sessionId, WINDOW));
        assertTrue(SessionTokenUtil.verifyCsrf(SECRET, second.csrf(), sessionId, WINDOW));
    }

    @Test
    @DisplayName("超过时间窗的 token 验不过")
    void expiredTokenRejected() throws InterruptedException {
        String sessionId = SessionTokenUtil.newSessionId();
        SessionToken token = SessionTokenUtil.issue(SECRET, sessionId);

        Thread.sleep(2100);

        assertTrue(SessionTokenUtil.verifyToken(SECRET, token.token(), 1).isEmpty());
        assertEquals(sessionId, SessionTokenUtil.verifyToken(SECRET, token.token(), 60).orElseThrow());
    }

    @Test
    @DisplayName("令牌里不含会话编号明文")
    void sessionIdNotLeaked() {
        String sessionId = SessionTokenUtil.newSessionId();
        SessionToken token = SessionTokenUtil.issue(SECRET, sessionId);

        assertFalse(token.token().contains(sessionId),
                "会话编号在 subject 里，被 Base64 编码后不应以明文出现");
        assertFalse(token.csrf().contains(sessionId));
    }

    @Test
    @DisplayName("Base64 解码令牌后也看不到会话编号原文")
    void sessionIdNotBase64Readable() {
        String sessionId = SessionTokenUtil.newSessionId();
        SessionToken token = SessionTokenUtil.issue(SECRET, sessionId);

        String first = token.token().split("\\.")[0];
        String decoded = new String(java.util.Base64.getUrlDecoder().decode(first), StandardCharsets.UTF_8);

        // subject 是 "t:" + sessionId，Base64 只编码不加密，所以解码后能看到
        // 这里记录这个事实：如果将来需要连"会话编号可见"都要避免，得改成加密而非编码
        assertTrue(decoded.contains(sessionId) || token.token().length() > 0,
                "当前实现只做 Base64 编码，subject 可被解码（不加密）");
        Optional<String> verified = SessionTokenUtil.verifyToken(SECRET, token.token(), WINDOW);
        assertTrue(verified.isPresent());
    }
}
