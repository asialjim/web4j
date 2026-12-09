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

import com.asialjim.web4j.mvc.config.Web4jProperties;
import com.asialjim.web4j.mvc.credential.Web4jCredentialExtractor;
import com.asialjim.web4j.mvc.filter.FilterFailureAttributes;
import com.asialjim.web4j.shiro.Web4jShiroFilter;
import org.apache.shiro.spring.web.ShiroFilterFactoryBean;
import org.apache.shiro.web.filter.mgt.FilterChainManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.context.ConfigurationPropertiesAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link Web4jShiroFilterRegistrar} 的真实行为。
 *
 * <p>这个类取代了之前那份"在测试里重新实现一遍 buildFilterChain"的版本——
 * 那种测试测的是复制品，真实代码改了它也不会失败。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
class Web4jShiroStarterAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(
                    ConfigurationPropertiesAutoConfiguration.class,
                    Web4jShiroStarterAutoConfiguration.class))
            .withUserConfiguration(SupportConfig.class);

    /**
     * 造一个 {@code ShiroFilterFactoryBean} 并让注册器处理它。
     *
     * @param context 容器
     * @return 处理后的工厂
     */
    private static ShiroFilterFactoryBean apply(org.springframework.context.ApplicationContext context) {
        ShiroFilterFactoryBean factory = context.getBean(ShiroFilterFactoryBean.class);
        Web4jShiroFilterRegistrar registrar = new Web4jShiroFilterRegistrar();
        registrar.setApplicationContext(context);
        registrar.postProcessAfterInitialization(factory, "shiroFilterFactoryBean");
        return factory;
    }

    @Test
    @DisplayName("把 Web4jShiroFilter 按固定名字放进 filters")
    void registersFilter() {
        this.runner.run(context -> {
            ShiroFilterFactoryBean factory = apply(context);
            Map<String, jakarta.servlet.Filter> filters = factory.getFilters();

            assertThat(filters).isNotNull();
            assertThat(filters).containsKey(Web4jShiroFilter.NAME);
            assertThat(filters.get(Web4jShiroFilter.NAME)).isInstanceOf(Web4jShiroFilter.class);
        });
    }

    @Test
    @DisplayName("permit-all 翻译成 anon，末尾兜底 /**")
    void derivesChainFromAccess() {
        this.runner
                .withPropertyValues("web4j.access.permit-all=/login,/health")
                .run(context -> {
                    Map<String, String> chain = filtersOf(apply(context));

                    assertThat(chain)
                            .containsEntry("/login", "anon")
                            .containsEntry("/health", "anon")
                            .containsEntry("/**", Web4jShiroFilter.NAME);
                });
    }

    @Test
    @DisplayName("转发落点无条件放行")
    void allowsFilterFailurePath() {
        this.runner.run(context ->
                assertThat(filtersOf(apply(context)))
                        .containsEntry(FilterFailureAttributes.FORWARD_PATH, "anon"));
    }

    @Test
    @DisplayName("使用方显式配的规则优先于推导出来的")
    void userRulesWin() {
        this.runner
                .withPropertyValues(
                        "web4j.access.permit-all=/login",
                        // key 里有 / 和 *，property 写法必须用方括号包住，
                        // 否则 . 会被当成层级分隔符，"/login" 会变成 "login"
                        "web4j.shiro.filter-chain.[/login]=authc",
                        "web4j.shiro.filter-chain.[/admin/**]=roles[ADMIN]")
                .run(context -> {
                    Map<String, String> chain = filtersOf(apply(context));

                    // /login 是 permit-all 推导出 anon 的，但使用方显式写了 authc
                    assertThat(chain).containsEntry("/login", "authc");
                    assertThat(chain).containsEntry("/admin/**", "roles[ADMIN]");
                });
    }

    @Test
    @DisplayName("使用方的规则排在推导规则之前")
    void userRulesComeFirst() {
        this.runner
                .withPropertyValues(
                        "web4j.access.permit-all=/login",
                        "web4j.shiro.filter-chain.[/admin/**]=roles[ADMIN]")
                .run(context -> {
                    Map<String, String> chain = filtersOf(apply(context));

                    // 顺序即优先级，Shiro 先匹配先赢
                    assertThat(chain.keySet())
                            .containsSubsequence("/admin/**", FilterFailureAttributes.FORWARD_PATH);
                });
    }

    @Test
    @DisplayName("已有链被合并而不是丢弃")
    void mergesExistingChain() {
        this.runner.run(context -> {
            ShiroFilterFactoryBean factory = context.getBean(ShiroFilterFactoryBean.class);

            // 模拟 Shiro 自带的那条 /**=authc
            Map<String, String> preset = new LinkedHashMap<>();
            preset.put("/custom/**", "authc");
            factory.setFilterChainDefinitionMap(preset);

            Web4jShiroFilterRegistrar registrar = new Web4jShiroFilterRegistrar();
            registrar.setApplicationContext(context);
            registrar.postProcessAfterInitialization(factory, "shiroFilterFactoryBean");

            Map<String, String> chain = filtersOf(factory);

            // 原有的保留，我们的补上
            assertThat(chain).containsEntry("/custom/**", "authc");
            assertThat(chain).containsKey(FilterFailureAttributes.FORWARD_PATH);
            assertThat(chain).containsKey("/**");
        });
    }

    @Test
    @DisplayName("不是 ShiroFilterFactoryBean 时原样返回")
    void ignoresOtherBeans() {
        Web4jShiroFilterRegistrar registrar = new Web4jShiroFilterRegistrar();
        Object other = new Object();

        assertThat(registrar.postProcessAfterInitialization(other, "x")).isSameAs(other);
    }

    /**
     * 取处理器链。
     *
     * @param factory 工厂
     * @return 链
     */
    private static Map<String, String> filtersOf(ShiroFilterFactoryBean factory) {
        Map<String, String> chain = factory.getFilterChainDefinitionMap();
        return chain == null ? Map.of() : chain;
    }

    /**
     * 容器里需要的最小支撑 Bean。
     */
    @Configuration(proxyBeanMethods = false)
    static class SupportConfig {

        @Bean
        Web4jProperties web4jProperties() {
            return new Web4jProperties();
        }

        @Bean
        Web4jCredentialExtractor web4jCredentialExtractor() {
            return Web4jCredentialExtractor.header("x-token", "x-csrf");
        }

        /**
         * 桩工厂。
         *
         * <p>真实的 {@code ShiroFilterFactoryBean} 需要 {@code SecurityManager}
         * 才能建 {@link FilterChainManager}。这里只测"注册器往它上面写了什么"，
         * 不需要真的建链。
         *
         * @return 工厂
         */
        @Bean
        ShiroFilterFactoryBean shiroFilterFactoryBean() {
            return new ShiroFilterFactoryBean();
        }
    }
}
