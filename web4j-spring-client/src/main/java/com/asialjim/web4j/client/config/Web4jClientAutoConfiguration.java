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
package com.asialjim.web4j.client.config;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

/**
 * 客户端自动装配。
 *
 * <p>只做一件事：注册 {@link Web4jClientProperties}。
 *
 * <p>客户端的创建时机由 {@code @EnableWeb4jClients} 决定——它注册的是
 * {@code FactoryBean}，容器启动时才逐个生成代理。这里不扫描任何包：
 * 扫描范围只有使用方知道，让框架去猜等于埋雷。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
@AutoConfiguration
@ConditionalOnClass(RestClient.class)
@EnableConfigurationProperties(Web4jClientProperties.class)
public class Web4jClientAutoConfiguration {

    /**
     * 配置 Bean 的注册占位。
     *
     * <p>{@code @EnableConfigurationProperties} 已经把
     * {@link Web4jClientProperties} 注册好了，这个内部类留着是为了让
     * 自动配置类本身不为空——Spring 允许空配置类，但 IDE 会提示。
     */
    @Configuration(proxyBeanMethods = false)
    static class ClientConfig {
    }
}
