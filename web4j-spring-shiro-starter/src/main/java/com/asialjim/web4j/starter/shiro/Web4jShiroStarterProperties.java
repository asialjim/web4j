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
package com.asialjim.web4j.starter.shiro;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Shiro starter 配置。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
@Data
@ConfigurationProperties(prefix = "web4j.shiro")
public class Web4jShiroStarterProperties {

    /**
     * 认证过滤器在过滤器链里的名字。
     *
     * <p>配置 {@code filter-chain} 时用这个名字引用它，例如 {@code "/api/**": "web4j"}。
     */
    private String filterName = "web4j";

    /**
     * 过滤器链定义：路径 → 过滤器名。
     *
     * <p><b>顺序敏感</b>，用 {@link LinkedHashMap} 保证声明顺序——Shiro 是
     * "先匹配先赢"，和 Shiro 官方的语义一致。
     *
     * <p>常用值：
     * <ul>
     *   <li>{@code anon} —— 完全放行</li>
     *   <li>{@value #DEFAULT_FILTER_NAME} 的默认值 {@code web4j} —— 用 web4j 的凭证认证</li>
     * </ul>
     *
     * <p>默认为空。<b>空映射意味着 Shiro 的过滤链是空的，所有请求放行</b>——
     * 这是危险默认，所以启动时会打 warn 提醒配置。
     */
    private Map<String, String> filterChain = new LinkedHashMap<>();

    /**
     * 默认的过滤器名常量，供 javadoc 引用。
     */
    public static final String DEFAULT_FILTER_NAME = "web4j";

}
