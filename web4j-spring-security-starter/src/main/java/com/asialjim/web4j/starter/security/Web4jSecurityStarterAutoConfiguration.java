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
import com.asialjim.web4j.mvc.filter.FilterFailureAttributes;
import com.asialjim.web4j.security.Web4jAuthenticationFilter;
import com.asialjim.web4j.security.Web4jSecurityCustomizer;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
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
     * @return 过滤链
     */
    @Bean
    @ConditionalOnMissingBean(name = "web4jSecurityFilterChain")
    public SecurityFilterChain web4jSecurityFilterChain(
            HttpSecurity http,
            Web4jAuthenticationFilter web4jFilter,
            AuthenticationEntryPoint entryPoint,
            AccessDeniedHandler accessDeniedHandler,
            Web4jProperties web4jProperties,
            ObjectProvider<Web4jSecurityCustomizer> customizers) throws Exception {

        Web4jProperties.Access access = web4jProperties.getAccess();
        List<String> permitAll = List.copyOf(access.getPermitAll());

        if (log.isDebugEnabled())
            log.debug("[web4j-starter]-装配-过滤链 放行={}，其余需登录", permitAll);

        http
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(AbstractHttpConfigurer::disable)
                .exceptionHandling(e -> e
                        .authenticationEntryPoint(entryPoint)
                        .accessDeniedHandler(accessDeniedHandler))
                .authorizeHttpRequests(auth -> {
                    // 失败响应的转发落点必须无条件放行：EntryPoint 会 forward 到它，
                    // 落点又被拦的话又会进 EntryPoint，StackOverflowError
                    auth.requestMatchers(FilterFailureAttributes.FORWARD_PATH).permitAll();

                    if (!permitAll.isEmpty())
                        auth.requestMatchers(permitAll.toArray(String[]::new)).permitAll();

                    // 名单外一律需要登录
                    auth.anyRequest().authenticated();
                })
                .addFilterBefore(web4jFilter, AnonymousAuthenticationFilter.class);

        applyCustomizers(http, customizers);

        return http.build();
    }

    /**
     * 调用使用方声明的定制器。
     *
     * <p>用 {@code orderedStream} 按 {@code @Order} 排序后逐个调用，顺序可控。
     *
     * <p><b>异常原样透传</b>：这是启动期，抛出来就是"应用起不来"，包一层只会让
     * 真正的原因变成 {@code getCause()} 里的第二层。
     *
     * @param http        构建器
     * @param customizers 定制器
     * @throws Exception 定制器抛出的任何异常
     */
    private static void applyCustomizers(HttpSecurity http,
                                         ObjectProvider<Web4jSecurityCustomizer> customizers)
            throws Exception {

        for (Web4jSecurityCustomizer customizer : customizers.orderedStream().toList())
            customizer.customize(http);
    }
}
