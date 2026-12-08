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
package com.asialjim.web4j.starter.security;

import com.asialjim.web4j.mvc.config.Web4jProperties;
import com.asialjim.web4j.security.Web4jAuthenticationFilter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;

import java.util.List;

/**
 * Spring Security starter：基于配置生成默认的过滤链。
 *
 * <p>核心模块 {@code web4j-spring-security} 只提供"认证数据源"（Filter、Token、
 * EntryPoint），不给授权规则——那是业务决定，库猜不准。本 starter 用两个配置列表
 * 把这个决定权交回给配置文件：
 *
 * <pre>{@code
 * web4j:
 *   security:
 *     permit-all: [ /login, /health, /actuator/** ]
 *     authenticated: [ /api/** ]
 * }</pre>
 *
 * <p>需要 {@code hasRole} / {@code hasAuthority} 时，声明自己的
 * {@code SecurityFilterChain}——本类的 {@code @ConditionalOnMissingBean} 会让位。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
@Slf4j
@AutoConfiguration
@ConditionalOnClass(HttpSecurity.class)
@EnableConfigurationProperties({Web4jSecurityStarterProperties.class, Web4jProperties.class})
@ConditionalOnProperty(prefix = "web4j.security", name = "enabled", havingValue = "true", matchIfMissing = true)
public class Web4jSecurityStarterAutoConfiguration {

    /**
     * 默认过滤链。
     *
     * <p><b>关掉 Spring Security 自己的会话</b>：会话由 {@code SessionStore} 管，
     * 两边都建 {@code HttpSession} 会让同一用户有两份会话，登出要清两处。
     *
     * <p><b>关掉 Spring Security 的 CSRF</b>：{@code SessionTokenUtil.verifyCsrf}
     * 已经覆盖，两套并存时客户端要带两个不同的令牌。
     *
     * <p>认证 Filter 挂在 {@link AnonymousAuthenticationFilter} 之前——语义是
     * "所有其他认证机制都试过之后、塞匿名身份之前"，而且它一定在链里
     * （不像 {@code UsernamePasswordAuthenticationFilter} 只在启用表单登录时才存在）。
     *
     * @param http                HttpSecurity
     * @param web4jFilter         认证 Filter
     * @param entryPoint          未认证响应
     * @param accessDeniedHandler 无权限响应
     * @param properties          授权规则配置
     * @return 过滤链
     */
    @Bean
    @ConditionalOnMissingBean
    public SecurityFilterChain web4jSecurityFilterChain(
            HttpSecurity http,
            Web4jAuthenticationFilter web4jFilter,
            AuthenticationEntryPoint entryPoint,
            AccessDeniedHandler accessDeniedHandler,
            Web4jSecurityStarterProperties properties,
            Web4jProperties web4jProperties) {

        Web4jProperties.Access access = web4jProperties.getAccess();
        List<String> permitAll = List.copyOf(access.getPermitAll());
        List<String> authenticated = List.copyOf(access.getAuthenticated());

        if (log.isDebugEnabled())
            log.debug("[web4j-starter]-装配-过滤链 permitAll={} authenticated={} 默认需登录={}",
                    permitAll, authenticated, access.isDefaultAuthenticated());

        http
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(AbstractHttpConfigurer::disable)
                .exceptionHandling(e -> e
                        .authenticationEntryPoint(entryPoint)
                        .accessDeniedHandler(accessDeniedHandler))
                .authorizeHttpRequests(auth -> {
                    if (!permitAll.isEmpty())
                        auth.requestMatchers(permitAll.toArray(String[]::new)).permitAll();

                    if (!authenticated.isEmpty())
                        auth.requestMatchers(authenticated.toArray(String[]::new)).authenticated();

                    if (access.isDefaultAuthenticated())
                        auth.anyRequest().authenticated();
                    else
                        auth.anyRequest().permitAll();
                })
                .addFilterBefore(web4jFilter, AnonymousAuthenticationFilter.class);

        return http.build();
    }
}
