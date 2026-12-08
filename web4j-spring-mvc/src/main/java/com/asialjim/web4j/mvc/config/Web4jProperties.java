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
package com.asialjim.web4j.mvc.config;

import lombok.Data;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * {@code web4j} 的全部配置。
 *
 * <h2>为什么在这里而不在 core</h2>
 *
 * <p>这些配置项——密钥、凭证键名、路径规则——描述的全是 <b>HTTP 交互</b>：请求头怎么读、
 * 哪些 URL 要拦。{@code web4j-core} 刻意不依赖 Servlet，把它放进去会让那个"纯逻辑"
 * 的边界破掉。
 *
 * <h2>为什么是纯 POJO</h2>
 *
 * <p>不带 {@code @ConfigurationProperties}：本模块不依赖 Spring Boot。绑定由各 starter
 * 的 {@code @EnableConfigurationProperties(Web4jProperties.class)} 完成。好处是
 * 这个类在任何环境 {@code new} 出来就能用，测试里不需要起容器。
 *
 * <h2>为什么 access 只有一份</h2>
 *
 * <p>基础认证、Spring Security、Shiro 三条路径需要的是<b>同一组访问规则</b>：
 * 哪些放行、哪些要登录、没匹配默认怎么办。分开配会让使用方在两处写同样的内容，
 * 而它们本来就该保持一致——一个接口不该在基础认证下是公开的、在 Security 下是受保护的。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
@Data
public class Web4jProperties {

    /**
     * 内部调用识别。
     */
    private Internal internal = new Internal();

    /**
     * 会话凭证。
     */
    private Session session = new Session();

    /**
     * 访问规则。
     */
    private Access access = new Access();

    /**
     * 内部调用识别配置。
     */
    @Data
    public static class Internal {

        /**
         * 共享密钥的 Base64。
         *
         * <p>为空表示<b>关闭内部调用识别</b>，所有请求按外部处理——安全默认。
         */
        private String secret = "";

        /**
         * 内部调用凭证的有效期（秒）。
         */
        private long maxAgeSeconds = 30;

        /**
         * @return 是否已配置密钥
         */
        public boolean configured() {
            return this.secret != null && !this.secret.isBlank();
        }
    }

    /**
     * 会话凭证配置。
     *
     * <p>三条认证路径共用——它们校验的是同一套凭证。
     */
    @Data
    public static class Session {

        /**
         * 凭证签名密钥的 Base64。
         *
         * <p>为空表示<b>不启用会话认证</b>。密钥至少 16 字节，不合法时启动失败而不是降级。
         */
        private String secret = "";

        /**
         * 访问令牌的键名。
         *
         * <p>既可以是 Cookie 名，也可以是请求头名——由 {@code access.source} 决定。
         */
        private String tokenKey = "x-web4j-token";

        /**
         * CSRF 令牌的键名。
         */
        private String csrfKey = "x-web4j-csrf";

        /**
         * @return 是否已配置密钥
         */
        public boolean notConfigured() {
            return this.secret == null || this.secret.isBlank();
        }
    }

    /**
     * 访问规则。
     */
    @Data
    public static class Access {

        /**
         * 完全放行的路径（Ant 风格）。
         *
         * <p>对应 Shiro 的 {@code anon}。登录页、健康检查、静态资源、登录接口本身都该在这里。
         */
        private Set<String> permitAll = new LinkedHashSet<>(
                Set.of("/login", "/health", "/actuator/**"));

        /**
         * 需要登录的路径（Ant 风格）。
         *
         * <p>对应 Shiro 的 {@code authc}。
         */
        private Set<String> authenticated = new LinkedHashSet<>();

        /**
         * 未匹配上面两组时是否需要登录。
         *
         * <p>默认 {@code true}——<b>默认拒绝</b>：新增接口忘了配规则时会被要求登录，
         * 而不是意外公开。
         */
        private boolean defaultAuthenticated = true;

        /**
         * 凭证来源。
         *
         * <p>只影响基础认证（{@code Web4jAuthFilter}）——Spring Security 与 Shiro
         * 的提取器由各自 starter 决定。
         */
        private Source source = Source.HEADER;

        /**
         * 是否启用基础认证。
         *
         * <p><b>引了 Spring Security 或 Shiro 就设 false</b>：它们有自己的过滤链，
         * 重复认证会让同一个请求走两遍 {@code Web4jAuthenticator}。
         */
        private boolean basicEnabled = true;

        /**
         * 凭证来源。
         */
        public enum Source {

            /**
             * 从 Cookie 取。传统 Web，浏览器自动携带。
             */
            COOKIE,

            /**
             * 从请求头取。前后端分离、小程序，代码显式设置。
             */
            HEADER
        }
    }
}
