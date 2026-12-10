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

import com.asialjim.web4j.mvc.config.Web4jProperties;
import com.asialjim.web4j.mvc.credential.Web4jCredentialExtractor;
import com.asialjim.web4j.session.SessionStore;
import com.asialjim.web4j.session.Web4jAuthenticator;
import com.asialjim.web4j.session.Web4jSession;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;

import java.util.Base64;
import java.util.List;

/**
 * Spring Security 侧的自动装配。
 *
 * <p><b>只提供认证相关的 Bean</b>：凭证提取器、认证 Filter、认证器本身。
 *
 * <p><b>不提供 {@code SecurityFilterChain}</b>。授权规则（哪些路径放行、哪些要角色、
 * 越权时返回什么）是业务决定，库给不出有意义的默认值：
 * <ul>
 *   <li>默认 {@code anyRequest().permitAll()} —— 什么都不保护，应用看起来正常但毫无防护</li>
 *   <li>默认 {@code anyRequest().authenticated()} —— 登录页也被拦，应用根本起不来</li>
 * </ul>
 *
 * <p>使用方需要自己声明一条链，把 {@link Web4jAuthenticationFilter} 插进去，并关掉
 * 两项与 web4j 重叠的能力：
 *
 * <pre>{@code
 * @Bean
 * public SecurityFilterChain securityFilterChain(HttpSecurity http,
 *                                                Web4jAuthenticationFilter web4jFilter) throws Exception {
 *     http
 *         // 会话由 web4j 的 SessionStore 管，Spring Security 不要自己建 HttpSession
 *         .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
 *         // CSRF 由 web4j 的 SessionTokenUtil 覆盖，两套并存时客户端要带两个令牌
 *         .csrf(AbstractHttpConfigurer::disable)
 *         .authorizeHttpRequests(auth -> auth
 *                 .requestMatchers("/login", "/health").permitAll()
 *                 .anyRequest().authenticated())
 *         .addFilterBefore(web4jFilter, AnonymousAuthenticationFilter.class);
 *     return http.build();
 * }
 * }</pre>
 *
 * <p>锚点用 {@code AnonymousAuthenticationFilter} 而不是
 * {@code UsernamePasswordAuthenticationFilter}：后者只在启用表单登录时才在链里，
 * 拿一个"可能不存在"的类作参照系读起来费解。前者一定存在，语义也更贴切——
 * 在所有认证机制之后、匿名兜底之前。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
@Slf4j
@AutoConfiguration
@ConditionalOnClass(HttpSecurity.class)
public class Web4jSecurityAutoConfiguration {
    /**
     * 凭证提取器。
     *
     * <p>默认从 Cookie 取。使用方要改成 {@code Authorization} 头或别的来源，
     * 声明自己的 {@link Web4jCredentialExtractor} Bean 即可。
     *
     * @param propertiesProvider 配置，可为空
     * @return 提取器
     */
    @Bean
    @ConditionalOnMissingBean
    public Web4jCredentialExtractor web4jCredentialExtractor(
            ObjectProvider<Web4jProperties> propertiesProvider) {

        Web4jProperties.Session props = propertiesProvider
                .getIfAvailable(Web4jProperties::new)
                .getSession();
        return Web4jCredentialExtractor.cookies(props.getTokenKey(), props.getCsrfKey());
    }

    /**
     * 会话认证器。
     *
     * <p>密钥取不到时<b>不注册这个 Bean</b>，让 {@link #web4jAuthenticationFilter} 也
     * 跟着不注册——没有密钥就无法校验凭证，注册一个"永远认证失败"的组件没有意义，
     * 还会让使用方误以为链路已生效。
     *
     * @param sessionStore              会话存储
     * @param propertiesProvider 配置，可为空
     * @return 认证器；未配置密钥时为 {@code null}
     */
    @Bean
    @ConditionalOnMissingBean
    public Web4jAuthenticator web4jAuthenticator(
            SessionStore<Web4jSession> sessionStore,
            ObjectProvider<Web4jProperties> propertiesProvider) {

        Web4jProperties.Session sessionProperties = propertiesProvider
                .getIfAvailable(Web4jProperties::new)
                .getSession();

        if (sessionProperties.notConfigured()) {
            log.warn("[web4j-security]-装配-未配置 web4j.session.secret，会话认证不启用");
            throw new IllegalStateException("web4j.session.secret 未指定，请检查配置");
        }

        byte[] secret;
        try {
            secret = Base64.getDecoder().decode(sessionProperties.getSecret());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("web4j.session.secret 不是合法的 Base64，请检查配置", e);
        }

        if (log.isDebugEnabled()) log.debug("[web4j-security]-装配-会话认证已启用");
        return new Web4jAuthenticator(sessionStore, secret);
    }

    /**
     * 令牌认证的 {@link AuthenticationProvider}。
     *
     * <h2>为什么必须有这个 Bean</h2>
     *
     * <p>它是 Web 层认证接入 Spring Security 体系的<b>唯一正确入口</b>：
     * <ul>
     *   <li>认证逻辑落在 {@code authenticate(Authentication)} 里，由
     *       {@code ProviderManager} 调度——将来要加"用户名密码登录"只需再注册一个
     *       {@code DaoAuthenticationProvider}，两者自动并存</li>
     *   <li>它的存在让 {@code UserDetailsServiceAutoConfiguration} 的条件不满足，
     *       Spring Boot 不会再建那个用不上的内存用户，启动日志里的
     *       {@code Using generated security password: ...} 自然消失</li>
     * </ul>
     *
     * <p>{@code AuthenticationManager} 无需自己声明——Spring Security 检测到有
     * {@code AuthenticationProvider} Bean 时会自动装配一个 {@code ProviderManager}。
     *
     * @param authenticator 会话认证器
     * @return Provider
     */
    @Bean
    @ConditionalOnMissingBean
    public Web4jAuthenticationProvider web4jAuthenticationProvider(Web4jAuthenticator authenticator) {
        if (log.isDebugEnabled())
            log.debug("[web4j-security]-装配-令牌认证 Provider 已注册");
        return new Web4jAuthenticationProvider(authenticator);
    }

    /**
     * 认证管理器。
     *
     * <h2>为什么自己声明而不是靠 Spring Security 自动装配</h2>
     *
     * <p>Spring Security 的 {@code AuthenticationManager} 由 {@code AuthenticationConfiguration}
     * 在 {@code @EnableWebSecurity} 生效后才创建。本模块只提供
     * {@code SecurityFilterChain} 的 {@code @Bean}，没有开启 {@code @EnableWebSecurity}，
     * 所以容器里没有这个 Bean——直接注入会启动失败。
     *
     * <p>显式建一个 {@link ProviderManager} 更可控：它遍历容器里所有
     * {@link AuthenticationProvider}，谁 {@code supports()} 谁处理。
     *
     * <p>用 {@code ObjectProvider} 延迟取而非直接注入 {@code List}：后者会与
     * {@code Web4jAuthenticationProvider} 形成构造期依赖，而 Provider 本身
     * 不需要 AuthenticationManager，延迟获取把这种可能的环解开。
     *
     * @param providers 容器里所有认证 Provider（含本模块注册的令牌 Provider，
     *                  以及使用方自己加的，如 {@code DaoAuthenticationProvider}）
     * @return 认证管理器
     */
    @Bean
    @ConditionalOnMissingBean
    public AuthenticationManager web4jAuthenticationManager(ObjectProvider<AuthenticationProvider> providers) {
        List<AuthenticationProvider> list = providers.orderedStream().toList();
        if (log.isDebugEnabled())
            log.debug("[web4j-security]-装配-认证管理器 Provider 数量={}", list.size());
        return new ProviderManager(list);
    }

    /**
     * 认证 Filter —— 提取凭证后交给 {@link AuthenticationManager}。
     *
     * @param authenticationManager Spring Security 装配的认证管理器
     * @param extractor             凭证提取器
     * @return Filter
     */
    @Bean
    @ConditionalOnMissingBean
    public Web4jAuthenticationFilter web4jAuthenticationFilter(
            AuthenticationManager authenticationManager,
            Web4jCredentialExtractor extractor) {
        return new Web4jAuthenticationFilter(authenticationManager, extractor);
    }

    /**
     * 未认证时的响应。
     *
     * <p>使用方声明自己的 {@code SecurityFilterChain} 时，记得把这两个 Bean 挂上去：
     * <pre>{@code
     * http.exceptionHandling(e -> e
     *         .authenticationEntryPoint(entryPoint)
     *         .accessDeniedHandler(accessDeniedHandler));
     * }</pre>
     * 不挂的话 Spring Security 会用它自己的默认响应，格式与 {@code ExceptionAdvice} 不一致。
     *
     * @return EntryPoint
     */
    @Bean
    @ConditionalOnMissingBean
    public AuthenticationEntryPoint web4jAuthenticationEntryPoint() {
        return new Web4jAuthenticationEntryPoint();
    }

    /**
     * 无权限时的响应。
     *
     * @return AccessDeniedHandler
     */
    @Bean
    @ConditionalOnMissingBean
    public AccessDeniedHandler web4jAccessDeniedHandler() {
        return new Web4jAccessDeniedHandler();
    }
}
