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

import com.asialjim.standard4j.exception.BusinessException;
import com.asialjim.web4j.session.SessionToken;
import com.asialjim.web4j.session.Web4jAuthenticator;
import com.asialjim.web4j.session.Web4jSession;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;

import java.util.Objects;

/**
 * 令牌认证的 {@link AuthenticationProvider} —— 把 web4j 的会话令牌接入 Spring Security 的认证体系。
 *
 * <h2>为什么是 Provider 而不是 UserDetailsService</h2>
 *
 * <p>{@code UserDetailsService} 的契约是 {@code loadUserByUsername(String)}——入参是
 * <b>用户名</b>，是为用户名密码认证设计的。web4j 走的是<b>令牌认证</b>：请求里带的是
 * {@code x-web4j-token}，没有"用户名"这个中间量。硬套只会得到一个永远抛异常的
 * {@code loadUserByUsername}，纯粹为了堵住 {@code UserDetailsServiceAutoConfiguration}。
 *
 * <p>{@link AuthenticationProvider} 的模型则天然匹配：{@code authenticate(Authentication)}
 * 收一个"未认证的令牌载体"，返回"已认证的身份"——这正是
 * {@link Web4jAuthenticationToken#unauthenticated} /
 * {@link Web4jAuthenticationToken#authenticated(Web4jSession)} 两个工厂方法的语义。
 *
 * <h2>顺带解决的自动配置噪音</h2>
 *
 * <p>{@code UserDetailsServiceAutoConfiguration} 的触发条件是
 * {@code @ConditionalOnMissingBean({AuthenticationManager, AuthenticationProvider,
 * UserDetailsService, AuthenticationManagerResolver})}。注册了这个 Provider 之后，
 * 条件不再满足，Spring Boot 就不会再建那个用不上的内存用户，启动日志里的
 * {@code Using generated security password: ...} 也随之消失。
 *
 * <p>这比"在 application.yml 里 exclude 掉自动配置"更干净——那是治标。
 *
 * <h2>异常转换</h2>
 *
 * <p>{@link Web4jAuthenticator#authenticate} 抛的是 standard4j 的
 * {@link BusinessException}。这里转成 Spring Security 的 {@link AuthenticationException}，
 * 以便 {@code AuthenticationEntryPoint} 能接管并给出统一的失败响应。
 *
 * @author Asial Jim
 */
@Slf4j
public class Web4jAuthenticationProvider implements AuthenticationProvider {

    private final Web4jAuthenticator authenticator;

    public Web4jAuthenticationProvider(Web4jAuthenticator authenticator) {
        this.authenticator = Objects.requireNonNull(authenticator, "authenticator 不能为空");
    }

    @Override
    public Authentication authenticate(@NonNull Authentication authentication) throws AuthenticationException {

        if (!(authentication instanceof Web4jAuthenticationToken token))
            // supports() 已经保证类型，走到这里是框架误用
            throw new IllegalArgumentException("只支持 Web4jAuthenticationToken，实际 " + authentication.getClass());

        // AbstractAuthenticationToken#getCredentials() 声明返回 Object，这里确认过类型
        SessionToken credentials = (SessionToken) token.getCredentials();
        if (Objects.isNull(credentials) || Objects.isNull(credentials.token()))
            throw new BadCredentialsException("未提供会话令牌");

        try {
            Web4jSession session = authenticator.authenticate(credentials, token.isVerifyCsrf());

            if (log.isDebugEnabled())
                log.debug("[web4j-security]-认证-成功 userid={} csrf={}",
                        session.getUserid(), token.isVerifyCsrf());

            return Web4jAuthenticationToken.authenticated(session);

        } catch (BusinessException e) {
            // 业务异常 → 认证异常。保留原异常做 cause，日志里能看到具体错误码。
            // 账号被禁用的语义与"凭证错误"不同，Spring Security 有专门的类型。
            String code = Objects.isNull(e.resCode()) ? "" : e.resCode().getCode();

            if (log.isDebugEnabled())
                log.debug("[web4j-security]-认证-失败 code={}", code);

            if (code.contains("DISABLED"))
                throw new DisabledException(e.getMessage(), e);

            throw new BadCredentialsException(e.getMessage(), e);
        }
    }

    @Override
    public boolean supports(@NonNull Class<?> authentication) {
        return Web4jAuthenticationToken.class.isAssignableFrom(authentication);
    }
}
