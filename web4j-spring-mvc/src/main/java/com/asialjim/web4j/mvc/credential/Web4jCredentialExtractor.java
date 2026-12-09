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
package com.asialjim.web4j.mvc.credential;

import com.asialjim.web4j.session.SessionToken;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;

import java.util.Optional;

/**
 * 从请求里取出会话凭证。
 *
 * <p><b>为什么放在 mvc 层而不是 core</b>：它做的事——遍历 Cookie、读
 * {@code Authorization} 头——离开 Servlet 毫无意义。{@code web4j-core} 保持零框架依赖，
 * 是为了让 {@code Web4jAuthenticator} 这类纯逻辑能在非 Web 场景（定时任务、消息消费者）
 * 里复用；把一个 {@code HttpServletRequest} 类型的接口塞进去，所有使用方都会被拖着
 * 引入 Servlet API。
 *
 * <p>Security 与 Shiro 两套适配都从这里取凭证，所以它属于 mvc 层而不是某个适配模块。
 *
 * <p>做成接口而不是写死 Cookie，是因为实际部署里几种来源都常见。内置三种：
 * <ul>
 *   <li>{@link #cookies()} —— 传统 Web，两个值都由浏览器自动带上</li>
 *   <li>{@link #bearer()} —— 前后端分离，令牌走 {@code Authorization}，
 *       CSRF 走自定义头</li>
 *   <li>{@link #header(String, String)} —— 两个都走自定义头</li>
 * </ul>
 *
 * <p>都不合适时实现这个接口即可，比如从查询参数、从网关注入的上下文里取。
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
@FunctionalInterface
public interface Web4jCredentialExtractor {

    /**
     * 默认的访问令牌键名。
     *
     * <p>前缀 {@code x-web4j-} 与使用方自己的 Cookie / 头名区分开，避免撞车。
     *
     * <p>叫"键名"而不是"Cookie 名"，是因为它在不同实现里含义不同：
     * {@link #cookies()} 当 Cookie 名，{@link #header(String, String)} 当请求头名。
     */
    String DEFAULT_TOKEN_KEY = "x-web4j-token";

    /**
     * 默认的 CSRF 键名，与 {@link #DEFAULT_TOKEN_KEY} 成对。
     *
     * <p>与令牌键名一样，含义随实现变化：{@link #cookies()} 当 Cookie 名，
     * {@link #bearer()} 和 {@link #header(String, String)} 当请求头名。
     * 调用方换实现时要想清楚"这个值从浏览器自动带还是由 JS 手动设"——
     * 前者才有 CSRF 防护的必要。
     */
    String DEFAULT_CSRF_KEY = "x-web4j-csrf";

    /**
     * 标准请求头名：{@code Authorization}。
     */
    String AUTHORIZATION = "Authorization";

    /**
     * Bearer 方案前缀，<b>末尾带一个空格</b>。
     *
     * <p>剥离它必须用 {@code removeStart} 这类子串操作，不能用
     * {@code StringUtils.replaceChars}——后者是<b>字符集替换</b>，会把
     * {@code B}、{@code e}、{@code a}、{@code r}、空格这几个字符从令牌正文里
     * 一并删掉，而 JWT 几乎必含 {@code e} 和 {@code a}。
     */
    String BEARER = "Bearer ";

    /**
     * 从 Cookie 取凭证。
     *
     * <p><b>不校验取到的值</b>：任一为空时，返回的 {@link SessionToken} 里对应字段
     * 就是 {@code null}，不会返回 {@code null} 本身。下游会把它当作"凭证非法"，
     * 与"完全没带凭证"走的是不同分支——排查时注意区分这两种日志。
     *
     * @param tokenCookie 访问令牌的 Cookie 名
     * @param csrfCookie  CSRF 令牌的 Cookie 名
     * @return 提取器
     */
    static Web4jCredentialExtractor cookies(String tokenCookie, String csrfCookie) {
        return request -> {
            String token = cookie(tokenCookie, request);
            String csrf = cookie(csrfCookie, request);
            return new SessionToken(token, csrf);
        };
    }

    /**
     * 从 Cookie 取凭证，使用默认键名 {@link #DEFAULT_TOKEN_KEY} / {@link #DEFAULT_CSRF_KEY}。
     *
     * @return 提取器
     */
    static Web4jCredentialExtractor cookies() {
        return cookies(DEFAULT_TOKEN_KEY, DEFAULT_CSRF_KEY);
    }

    /**
     * 从 {@code Authorization} 头取访问令牌，CSRF 从默认名的请求头取。
     *
     * <p>两个都走请求头，都不经过 Cookie——CSRF 在这个模式下的实际作用见
     * {@link #bearer(String)}。
     *
     * @return 提取器
     */
    static Web4jCredentialExtractor bearer() {
        return bearer(DEFAULT_CSRF_KEY);
    }

    /**
     * 从 {@code Authorization} 头取访问令牌，CSRF 从请求头 {@code csrfKey} 取。
     *
     * <p>适用于前后端分离：前端从登录响应里拿到一对凭证后自行保存，请求时分别放在
     * {@code Authorization: Bearer xxx} 和自定义头里，两个都由 JS 控制。
     *
     * <p><b>这个模式下 CSRF 不再是主要防线。</b>两个凭证都不在 Cookie 里，
     * 浏览器的跨站请求（{@code <form>}、{@code <img>}、{@code <script>}）不会自动
     * 带上自定义头，传统 CSRF 从根上就使不上劲。仍然校验 CSRF 的价值在另一种场景：
     * 客户端把两个凭证<b>分开存放</b>（比如一个 localStorage、一个 sessionStorage），
     * 被 XSS 拿走一个时另一个还在。如果客户端把两者存在同一处，这个校验提供不了
     * 额外保护，可以传 {@code verifyCsrf=false} 省掉一次比对。
     *
     * <p><b>不校验 Bearer 前缀</b>：缺前缀时令牌保持原样，直接交给下游的签名验证。
     * 这样"忘了加前缀"和"令牌本身错了"报的是同一个错，不给探测者区分的机会。
     *
     * @param csrfKey CSRF 令牌的请求头名
     * @return 提取器
     */
    static Web4jCredentialExtractor bearer(String csrfKey) {
        return request -> {
            String header = Optional.ofNullable(request.getHeader(AUTHORIZATION)).orElse(StringUtils.EMPTY);
            // 用 CI 而非 CS：RFC 7235 §2.1 规定 auth-scheme 不区分大小写，
            // "bearer xxx" 与 "Bearer xxx" 等价
            String token = Strings.CI.removeStart(header, BEARER);
            String csrf = header(csrfKey, request);
            return new SessionToken(token, csrf);
        };
    }


    /**
     * 从两个自定义请求头取凭证。
     *
     * <p>适合网关或客户端已经约定好专属头名的场景。
     *
     * @param tokenKey 访问令牌的头名
     * @param csrfKey  CSRF 令牌的头名
     * @return 提取器
     */
    static Web4jCredentialExtractor header(String tokenKey, String csrfKey) {
        return request -> {
            String token = request.getHeader(tokenKey);
            String csrf = request.getHeader(csrfKey);
            return new SessionToken(token, csrf);
        };
    }


    /**
     * 提取凭证。
     *
     * <p>各实现都不保证返回值非空，也不保证字段完整——{@link SessionToken#token()}
     * 或 {@link SessionToken#csrf()} 可能是 {@code null}。是否放行由下游判定，
     * 这里只负责"把请求里能拿到的都拿出来"。
     *
     * @param request 请求
     * @return 一对凭证；字段可能为 {@code null}
     */
    SessionToken extract(HttpServletRequest request);

    /**
     * 按名字读 Cookie。
     *
     * @param name    Cookie 名
     * @param request 请求
     * @return 值；不存在为 {@code null}
     */
    private static String cookie(String name, HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null)
            return null;

        for (Cookie cookie : cookies) {
            if (name.equals(cookie.getName()))
                return cookie.getValue();
        }
        return null;
    }

    /**
     * 按名字读请求头。
     *
     * <p>与公开的 {@link #header(String, String)} 重名但语义完全不同：那个造提取器，
     * 这个只是取值。参数类型不同所以不冲突，但调用点读起来容易误解——
     * 后续可以考虑改名为 {@code readHeader}。
     *
     * @param name    头名
     * @param request 请求
     * @return 值；不存在为 {@code null}
     */
    private static String header(String name, HttpServletRequest request) {
        return request.getHeader(name);
    }
}
