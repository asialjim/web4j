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
package com.asialjim.web4j.client.restclient.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.cloud.client.loadbalancer.LoadBalanced;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

/**
 * 提供 {@code @LoadBalanced RestClient.Builder}。
 *
 * <h2>为什么要这里提供</h2>
 *
 * <p>Spring Cloud LoadBalancer 不会自动装配 {@code @LoadBalanced RestClient.Builder}——
 * 它只处理使用方<b>自己声明</b>的带这个注解的 Bean。没有的话，微服务客户端的
 * {@code baseUrl = "http://order-service"} 就是一个无法解析的死地址。
 *
 * <h2>为什么整类都挂在 {@code @ConditionalOnClass} 上</h2>
 *
 * <p>{@code @LoadBalanced} 来自 {@code spring-cloud-commons}，本模块对它是
 * {@code optional} 依赖。用类级条件而不是方法级：注解出现在方法签名上，
 * 类级条件能让整个类在缺少依赖时不被加载，避免 {@code NoClassDefFoundError}。
 *
 * <h2>不提供普通 Builder</h2>
 *
 * <p>Spring Boot 的 {@code RestClientAutoConfiguration} 已经有一个
 * {@code RestClient.Builder} Bean。再声明一个 {@code @Primary} 的会让使用方
 * 无法用自己的配置替换它——参考项目就是这么做的，但那是他们的取舍。
 * 本模块直接 {@code getBeanProvider(RestClient.Builder.class)} 取现有的，
 * 没有就 {@code RestClient::builder}。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnClass(LoadBalanced.class)
public class LoadBalancedRestClientBuilderConfiguration {

    /**
     * 负载均衡用的 {@code RestClient.Builder}。
     *
     * <p>使用方可以声明自己的同名 Bean 来替换——{@code @ConditionalOnMissingBean}
     * 会让位，不必改这里。
     *
     * @return Builder
     */
    @Bean
    @LoadBalanced
    @ConditionalOnMissingBean(name = "loadBalancedRestClientBuilder")
    public RestClient.Builder loadBalancedRestClientBuilder() {
        return RestClient.builder();
    }
}
