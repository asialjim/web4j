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

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Security starter 专属配置。
 *
 * <p>访问规则在 {@link com.asialjim.web4j.mvc.config.Web4jProperties.Access} 里，
 * 与基础认证、Shiro 共用同一份——同一个接口不该在不同框架下有不同的可见性。
 * 这里只剩"要不要生成默认链"。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
@Data
@ConfigurationProperties(prefix = "web4j.security")
public class Web4jSecurityStarterProperties {

    /**
     * 是否生成默认的过滤链。
     *
     * <p>使用方声明了自己的 {@code SecurityFilterChain} 时本 starter 会自动让位，
     * 这个开关用于"完全不想要默认链"的场景。
     */
    private boolean enabled = true;
}
