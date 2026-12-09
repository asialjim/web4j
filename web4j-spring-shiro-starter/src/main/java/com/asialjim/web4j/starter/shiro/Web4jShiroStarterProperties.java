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
     * 过滤器链定义：路径 → 过滤器名。
     *
     * <p><b>这一项只用于追加或覆盖</b>。常规场景不需要配它——
     * {@code web4j.access.permit-all} / {@code access.authenticated} 已经会自动推导出
     * {@code anon} 与本 starter 的认证 filter 两条规则。
     *
     * <p>什么时候需要它：
     * <ul>
     *   <li>某个路径要用别的 Shiro filter（{@code authc} / {@code roles[ADMIN]} /
     *       业务自定义 filter）</li>
     *   <li>要覆盖 {@code access} 推导出来的规则</li>
     * </ul>
     *
     * <p><b>顺序敏感</b>，用 {@link LinkedHashMap} 保证声明顺序——Shiro 先匹配先赢。
     * 这里配的规则排在最前面，优先级高于 {@code access} 推导出来的。
     */
    private Map<String, String> filterChain = new LinkedHashMap<>();

    /**
     * 默认的过滤器名常量，供 javadoc 引用。
     */
    public static final String DEFAULT_FILTER_NAME = "web4j";

}
