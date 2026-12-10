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

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * 会话认证：把一对凭证换成 {@link Web4jSession}。
 *
 * <p>认证四步，任一步失败即抛 {@link SessionErrorCode} 对应的业务异常：
 * <ol>
 *   <li>校验访问令牌的签名与时效，拿到会话编号</li>
 *   <li>凭编号从 {@link SessionStore} 取会话——取不到说明已登出或空闲超时</li>
 *   <li>需要时校验 CSRF 令牌是否属于同一个会话</li>
 *   <li>回写会话，顺带续期</li>
 * </ol>
 *
 * <p><b>本类不负责"从请求里取凭证"</b>。取值逻辑由调用方完成——它持有请求上下文，
 * 比本类更清楚凭证该从 Cookie、{@code Authorization} 头还是查询参数里取，
 * 多个来源冲突时以谁为准。本类拿到的是取好的结果。
 *
 * <p><b>失败以异常表达</b>，抛出的都是 {@code standard4j} 的 {@code BusinessException}，
 * 携带 {@link SessionErrorCode} 里的状态码与业务码。上层的全局异常处理会把它
 * 映射成 401 / 403 与统一响应体，本类不需要关心 HTTP。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public class Web4jAuthenticator {

    /**
     * 会话存储。
     */
    private final SessionStore<Web4jSession> sessionStore;

    /**
     * 凭证签名密钥。
     *
     * <p>构造期注入而不是每次调用传入：它是配置，整个进程生命周期里不变。
     * 每调用一次就传一次既冗余，也让调用点多一个可能传错的参数。
     */
    private final byte[] secret;

    /**
     * @param sessionStore 会话存储
     * @param secret       凭证签名密钥，至少 16 字节
     */
    public Web4jAuthenticator(SessionStore<Web4jSession> sessionStore, byte[] secret) {
        this.sessionStore = Objects.requireNonNull(sessionStore, "sessionStore 不能为空");
        this.secret = Objects.requireNonNull(secret, "secret 不能为空");

        if (secret.length < 16)
            throw new IllegalArgumentException("密钥至少 16 字节（128 bit），实际 " + secret.length + " 字节");
    }

    /**
     * 认证，<b>不</b>校验 CSRF。
     *
     * <p>适用于 {@code GET} / {@code HEAD} 这类不改变服务端状态的请求——
     * 它们本来就不需要 CSRF 防护。
     *
     * @param sessionToken 一对凭证
     * @return 会话
     */
    public Web4jSession authenticate(SessionToken sessionToken) {
        return authenticate(sessionToken, false);
    }

    /**
     * 认证。
     *
     * @param sessionToken 一对凭证，已由调用方从请求中取出
     * @param verifyCsrf   是否校验 CSRF；{@code POST} / {@code PUT} / {@code DELETE}
     *                     这类改变状态的请求应当传 {@code true}
     * @return 会话
     */
    public Web4jSession authenticate(SessionToken sessionToken, boolean verifyCsrf) {
        if (Objects.isNull(sessionToken))
            throw SessionErrorCode.LOGIN_REQUIRED.ex();

        long ttlSeconds = this.sessionStore.ttl().toSeconds();

        // 1. 令牌本身合法吗
        Optional<String> sessionIdOpt = SessionTokenUtil.verifyToken(
                this.secret, sessionToken.token(), ttlSeconds);
        if (sessionIdOpt.isEmpty())
            throw SessionErrorCode.ILLEGAL_TOKEN.ex();

        String sessionId = sessionIdOpt.get();

        // 2. 会话还在吗
        Web4jSession session = this.sessionStore.get(sessionId);
        if (Objects.isNull(session))
            throw SessionErrorCode.LOGIN_REQUIRED.ex();

        // 3. CSRF 与访问令牌同源吗
        if (verifyCsrf && !SessionTokenUtil.verifyCsrf(
                this.secret, sessionToken.csrf(), sessionId, ttlSeconds))
            throw SessionErrorCode.ILLEGAL_CSRF.ex();

        // 4. 回写并续期
        return this.sessionStore.put(session);
    }

    /**
     * 登出。
     *
     * <p>四步：认证 → 删会话 → 从索引里摘掉自己 → 回写索引。
     *
     * <p>复用 {@link #authenticate(SessionToken)} 而不是重写一遍令牌校验，是为了让
     * "令牌怎么算合法"只有一处定义。代价是认证末尾的 {@code put} 会先把会话续期一次
     * 再删掉——多一次无谓的写，但换来的是校验逻辑不重复。
     *
     * <p><b>令牌不合法时抛异常而不是静默成功</b>。语义上登出是幂等的，但这里选择了
     * 严格：客户端拿一个已经过期的令牌来登出，说明它的状态已经和服务端不一致了，
     * 让它看到 401 比让它以为登出成功更有助于发现客户端 bug。
     *
     * <p>索引回写只在真的移除了编号时才执行——集合里没有当前会话时（已经被别的路径
     * 清过），再写一次没有意义。
     *
     * @param sessionToken 一对凭证
     */
    /**
     * 建立会话，返回一对凭证。
     *
     * <p><b>调用方只需填业务字段</b>：{@code userid}、{@code roles}、{@code permissions}、
     * 渠道信息等。会话编号、令牌、CSRF、登录时间由这里生成——随机源和签名算法
     * 不该散落在业务代码里。
     *
     * <p>同时维护"用户 → 会话集合"索引：{@link #logout} 要靠它把某个用户的
     * 其他会话清理掉（比如"退出所有设备"）。没有这个写入点，那个清理逻辑
     * 永远不会被触发。
     *
     * <p><b>同一用户多次登录会累积会话</b>，不会顶掉旧的——多端登录是正常需求。
     * 要"单点登录"得由调用方先 {@link SessionStore#removeUserSessions} 再 login。
     *
     * @param session 会话，业务字段已填好
     * @return 一对凭证
     */
    public SessionToken login(Web4jSession session) {
        Objects.requireNonNull(session, "session 不能为空");

        session.setId(SessionTokenUtil.newSessionId());

        SessionToken token = SessionTokenUtil.issue(this.secret, session.getId());
        session.setToken(token.token());
        session.setCsrf(token.csrf());

        if (Objects.isNull(session.getLoginTime()))
            session.setLoginTime(LocalDateTime.now());

        this.sessionStore.put(session);
        indexSession(session);

        return token;
    }

    /**
     * 把会话登进"用户 → 会话集合"索引。
     *
     * @param session 会话
     */
    private void indexSession(Web4jSession session) {
        String userid = session.getUserid();
        if (Objects.isNull(userid) || userid.isBlank())
            return;

        Set<String> existing = this.sessionStore.getUserSessions(userid);
        Set<String> sessionIds = Objects.isNull(existing)
                ? new HashSet<>()
                : new HashSet<>(existing);

        if (!sessionIds.add(session.getId()))
            return;

        this.sessionStore.putUserSessions(userid, sessionIds);
    }

    public void logout(SessionToken sessionToken) {
        Web4jSession session = this.authenticate(sessionToken);
        logout(session);
    }

    public void logout(Web4jSession session) {
        if (Objects.isNull(session))
            return;
        this.sessionStore.remove(session.getId());
        String userid = session.getUserid();
        Set<String> sessionIds = this.sessionStore.getUserSessions(userid);
        if (Objects.nonNull(sessionIds)) {
            Set<String> remainSessionIds = new HashSet<>(sessionIds);
            boolean remove = remainSessionIds.remove(session.getId());
            if (remove)
                this.sessionStore.putUserSessions(userid, remainSessionIds);
        }
    }
}
