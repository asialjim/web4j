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

/**
 * 一对会话凭证。
 *
 * <p><b>两者都不含业务信息。</b>令牌里只有随机会话 ID 和签名——即使凭证泄露，
 * 攻击者也读不到用户编号、渠道信息、加密密钥这类数据。真实会话数据在服务端，
 * 凭 {@code sessionId} 查询。
 *
 * <p>这两个值<b>不可互换</b>：生成时 subject 上带了用途前缀，把 token 当 csrf 传
 * 会校验失败。这条防线防止的是"服务端只校验签名、不校验用途"的实现漏洞。
 *
 * @param token 访问令牌，放 Cookie（建议 {@code HttpOnly} + {@code Secure} + {@code SameSite}）
 * @param csrf  CSRF 令牌，放请求头或表单字段，<b>不能</b>放 Cookie
 * @author <a href="mailto:asialjim@hotmail.com">Asial Jim</a>
 */
public record SessionToken(String token, String csrf) {
}
