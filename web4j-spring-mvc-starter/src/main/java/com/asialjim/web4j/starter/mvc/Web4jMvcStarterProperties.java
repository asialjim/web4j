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
package com.asialjim.web4j.starter.mvc;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.ZoneId;

/**
 * MVC starter 专属配置。
 *
 * <p>只有 Jackson 时区——它跟 Boot 的 Jackson 构建器绑定，属于 starter 的能力。
 * 密钥、凭证键名、访问规则都在 {@link com.asialjim.web4j.mvc.config.Web4jProperties}
 * 里，三条认证路径共用那一份。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
@Data
@ConfigurationProperties(prefix = "web4j.jackson")
public class Web4jMvcStarterProperties {

    /**
     * Jackson 使用的时区。
     *
     * <p>影响 {@code java.time} 类型的序列化与反序列化。默认东八区，与
     * {@code JacksonUtil.DEFAULT_ZONE} 一致。
     */
    private ZoneId zone = ZoneId.of("Asia/Shanghai");
}
