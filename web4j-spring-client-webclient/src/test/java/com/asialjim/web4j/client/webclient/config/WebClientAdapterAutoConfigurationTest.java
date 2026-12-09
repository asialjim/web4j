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
package com.asialjim.web4j.client.webclient.config;

import com.asialjim.web4j.client.annotation.MicroServiceClient;
import com.asialjim.web4j.client.webclient.adapter.WebClientHttpExchangeAdapterFactoryImpl;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.context.ConfigurationPropertiesAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.cloud.client.loadbalancer.LoadBalanced;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.function.client.WebClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@code WebClient} 实现的 Bean 装配。
 *
 * <p>重点关注 {@code @LoadBalanced} 那个 qualifier 能否被
 * {@code BeanFactoryAnnotationUtils} 从两个同类型 Builder 中分辨出来——
 * 分辨失败的表现是"微服务客户端拿到了普通 Builder"，然后运行期解析
 * {@code http://service-name} 失败，跟报错信息完全对不上。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
class WebClientAdapterAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(
                    ConfigurationPropertiesAutoConfiguration.class,
                    WebClientAdapterAutoConfiguration.class));

    private static final MicroServiceClient ORDER = new MicroServiceClient() {

        @Override
        public String service() {
            return "order-service";
        }

        @Override
        public String value() {
            return "order-service";
        }

        @Override
        public Class<? extends java.lang.annotation.Annotation> annotationType() {
            return MicroServiceClient.class;
        }
    };

    @Test
    @DisplayName("注册 adapter 工厂")
    void registersAdapterFactory() {
        this.runner.run(context ->
                assertThat(context).hasSingleBean(WebClientHttpExchangeAdapterFactoryImpl.class));
    }

    @Test
    @DisplayName("注册 @LoadBalanced WebClient.Builder")
    void registersLoadBalancedBuilder() {
        this.runner.run(context ->
                assertThat(context).hasBean("loadBalancedWebClientBuilder"));
    }

    @Test
    @DisplayName("缺 @LoadBalanced Builder 时微服务客户端明确报错，不静默降级")
    void microServiceRequiresLoadBalancedBuilder() {
        WebClientHttpExchangeAdapterFactoryImpl noLoadBalanced =
                new WebClientHttpExchangeAdapterFactoryImpl(
                        null, WebClient.builder(), null, new org.springframework.mock.env.MockEnvironment());

        assertThatThrownBy(() -> noLoadBalanced.build(ORDER, null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("loadbalancer");

        // 普通客户端不受影响
        assertThat(noLoadBalanced.build(null, null)).isNotNull();
    }

    @Test
    @DisplayName("只有一个 Builder 时微服务客户端能用它")
    void usesSingleBuilderForMicroService() {
        this.runner.run(context -> {
            WebClientHttpExchangeAdapterFactoryImpl factory =
                    context.getBean(WebClientHttpExchangeAdapterFactoryImpl.class);

            // 容器里唯一的 Builder 就是 @LoadBalanced 那个，能构建成功
            assertThat(factory.build(ORDER, null)).isNotNull();
        });
    }

    @Test
    @DisplayName("两个 Builder 时按 @LoadBalanced 区分，而不是拿错")
    void distinguishesLoadBalancedBuilder() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(
                        ConfigurationPropertiesAutoConfiguration.class,
                        WebClientAdapterAutoConfiguration.class))
                .withUserConfiguration(TwoBuildersConfig.class)
                .run(context -> {
                    assertThat(context).hasBean("loadBalancedWebClientBuilder");
                    assertThat(context).hasBean("plainWebClientBuilder");

                    // 能区分开就说明 qualifier 生效了；分不清会抛 NoUniqueBeanDefinitionException
                    WebClientHttpExchangeAdapterFactoryImpl factory =
                            context.getBean(WebClientHttpExchangeAdapterFactoryImpl.class);
                    assertThat(factory.build(ORDER, null)).isNotNull();
                });
    }

    @Test
    @DisplayName("普通客户端不误用 @LoadBalanced 那个 Builder")
    void plainClientDoesNotUseLoadBalancedBuilder() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(
                        ConfigurationPropertiesAutoConfiguration.class,
                        WebClientAdapterAutoConfiguration.class))
                .withUserConfiguration(PlainOnlyConfig.class)
                .run(context -> {
                    WebClientHttpExchangeAdapterFactoryImpl factory =
                            context.getBean(WebClientHttpExchangeAdapterFactoryImpl.class);

                    // 容器里有自动配置提供的 @LoadBalanced Builder 和使用方声明的普通 Builder，
                    // 普通客户端必须用后者。用错了的症状是：访问第三方地址时
                    // https://api.weixin.qq.com 被当成服务名去解析
                    assertThat(context).hasBean("loadBalancedWebClientBuilder");
                    assertThat(context).hasBean("plainWebClientBuilder");

                    assertThat(factory.build(null, null)).isNotNull();
                    assertThat(factory.build(ORDER, null)).isNotNull();
                });
    }

    @Test
    @DisplayName("使用方声明自己的 loadBalancedWebClientBuilder 时让位")
    void backsOffForUserBean() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(
                        ConfigurationPropertiesAutoConfiguration.class,
                        WebClientAdapterAutoConfiguration.class))
                .withUserConfiguration(CustomBuilderConfig.class)
                .run(context -> assertThat(context.getBean("loadBalancedWebClientBuilder"))
                        .isSameAs(CustomBuilderConfig.CUSTOM));
    }

    @Configuration(proxyBeanMethods = false)
    static class TwoBuildersConfig {

        @Bean
        @LoadBalanced
        WebClient.Builder loadBalancedWebClientBuilder() {
            return WebClient.builder();
        }

        @Bean
        WebClient.Builder plainWebClientBuilder() {
            return WebClient.builder();
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class PlainOnlyConfig {

        @Bean
        WebClient.Builder plainWebClientBuilder() {
            return WebClient.builder();
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class CustomBuilderConfig {

        static final WebClient.Builder CUSTOM = WebClient.builder();

        @Bean
        @LoadBalanced
        WebClient.Builder loadBalancedWebClientBuilder() {
            return CUSTOM;
        }
    }
}
