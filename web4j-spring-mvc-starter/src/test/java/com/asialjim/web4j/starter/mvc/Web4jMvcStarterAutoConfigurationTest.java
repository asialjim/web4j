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

import com.asialjim.web4j.mvc.config.Web4jProperties;
import com.asialjim.web4j.mvc.credential.Web4jAuthFilter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.context.ConfigurationPropertiesAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link Web4jMvcStarterAutoConfiguration} 的装配测试。
 *
 * <p>这些用例存在的理由很具体：{@code @ConfigurationProperties} 漏标、
 * {@code @EnableConfigurationProperties} 指向没有注解的类、或者重复注册——
 * 三种情况都<b>不会报错</b>，只是配置读不进来。跑构建看不出来，起容器才能。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
class Web4jMvcStarterAutoConfigurationTest {

    /**
     * 必须带上 {@link ConfigurationPropertiesAutoConfiguration}。
     *
     * <p>它负责注册 {@code ConfigurationPropertiesBindingPostProcessor}——没有这个
     * BPP，{@code @Bean} 上的 {@code @ConfigurationProperties} 就只是一行注释，
     * 字段全是默认值。{@code ApplicationContextRunner} 默认不启用自动配置，
     * 真实应用里由 {@code @SpringBootApplication} 带进来，所以这是测试专属的补足。
     */
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(
                    ConfigurationPropertiesAutoConfiguration.class,
                    Web4jMvcStarterAutoConfiguration.class));

    @Test
    @DisplayName("web4j.* 能绑到 Web4jProperties")
    void bindsProperties() {
        this.runner
                .withPropertyValues(
                        "web4j.session.secret=dGVzdA==",
                        "web4j.session.token-key=x-custom-token",
                        "web4j.session.csrf-key=x-custom-csrf",
                        "web4j.access.permit-all=/foo,/bar",
                        "web4j.access.source=cookie",
                        "web4j.internal.secret=aW50ZXJuYWw=",
                        "web4j.internal.max-age-seconds=60")
                .run(context -> {
                    Web4jProperties properties = context.getBean(Web4jProperties.class);

                    assertThat(properties.getSession().getSecret()).isEqualTo("dGVzdA==");
                    assertThat(properties.getSession().getTokenKey()).isEqualTo("x-custom-token");
                    assertThat(properties.getSession().getCsrfKey()).isEqualTo("x-custom-csrf");

                    assertThat(properties.getAccess().getPermitAll())
                            .containsExactlyInAnyOrderElementsOf(Set.of("/foo", "/bar"));
                    assertThat(properties.getAccess().getSource())
                            .isEqualTo(Web4jProperties.Access.Source.COOKIE);

                    assertThat(properties.getInternal().getSecret()).isEqualTo("aW50ZXJuYWw=");
                    assertThat(properties.getInternal().getMaxAgeSeconds()).isEqualTo(60);
                });
    }

    @Test
    @DisplayName("未配置时保留默认值")
    void keepsDefaults() {
        this.runner.run(context -> {
            Web4jProperties properties = context.getBean(Web4jProperties.class);

            assertThat(properties.getSession().notConfigured()).isTrue();
            assertThat(properties.getInternal().notConfigured()).isTrue();

            assertThat(properties.getSession().getTokenKey()).isEqualTo("x-web4j-token");
            assertThat(properties.getSession().getCsrfKey()).isEqualTo("x-web4j-csrf");

            assertThat(properties.getAccess().getPermitAll())
                    .containsExactlyInAnyOrder("/login", "/health", "/actuator/**");
            assertThat(properties.getAccess().getSource())
                    .isEqualTo(Web4jProperties.Access.Source.HEADER);

            assertThat(properties.getInternal().getMaxAgeSeconds()).isEqualTo(30);
        });
    }

    @Test
    @DisplayName("Web4jProperties 只注册一个")
    void registersSinglePropertiesBean() {
        // 多注册一个（比如再补一个 @EnableConfigurationProperties）会让所有注入点
        // 撞上 NoUniqueBeanDefinitionException
        this.runner.run(context ->
                assertThat(context.getBeansOfType(Web4jProperties.class)).hasSize(1));
    }

    @Test
    @DisplayName("没有 SessionStore 时不启用认证，但应用能正常启动")
    void skipsAuthenticationWithoutSessionStore() {
        this.runner
                .withPropertyValues("web4j.session.secret=dGVzdA==")
                .run(context -> {
                    // 用 getBeansOfType 而不是 doesNotHaveBean(Class)：
                    // @Bean 返回 null 时 Spring 注册的是 NullBean，bean 名字仍然存在于
                    // bean 定义里，getBeanNamesForType 会把它列出来（按工厂方法返回类型推断），
                    // 但 getBeansOfType 实例化后会过滤掉 null
                    assertThat(context.getBeansOfType(Web4jAuthFilter.class)).isEmpty();

                    Web4jProperties properties = context.getBean(Web4jProperties.class);
                    assertThat(properties.getSession().notConfigured()).isFalse();
                });
    }
}
