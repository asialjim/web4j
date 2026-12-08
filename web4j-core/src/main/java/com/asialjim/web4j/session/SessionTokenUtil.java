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

import com.asialjim.util4j.crypto.HmacUtil;
import com.asialjim.util4j.crypto.TokenUtil;
import org.apache.commons.lang3.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Objects;
import java.util.Optional;

/**
 * 会话凭证的签发与校验。
 *
 * <p>在 {@link TokenUtil} 之上包一层，只做三件事：
 * <ul>
 *   <li>生成随机会话编号</li>
 *   <li>一次签发 token 与 csrf，两者绑定同一个会话编号</li>
 *   <li>校验时区分用途，并且 csrf 必须与访问令牌解析出的会话编号一致</li>
 * </ul>
 *
 * <p><b>为什么要有这一层</b>：直接裸用 {@link TokenUtil} 的话，token 和 csrf
 * 格式完全相同、subject 也相同，客户端把 token 当 csrf 传也能过校验。这里在
 * subject 上加了用途前缀（{@code t:} / {@code c:}），让两者不可互换。
 *
 * <p><b>令牌里不放业务信息</b>：subject 是随机会话编号，与用户编号没有任何对应关系。
 * 会话数据在 {@link SessionStore} 里，凭编号查询。即使凭证泄露，攻击者也只拿到
 * 一串随机字符。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public final class SessionTokenUtil {

    /**
     * 访问令牌的用途前缀。
     */
    private static final String TOKEN_PREFIX = "t:";

    /**
     * CSRF 令牌的用途前缀。
     */
    private static final String CSRF_PREFIX = "c:";

    /**
     * 会话编号的随机字节数。
     *
     * <p>24 字节 = 192 bit，Base64 后 32 字符。碰撞概率可以忽略，
     * 也无法通过枚举猜测。
     */
    private static final int SESSION_ID_BYTES = 24;

    /**
     * 密钥最小长度。
     */
    private static final int MIN_SECRET_BYTES = 16;

    private static final SecureRandom RND = new SecureRandom();

    private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();

    private SessionTokenUtil() {
    }

    /**
     * 生成一个随机会话编号。
     *
     * <p>用它而不是 {@code UUID.randomUUID()}：UUID 字符串固定 36 字符且含连字符，
     * 这里是 32 字符的 Base64 URL-safe，塞进令牌后更短，也不需要额外剔除分隔符。
     *
     * @return 会话编号
     */
    public static String newSessionId() {
        byte[] bytes = new byte[SESSION_ID_BYTES];
        RND.nextBytes(bytes);
        return ENCODER.encodeToString(bytes);
    }

    /**
     * 签发一对凭证。
     *
     * <p>token 与 csrf 各自独立生成（随机数不同），但绑定同一个会话编号。
     *
     * @param secret    密钥，至少 16 字节
     * @param sessionId 会话编号，建议用 {@link #newSessionId()}
     * @return 一对凭证
     */
    public static SessionToken issue(byte[] secret, String sessionId) {
        checkSecret(secret);
        if (StringUtils.isBlank(sessionId))
            throw new IllegalArgumentException("sessionId 不能为空白");

        return new SessionToken(
                TokenUtil.create(secret, TOKEN_PREFIX + sessionId),
                TokenUtil.create(secret, CSRF_PREFIX + sessionId));
    }

    /**
     * 校验访问令牌。
     *
     * <p>用途前缀不符时返回 empty——拿 csrf 当 token 用会失败。
     *
     * @param secret        密钥
     * @param token         访问令牌
     * @param maxAgeSeconds 最大有效期（秒），必须为正
     * @return 会话编号；校验失败为 {@link Optional#empty()}
     */
    public static Optional<String> verifyToken(byte[] secret, String token, long maxAgeSeconds) {
        checkSecret(secret);

        return TokenUtil.verify(secret, token, maxAgeSeconds)
                .filter(subject -> subject.startsWith(TOKEN_PREFIX))
                .map(subject -> subject.substring(TOKEN_PREFIX.length()));
    }

    public static Optional<String> verifyToken(String secret, String token, long maxAgeSeconds) {
        return verifyToken(secret.getBytes(StandardCharsets.UTF_8), token, maxAgeSeconds);
    }

    /**
     * 校验 CSRF 令牌是否属于该会话。
     *
     * <p>三道判断，任一不通过即 {@code false}：
     * <ol>
     *   <li>用途前缀是 {@code c:}（拿 token 当 csrf 用会失败）</li>
     *   <li>签名合法且在有效期内</li>
     *   <li>令牌里的会话编号与访问令牌解析出的<b>同一个</b></li>
     * </ol>
     *
     * <p>第 3 条是防 CSRF 的核心：攻击者能让浏览器自动带上 Cookie 里的 token，
     * 但读不到它的值，因此不知道该用哪个 csrf；随便构造一个，用途或签名对不上，
     * 即便签名对得上，会话编号也不是受害者的。
     *
     * <p>会话编号用常量时间比较——虽然走到这一步的令牌签名已经合法，
     * 但比较成本几乎为零，没有理由留下时序差异。
     *
     * @param secret        密钥
     * @param csrf          请求携带的 CSRF 令牌
     * @param sessionId     访问令牌解析出的会话编号
     * @param maxAgeSeconds 最大有效期（秒）
     * @return 是否匹配
     */
    public static boolean verifyCsrf(byte[] secret, String csrf, String sessionId, long maxAgeSeconds) {
        checkSecret(secret);
        if (StringUtils.isBlank(sessionId))
            return false;

        Optional<String> subject = TokenUtil.verify(secret, csrf, maxAgeSeconds)
                .filter(s -> s.startsWith(CSRF_PREFIX))
                .map(s -> s.substring(CSRF_PREFIX.length()));

        return subject.filter(s -> HmacUtil.isEqual(
                sessionId.getBytes(StandardCharsets.UTF_8),
                s.getBytes(StandardCharsets.UTF_8))).isPresent();

    }
    public static boolean verifyCsrf(String secret, String csrf, String sessionId, long maxAgeSeconds) {
        return verifyCsrf(secret.getBytes(StandardCharsets.UTF_8),csrf,sessionId,maxAgeSeconds);
    }

    /**
     * 校验密钥长度，不补齐不截断。
     *
     * @param secret 密钥
     */
    private static void checkSecret(byte[] secret) {
        Objects.requireNonNull(secret, "secret 不能为空");
        if (secret.length < MIN_SECRET_BYTES)
            throw new IllegalArgumentException(
                    "密钥至少 " + MIN_SECRET_BYTES + " 字节（128 bit），实际 " + secret.length + " 字节");
    }
}
