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

import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;

/**
 * 往默认过滤链上追加内容。
 *
 * <h2>为什么需要这个接口</h2>
 *
 * <p>Spring Security 的过滤链是<b>代码式</b>组装的——{@code http.addFilterBefore(...)}，
 * 不是声明式的。默认链由 starter 生成，使用方没有机会插进去，只能自己声明一整个
 * {@code SecurityFilterChain} 把默认的整个替换掉。
 *
 * <p>这个接口把 {@link HttpSecurity} 交出来，让使用方在默认链的基础上追加——
 * 加一个 {@code Filter}、加一段 {@code authorizeHttpRequests} 规则、
 * 换 {@code sessionManagement} 策略，都可以。
 *
 * <h2>执行时机</h2>
 *
 * <p>在 starter 完成自己的配置之后、{@code http.build()} 之前回调。
 * 因此<b>可以覆盖 starter 的设置</b>——比如再调一次
 * {@link AbstractHttpConfigurer#disable()} 或改会话策略。
 *
 * <h2>顺序</h2>
 *
 * <p>按 Spring 的 {@code @Order} 排序，{@code Ordered} 接口同样有效。
 *
 * <h2>用法</h2>
 *
 * <pre>{@code
 * @Bean
 * public Web4jSecurityCustomizer auditFilterCustomizer(MyAuditFilter auditFilter) {
 *     return http -> http.addFilterAfter(auditFilter, BearerTokenAuthenticationFilter.class);
 * }
 * }</pre>
 *
 * <p><b>只需要改授权规则时不要用这个</b>——那属于 {@code web4j.access.permit-all}
 * 的范围，三条认证路径共用一份配置，在这里改会让 Security 和 Shiro 的行为分叉。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
@FunctionalInterface
public interface Web4jSecurityCustomizer {

    /**
     * 定制过滤链。
     *
     * @param http 构建器
     * @throws Exception 定制过程中的异常，会导致应用启动失败
     */
    void customize(HttpSecurity http) throws Exception;
}
