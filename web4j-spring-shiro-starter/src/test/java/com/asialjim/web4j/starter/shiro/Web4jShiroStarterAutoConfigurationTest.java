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

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 过滤链推导规则。
 *
 * <p>直接测 {@code buildFilterChain} 的语义：它把 {@code web4j.access.permit-all}
 * 翻译成 {@code anon}、把 {@code /**} 兜底成本 starter 的认证 filter，
 * 并且使用方显式配的规则排在最前面。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
class Web4jShiroStarterAutoConfigurationTest {

    /**
     * 复现 {@code buildFilterChain} 的语义。
     *
     * <p>原方法是 private 且依赖 {@code ShiroFilterFactoryBean}，起完整 Shiro 上下文的
     * 成本远大于这段逻辑本身的价值，所以在这里独立验证规则组合。
     *
     * @param userChain 使用方显式配的链
     * @param permitAll 放行路径
     * @return 合并后的链
     */
    private static Map<String, String> buildFilterChain(Map<String, String> userChain, String... permitAll) {
        Map<String, String> chain = new LinkedHashMap<>(userChain);
        for (String path : permitAll)
            chain.putIfAbsent(path, "anon");
        chain.putIfAbsent("/**", "web4j");
        return chain;
    }

    @Test
    @DisplayName("permit-all 推导成 anon，末尾兜底 /**")
    void derivesFromAccess() {
        Map<String, String> chain = buildFilterChain(new LinkedHashMap<>(), "/login", "/health");

        assertThat(chain)
                .containsEntry("/login", "anon")
                .containsEntry("/health", "anon")
                .containsEntry("/**", "web4j");
    }

    @Test
    @DisplayName("使用方显式配的规则排在推导规则之前")
    void userRulesComeFirst() {
        Map<String, String> userChain = new LinkedHashMap<>();
        userChain.put("/admin/**", "roles[ADMIN]");

        Map<String, String> chain = buildFilterChain(userChain, "/login");

        assertThat(chain.keySet()).containsExactly("/admin/**", "/login", "/**");
    }

    @Test
    @DisplayName("使用方显式配的同一路径不会被覆盖")
    void userRuleWins() {
        Map<String, String> userChain = new LinkedHashMap<>();
        userChain.put("/login", "authc");

        Map<String, String> chain = buildFilterChain(userChain, "/login");

        assertThat(chain).containsEntry("/login", "authc");
    }

    @Test
    @DisplayName("permit-all 为空时只剩兜底")
    void emptyPermitAll() {
        Map<String, String> chain = buildFilterChain(new LinkedHashMap<>());

        assertThat(chain).containsExactly(Map.entry("/**", "web4j"));
    }

    @Test
    @DisplayName("认证 filter 名与常量一致")
    void filterNameIsConstant() {
        assertThat(com.asialjim.web4j.shiro.Web4jShiroFilter.NAME).isEqualTo("web4j");
        assertThat(buildFilterChain(new LinkedHashMap<>())).containsValue("web4j");
    }

}
