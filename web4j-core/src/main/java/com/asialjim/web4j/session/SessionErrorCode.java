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
package com.asialjim.web4j.session;

import com.asialjim.standard4j.exception.ResCode;

/**
 * 会话与认证相关的错误码。
 *
 * <p>三条错误码覆盖认证链路的三个失败点，对应 {@link Web4jAuthenticator#authenticate} 里的三处抛出：
 * <pre>
 *   ILLEGAL_TOKEN     凭证本身有问题（签名不对 / 格式损坏 / 超过绝对有效期）
 *   LOGIN_REQUIRED    凭证合法，但对应的会话已经不存在
 *   ILLEGAL_CSRF      CSRF 令牌与访问令牌不属于同一个会话，或已过期
 * </pre>
 *
 * <p><b>文案面向最终用户，不写技术机制</b>。{@code ILLEGAL_CSRF} 的提示是
 * "页面已过期，请刷新后重试"而不是"CSRF 令牌无效"——后者等于告诉攻击者
 * 服务端有 CSRF 防护、校验点在哪里。用户需要的只是"下一步该做什么"。
 *
 * <h2>错误码格式</h2>
 *
 * <p>{@code web4j} 内所有错误码统一为<b>四段语义</b>：
 * <pre>
 *   {库前缀} . {域} . {主体} . {结果}
 *      W4J      SESSION   TOKEN    INVALID
 * </pre>
 *
 * <ul>
 *   <li><b>库前缀</b>：{@code W4J}，标识这条码由 web4j 定义，与使用方的业务码区分</li>
 *   <li><b>域</b>：失败发生在哪一块能力，如 {@code SESSION}、{@code WRAP}、{@code INTERNAL}</li>
 *   <li><b>主体</b>：域内的具体对象，如 {@code TOKEN}、{@code CSRF}</li>
 *   <li><b>结果</b>：怎么失败了，如 {@code INVALID}、{@code REQUIRED}</li>
 * </ul>
 *
 * <p><b>语义码同样只增不改。</b>数字码改了含义编号不变，语义码则相反——把
 * {@code LOGIN.REQUIRED} 改成 {@code LOGIN.EXPIRED}，所有按前者写的客户端分支
 * 会同时失效。新增场景要新开一个码，不要改动已发布的。</p>
 *
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public enum SessionErrorCode implements ResCode {

    /**
     * 登录状态已失效。
     *
     * <p>凭证本身可能完全合法，只是对应的会话已经不在了——用户主动登出，
     * 或者空闲超时被存储清掉。这是会话生命周期<b>正常</b>的终点，不是异常请求。
     */
    LOGIN_REQUIRED("W4J.SESSION.LOGIN.REQUIRED", "登录状态已失效，请重新登录", 401),

    /**
     * 登录凭证无效。
     *
     * <p>签名不对、格式损坏、或超过了令牌的绝对有效期。与 {@link #LOGIN_REQUIRED}
     * 的区别在于：这里是<b>凭证本身有问题</b>，正常客户端不该走到这个分支，
     * 出现时更可能是客户端 bug 或被篡改的请求。
     */
    ILLEGAL_TOKEN("W4J.SESSION.TOKEN.INVALID", "登录凭证无效，请重新登录", 401),

    /**
     * CSRF 校验失败。
     *
     * <p>常见场景：页面开了太久、在另一个标签页登出后用旧页面继续操作、
     * 或者客户端没把 CSRF 令牌一起带上。
     */
    ILLEGAL_CSRF("W4J.SESSION.CSRF.INVALID", "页面已过期，请刷新后重试", 403);

    /**
     * 错误码，四段语义：{@code W4J.{域}.{主体}.{结果}}。
     */
    private final String code;

    /**
     * 提示信息，面向最终用户。
     */
    private final String label;

    /**
     * HTTP 语义状态码。
     */
    private final int status;

    SessionErrorCode(String code, String label, int status) {
        this.code = code;
        this.label = label;
        this.status = status;
    }

    @Override
    public int getStatus() {
        return this.status;
    }

    @Override
    public String getCode() {
        return this.code;
    }

    @Override
    public String getLabel() {
        return this.label;
    }
}
